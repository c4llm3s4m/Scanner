---
name: perp-radar-general-discussion
description: Comprehensive architectural, domain, and telemetry reference for PerpRadarScanner. Use for general discussion, trading telemetry interpretation, rule and strategy design, paper-bot risk tuning, companion analytics (PerpRadarAnalyzer) CSV interpretation, or codebase onboarding.
---

# PerpRadarScanner — General Discussion & Architecture Skill

## 1. What the App Does
**PerpRadarScanner** (`com.siam.perpradarscanner`) is an Android **Binance USDⓈ-M Perpetual Futures telemetry scanner, signal harvester, and isolated-margin paper-trading simulator**.
- **Tech Stack:** Kotlin `2.2.10`, JVM 17, AGP `9.5.3`, Jetpack Compose (BOM `2026.02.01`) with **Material 3 `1.5.0` Expressive** (`MotionScheme.expressive()`), OkHttp `4.12.0`, Kotlin Coroutines `1.10.2`, Kotlin Serialization `1.9.0`, `minSdk = 28`, `compileSdk/targetSdk = 37`.
- **Single-Activity Host:** `MainActivity` renders `ScannerScreen` backed by `ScannerViewModel` (`AndroidViewModel`), with optional `ScannerForegroundService` (`FOREGROUND_SERVICE_DATA_SYNC`) for background cadence scanning.

---

## 2. Package Map
- `data.model` — Immutable DTOs (`BinanceDtos.kt`), engine outputs (`EngineStates.kt`), UI/domain state (`ScannerModels.kt` — `ScannerRowState`, `UniversePreset`, `ScanCadence`, `ScannerFilter`, `SortColumn`, `WarningFlag`, `BearSubStage`, `CleanGateChecklist`), and per-symbol rolling history (`SymbolSession.kt`).
- `data.network` — `BinanceFuturesClient` (REST), `BinanceRateLimiter` (adaptive `2400/min` weight pacing), and `BinanceMarkPriceWsClient` (1s combined `!markPrice@arr@1s` + `!miniTicker@arr` WebSocket stream).
- `data.engine` — Deterministic V5 telemetry pipeline: `UniverseResolver`, `SmpeEngine`, `OrderFlowWyckoffEngine`, `OiFlowRegimeEngine`, `FlowConsensusEngine`, `ValtEngine`, `StageHysteresisTracker`, and `ScannerEvaluator`.
- `data.rule` — Typed telemetry catalog (`TelemetryCatalog`), polymorphic rule DSL (`RuleModels`, `RuleJson`), `TelemetryHistoryBuffer` (`10` scans/pair), `RuleEvaluator`, `RuleStore` (7 presets), `RuleEventRecorder`, `LiteRtRuleCompiler`, and `PaperBotEngine`.
- `data.alert` & `data.pref` — `SignalAlertNotifier` (A+/CLEAN/rule notifications), `DiagnosticReportFormatter`, and `ScannerPreferences` (`SharedPreferences`).
- `telemetry` — Read-only signature-protected `TelemetryProvider` (`content://com.siam.perpradarscanner.telemetry/...`) sharing `/rules`, `/outcomes`, and `/bot_trades` with companion apps such as `PerpRadarAnalyzer`.
- `service` — `ScannerForegroundService` for persistent cadence scanning.
- `ui` — `ui.theme` (dark trading terminal palette + `TabularStyle`), `ui.viewmodel.ScannerViewModel`, `ui.screens.ScannerScreen`, and `ui.components` (table, spotlights, native `Canvas` `MinimalCandleChart`, `SymbolDetailSheet`, `RuleHarvesterSheet`, selectors).

---

## 3. Data Flow: REST Cadence Scans + 1s Live WebSocket
### Scan Cycle (REST, `30s` / `45s` / `60s` / `Manual`)
1. `BinanceFuturesClient.getPerpetualUsdtSymbols()` caches active `PERPETUAL` + `TRADING` + `USDT` contracts (1h TTL).
2. `UniverseResolver` resolves the active `UniversePreset` (`TOP_20_VOL`, `TOP_30_VOL`, `MID_CAP_ACTIVE`, `TOP_GAINERS_24H`, `TOP_LOSERS_24H`, `TOP_MOVERS_24H`, `TOP_TRADES_24H`, `EXTREME_POS_FUNDING`, `EXTREME_NEG_FUNDING`, `PINNED_ONLY`) and prepends pinned symbols.
3. For each symbol in the queue, `BinanceRateLimiter` gates **6 REST calls**:
   - `premiumIndex` (mark/index price, funding rate)
   - `openInterest` (live OI)
   - `openInterestHist` (historical OI; `"1m"` timeframe maps to `"5m"` period)
   - `globalLongShortAccountRatio` (retail skew)
   - `topLongShortPositionRatio` (whale/top-trader positioning)
   - `klines` (up to 50 OHLCV + taker buy volume bars; reused directly by `MinimalCandleChart` with zero extra network calls)
4. Stale unpinned `SymbolSession` objects (>15 minutes unseen) are pruned automatically.

### Live Stream (WebSocket, 1-second cadence)
- `BinanceMarkPriceWsClient` streams `!markPrice@arr@1s` and `!miniTicker@arr`.
- Ticks update `livePrice`, forming candle OHLC, `TF Δ%`, and 24h quote volume **in-place** without triggering full table re-sorts.
- Ticks also drive real-time settlement in `RuleEventRecorder.onLivePriceTick` and `PaperBotEngine.onLivePriceTick`.

---

## 4. Deterministic V5 Telemetry Engines
Every scan runs the engines in fixed order per symbol:

1. **`SmpeEngine` (Card 3 — Smart Money Positioning)**
   - Estimates long/short capital (`capitalRatio`, `netInventory`, `longCapitalDeltaPct`, `shortCapitalDeltaPct`, `dominanceLabel`, `regimeLabel`).
2. **`OrderFlowWyckoffEngine` (Card 7 — Order Flow & Effort vs Result)**
   - Evaluates taker buy/sell delta (`netDelta`, `deltaPct`), `effortRatio` vs 20-bar volume average, flow efficiency, and persistence.
   - **Flow Regimes:** `EXPANSIVE BUYING`, `THIN-ASK DRIFT`, `BID ABSORPTION`, `SHORT TRAP`, `EXPANSIVE SELLING`, `THIN-BID DROP`, `ASK ABSORPTION`, `LONG TRAP`, `BALANCED FLOW`.
3. **`OiFlowRegimeEngine` (Card 6 — OI Flow & Exit Violence)**
   - Tracks short-term `oiDeltaPercent` and 20-bar `oiDelta20Pct`.
   - **Active Regimes:** `NEW LONGS`, `NEW SHORTS`, `LONG EXIT`, `SHORT EXIT`, `NEUTRAL`.
   - **20-Bar Regimes:** `NEW LONG EXPANSION`, `NEW SHORT EXPANSION`, `BALANCED OI TRAJECTORY`.
   - **Exit Classification (during `LONG EXIT` / `SHORT EXIT`):** `LIQUIDATION CASCADE`, `SHORT SQUEEZE`, `CAPITULATION REVERSAL`, etc.
4. **`FlowConsensusEngine` (Card 8 — Scoring & Campaign Stage)**
   - Outputs 0–100 telemetry scores:
     - `Struct` (`structuralDirectionScore`): longer-horizon SMPE, CVD trend, and whale positioning.
     - `Tact` (`tacticalDirectionScore`): short-term order-flow deviation + OI reaction.
     - `Inv` (`inventoryScore`): capital delta + 20-bar OI expansion alignment.
     - `Crowd` (`crowdingRiskScore`): crowding risk from funding, mark/index basis, retail skew, and OI divergence.
     - `Trade` (`tradeabilityScore` / `tradeabilityTier`): directional edge minus crowding risk.
   - Flags `isLeveragedStandoff`, `consensusState` (e.g., `SHORT TRAP`), `intentState`, and raw `campaignStage`:
     - `EARLY BULL`, `ESTABLISHED BULL`, `LATE-STAGE BULL`, `BULL EXHAUSTION`, `DISTRIBUTION`, `EARLY / ESTABLISHED BEAR`, `LATE-STAGE BEAR / SQUEEZE RISK`.
5. **`ValtEngine` (Volatility-Adjusted Liquidity Threshold)**
   - Measures 20-bar `volScaleFactor`, `rawIntensityYardstick`, and `latestRawMovePct` (`Body Only` or `Full Candle`). Flags `isDeadMarket` (`DEAD MKT`) when `volScaleFactor < 1.0`.
6. **`ScannerEvaluator` & `StageHysteresisTracker`**
   - **Hysteresis:** Campaign stage and `BearSubStage` (`EARLY_BEAR` vs `ESTABLISHED_BEAR`) require `pendingCount >= 2` consecutive confirming scans before updating `confirmedStage` / `confirmedBearSubStage`.
   - **Warning Flags:** `LOW_TRADEABILITY`, `LONG_TRAP`, `SQUEEZE_RISK`, `LEVERAGED_STANDOFF`, `DEAD_MARKET`.
     - Note: `SHORT TRAP` in a confirmed `EARLY BULL` is bullish fuel and does **not** trigger `SQUEEZE_RISK`.
   - **Setup Hierarchy Invariant (`A+ ⊆ CLEAN`):**
     - `A+ LONG` is a strict subset of `CLEAN EARLY BULL` (`Struct >= 80`, `Tact >= 70`, `Inv >= 70`, `Trade >= 70`, `Crowd <= 35`, non-dead VALT `>= 1.0x`, intensity `>= 0.75`, raw move `<= 2.0%`, no standoff/long-trap/squeeze-risk, plus Path A `NEW LONGS` with `oiDelta20Pct >= 1.0` OR Path B `NEW LONG EXPANSION` with `Inv >= 90 && Trade >= 90`).
     - `A+ SHORT` is a strict subset of `CLEAN EARLY BEAR` (`confirmedStage == "EARLY / ESTABLISHED BEAR" && confirmedBearSubStage == BearSubStage.EARLY_BEAR`, `Struct <= 20`, `Tact <= 30`, `Inv <= 30`, `Trade >= 70`, `Crowd <= 35`, Path A `NEW SHORTS` or Path B `NEW SHORT EXPANSION` with `Inv <= 10 && Trade >= 90`).

---

## 5. Rule Engine, Event Harvesting & Paper Bot (`data.rule`)
Rules are evaluated **once per completed scan cycle** (never on 1s ticks) using `TelemetryHistoryBuffer` (`MAX_HISTORY_SCANS = 10` per `(symbol, timeframe)`).

### Rule DSL & Presets
- **Typed Predicates (`TelemetryCatalog`):** Zero-reflection `NumericField`, `EnumField`, and `BooleanField` (`ConditionGroup` with `all` / `any`, lookback ops `BECAME`, `CHANGED_FROM_TO`, `DELTA_GTE`, `DELTA_LTE`, and `cooldownScans`).
- **Actions (`type`):** `alert`, `record_event`, `tag_event`, `paper_bot`.
- **7 Default Presets (`RuleStore`, `filesDir/telemetry_rules.json`):**
  1. `preset_exhaustion_fade` (enabled) — `EXHAUSTION_FADE`
  2. `preset_aplus_long_harvester` (enabled) — `A_PLUS_LONG`
  3. `preset_aplus_short_harvester` (enabled) — `A_PLUS_SHORT`
  4. `preset_bull_trend_harvester` (enabled) — `BULL_TREND_LONG`
  5. `preset_short_trap_harvester` (enabled) — `SHORT_TRAP_LONG`
  6. `preset_oi_squeeze_flip` (disabled) — `OI_SQUEEZE_FLIP`
  7. `preset_distribution_fade_sniper` (disabled) — 3x SHORT `PaperBotAction` + `DIST_FADE_SNIPER`
- **NL Compiler (`LiteRtRuleCompiler`):** Deterministically compiles natural-language prompts into validated, risk-clamped `TelemetryRule` drafts requiring user confirmation before saving.

### Feature & Outcome Recording (`RuleEventRecorder`, `filesDir/rule_events.json`)
- Caps: `MAX_RECORDED_EVENTS = 1000`, `MAX_TRACKED_OUTCOMES = 2500` (UI list in `RuleHarvesterSheet` shows `.take(200)` for smooth scrolling while CSV & IPC expose all rows).
- Infers `expectedSide` (`LONG` / `SHORT`) so short rules invert `forwardReturnPct` into `effectiveReturnPct` (`directionalReturnPct`).

### Paper Bot Simulator (`PaperBotEngine`, `filesDir/paper_bot_positions.json`)
- **Account & Caps:** Starts at `$1,000.00` virtual equity; `MAX_OPEN_POSITIONS = 100`, `MAX_CLOSED_POSITIONS = 1000`.
- **Hard Risk Guardrails (`PaperBotActionSerializer` + `PaperBotEngine`):**
  - `MAX_LEVERAGE = 5`, **isolated margin only** (`isolatedMarginOnly = true`, `-100%` ROE loss floor).
  - `stopLossPct` clamped `0.5..10.0%`; `positionRiskPct` and `dcaRiskPct` clamped `0.1..1.0%`.
  - Global `(symbol, timeframe)` exclusivity: blocks cross-rule stacking and opposite-side hedging (`LONG` + `SHORT` on the same `(symbol, timeframe)`).
- **Controlled Quantity-Weighted DCA:**
  - `maxDcaEntries` (`1..4`, default `2`), `minDcaStepPct` (`0.1..10.0%`, default `0.8%`), `dcaRiskPct` (default `0.5%`).
  - Total combined position margin cap is `25%` (`MAX_SINGLE_MARGIN_FRACTION`) of `totalAccountEquity`; each tranche is capped at `(totalAccountEquity * 0.25) / effectiveMaxDcaEntries` (e.g., `12.5%` per tranche for 2 entries = `$125 + $125 = $250` on `$1,000` equity) so Tranche 1 preserves headroom for Tranche 2+.
  - Requires `adverseMovePct >= max(existing.minDcaStepPct, action.minDcaStepPct)` to block same-price or premature scale-ins. Merges `newAvgEntry`, recalculates `stopLossPrice`/`takeProfitPrice`, increments `entryCount`, and resets `contradictionStreak = 0`.
- **Thesis-Based Invalidation Hysteresis:**
  - Captures immutable `EntryThesis` at open (`stage`, `flowRegime`, `warningFlags`, `leveragedStandoff`, `aPlusLong`, `aPlusShort`) to prevent self-cancelling pre-existing flags.
  - Once per scan cycle, `computeContradictionScore` sums new opposing signals (e.g., opposing A+ `+50`, opposing stage `+50`, `DISTRIBUTION`/`BULL EXHAUSTION` `+30`, new standoff/`SQUEEZE_RISK`/`LONG TRAP`/`SHORT TRAP` `+25`, opposing Wyckoff flow `+20`).
  - Exits with `SIGNAL_INVALIDATED` when `score >= invalidationThreshold` (default `50`) for `invalidationConfirmationScans` (default `2`) consecutive scans; or immediately with `RULE_EXIT` on custom `exitConditions`, or on live WebSocket `STOP_LOSS` / `TAKE_PROFIT` / `MANUAL_CLOSE`.
- **Excursion Telemetry:** Tracks intratrade `maxAdverseExcursionPct` (MAE) and `maxFavorableExcursionPct` (MFE) on every tick and scan.

---

## 6. Companion Analytics Integration (`TelemetryProvider`)
Signature-protected (`com.siam.perpradarscanner.permission.READ_TELEMETRY`) read-only `ContentProvider` (`openFile(..., "r")`):
- `content://com.siam.perpradarscanner.telemetry/rules` (`application/json`) — Active & disabled `TelemetryRule` definitions.
- `content://com.siam.perpradarscanner.telemetry/outcomes` (`text/csv`, up to `2500` rows) — Includes `id,ruleId,ruleName,tag,symbol,timeframe,triggeredAtMs,trackOutcomeMinutes,targetAtMs,isResolved,entryPrice,resolvedPrice,forwardReturnPct,struct,tact,inv,crowd,trade,oiDeltaPct,oi20bPct,effortRatio,volScale,change24hPct,confirmedStage,oiRegime,flowRegime,expectedSide,directionalReturnPct`.
- `content://com.siam.perpradarscanner.telemetry/bot_trades` (`text/csv`, up to `1000` rows) — Closed trades with `id,ruleId,ruleName,symbol,timeframe,side,leverage,marginUsd,entryPrice,exitPrice,exitReason,realizedPnlPct,realizedPnlUsd,maxAdverseExcursionPct,maxFavorableExcursionPct,contradictionScore,contradictionStreak,invalidationThreshold,invalidationConfirmationScans,openedAtMs,closedAtMs,entryCount`.

---

## 7. Discussion Guidelines for AI Assistants
When discussing strategies, tuning rules, or analyzing scanner/bot behavior:
- Always distinguish **raw stage** (`card8.campaignStage`) from **hysteresis-confirmed stage** (`confirmedStage` / `confirmedBearSubStage`).
- Treat `DEAD MKT` (`volScaleFactor < 1.0`) and `LEVERAGED STANDOFF` as hard quality vetoes unless explicitly studying trap/standoff edge cases.
- Respect hard safety boundaries: never recommend `> 5x` leverage, cross margin, hedging on the same `(symbol, timeframe)`, or bypassing adverse price-step DCA gates.
- When analyzing `/outcomes` vs `/bot_trades` CSVs, compare `directionalReturnPct` (fixed-horizon signal edge) alongside `realizedPnlPct`, `maxAdverseExcursionPct` (MAE), `maxFavorableExcursionPct` (MFE), `exitReason`, and `entryCount` (DCA tranches) to separate entry-timing issues from SL/TP/invalidation tuning.
