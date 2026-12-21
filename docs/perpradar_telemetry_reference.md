# PerpRadarScanner Telemetry, Scoring & Rule-DSL Reference

> Audited directly from Kotlin source files in `com.siam.perpradarscanner`.  
> Every field name, formula, threshold, enum literal, default value, and clamping rule below is copied verbatim from code.  
> Unused, dead/legacy-only, or unexposed fields are marked explicitly.

---

## Source Files Audited

- `data/rule/TelemetryCatalog.kt`
- `data/rule/RuleModels.kt`
- `data/rule/RuleEvaluator.kt`
- `data/rule/RuleJson.kt`
- `data/rule/RuleStore.kt`
- `data/rule/TelemetryHistoryBuffer.kt`
- `data/rule/MultiTimeframeScheduler.kt`
- `data/rule/PaperBotEngine.kt`
- `data/rule/PaperBotAccountingLedger.kt`
- `data/model/BinanceDtos.kt`
- `data/model/EngineStates.kt`
- `data/model/ScannerModels.kt`
- `data/model/SymbolSession.kt`
- `data/engine/SmpeEngine.kt`
- `data/engine/OiFlowRegimeEngine.kt`
- `data/engine/OrderFlowWyckoffEngine.kt`
- `data/engine/FlowConsensusEngine.kt`
- `data/engine/ValtEngine.kt`
- `data/engine/ScannerEvaluator.kt`
- `data/engine/TelemetryDerivedMetrics.kt`
- `data/engine/UniverseResolver.kt`
- `data/network/BinanceFuturesClient.kt`
- `data/network/BinanceMarkPriceWsClient.kt`
- `data/network/ExchangeInfoCache.kt`
- `data/pref/ScannerPreferences.kt`
- `data/ml/MlHarvestModels.kt`
- `data/ml/MlHarvestCsvSchema.kt`
- `data/ml/MlHarvestStore.kt`
- `data/runtime/ScannerRuntime.kt`
- `ui/components/SymbolDetailSheet.kt`

---

## 1. TelemetryCatalog / Rule DSL Schema

### 1.1 JSON Serialization (`data/rule/RuleJson.kt`)

```kotlin
Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    classDiscriminator = "type"
}
```

- `TelemetryRule` fields:
  - `id: String`
  - `name: String`
  - `enabled: Boolean = true`
  - `timeframeFilter: String? = null`
  - `cooldownScans: Int = 3`
  - `conditions: ConditionGroup` (`all: List<RuleCondition> = emptyList()`, `any: List<RuleCondition> = emptyList()`)
  - `actions: List<RuleAction>`
- Empty `ConditionGroup` (`all.isEmpty() && any.isEmpty()`) evaluates to `false`.
- If `all` is non-empty, every condition must pass. If `any` is non-empty, at least one condition must pass. Both `all` and `any` are evaluated when both are non-empty.
- Condition `@SerialName` discriminators (`"type"`):
  - `"numeric"` → `NumericCondition(field: NumericField, op: NumericOp, value: Double, lookbackScans: Int = 0)`
  - `"enum"` → `EnumCondition(field: EnumField, op: EnumOp, value: String, fromValue: String? = null, lookbackScans: Int = 1)`
  - `"boolean"` → `BooleanCondition(field: BooleanField, op: BooleanOp, value: Boolean, lookbackScans: Int = 1)`
- Action `@SerialName` discriminators (`"type"`):
  - `"alert"` → `AlertAction(title: String, priority: String = "NORMAL")`
  - `"record_event"` → `RecordEventAction(tag: String, includeHistoryScans: Int = 10, preTriggerScans: Int? = null, postTriggerScans: Int? = null)`
  - `"tag_event"` → `TagEventAction(tag: String, trackOutcomeMinutes: Int = 30, postTriggerScans: Int? = null)`
  - `"paper_bot"` → `PaperBotAction(...)` (custom serializer `PaperBotActionSerializer` — see Section 5.4)

### 1.2 Supported Operators (`data/rule/RuleModels.kt` & `RuleEvaluator.kt`)

| Condition Type | Enum | Operators | Evaluation Semantics |
|---|---|---|---|
| Numeric | `NumericOp` | `GT`, `GTE`, `LT`, `LTE`, `EQ`, `DELTA_GTE`, `DELTA_LTE` | `if (!condition.value.isFinite()) return null` (false). `readNumericOrNull(...)` returns `null` if value is `null` or non-finite (`NaN`/`±Infinity`), making all operators evaluate `false` (never coerced to `0.0`). `EQ` uses `abs(actual - condition.value) <= 1e-9` (`DOUBLE_EPSILON`). |
| Enum | `EnumOp` | `EQ`, `NEQ`, `BECAME`, `CHANGED_FROM_TO` | Exact case-sensitive `String` equality (`==` / `!=`). No trimming or case-folding during evaluation. |
| Boolean | `BooleanOp` | `IS`, `BECAME` | Exact `Boolean` equality (`==`). |

> Note: There is **no** generic free-text `StringField` in `TelemetryCatalog.kt`; all string-valued telemetry fields exposed to the Rule DSL are modeled as `EnumField` (backed by `String` literals).

### 1.3 Complete `NumericField` Catalog (22 fields)

| Enum Name | Label | Source Expression (`TelemetryExtractor.readNumericOrNull`) | Type / Unit | Notes |
|---|---|---|---|---|
| `LIVE_PRICE` | `"Live Price"` | `row.livePrice` | `Double` (quote) | Live WS last/mark or REST fallback |
| `STRUCT` | `"Structural Score"` | `row.card8.structuralDirectionScore.toDouble()` | `Int` (0..100) | After V5.1 counter-flow decay |
| `TACT` | `"Tactical Score"` | `row.card8.tacticalDirectionScore.toDouble()` | `Int` (0..100) | Clamped 0..100 |
| `INV` | `"Inventory Score"` | `row.card8.inventoryScore.toDouble()` | `Int` (0..100) | Clamped 0..100 |
| `CROWD` | `"Crowding Risk"` | `row.card8.crowdingRiskScore.toDouble()` | `Int` (0..100) | Clamped 0..100 |
| `TRADE` | `"Tradeability Score"` | `row.card8.tradeabilityScore.toDouble()` | `Int` (0..100) | Clamped 0..100 |
| `OI_DELTA_PCT` | `"OI Δ%"` | `row.card6.oiDeltaPercent` | `Double` (%) | Rolling TF-window OI % change |
| `OI_20B_PCT` | `"OI 20b Δ%"` | `row.card6.oiDelta20Pct` | `Double` (%) | 20-bar OI % change |
| `SMPE_RATIO` | `"SMPE Capital Ratio"` | `row.card3.capitalRatio` | `Double` (ratio) | `longCapital / shortCapital` |
| `DELTA_PCT` | `"Order Flow Δ%"` | `row.card7.deltaPct` | `Double` (%) | Active-candle net delta % |
| `EFFORT_RATIO` | `"Effort Ratio"` | `row.card7.debugState.effortRatio` | `Double` (x avg) | **Intra-bar** active candle vol / 20-bar closed avg |
| `VOL_SCALE` | `"VALT Vol Scale"` | `row.valtState.volScaleFactor` | `Double` ([0..1]) | Clamped flat at `1.0` above dead-market threshold |
| `RAW_INTENSITY` | `"VALT Raw Intensity %"` | `row.valtState.rawIntensityYardstick` | `Double` (%) | 20-bar rolling avg raw move % |
| `LATEST_MOVE_PCT` | `"Latest Raw Move %"` | `row.valtState.latestRawMovePct` | `Double` (%) | Active (`klines.last()`) raw move % |
| `CHANGE_24H_PCT` | `"24h Change %"` | `row.priceChange24hPct` | `Double` (%) | 24h ticker % change |
| `QUOTE_VOL_24H` | `"24h Quote Volume"` | `row.quoteVolume24h` | `Double` (USDT) | 24h quote volume |
| `BAR_ELAPSED_RATIO` | `"Bar Elapsed Ratio"` | `row.barElapsedRatio` | `Double?` ([0..1]) | Nullable; `null` if missing/invalid or `capturedAtMs < openTime` |
| `EFFORT_PACE` | `"Effort Pace"` | `row.effortPace` | `Double?` (x/bar) | Nullable; `null` when `barElapsedRatio < 0.15` |
| `CLOSED_EFFORT_RATIO` | `"Closed Effort Ratio"` | `row.closedEffortRatio` | `Double?` (x avg) | Nullable; strictly closed bars (`closeTime <= nowMs - 2_000L`) |
| `OI_DELTA_STREAK_SCANS` | `"OI Δ Streak (Scans)"` | `row.oiDeltaStreakScans.toDouble()` | `Int` (signed) | In-memory per `(symbol, timeframe)`; resets on `0.0`/`null`/`NaN` or process restart |
| `MARK_INDEX_BASIS` | `"Mark/Index Basis %"` | `row.card6.markIndexBasisPct` | `Double` (%) | Percent unit, e.g. `+0.3970` = `+0.3970%` |
| `FUNDING_RATE` | `"Funding Rate %"` | `row.card6.fundingRatePct` | `Double` (%) | Percent unit (`fundingRateDouble * 100.0`), e.g. `+0.0335` = `+0.0335%` |

### 1.4 Complete `EnumField` Catalog & Exact Valid String Literals (8 fields)

| Enum Name | Label | Source Expression | Exact Valid Literals Produced by Engines |
|---|---|---|---|
| `CONFIRMED_STAGE` | `"Confirmed Stage"` | `row.confirmedStage` | `"EARLY BULL"`, `"ESTABLISHED BULL"`, `"LATE-STAGE BULL"`, `"BULL EXHAUSTION"`, `"DISTRIBUTION"`, `"EARLY / ESTABLISHED BEAR"`, `"LATE-STAGE BEAR / SQUEEZE RISK"`, `"RANGEBOUND / ROTATION"` |
| `BEAR_SUB_STAGE` | `"Bear Sub-Stage"` | `row.confirmedBearSubStage.name` | `"NONE"`, `"EARLY_BEAR"`, `"ESTABLISHED_BEAR"` *(Note: `display label` on enum is `""`, `"EARLY BEAR"`, `"ESTABLISHED BEAR"`, but Rule DSL matches `.name`)* |
| `OI_REGIME` | `"OI Active Regime"` | `row.card6.activeRegime` | `"NEW LONGS"`, `"NEW SHORTS"`, `"SHORT EXIT"`, `"LONG EXIT"`, `"NEUTRAL"` *(Note: legacy strings `"SHORT COVERING"` and `"LONG LIQUIDATIONS"` appear in `FlowConsensusEngine` checks, **never** emitted by `OiFlowRegimeEngine`)* |
| `OI_20B_REGIME` | `"OI 20b Regime"` | `row.card6.oiRegime20` | `"SHORT COVERING RALLY"`, `"NEW LONG EXPANSION"`, `"NEW SHORT EXPANSION"`, `"LONG LIQUIDATION CASCADE"`, `"BALANCED OI TRAJECTORY"` |
| `FLOW_REGIME` | `"Order Flow Regime"` | `row.card7.activeRegime` | `"LONG TRAP"`, `"SHORT TRAP"`, `"ASK ABSORPTION"`, `"BID ABSORPTION"`, `"EXPANSIVE BUYING"`, `"EXPANSIVE SELLING"`, `"THIN-ASK DRIFT"`, `"THIN-BID DROP"`, `"BALANCED FLOW"` |
| `CONSENSUS` | `"Flow Consensus"` | `row.card8.consensusState` | `"SMART MONEY DOMINANCE"`, `"LONG TRAP"`, `"SHORT TRAP"`, `"BULLISH ABSORPTION TRAP"`, `"BEARISH DISTRIBUTION WALL"`, `"STRONG BULLISH CONTINUATION"`, `"STRONG BEARISH CONTINUATION"`, `"LONG LIQUIDATION CASCADE"`, `"CAPITULATION REVERSAL"`, `"SHORT SQUEEZE"`, `"DISTRIBUTION"`, `"ACCUMULATION"`, `"NEUTRAL"` |
| `INTENT` | `"Market Intent"` | `row.card8.intentState` | `"INVENTORY TRANSFER"`, `"PROFIT TAKING"`, `"SHORT COVERING"`, `"SHORT SQUEEZE"`, `"LONG LIQUIDATION"`, `"BULL TRAP FORMING"`, `"BEAR TRAP FORMING"`, `"INITIATIVE BUYING"`, `"INITIATIVE SHORTING"`, `"INITIATIVE BUYING (UNCONFIRMED)"`, `"INITIATIVE SHORTING (UNCONFIRMED)"`, `"NEUTRAL AUCTION"` |
| `TRADEABILITY_TIER` | `"Tradeability Tier"` | `row.card8.tradeabilityTier` | `"PREMIUM"`, `"GOOD"`, `"CHOPPY"`, `"VERY POOR"`, `"DO NOT TOUCH"` |

### 1.5 Complete `BooleanField` Catalog (13 fields)

| Enum Name | Label | Source Expression (`TelemetryExtractor.readBoolean`) |
|---|---|---|
| `IS_CLEAN_BULL` | `"Clean Early Bull"` | `row.cleanBullChecklist.isClean` |
| `IS_CLEAN_BEAR` | `"Clean Early Bear"` | `row.cleanBearChecklist.isClean` |
| `IS_A_PLUS_LONG` | `"A+ Long Signal"` | `row.isAPlusLongSignal` |
| `IS_A_PLUS_SHORT` | `"A+ Short Signal"` | `row.isAPlusShortSignal` |
| `IS_NEAR_EARLY_BULL` | `"Near Early Bull"` | `row.isNearEarlyBull` |
| `IS_CHOPPY` | `"Choppy Market"` | `row.isChoppy` (`card8.tradeabilityScore in 41..60`) |
| `IS_DEAD_MARKET` | `"VALT Dead Market"` | `row.valtState.isDeadMarket` (`volScaleFactor < 1.0`) |
| `LONG_TRAP` | `"Long Trap Flag"` | `WarningFlag.LONG_TRAP in row.warningFlags` |
| `SHORT_TRAP` | `"Short Trap Regime/Consensus"` | `row.card8.consensusState == "SHORT TRAP" || row.card7.activeRegime == "SHORT TRAP"` |
| `LEVERAGED_STANDOFF` | `"Leveraged Standoff"` | `row.card8.isLeveragedStandoff || WarningFlag.LEVERAGED_STANDOFF in row.warningFlags` |
| `SQUEEZE_RISK` | `"Squeeze Risk Flag"` | `WarningFlag.SQUEEZE_RISK in row.warningFlags` |
| `IS_LEVERAGED_STANDOFF` | `"Leveraged Standoff (Card8)"` | `row.card8.isLeveragedStandoff` |
| `HAS_SQUEEZE_RISK` | `"Has Squeeze Risk"` | `WarningFlag.SQUEEZE_RISK in row.warningFlags` *(duplicate alias of `SQUEEZE_RISK`)* |

### 1.6 Computed Telemetry Fields **NOT Exposed** in `TelemetryCatalog` (Rule DSL)

The following fields exist on engine states / `ScannerRowState` (and most are exported to ML Harvest CSV), but have **no** `NumericField` / `EnumField` / `BooleanField` entry:
- **Card 3 (`Card3SmpeState`):** `longAccountPct`, `shortAccountPct`, `totalNotionalOI`, `longCapital`, `shortCapital`, `netInventory`, `longCapitalDeltaPct`, `shortCapitalDeltaPct`, `inventoryMomentum`, `positioningSpread`, `smpePriceDeltaPct`, `dominanceLabel` *(no `SMPE_DOMINANCE`)*, `regimeLabel` *(no `SMPE_REGIME`)*.
- **Card 6 (`Card6OiFlowRegimeState` & `ExitClassificationState`):** `strengthLevel`, `priceDelta`, `priceDeltaPct`, `oiDelta`, `cvdDelta`, `cvdConfirmation`, `passesFilter`, `anchorAgeMs`, `priceDelta20Pct`, `oiPercentile50`, `leverageScore`, `leverageEnvironment`, `exitClassification.*` (`isApplicable`, `classification`, `confidencePct`, `violenceScore`, severity/bonus/mitigation fields).
- **Card 7 (`Card7OrderFlowRegimeState` & `WyckoffDebugState`):** `netDelta`, `priceDeltaPct`, `effortVsResult`, `momentumLabel`, `directionalEfficiencyBias`, `persistenceLabel`, `convictionBullPct`, `buyVol`, `sellVol`, `totalVol`, `avg20Vol`, `flowEfficiency`, `flowEffLabel`, `directionalEfficiency`, `effSlope`, `volSlope`, `persistenceCount`, `currentRegimeAgeBars`.
- **Card 8 (`Card8FlowConsensusState` & `Card8Breakdown`):** `invVsFlowLabel`, `invVsFlowBias`, `rawStructuralScore`, `structuralDirectionLabel`, `flowScore`, `flowLabel`, `rawTacticalScore`, `inventoryLabel`, `crowdingSide`, `crowdingRiskLabel`, `campaignStage` *(raw pre-hysteresis; DSL exposes `CONFIRMED_STAGE`)*, `totalConfidence`, `confidenceLabel`, `tradeConviction`, `globalLsRatio`, all `*Pts` breakdown fields, `counterFlowBars`, `directionalEdge`, `isAlignedWithCrowding`, `crowdingDeduction`, `structuralFloor`.
- **VALT / ScannerRowState / Extras:** `moveMode`, `valtPeriod`, `targetVolPct`, `highIntensityPct`, `intensityRatio`, `isHighIntensity`, `pendingStage`, `pendingBearSubStage`, `pendingCount`, `isPinned`, `activeCandleOpen`, `SymbolDetailExtra.takerBuySellRatio`, `SymbolDetailExtra.topAccountRatio`.
- **WarningFlags not individually exposed as `BooleanField`:** `WarningFlag.LOW_TRADEABILITY` (`tradeabilityScore <= 40`) and `WarningFlag.DEAD_MARKET` (use `IS_DEAD_MARKET`).

### 1.7 `timeframeFilter` Semantics (`RuleEvaluator.kt`, `MultiTimeframeScheduler.kt`, `RuleStore.kt`)

- **Wildcard (`null` / `"ALL TF"`):** When `timeframeFilter == null`, `RuleStore.updateTimeframeFilter` normalizes `""`, blank, or `"ANY"` (case-insensitive) to `null`.
  - Inside `RuleEvaluator.evaluate`: `if (rule.timeframeFilter != null && !rule.timeframeFilter.equals(timeframe, ignoreCase = true))` returns `RuleSkipReason.TIMEFRAME_MISMATCH`.
  - Inside `MultiTimeframeScheduler.selectRulesForBatch`:
    - Rules with `timeframeFilter == null` (`ALL TF`) are evaluated **only** against `uiTimeframe` batches (so they never duplicate triggers across background timeframes).
    - Rules with `timeframeFilter != null` are evaluated **only** against batches whose normalized `Timeframe.apiValue` equals `timeframeFilter` (case-insensitive).
- **Strict equality, NO clamping:** `timeframeFilter` is **never** clamped from `"1m"` to `"5m"`; it matches the exact scanner candle timeframe (`"1m"`, `"5m"`, `"15m"`, `"30m"`, `"1h"`, `"4h"`, `"1d"`).
- **Background scheduling (`MultiTimeframeScheduler.computeActiveTimeframes`):**
  - Active TFs = `{ uiTimeframe } ∪ { enabled rule.timeframeFilter } ∪ { open PaperBotPosition.timeframe } ∪ { unresolved trackedOutcome.timeframe } ∪ { enabled ML harvest TFs }`.
  - Note: If a rule is normalized via `normalizeTimeframeOrNull`, both `apiValue` (`"1d"`) and `label` (`"1D"`) match case-insensitively to canonical `apiValue` (`"1d"`). Unknown non-empty strings are **preserved as-is** in `RuleStore.updateTimeframeFilter` and never match any `Timeframe`.

### 1.8 `lookbackScans` Semantics (`RuleEvaluator.kt` & `TelemetryHistoryBuffer.kt`)

- `historySnapshots` passed into `RuleEvaluator.evaluate` comes from `TelemetryHistoryBuffer.history(symbol, timeframe)`, capped at `MAX_HISTORY_SCANS = 10` (ordered oldest → newest; index `size - 1` is `t0`, current scan).
- `EXTENDED_HISTORY_SCANS = 30` is used only for event recording/summaries, **not** rule condition evaluation.
- `snapshotAt(historySnapshots, lookbackScans)`:
  ```kotlin
  if (lookbackScans < 0 || lookbackScans >= historySnapshots.size) return null
  return historySnapshots[historySnapshots.size - 1 - lookbackScans]
  ```
  - Therefore valid `lookbackScans` for rule evaluation is `0..9` (requires at least `lookbackScans + 1` scans recorded for `(symbol, timeframe)`).
- Per condition & operator behavior:
  - **`NumericCondition` (`default lookbackScans = 0`):**
    - `GT`, `GTE`, `LT`, `LTE`, `EQ`: evaluates `snapshotAt(historySnapshots, condition.lookbackScans)`. `lookbackScans = 0` checks `t0` only; `lookbackScans = k` checks `t-k`. Returns `false` if out of bounds or value is `null`/non-finite.
    - `DELTA_GTE`, `DELTA_LTE`: requires `condition.lookbackScans > 0` (returns `false` if `<= 0`). Computes `delta = readNumericOrNull(current) - readNumericOrNull(past)`. Returns `false` if either value is `null`/non-finite or `delta` is non-finite.
  - **`EnumCondition` (`default lookbackScans = 1`):**
    - `EQ`, `NEQ`: **ignores `lookbackScans`** — always reads `historySnapshots.last()` (`t0`).
    - `BECAME`: requires `lookbackScans > 0`. Passes iff `currentVal == value && prevVal != value` (comparing `t0` vs `t-lookbackScans`).
    - `CHANGED_FROM_TO`: requires `lookbackScans > 0 && fromValue != null`. Passes iff `prevVal == fromValue && currentVal == value`.
  - **`BooleanCondition` (`default lookbackScans = 1`):**
    - `IS`: **ignores `lookbackScans`** — always reads `historySnapshots.last()` (`t0`).
    - `BECAME`: requires `lookbackScans > 0`. Passes iff `currentVal == value && prevVal != value`.

---

## 2. Card 1–9 Exact Formulas & Classification Thresholds

> **Architecture note:** There are **no standalone Card 1, Card 2, Card 4, Card 5, or Card 9 engine classes** in this codebase. The implemented engines are **Card 3 (`SmpeEngine`)**, **Card 6 (`OiFlowRegimeEngine`)**, **Card 7 (`OrderFlowWyckoffEngine`)**, and **Card 8 (`FlowConsensusEngine`)**. Supplemental ratios (`takerBuySellRatio`, `topAccountRatio`) are fetched on-demand only for `SymbolDetailSheet` / `DiagnosticReportFormatter`. Carry/OI/funding/basis and CVD inputs are folded directly into Cards 3, 6, 7, and 8 as noted below.

### 2.1 Card 1–2 (Multi-Tier Positioning & Taker Ratio) — *Supplemental Only / No Standalone Engine*

- **`BinanceFuturesClient.fetchDetailExtras(symbol, timeframe)`** (on-demand when opening `SymbolDetailSheet`, **not** scanned per cycle, **not** in Rule DSL, **not** in ML Harvest CSV):
  - `GET /futures/data/takerlongshortRatio?symbol=$symbol&period=$period&limit=1` → `SymbolDetailExtra.takerBuySellRatio: Double?` (`lastOrNull()?.buySellRatio?.toDoubleOrNull()`).
  - `GET /futures/data/topLongShortAccountRatio?symbol=$symbol&period=$period&limit=1` → `SymbolDetailExtra.topAccountRatio: Double?` (`lastOrNull()?.ratioDouble`).
  - Both use `period = BinanceFuturesClient.futuresDataPeriodFor(timeframe)` (`1m` → `5m`).
- **Global Long/Short Account Ratio (used in Card 8 crowding):**
  - `GET /futures/data/globalLongShortAccountRatio?symbol=$symbol&period=$period&limit=50` → `session.globalLongShort.lastOrNull()?.ratioDouble ?: 1.0`.
- **Top Trader Position Ratio (used in Card 3 & Card 8):**
  - `GET /futures/data/topLongShortPositionRatio?symbol=$symbol&period=$period&limit=50`
  - `effectiveLong = (longAccount ?: longPosition ?: "0.5").toDoubleOrNull() ?: 0.5`
  - `effectiveShort = (shortAccount ?: shortPosition ?: "0.5").toDoubleOrNull() ?: 0.5`
  - `ratioDouble = longShortRatio.toDoubleOrNull() ?: 1.0`

### 2.2 Card 3 — SMPE (`data/engine/SmpeEngine.kt`)

Returns default `Card3SmpeState()` if `session.topTraderPosition.lastOrNull() == null`.

- **Inputs & capital formulas:**
  - `currentPrice = session.livePrice.takeIf { it > 0.0 } ?: session.klines.lastOrNull()?.close ?: 0.0`
  - `longAccountPct = topPos.effectiveLong`, `shortAccountPct = topPos.effectiveShort`
  - `totalNotionalOI = if (latestOI.oiNotionalDouble > 0.0) latestOI.oiNotionalDouble else latestOI.oiContractsDouble * currentPrice`
  - `longCapital = totalNotionalOI * longAccountPct`
  - `shortCapital = totalNotionalOI * shortAccountPct`
  - `capitalRatio = if (shortCapital > 0.0) longCapital / shortCapital else 0.0`
  - `netInventory = longCapital - shortCapital`
- **Snapshot seeding & baseline (`smartMoneySnapshotBuffer`, max 200 entries):**
  - Seeded from `topPosList.sortedBy { it.timestamp }`; each matched to nearest `oiHist` entry by `abs(oi.timestamp - tp.timestamp)` using `currentPrice` as fallback price.
  - `baseline = snapshots.lastOrNull { it.longPositionPct != longAccountPct || it.shortPositionPct != shortAccountPct } ?: snapshots.firstOrNull() ?: currentSnapshot`
  - Current snapshot is appended **after** computing deltas if buffer is empty, positioning/OI changed, or `>= 60_000L` ms elapsed since last snapshot.
- **Deltas:**
  - `longCapitalDeltaPct = if (baselineLongCapital > 0.0) ((longCapital - baselineLongCapital) / baselineLongCapital) * 100.0 else 0.0`
  - `shortCapitalDeltaPct = if (baselineShortCapital > 0.0) ((shortCapital - baselineShortCapital) / baselineShortCapital) * 100.0 else 0.0`
  - `inventoryMomentum = longCapitalDeltaPct - shortCapitalDeltaPct`
  - `positioningSpread = (longAccountPct * 100.0) - (shortAccountPct * 100.0)`
  - `smpePriceDeltaPct = if (baseline.price > 0.0) ((currentPrice - baseline.price) / baseline.price) * 100.0 else 0.0`
- **`dominanceLabel` precedence (note space in `"SPONSORED RALLY"`):**

| Condition (`capitalRatio`) | `dominanceLabel` |
|---|---|
| `< 0.70` | `"BEAR DOMINANCE"` |
| `<= 1.30` | `"BALANCED"` |
| `<= 3.00` | `"BULL DOMINANCE"` |
| `<= 5.00` | `"STRONG BULL DOMINANCE"` |
| `<= 10.00` | `"SPONSORED RALLY"` |
| `else` (`> 10.00`) | `"EXTREME SPONSORSHIP"` |

- **`regimeLabel` precedence (note underscore in `"SPONSORED_RALLY"`):**

| Order | Condition | `regimeLabel` |
|---|---|---|
| 1 | `longCapitalDeltaPct >= 0.20 && shortCapitalDeltaPct <= -0.10 && smpePriceDeltaPct > 0.10` | `"SPONSORED_RALLY"` |
| 2 | `longCapitalDeltaPct >= 0.20 && smpePriceDeltaPct in -0.25..0.75` | `"ACCUMULATION"` |
| 3 | `longCapitalDeltaPct <= -0.60 && (shortCapitalDeltaPct >= 0.20 || smpePriceDeltaPct < -0.20)` | `"ABANDONMENT"` |
| 4 | `longCapitalDeltaPct <= -0.20 && smpePriceDeltaPct in -0.25..0.50` | `"DISTRIBUTION"` |
| 5 | `else` | `"NEUTRAL"` |

### 2.3 Card 4–5 (OI, Funding, Basis, Carry Interaction) — *Embedded in Card 6 & Card 8*

No standalone Card 4/5 class exists. These inputs come from `PremiumIndexResponse` (`GET /fapi/v1/premiumIndex` or WS `!markPrice@arr@1s`) and `OpenInterestResponse`/`OpenInterestHistResponse`:
- `fundingRatePct = (prem?.fundingRateDouble ?: 0.0) * 100.0` *(percent units, e.g. `0.0001` → `0.01%`)*
- `markIndexBasisPct = if (index > 0.0) ((mark - index) / index) * 100.0 else 0.0` *(percent units)*
- `oiPercentile50`: min-max percentile over last 50 `openInterestHist` contract values (defaults to `50.0` if `max50 <= min50`).
- **Carry/crowding interaction** is scored separately in Card 6 (`leverageScore`) and Card 8 (`crowdingRiskScore`) — note their funding and basis breakpoints **differ** (see Sections 2.4 and 2.6).

### 2.4 Card 6 — OI Flow Regime (`data/engine/OiFlowRegimeEngine.kt`)

Returns default `Card6OiFlowRegimeState()` if no valid snapshots (`openInterest > 0.0 && price > 0.0`).

- **Snapshot seeding (`seedAndAppendLiveSnapshot`, max 500 entries in `snapshotBuffer`):**
  - If `!session.hasValidOpenInterestSnapshots() && oiHist.isNotEmpty() && klines.isNotEmpty()`: sorts `oiHist` ascending by `timestamp`, matches each to `klines.minByOrNull { abs(k.closeTime - oi.timestamp) }`, accumulates `runningCvd += matchK.volumeDelta`, stores `openInterest = oi.oiContractsDouble`, and calls `session.markCvdBaselineFromLatestKline()`.
  - If `liveOi != null && liveOi > 0.0 && session.livePrice > 0.0`: appends live snapshot using `session.computeNextLiveCvd()`.
- **Rolling TF-window anchor & noise gate:**
  - `windowMs = Timeframe.durationMsFor(timeframe)`
  - `currentSnap = validSnapshots.last()`
  - `anchorSnap = validSnapshots.findLast { it.timestampMs <= nowMs - windowMs } ?: validSnapshots.first()`
  - `anchorAgeMs = nowMs - anchorSnap.timestampMs`
  - `priceDelta = currentSnap.price - anchorSnap.price`; `priceDeltaPct = if (anchorSnap.price > 0.0) (priceDelta / anchorSnap.price) * 100.0 else 0.0`
  - `oiDelta = currentSnap.openInterest - anchorSnap.openInterest`; `oiDeltaPct = if (anchorSnap.openInterest > 0.0) (oiDelta / anchorSnap.openInterest) * 100.0 else 0.0`
  - `cvdDelta = currentSnap.cumulativeVolumeDelta - anchorSnap.cumulativeVolumeDelta`
  - `hasSufficientWindow = anchorAgeMs >= (windowMs / 2)`
  - `isAnchorFresh = anchorAgeMs <= (windowMs * 2.5).toLong()`
  - `passesFilter = hasSufficientWindow && isAnchorFresh && abs(priceDeltaPct) >= 0.15 && abs(oiDeltaPct) >= 0.25`
- **`activeRegime` quadrant:**
  - `!passesFilter` → `"NEUTRAL"`
  - `oiDelta > 0.0 && priceDelta > 0.0` → `"NEW LONGS"`
  - `oiDelta > 0.0 && priceDelta < 0.0` → `"NEW SHORTS"`
  - `oiDelta < 0.0 && priceDelta > 0.0` → `"SHORT EXIT"`
  - `oiDelta < 0.0 && priceDelta < 0.0` → `"LONG EXIT"`
  - `else` → `"NEUTRAL"`
- **`strengthLevel`:** `!passesFilter` → `"LOW"`; `abs(oiDeltaPct) >= 1.0` → `"HIGH"`; else `"MEDIUM"`.
- **`cvdConfirmation`:**
  - `("NEW LONGS" && cvdDelta > 0.0) || ("NEW SHORTS" && cvdDelta < 0.0)` → `"CVD CONFIRMED"`
  - `("NEW LONGS" && cvdDelta < 0.0) || ("NEW SHORTS" && cvdDelta > 0.0)` → `"DIVERGENCE"`
  - `else` → `"NEUTRAL"`
- **20-Bar OI Trajectory:**
  - `anchor20 = if (oiHist.size >= 20) oiHist[oiHist.size - 20] else oiHist.firstOrNull()`
  - `oiDelta20Pct = ((latestOi.oiContractsDouble - anchor20.oiContractsDouble) / anchor20.oiContractsDouble) * 100.0` (else `0.0`)
  - `anchor20Candle = if (klines.size >= 20) klines[klines.size - 20] else klines.firstOrNull()`
  - `priceDelta20Pct = ((latestCandle.close - anchor20Candle.open) / anchor20Candle.open) * 100.0` (else `0.0`)
  - `oiRegime20`:
    - `priceDelta20Pct > 0.0 && oiDelta20Pct < -0.25` → `"SHORT COVERING RALLY"`
    - `priceDelta20Pct > 0.0 && oiDelta20Pct > 0.25` → `"NEW LONG EXPANSION"`
    - `priceDelta20Pct < 0.0 && oiDelta20Pct > 0.25` → `"NEW SHORT EXPANSION"`
    - `priceDelta20Pct < 0.0 && oiDelta20Pct < -0.25` → `"LONG LIQUIDATION CASCADE"`
    - `else` → `"BALANCED OI TRAJECTORY"`
- **Leverage Score (`leverageScore` 0..100):**
  - `fundingPts` (on `absFunding = abs(fundingRatePct)`): `>= 0.20` → `45`; `>= 0.10` → `35`; `>= 0.03` → `25`; `> 0.01` → `12`; else `0`
  - `oiPts` (on `oiPercentile50`): `>= 90.0` → `35`; `>= 75.0` → `25`; `>= 50.0` → `15`; else `5`
  - `basisPts` (on `absBasis = abs(markIndexBasisPct)`): `>= 0.30` → `20`; `>= 0.15` → `12`; `>= 0.05` → `6`; else `0`
  - `leverageScore = (fundingPts + oiPts + basisPts).coerceIn(0, 100)`
  - `leverageEnvironment`: `< 20` `"LOW"`, `< 40` `"NORMAL"`, `< 60` `"ELEVATED"`, `< 80` `"CROWDED"`, `>= 80` `"MANIA"`
- **Layer 2 Exit Classification (`exitClassification`, runs only when `activeRegime in ["LONG EXIT", "SHORT EXIT"]`):**
  - `tfMult = maxOf(OrderFlowWyckoffEngine.getThresholds(timeframe).scaleFactor / 2.2, 0.75)`
  - `absP = abs(priceDeltaPct) / tfMult`, `absOi = abs(oiDeltaPct) / tfMult`
  - `effortRatio = latestCandle.volume / ofState.debugState.avg20Vol` (fallback `max(lastCandleVol, 1.0)` if `avg20Vol <= 0.0`; `1.0` if still `<= 0`)
  - `deltaPct = (latestCandle.volumeDelta / latestCandle.volume) * 100.0` (else `0.0`)
  - `priceSeverity`: `absP >= 4.5` → `25`; `>= 2.0` → `18`; `>= 0.8` → `10`; else `3`
  - `oiSeverity`: `absOi >= 5.0` → `25`; `>= 2.5` → `18`; `>= 1.2` → `10`; else `4`
  - `effortSeverity`: `effortRatio >= 3.0` → `25`; `>= 1.8` → `18`; `>= 1.3` → `10`; else `0`
  - `deltaSeverity`:
    - `LONG EXIT`: `deltaPct <= -14.0` → `15`; `abs(deltaPct) >= 7.0` → `8`; else `0`
    - `SHORT EXIT`: `deltaPct >= 14.0` → `15`; `abs(deltaPct) >= 7.0` → `8`; else `0`
  - `leverageBonus`: `"MANIA"` → `15`; `"CROWDED"` → `10`; `"ELEVATED"` → `5`; else `0`
  - `smpeMitigation` (`d = smpeState.longCapitalDeltaPct` for `LONG EXIT`, `smpeState.shortCapitalDeltaPct` for `SHORT EXIT`): `d > 0.05` → `-10`; `d >= -0.05` → `-5`; `d <= -0.25` → `+10`; else `0`
  - `violenceScore = (priceSeverity + oiSeverity + effortSeverity + deltaSeverity + leverageBonus + smpeMitigation).coerceIn(0, 100)`
  - `classification`:
    1. `absP >= 4.5 && absOi >= 5.0 && effortRatio >= 3.0 && leverageEnvironment in ["CROWDED", "MANIA"] && violenceScore >= 80` → `"CAPITULATION"`
    2. `violenceScore >= 55 && effortRatio >= 1.5` → `"LIQUIDATION CASCADE"` (`LONG EXIT`) or `"SHORT SQUEEZE"` (`SHORT EXIT`)
    3. `violenceScore >= 30` → `"DELEVERAGING"`
    4. `else` → `"PROFIT TAKING"`
  - `confidencePct`:
    - `"CAPITULATION"`: `(80 + ((violenceScore - 80) * 0.8)).toInt().coerceIn(80, 98)`
    - `"LIQUIDATION CASCADE"` / `"SHORT SQUEEZE"`: `(62 + ((violenceScore - 55) * 0.75)).toInt().coerceIn(60, 95)`
    - `"DELEVERAGING"`: `(86 - (abs(violenceScore - 42) * 1.8)).toInt().coerceIn(55, 90)`
    - `"PROFIT TAKING"`: `(92 - (violenceScore * 1.1)).toInt().coerceIn(58, 95)`

### 2.5 Card 7 — Wyckoff Order Flow (`data/engine/OrderFlowWyckoffEngine.kt`)

Returns default `Card7OrderFlowRegimeState()` if `session.klines.isEmpty()`.

- **Per-timeframe constants (`WyckoffThresholds`):**

| Timeframe | `absMax` | `vacMin` | `trigger` | `scaleFactor` |
|---|---|---|---|---|
| `"1m"` | `0.03` | `0.20` | `15.0` | `1.0` |
| `"5m"` (and default fallback) | `0.07` | `0.45` | `14.0` | `2.2` |
| `"15m"` | `0.12` | `0.75` | `12.0` | `3.8` |
| `"30m"` | `0.17` | `1.05` | `11.0` | `5.4` |
| `"1h"` | `0.22` | `1.50` | `10.0` | `7.5` |
| `"4h"` | `0.45` | `3.00` | `8.5` | `15.0` |
| `"1d"` | `1.10` | `7.00` | `7.0` | `36.0` |

- **Active candle evaluation (`activeCandle = klines.last()` — includes open forming candle):**
  - `buyVol = activeCandle.takerBuyBaseVolume`
  - `sellVol = activeCandle.takerSellBaseVolume` (`(volume - takerBuyBaseVolume).coerceAtLeast(0.0)`)
  - `totalVol = buyVol + sellVol`
  - `netDelta = buyVol - sellVol`
  - `deltaPct = if (totalVol > 0.0) (netDelta / totalVol) * 100.0 else 0.0`
  - `anchorPrice = activeCandle.open`; `lastPrice = if (session.livePrice > 0.0) session.livePrice else activeCandle.close`
  - `priceDeltaPct = if (anchorPrice > 0.0) ((lastPrice - anchorPrice) / anchorPrice) * 100.0 else 0.0`
  - `avg20Vol = if (volHist.isNotEmpty()) volHist.average() else max(totalVol, 1.0)` (from closed candles only: `klines.dropLast(1)` seeded into 20-bar `volumeHistoryBuffer`)
  - `effortRatio = if (avg20Vol > 0.0) totalVol / avg20Vol else 1.0`
  - `normalizedPriceDelta = abs(priceDeltaPct) / tfThresholds.scaleFactor`
  - `flowEfficiency = normalizedPriceDelta / max(abs(deltaPct), 1.0)`
  - `deltaSign = if (netDelta >= 0.0) 1.0 else -1.0`
  - `directionalEfficiency = (priceDeltaPct * deltaSign) / (tfThresholds.scaleFactor * max(abs(deltaPct), 1.0))`
- **`activeRegime` exact precedence (`classifyRegime`):**

| Order | Condition | `activeRegime` | Side Group |
|---|---|---|---|
| 1 | `deltaPct >= trigger && priceDeltaPct <= -absMax` | `"LONG TRAP"` | `bearRegimes` |
| 2 | `deltaPct <= -trigger && priceDeltaPct >= absMax` | `"SHORT TRAP"` | `bullRegimes` |
| 3 | `deltaPct >= trigger && priceDeltaPct <= absMax` | `"ASK ABSORPTION"` | `bullRegimes` |
| 4 | `deltaPct <= -trigger && priceDeltaPct >= -absMax` | `"BID ABSORPTION"` | `bearRegimes` |
| 5 | `deltaPct >= trigger && priceDeltaPct > absMax` | `"EXPANSIVE BUYING"` | `bullRegimes` |
| 6 | `deltaPct <= -trigger && priceDeltaPct < -absMax` | `"EXPANSIVE SELLING"` | `bearRegimes` |
| 7 | `abs(deltaPct) < trigger && priceDeltaPct >= vacMin` | `"THIN-ASK DRIFT"` | `bullRegimes` |
| 8 | `abs(deltaPct) < trigger && priceDeltaPct <= -vacMin` | `"THIN-BID DROP"` | `bearRegimes` |
| 9 | `else` | `"BALANCED FLOW"` | neutral |

- **Flow efficiency label (`flowEffLabel`) & `effortVsResult`:**
  - `flowEfficiency < 0.02` → `"ABSORPTION"`
  - `flowEfficiency <= 0.06` → `"NORMAL_AUCTION"`
  - `flowEfficiency <= 0.12` → `"INITIATIVE_MOVE"`
  - `> 0.12` → `"LIQUIDITY_VACUUM"`
  - `effortVsResult`:
    - `effortRatio >= 1.3 && flowEffLabel in ["INITIATIVE_MOVE", "LIQUIDITY_VACUUM"]` → `"HIGH EFFORT / EXPANSIVE RESULT (Ratio: %.2fx)"`
    - `effortRatio >= 1.3 && flowEffLabel == "ABSORPTION"` → `"HIGH EFFORT / ABSORPTION RESULT"`
    - `else` → `"NORMAL EFFORT / AUCTION"`
- **Closed-bar history buffers (`tfWindowBuffers[tf]`, `dirEffBuffers[tf]`, max 50 entries each, shared via `SymbolWindowHistory` per symbol across timeframes):**
  - Updated only for closed candles (`klines.dropLast(1)`) whose `candle.closeTime > lastProcessedTfCloseTime[tf]`.
  - `effSlope = if (dirEffHist.size >= 4) dirEffHist.last() - dirEffHist[size - 4] else 0.0`
  - `volSlope = if (volHist.size >= 4) (volHist.last() - volHist[size - 4]) / max(volHist.average(), 1.0) else 0.0`
  - `persistenceCount = tfBuffer.takeLast(6).count { it.regimeStr == activeRegime }.coerceAtLeast(1)`
  - `momentumLabel`:
    1. `persistenceCount >= 6 && effSlope < -0.005` → `"EXHAUSTING ⚠"`
    2. `effSlope > 0.005 || (effSlope >= -0.005 && volSlope > 0.10)` → `"STRENGTHENING ↑"`
    3. `effSlope < -0.005 && volSlope <= 0.0` → `"WEAKENING ↓"`
    4. `else` → `"STABLE →"`
  - `directionalEfficiencyBias`:
    - `directionalEfficiency > 0.0 && netDelta >= 0.0` → `"BULLISH ALIGNED"`
    - `directionalEfficiency > 0.0 && netDelta < 0.0` → `"BEARISH ALIGNED"`
    - `directionalEfficiency < 0.0` → `"DIVERGENT / ABSORBED"`
    - `else` → `"NEUTRAL"`
- **Macro campaign / side streak age (`currentRegimeAgeBars`, exported as `card7SideStreakBars` in ML Harvest):**
  - Counts trailing consecutive bars in `tfBuffer` on the same side (`bullRegimes` or `bearRegimes`) matching `activeRegime`'s side. Returns `0` for `"BALANCED FLOW"`, then `.coerceAtLeast(1)`.
  - **NOT confirmed campaign stage age.**
  - `persistenceLabel`: `>= 4` → `"ESTABLISHED (${currentRegimeAgeBars}w)"`, else `"INITIAL (${currentRegimeAgeBars}w)"`.
- **20-window conviction-weighted dominance (`convictionBullPct` 0..100):**
  - Over `tfBuffer.takeLast(20)`:
    - `"EXPANSIVE BUYING"` → `w = +3.0`
    - `"THIN-ASK DRIFT"` → `w = +1.0`
    - `"THIN-BID DROP"` → `w = -1.0`
    - `"EXPANSIVE SELLING"` → `w = -3.0`
    - All other 5 regimes (`LONG TRAP`, `SHORT TRAP`, `ASK ABSORPTION`, `BID ABSORPTION`, `BALANCED FLOW`) → `w = 0.0`, `neutralCount++`
  - `rawWeightSum = Σ w`, `absWeightSum = Σ |w|`
  - `activeCap = (absWeightSum + 0.5 * neutralCount).coerceAtLeast(1.0)`
  - `convictionBullPct = (((rawWeightSum / activeCap) + 1.0) / 2.0 * 100.0).roundToInt().coerceIn(0, 100)`

### 2.6 Card 8 — V5/V5.1 Flow Consensus (`data/engine/FlowConsensusEngine.kt`)

#### Core Booleans & Inventory-vs-Flow Conflict
- `flowBuying = ofState.deltaPct >= 3.0`
- `flowSelling = ofState.deltaPct <= -3.0`
- `inventoryIncreasing = smpeState.longCapitalDeltaPct >= 0.15`
- `inventoryDecreasing = smpeState.longCapitalDeltaPct <= -0.15`
- `isLeveragedStandoff = smpeState.longCapitalDeltaPct >= 0.50 && smpeState.shortCapitalDeltaPct >= 0.50`
- `invVsFlowLabel` / `invVsFlowBias`:
  - `flowSelling && inventoryIncreasing` → `"PROFIT TAKING INSIDE BULLISH CAMPAIGN"` / `"BULLISH"`
  - `flowBuying && inventoryDecreasing` → `"BUYING INTO DISTRIBUTION"` / `"BEARISH"`
  - `flowBuying && inventoryIncreasing` → `"CONFIRMED EXPANSION"` / `"STRONG BULLISH"`
  - `flowSelling && inventoryDecreasing` → `"CONFIRMED DISTRIBUTION"` / `"STRONG BEARISH"`
  - `else` → `"ALIGNED / BALANCED"` / `"NEUTRAL"`

#### `structuralDirectionScore` (base = `50`, raw unclamped, final clamped `0..100`)

| Component | Condition | Points |
|---|---|---|
| `smpeRegimePts` | `"SPONSORED_RALLY"` / `"ACCUMULATION"` / `"DISTRIBUTION"` / `"ABANDONMENT"` / other | `+25` / `+20` / `-20` / `-25` / `0` |
| `smpeDomPts` (`capitalRatio`) | `> 5.0` / `>= 3.0` / `>= 1.5` / `>= 1.0` / `< 1.0` | `+25` / `+20` / `+15` / `+5` / `-15` |
| `cvdTrendPts` *(per-bar delta comparison, NOT cumulative CVD!)* | `klines.takeLast(50)`: `last.volumeDelta > first.volumeDelta` / `<` / `==` | `+15` / `-15` / `0` |
| `whalePosPts` (`topTraderPosition.last().ratioDouble`, default `1.0`) | `> 1.50` / `>= 1.10` / `>= 0.90` / `< 0.90` | `+15` / `+10` / `0` / `-15` |

- `rawStructuralScore = 50 + smpeRegimePts + smpeDomPts + cvdTrendPts + whalePosPts` *(note: can exceed `[0..100]` before final clamp)*
- **V5.1 Counter-Flow Decay:**
  - `closed5mSnapshots = session.getTfWindowSnapshots("5m").ifEmpty { session.getTfWindowSnapshots(timeframe) }` *(prefers `"5m"` closed snapshots even when scanning another TF)*
  - If `rawStructuralScore > 55`: count trailing bars where `snap.regimeStr in {EXPANSIVE SELLING, BID ABSORPTION, LONG TRAP, THIN-BID DROP} || snap.deltaPct <= -3.0` → `counterFlowBars`.
  - If `rawStructuralScore < 45`: count trailing bars where `snap.regimeStr in {EXPANSIVE BUYING, ASK ABSORPTION, SHORT TRAP, THIN-ASK DRIFT} || snap.deltaPct >= 3.0` → `counterFlowBars`.
  - `decayPts = (counterFlowBars * 3).coerceAtMost(20)`
  - Final score:
    - `rawStructuralScore > 55 && rawTacticalScore < 45` → `(rawStructuralScore - decayPts).coerceIn(0, 100)`
    - `rawStructuralScore < 45 && rawTacticalScore > 55` → `(rawStructuralScore + decayPts).coerceIn(0, 100)`
    - `else` → `rawStructuralScore.coerceIn(0, 100)`

#### `flowScore` (base = `50`, clamped `0..100`) & `tacticalDirectionScore` (base = `50`, clamped `0..100`)

Let `isNetBuy = ofState.netDelta >= 0.0`, `flowEff = ofState.debugState.flowEfficiency`.

| Component | Condition | Points |
|---|---|---|
| `flowRegimePts` | `"EXPANSIVE BUYING"` / `"THIN-ASK DRIFT"` / `"THIN-BID DROP"` / `"EXPANSIVE SELLING"` / other 5 regimes | `+25` / `+10` / `-10` / `-25` / `0` |
| `flowEffPts` *(note: different cutoffs than Card 7 `flowEffLabel`!)* | `> 0.25` / `>= 0.12` / `>= 0.04` / `< 0.04` | `(±20)` / `(±10)` / `0` / `(∓10)` where top sign is `isNetBuy` |
| `dirEffBiasPts` | `"BULLISH ALIGNED"` / `"BEARISH ALIGNED"` / `"DIVERGENT / ABSORBED"` / `"NEUTRAL"` | `+20` / `-20` / `(-10 if isNetBuy else +10)` / `0` |
| `persistencePts` | `persistenceLabel.contains("ESTABLISHED")` | `(+15 if isNetBuy else -15)` / else `0` |
| `momentumPts` | contains `"STRENGTHENING"` / contains `"WEAKENING"` or `"EXHAUSTING"` / else | `(+10 if isNetBuy else -10)` / `(-10 if isNetBuy else +10)` / `0` |

- `rawFlowScore = flowScore = (50 + flowRegimePts + flowEffPts + dirEffBiasPts + persistencePts + momentumPts).coerceIn(0, 100)`
- `flowLabel`: `>= 65` `"CONFIRMED BUYING"`, `>= 55` `"MILD BUYING"`, `>= 45` `"NEUTRAL FLOW"`, `>= 36` `"MILD SELLING"`, `< 36` `"CONFIRMED SELLING"`.
- `flowDevPts = (((rawFlowScore - 50) / 50.0) * 30.0).roundToInt()`
- `oiRegimePts` (checks `oiState.activeRegime` first, falls back to `oiState.oiRegime20`):
  - `"NEW LONGS"` / fallback `"NEW LONG EXPANSION"` → `+15`
  - `"SHORT COVERING"` *(dead string)* / fallback `"SHORT COVERING RALLY"` → `+5`
  - `"LONG LIQUIDATIONS"` *(dead string)* / fallback `"LONG LIQUIDATION CASCADE"` → `-15`
  - `"NEW SHORTS"` / fallback `"NEW SHORT EXPANSION"` → `-15`
  - `else` → `0`
- `rawTacticalScore = tacticalDirectionScore = (50 + flowDevPts + oiRegimePts + momentumPts).coerceIn(0, 100)`
- Direction labels (`structuralDirectionLabel`, `tacticalDirectionLabel`): `> 70` `"STRONG BULLISH"`, `> 55` `"BULLISH"`, `>= 45` `"BALANCED"`, `>= 30` `"BEARISH"`, `< 30` `"STRONG BEARISH"`.

#### `inventoryScore` (base = `50`, clamped `0..100`)

| Component | Condition | Points |
|---|---|---|
| `capDeltaPts` (`capDeltaSpread = longCapitalDeltaPct - shortCapitalDeltaPct`) | `>= 0.15` / `<= -0.15` / between | `+20` / `-20` / `((capDeltaSpread / 0.15) * 20.0).roundToInt()` |
| `oi20RegimePts` (`oiState.oiRegime20`) | `"NEW LONG EXPANSION"` / `"SHORT COVERING RALLY"` / `"LONG LIQUIDATION CASCADE"` / `"NEW SHORT EXPANSION"` / `"BALANCED OI TRAJECTORY"` | `+15` / `+5` / `-15` / `-15` / `0` |
| `whaleAlignPts` (`whalePosRatio`) | `> 1.50` / `>= 1.15` / `>= 0.85` / `< 0.85` | `+20` / `+10` / `0` / `-20` |

- `inventoryLabel`: if `isLeveragedStandoff` → `"LEVERAGED STANDOFF"`; else `>= 65` `"ACCUMULATION"`, `>= 55` `"MILD ACCUMULATION"`, `>= 45` `"BALANCED"`, `>= 36` `"MILD DISTRIBUTION"`, `< 36` `"DISTRIBUTION"`.

#### `crowdingRiskScore` (base = `0`, clamped `0..100`)

- `crowdingSide = if (fundingRatePct >= 0.0) "LONG" else "SHORT"`

| Component | Condition | Points |
|---|---|---|
| `fundingMagPts` (`absFunding = abs(fundingRatePct)`) | `>= 0.20` / `>= 0.10` / `>= 0.05` / `>= 0.03` / `>= 0.01` / `< 0.01` | `95` / `75` / `50` / `30` / `10` / `0` |
| `basisAlignPts` (only if `basisAligned`: `LONG && basis > 0` or `SHORT && basis < 0`) | `absBasis >= 0.80` / `>= 0.40` / `>= 0.20` / else | `35` / `20` / `10` / `0` |
| `skewAlignPts` (`globalLsRatio`) | `(LONG && >= 1.5) || (SHORT && <= 0.65)` / else | `20` / `0` |
| `oiDivergencePts` | `oiState.activeRegime in {"SHORT COVERING", "LONG LIQUIDATIONS", "SHORT EXIT", "LONG EXIT"} || oiState.leverageScore >= 60` | `20` / `0` |

- `crowdingRiskLabel`: `>= 75` `"EXTREME"`, `>= 60` `"HIGH"`, `>= 40` `"ELEVATED"`, `< 40` `"LOW"`.

#### V5.1 `tradeabilityScore` (clamped `0..100`) & Tiers

```kotlin
directionalEdge = ((abs(structuralDirectionScore - 50) +
    abs(tacticalDirectionScore - 50) +
    abs(inventoryScore - 50)) / 3.0) * 2.0

isAlignedWithCrowding = (structuralDirectionScore > 50 && crowdingSide == "LONG") ||
    (structuralDirectionScore < 50 && crowdingSide == "SHORT")

crowdingDeduction = if (isAlignedWithCrowding) 0.28 * crowdingRiskScore else 0.15 * crowdingRiskScore
structuralFloor = if (abs(structuralDirectionScore - 50) >= 25) 6 else 0
tradeabilityScore = (directionalEdge - crowdingDeduction + structuralFloor).roundToInt().coerceIn(0, 100)
```

- `tradeabilityTier`: `81..100` `"PREMIUM"`, `61..80` `"GOOD"`, `41..60` `"CHOPPY"`, `21..40` `"VERY POOR"`, `0..20` `"DO NOT TOUCH"`.
- `tradeConviction`: `"PREMIUM"`/`"GOOD"` → `"HIGH"`, `"CHOPPY"` → `"MEDIUM"`, else `"LOW"`.
- `totalConfidence = ((abs(S - 50) + abs(T - 50) + abs(I - 50)) * 1.25).toInt().coerceIn(0, 100)`.
- `confidenceLabel`: `>= 75` `"HIGH"`, `>= 45` `"MEDIUM"`, `< 45` `"LOW"`.

#### Master `campaignStage` Precedence (top-to-bottom)

| Order | Condition (`S = structuralDirectionScore`, `T = tacticalDirectionScore`, `I = inventoryScore`, `C = crowdingRiskScore`) | `campaignStage` |
|---|---|---|
| 1 | `S > 55 && T >= 55 && C < 40` | `"EARLY BULL"` |
| 2 | `S > 65 && T >= 50 && C in 40..60` | `"ESTABLISHED BULL"` |
| 3 | `S > 65 && T >= 50 && C > 60` | `"LATE-STAGE BULL"` |
| 4 | `S > 65 && T < 50 && C > 70` | `"BULL EXHAUSTION"` |
| 5 | `S in 45..65 && I < 45` | `"DISTRIBUTION"` |
| 6 | `S < 45 && T <= 45 && C < 60` | `"EARLY / ESTABLISHED BEAR"` *(sub-stage in `StageHysteresisTracker`: `C < 40` → `EARLY_BEAR`, else `ESTABLISHED_BEAR`)* |
| 7 | `S < 45 && C >= 60` | `"LATE-STAGE BEAR / SQUEEZE RISK"` |
| 8 | `else` | `"RANGEBOUND / ROTATION"` |

#### `intentState` Precedence

1. First computes `initIntentKey`:
   - `ofRegime in [THIN-ASK DRIFT, EXPANSIVE BUYING] && (oiRegime == "SHORT COVERING" || (oiRegime == "SHORT EXIT" && exitClass.classification in [SHORT SQUEEZE, CAPITULATION] && exitClass.confidencePct >= 60))` → `"SHORT SQUEEZE"`
   - `ofRegime in [THIN-BID DROP, EXPANSIVE SELLING] && (oiRegime == "LONG LIQUIDATIONS" || (oiRegime == "LONG EXIT" && exitClass.classification in [LIQUIDATION CASCADE, CAPITULATION] && exitClass.confidencePct >= 60))` → `"LONG LIQUIDATION"`
   - `(ofRegime == "ASK ABSORPTION" && oiRegime == "NEW LONGS") || ofRegime == "LONG TRAP"` → `"BULL TRAP FORMING"`
   - `(ofRegime == "BID ABSORPTION" && oiRegime == "NEW SHORTS") || ofRegime == "SHORT TRAP"` → `"BEAR TRAP FORMING"`
   - `ofRegime == "EXPANSIVE BUYING" && oiRegime == "NEW LONGS"` → `"INITIATIVE BUYING"`
   - `ofRegime == "EXPANSIVE SELLING" && oiRegime == "NEW SHORTS"` → `"INITIATIVE SHORTING"`
   - `else` → `"NEUTRAL AUCTION"`
2. Final `intentState`:
   - `isLeveragedStandoff && ofState.debugState.effortRatio >= 1.10` → `"INVENTORY TRANSFER"`
   - `rawStructuralScore > 60 && rawTacticalScore < 45 && oiState.oiDeltaPercent <= 0.10` → `"PROFIT TAKING"`
   - `rawStructuralScore < 45 && rawTacticalScore > 55 && oiState.oiDeltaPercent < -0.10` → `"SHORT COVERING"`
   - `initIntentKey == "NEUTRAL AUCTION" || oiRegime == "NEUTRAL"`:
     - `ofRegime in [EXPANSIVE BUYING, THIN-ASK DRIFT] && ofState.deltaPct >= 3.0` → `"INITIATIVE BUYING (UNCONFIRMED)"`
     - `ofRegime in [EXPANSIVE SELLING, THIN-BID DROP] && ofState.deltaPct <= -3.0` → `"INITIATIVE SHORTING (UNCONFIRMED)"`
     - `else` → `initIntentKey`
   - `else` → `initIntentKey`

#### `consensusState` Precedence

- `isSmpeOverride = smpeState.regimeLabel == "SPONSORED_RALLY" && oiRegime in ["NEW LONGS", "SHORT COVERING", "SHORT EXIT"] && (ofRegime == "EXPANSIVE SELLING" || flowSelling) && abs(ofState.deltaPct) < 25.0`
- `qualifiedLongExit = oiRegime == "LONG EXIT" && exitClass.isApplicable && exitClass.classification in ["LIQUIDATION CASCADE", "CAPITULATION"] && exitClass.confidencePct >= 60`
- `qualifiedShortExit = oiRegime == "SHORT EXIT" && exitClass.isApplicable && exitClass.classification in ["SHORT SQUEEZE", "CAPITULATION"] && exitClass.confidencePct >= 60`
1. `isSmpeOverride` → `"SMART MONEY DOMINANCE"`
2. `ofRegime == "LONG TRAP"` → `"LONG TRAP"`
3. `ofRegime == "SHORT TRAP"` → `"SHORT TRAP"`
4. `ofRegime == "BID ABSORPTION" && oiRegime == "NEW SHORTS"` → `"BULLISH ABSORPTION TRAP"`
5. `ofRegime == "ASK ABSORPTION" && (oiRegime == "NEW LONGS" || smpeState.regimeLabel == "DISTRIBUTION")` → `"BEARISH DISTRIBUTION WALL"`
6. `oiRegime == "NEW LONGS" && flowBuying` → `"STRONG BULLISH CONTINUATION"`
7. `oiRegime == "NEW SHORTS" && flowSelling` → `"STRONG BEARISH CONTINUATION"`
8. `oiRegime == "NEW SHORTS" && flowBuying` → `"SHORT TRAP"`
9. `oiRegime == "NEW LONGS" && flowSelling` → `"LONG TRAP"`
10. `(oiRegime == "LONG LIQUIDATIONS" || qualifiedLongExit) && flowSelling` → `"LONG LIQUIDATION CASCADE"`
11. `(oiRegime == "LONG LIQUIDATIONS" || oiRegime == "LONG EXIT") && flowBuying` → `"CAPITULATION REVERSAL"`
12. `(oiRegime == "SHORT COVERING" || qualifiedShortExit) && flowBuying` → `"SHORT SQUEEZE"`
13. `oiRegime == "NEW LONGS" && ofRegime == "BALANCED FLOW" && ofState.priceDeltaPct < 0.0` → `"DISTRIBUTION"`
14. `oiRegime == "NEW SHORTS" && ofRegime == "BALANCED FLOW" && ofState.priceDeltaPct > 0.0` → `"ACCUMULATION"`
15. `else` → `"NEUTRAL"`

#### Hysteresis, Warning Flags, CLEAN & A+ Evaluators (`data/engine/ScannerEvaluator.kt`)

- **`StageHysteresisTracker`:**
  - Keyed by `(symbol, timeframe)`. First seen stage commits immediately with `pendingCount = 0`.
  - Tracks `(rawStage, rawBearSub)` where `rawBearSub = if (rawStage != "EARLY / ESTABLISHED BEAR") NONE else if (crowdingRiskScore < 40) EARLY_BEAR else ESTABLISHED_BEAR`.
  - Requires `pendingCount >= 2` consecutive matching scans to commit a transition and emit a `StageTransitionEvent`.
- **`computeWarningFlags`:**
  - `DEAD_MARKET`: `valtState.isDeadMarket`
  - `LOW_TRADEABILITY`: `card8.tradeabilityScore <= 40`
  - `LONG_TRAP`: `consensusState == "LONG TRAP" || intentState == "BULL TRAP FORMING" || card7.activeRegime == "LONG TRAP" || (card6.activeRegime == "NEW LONGS" && card7.deltaPct <= -3.0)`
  - `SQUEEZE_RISK`: `stageOverride == "LATE-STAGE BEAR / SQUEEZE RISK" || stageOverride == "LATE-STAGE BULL" || consensusState in ["SHORT SQUEEZE", "CAPITULATION REVERSAL"] || (consensusState == "SHORT TRAP" && stageOverride != "EARLY BULL") || intentState == "SHORT SQUEEZE" || (exitClassification.isApplicable && exitClassification.classification == "SHORT SQUEEZE")`
  - `LEVERAGED_STANDOFF`: `card8.isLeveragedStandoff`
- **`CLEAN EARLY BULL`:** Gate 1 (`confirmedStage == "EARLY BULL"`), Gate 2 (`(NEW LONGS || NEW LONG EXPANSION) && !SHORT EXIT && !SHORT COVERING RALLY && flow in [EXPANSIVE BUYING, THIN-ASK DRIFT, BID ABSORPTION, SHORT TRAP] && tradeability >= 61`), Gate 3 (`!isLeveragedStandoff && LONG_TRAP ∉ flags && SQUEEZE_RISK ∉ flags && inv >= 50 && invVsFlowBias ∉ [BEARISH, STRONG BEARISH] && isValtVolatilityGatePassed`).
- **`CLEAN EARLY BEAR`:** Gate 1 (`confirmedStage == "EARLY / ESTABLISHED BEAR" && confirmedBearSubStage == EARLY_BEAR`), Gate 2 (`(NEW SHORTS || NEW SHORT EXPANSION) && !LONG EXIT && !LONG LIQUIDATION CASCADE && flow in [EXPANSIVE SELLING, THIN-BID DROP, ASK ABSORPTION, LONG TRAP] && tradeability >= 61`), Gate 3 (`!isLeveragedStandoff && SQUEEZE_RISK ∉ flags && consensusState != "SHORT TRAP" && card7.activeRegime != "SHORT TRAP" && inv <= 50 && invVsFlowBias ∉ [BULLISH, STRONG BULLISH] && isValtVolatilityGatePassed`).
- **`A+ LONG`:** `confirmedStage == "EARLY BULL" && S >= 80 && T >= 70 && I >= 70 && trade >= 70 && C <= 35 && ((NEW LONGS && oiDelta20Pct >= 1.0) || (NEW LONG EXPANSION && activeRegime in [NEW LONGS, NEUTRAL] && oiDelta20Pct >= 2.0 && I >= 90 && trade >= 90)) && flow in [THIN-ASK DRIFT, EXPANSIVE BUYING, SHORT TRAP] && !isDeadMarket && volScaleFactor >= 1.0 && rawIntensityYardstick >= 0.75 && !isLeveragedStandoff && LONG_TRAP ∉ flags && SQUEEZE_RISK ∉ flags && latestRawMovePct <= 2.0`.
- **`A+ SHORT`:** `confirmedStage == "EARLY / ESTABLISHED BEAR" && confirmedBearSubStage == EARLY_BEAR && S <= 20 && T <= 30 && I <= 30 && trade >= 70 && C <= 35 && ((NEW SHORTS && oiDelta20Pct >= 1.0) || (NEW SHORT EXPANSION && activeRegime in [NEW SHORTS, NEUTRAL] && oiDelta20Pct >= 2.0 && I <= 10 && trade >= 90)) && flow in [THIN-BID DROP, EXPANSIVE SELLING, LONG TRAP] && !isDeadMarket && volScaleFactor >= 1.0 && rawIntensityYardstick >= 0.75 && !isLeveragedStandoff && SQUEEZE_RISK ∉ flags && consensusState != "SHORT TRAP" && latestRawMovePct <= 2.0`.
- **`isNearEarlyBull`:** `confirmedStage != "EARLY BULL" && C < 45 && trade >= 41 && LONG_TRAP ∉ flags && ((S in 50..55 && T >= 52) || (S > 55 && T in 48..54) || (S > 55 && T >= 55 && C in 40..44))`.

### 2.7 Card 9 — Session CVD & Trend — *No Standalone Card 9 Class*

Session CVD is computed inside `SymbolSession` (`computeNextLiveCvd`) and consumed in two places only:
- **Card 6 (`OiFlowRegimeEngine`):** `cvdDelta = currentSnap.cumulativeVolumeDelta - anchorSnap.cumulativeVolumeDelta`, driving `cvdConfirmation` (`"CVD CONFIRMED"`, `"DIVERGENCE"`, `"NEUTRAL"`).
- **Card 8 (`FlowConsensusEngine`):** `cvdTrendPts` compares `klines.takeLast(50).last().volumeDelta` vs `first().volumeDelta` (`+15` / `-15` / `0`) — **per-candle delta, not cumulative CVD**.

---

## 3. Volatility & Dead-Market Gating (`data/engine/ValtEngine.kt`)

### 3.1 Constants & Per-Timeframe Defaults

- `VALT_PERIOD = 20`
- `DEFAULT_TARGET_VOL_PCT = 1.5`
- `MIN_TARGET_VOL_PCT = 0.25`
- `MAX_TARGET_VOL_PCT = 100.0`
- **Default `moveMode` mismatch (exact code behavior):**
  - `ValtVolatilityState` and `ValtEngine.evaluate(...)` default to `ValtMoveMode.BODY_ONLY`.
  - **`ScannerPreferences.getValtMoveMode()`** (used at runtime by `ScannerRuntime`) defaults to **`ValtMoveMode.FULL_CANDLE`** when unset in SharedPreferences (`KEY_VALT_MOVE_MODE = "valt_move_mode"`).

| Timeframe | `minTargetVolPct` (Dead-market floor) | `highIntensityPct` | Quick Presets |
|---|---|---|---|
| `"1m"` | `1.0%` | `1.5%` | `[0.75, 1.0, 1.4, 1.5]` |
| `"5m"` (and default fallback) | `1.5%` | `4.0%` | `[1.0, 1.5, 2.5, 4.0]` |
| `"15m"` | `4.0%` | `7.5%` | `[3.0, 4.0, 5.5, 7.5]` |
| `"30m"` | `6.0%` | `10.5%` | `[4.5, 6.0, 8.0, 10.5]` |
| `"1h"` | `8.5%` | `14.0%` | `[6.0, 8.5, 11.0, 14.0]` |
| `"4h"` | `15.0%` | `25.0%` | `[10.0, 15.0, 20.0, 25.0]` |
| `"1d"` | `30.0%` | `50.0%` | `[20.0, 30.0, 40.0, 50.0]` |

### 3.2 Exact Formulas (`ValtEngine.evaluateKlines`)

- **`rawMovePct(candle, mode)`** (returns `0.0` if `candle.close <= 0.0`, always `.coerceAtLeast(0.0)`):
  - `BODY_ONLY`: `(abs(candle.close - candle.open) / candle.close) * 100.0`
  - `FULL_CANDLE`: `((candle.high - candle.low) / candle.close) * 100.0`
- **Rolling window:**
  - `closedKlines = if (klines.size < 20) klines else klines.dropLast(1)` *(when `< 20` bars, includes the forming candle!)*
  - `rollingWindow = closedKlines.takeLast(20)`
- **`rawIntensityYardstick`:**
  - `if (rollingWindow.isEmpty()) 0.0 else rollingWindow.map { rawMovePct(it, moveMode) }.average()`
- **`volScaleFactor`:**
  - `safeTarget = targetVolPct.coerceIn(0.25, 100.0)`
  - `volScaleFactor = (rawIntensityYardstick / safeTarget).coerceIn(0.0, 1.0)`
  - **Clamps flat at `1.0`** once `rawIntensityYardstick >= safeTarget` (it does **not** scale above `1.0x`).
- **`latestRawMovePct`:**
  - `rawMovePct(klines.last(), moveMode)` *(reads the open forming candle)*
- **`intensityRatio`:**
  - `if (rawIntensityYardstick > 0.0) latestRawMovePct / rawIntensityYardstick else 0.0`
- **`isDeadMarket` (`IS_DEAD_MARKET`):**
  - `volScaleFactor < 1.0` (equivalently `rawIntensityYardstick < safeTarget`; empty `klines` → `isDeadMarket = true`, `volScaleFactor = 0.0`).
- **`isHighIntensity`:**
  - `rawIntensityYardstick >= spec.highIntensityPct`
- **Evaluator gate (`ScannerEvaluator.isValtVolatilityGatePassed`):**
  - `!valtState.isDeadMarket && valtState.volScaleFactor >= 1.0` (identical for `5m` and all other timeframes; `timeframe` parameter is `@Suppress("UNUSED_PARAMETER")`).
  - `A+ LONG` and `A+ SHORT` add two extra hard gates: `valtState.rawIntensityYardstick >= 0.75` and `valtState.latestRawMovePct <= 2.0`.

---

## 4. Live vs. Closed Effort & Timeframe Handling

### 4.1 Effort Metrics (`OrderFlowWyckoffEngine.kt`, `TelemetryDerivedMetrics.kt`, `ScannerRuntime.kt`)

| Metric | Formula | Candles Used | Null / Reset Behavior |
|---|---|---|---|
| `effortRatio` (`Card7.debugState.effortRatio`) | `totalVol / avg20Vol` where `totalVol = active.takerBuyBaseVolume + active.takerSellBaseVolume`, `avg20Vol = session.getVolumeHistory().average()` (fallback `max(totalVol, 1.0)`) | Numerator: `klines.last()` (**open forming candle**). Denominator: last 20 closed candles (`klines.dropLast(1)`) seeded into `SymbolSession.volumeHistoryBuffer`. | Never `null`; defaults to `1.0` if `avg20Vol <= 0.0` or no klines. `volumeHistoryBuffer` resets only on `clearForTimeframeSwitch` or session eviction. |
| `closedEffortRatio` (`ScannerRowState.closedEffortRatio`) | `latestClosedTotalVol / avg(preceding.map { it.volume })` where `latestClosedTotalVol = latestClosed.takerBuyBaseVolume + latestClosed.takerSellBaseVolume` | Strictly closed candles: `closed = klines.filter { it.closeTime <= capturedAtMs - 2_000L }`. `latestClosed = closed.last()`, `preceding = closed.dropLast(1).takeLast(20)`. | Returns `null` if `closed.size < 2`, `preceding.isEmpty()`, any non-finite volume, `avgVol <= 0.0`, or non-finite ratio. **Notice window offset vs `effortRatio`:** denominator is the 20 closed bars *before* `latestClosed` (excludes `latestClosed`). |
| `barElapsedRatio` (`ScannerRowState.barElapsedRatio`) | `barDurationMs = (closeTimeMs - openTimeMs + 1L)` if valid `> 0L`, else `fallbackTfDurationMs` (`Timeframe.durationMsFor(tf)`). Returns `1.0` if `capturedAtMs >= closeTimeMs`, else `((capturedAtMs - openTimeMs) / barDurationMs).coerceIn(0.0, 1.0)`. | `activeCandle = baseRow.recentKlines.lastOrNull()` evaluated at `capturedAtMs = nowMs` (per-symbol fetch timestamp). | Returns `null` if `openTimeMs == null || < 0L`, duration `<= 0L`, or `capturedAtMs < openTimeMs`. |
| `effortPace` (`ScannerRowState.effortPace`) | `effortRatio / barElapsedRatio` | Derived from live `effortRatio` and `barElapsedRatio`. | Returns `null` if either is `null`/non-finite or `barElapsedRatio < 0.15` (`DEFAULT_MIN_ELAPSED_RATIO`) or `<= 0.0`. |
| `oiDeltaStreakScans` (`ScannerRowState.oiDeltaStreakScans`) | Signed scan counter via `OiDeltaStreakTracker` keyed by `"${sym.uppercase()}|${tf.lowercase()}"`: `oiDeltaPct > 0.0` → `if (prev > 0) prev + 1 else 1`; `oiDeltaPct < 0.0` → `if (prev < 0) prev - 1 else -1`. | Updated once per completed `(symbol, timeframe)` scan in `ScannerRuntime.scanSingleSymbol`. | Resets to `0` on `oiDeltaPct == null`, non-finite, or `0.0`. Purely in-memory (resets to `0` on process restart). |

### 4.2 Binance `/futures/data/*` `1m` → `5m` Clamp & Live OI Fallback (`BinanceFuturesClient.kt`, `ScannerRuntime.kt`)

```kotlin
fun futuresDataPeriodFor(timeframe: String): String {
    val normalized = timeframe.trim().lowercase(Locale.US)
    return when (normalized) {
        "1m" -> "5m"
        "5m", "15m", "30m", "1h", "4h", "1d" -> normalized
        else -> "5m"
    }
}
```

- **Endpoints clamped by `futuresDataPeriodFor(tf)`:**
  - `/futures/data/openInterestHist?symbol=$symbol&period=$period&limit=50`
  - `/futures/data/globalLongShortAccountRatio?symbol=$symbol&period=$period&limit=50`
  - `/futures/data/topLongShortPositionRatio?symbol=$symbol&period=$period&limit=50`
  - `/futures/data/takerlongshortRatio?symbol=$symbol&period=$period&limit=1` *(detail sheet extra)*
  - `/futures/data/topLongShortAccountRatio?symbol=$symbol&period=$period&limit=1` *(detail sheet extra)*
- **NOT clamped (native timeframe):** `/fapi/v1/klines?symbol=$symbol&interval=$interval&limit=50`.
- **Scan-cycle caching (`ScanCycleTelemetryCache`):**
  - `premiumIndex` and `openInterest` are cached per `symbol` (TF-independent).
  - `openInterestHist`, `globalLongShort`, and `topTraderPosition` are cached per `(symbol, period)`, so `"1m"` and `"5m"` share identical `/futures/data/*` responses within the same scan cycle.
- **Live OI & price fallback:**
  - `OiFlowRegimeEngine.seedAndAppendLiveSnapshot` only appends a new live `FlowSnapshot` if `bundle.liveOpenInterest?.openInterestDouble > 0.0 && session.livePrice > 0.0`.
  - If `liveOpenInterest` is null/0, it relies solely on the previously seeded `openInterestHist` snapshots (auto-seeding inside `evaluate()` with `liveOi = null` if `snapshotBuffer` has no valid OI snapshots yet).
  - `livePrice` priority chain in `scanSingleSymbol`: `latestLastPrices[symbol]` → `wsTick.markPrice` → `ticker.lastPriceDouble` → `bundle.premiumIndex.markPriceDouble` → `bundle.klines.lastOrNull()?.close` → `0.0`.
  - `effectivePremium`: `wsTick?.toPremiumIndexResponse() ?: bundle.premiumIndex`.

---

## 5. ML Harvest (`SCHEMA_VERSION = 2`) & PaperBotEngine

### 5.1 ML Harvest Storage, Closed-Bar Selection & Idempotency (`data/ml/`)

- **Storage root:** `filesDir/ml_harvest/`
  - `spool/<yyyy-MM-dd>/bars_<tf>.csv` (rolls to `bars_<tf>_s<v>.csv` + `schema_v2_s<v>.json` + `SCHEMA_ROLL` meta event if existing header differs from `MlHarvestCsvSchema.headerLine`)
  - `spool/<yyyy-MM-dd>/schema_v2.json`
  - `spool/<yyyy-MM-dd>/harvest_meta.jsonl`
  - `archives/perp_radar_ml_<yyyy-MM-dd>.zip` (sealed completed UTC days; verified via `ZipFile` before deleting old spool dir)
  - `archives/perp_radar_ml_<yyyy-MM-dd>_partial_<epochMs>.zip` (manual snapshot without clearing active spool)
  - `config.json` defaults: `enabled = true`, `harvest5m = true`, `harvest30m = false`, `ensureBtcContext = true`, `retentionDays = 90`, `minFreeSpaceMb = 500L`
  - `state.json` persists `lastBarCloseMsByKey`, `activeUtcDate`, `totalRowsTodayByTf`, `totalFailuresToday`, `totalRateLimitEventsToday`, `lastCaptureAtMs`, `lastError`.
- **CSV escaping:** Strict RFC-4180 quoting for `,`, `"`, `\r`, `\n`. `null` and non-finite `Double` (`NaN`, `±Infinity`) serialize as `""` (never `"NaN"`/`"Infinity"`).
- **Per-symbol closed-bar selection (`MlHarvestStore`):**
  - `CLOSE_SETTLE_MARGIN_MS = 2_000L`
  - `effectiveCapturedAtMs = if (row.symbolCapturedAtMs > 0L) row.symbolCapturedAtMs else batchCapturedAtMs`
  - `latestClosed = row.recentKlines.lastOrNull { it.closeTime <= effectiveCapturedAtMs - 2_000L }`
  - If `null`, row is skipped and `OPEN_CANDLE_SKIPPED` is logged.
  - Idempotency key is `"$symbol|${tf.lowercase()}"`; rows with `closedCandle.closeTime <= (lastBarCloseMsByKey[key] ?: 0L)` are skipped.
- **Meta event types (`MlHarvestMetaEventType`):** `SYMBOL_FAILURE`, `RATE_LIMIT_STATE`, `STALE_OR_MISSING_WS`, `OPEN_CANDLE_SKIPPED`, `DISK_LOW`, `SEAL_COMPLETED`, `SEAL_FAILED`, `SCHEMA_ROLL`.
- **Manifest metadata:** `schemaVersion = 2` (from `schemaAdapter`), `calculatorTag = "V5-ClosedBar-Harvest-v1"`, `headerFingerprint = SHA-256(cols.joinToString("|") { "${name}:${type}" })`.

### 5.2 Complete `SCHEMA_VERSION = 2` Column List (185 columns, exact order)

| # | Column Name | Type | Unit | Timing | Nullable |
|---:|---|---|---|---|---|
| 1 | `schemaVersion` | `INT` | `version` | `CAPTURE_SNAPSHOT` | `false` |
| 2 | `utcDate` | `STRING` | `yyyy-MM-dd` | `CAPTURE_SNAPSHOT` | `false` |
| 3 | `symbol` | `STRING` | `ticker` | `CLOSED_BAR` | `false` |
| 4 | `timeframe` | `STRING` | `tf` | `CLOSED_BAR` | `false` |
| 5 | `futuresDataPeriodUsed` | `STRING` | `tf` | `CAPTURE_SNAPSHOT` | `false` |
| 6 | `sourceUniverseReason` | `STRING` | `tag` | `CAPTURE_SNAPSHOT` | `false` |
| 7 | `barOpenTimeMs` | `LONG` | `epoch_ms` | `CLOSED_BAR` | `false` |
| 8 | `barCloseTimeMs` | `LONG` | `epoch_ms` | `CLOSED_BAR` | `false` |
| 9 | `capturedAtMs` | `LONG` | `epoch_ms` | `CAPTURE_SNAPSHOT` | `false` |
| 10 | `captureLagMs` | `LONG` | `ms` | `CAPTURE_SNAPSHOT` | `false` |
| 11 | `latestClosedIsLastCandle` | `BOOLEAN` | `bool` | `CAPTURE_SNAPSHOT` | `false` |
| 12 | `engineEvalIncludesOpenCandle` | `BOOLEAN` | `bool` | `CAPTURE_SNAPSHOT` | `false` |
| 13 | `klineCount` | `INT` | `bars` | `CAPTURE_SNAPSHOT` | `false` |
| 14 | `isWarmupComplete` | `BOOLEAN` | `bool` | `CAPTURE_SNAPSHOT` | `false` |
| 15 | `hasWsTick` | `BOOLEAN` | `bool` | `CAPTURE_SNAPSHOT` | `false` |
| 16 | `wsTickAgeMs` | `LONG` | `ms` | `CAPTURE_SNAPSHOT` | `true` |
| 17 | `hasFundingRate` | `BOOLEAN` | `bool` | `CAPTURE_SNAPSHOT` | `false` |
| 18 | `open` | `DOUBLE` | `quote` | `CLOSED_BAR` | `false` |
| 19 | `high` | `DOUBLE` | `quote` | `CLOSED_BAR` | `false` |
| 20 | `low` | `DOUBLE` | `quote` | `CLOSED_BAR` | `false` |
| 21 | `close` | `DOUBLE` | `quote` | `CLOSED_BAR` | `false` |
| 22 | `volume` | `DOUBLE` | `base` | `CLOSED_BAR` | `false` |
| 23 | `quoteVolume` | `DOUBLE` | `quote` | `CLOSED_BAR` | `false` |
| 24 | `trades` | `LONG` | `count` | `CLOSED_BAR` | `false` |
| 25 | `takerBuyBaseVolume` | `DOUBLE` | `base` | `CLOSED_BAR` | `false` |
| 26 | `takerBuyQuoteVolume` | `DOUBLE` | `quote` | `CLOSED_BAR` | `false` |
| 27 | `takerSellBaseVolume` | `DOUBLE` | `base` | `CLOSED_BAR` | `false` |
| 28 | `volumeDelta` | `DOUBLE` | `base` | `CLOSED_BAR` | `false` |
| 29 | `candlePriceChangePct` | `DOUBLE` | `pct` | `CLOSED_BAR` | `false` |
| 30 | `livePrice` | `DOUBLE` | `quote` | `CAPTURE_SNAPSHOT` | `false` |
| 31 | `activeCandleOpen` | `DOUBLE` | `quote` | `CAPTURE_SNAPSHOT` | `false` |
| 32 | `markPrice` | `DOUBLE` | `quote` | `CAPTURE_SNAPSHOT` | `true` |
| 33 | `indexPrice` | `DOUBLE` | `quote` | `CAPTURE_SNAPSHOT` | `true` |
| 34 | `lastFundingRate` | `DOUBLE` | `ratio` | `CAPTURE_SNAPSHOT` | `true` |
| 35 | `nextFundingTimeMs` | `LONG` | `epoch_ms` | `CAPTURE_SNAPSHOT` | `true` |
| 36 | `change24hPct` | `DOUBLE` | `pct` | `CAPTURE_SNAPSHOT` | `false` |
| 37 | `quoteVol24h` | `DOUBLE` | `quote` | `CAPTURE_SNAPSHOT` | `false` |
| 38 | `isPinned` | `BOOLEAN` | `bool` | `CAPTURE_SNAPSHOT` | `false` |
| 39 | `smpeLongAccountPct` | `DOUBLE` | `ratio` | `CAPTURE_SNAPSHOT` | `false` |
| 40 | `smpeShortAccountPct` | `DOUBLE` | `ratio` | `CAPTURE_SNAPSHOT` | `false` |
| 41 | `smpeTotalNotionalOi` | `DOUBLE` | `quote` | `CAPTURE_SNAPSHOT` | `false` |
| 42 | `smpeLongCapital` | `DOUBLE` | `quote` | `CAPTURE_SNAPSHOT` | `false` |
| 43 | `smpeShortCapital` | `DOUBLE` | `quote` | `CAPTURE_SNAPSHOT` | `false` |
| 44 | `smpeCapitalRatio` | `DOUBLE` | `ratio` | `CAPTURE_SNAPSHOT` | `false` |
| 45 | `smpeNetInventory` | `DOUBLE` | `quote` | `CAPTURE_SNAPSHOT` | `false` |
| 46 | `smpeLongCapitalDeltaPct` | `DOUBLE` | `pct` | `CAPTURE_SNAPSHOT` | `false` |
| 47 | `smpeShortCapitalDeltaPct` | `DOUBLE` | `pct` | `CAPTURE_SNAPSHOT` | `false` |
| 48 | `smpeInventoryMomentum` | `DOUBLE` | `pct_pts` | `CAPTURE_SNAPSHOT` | `false` |
| 49 | `smpePositioningSpread` | `DOUBLE` | `pct_pts` | `CAPTURE_SNAPSHOT` | `false` |
| 50 | `smpePriceDeltaPct` | `DOUBLE` | `pct` | `CAPTURE_SNAPSHOT` | `false` |
| 51 | `smpeDominanceLabel` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 52 | `smpeRegimeLabel` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 53 | `oiActiveRegime` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 54 | `oiStrengthLevel` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 55 | `oiPriceDelta` | `DOUBLE` | `quote` | `CAPTURE_SNAPSHOT` | `false` |
| 56 | `oiPriceDeltaPct` | `DOUBLE` | `pct` | `CAPTURE_SNAPSHOT` | `false` |
| 57 | `oiDelta` | `DOUBLE` | `contracts` | `CAPTURE_SNAPSHOT` | `false` |
| 58 | `oiDeltaPercent` | `DOUBLE` | `pct` | `CAPTURE_SNAPSHOT` | `false` |
| 59 | `oiCvdDelta` | `DOUBLE` | `base` | `CAPTURE_SNAPSHOT` | `false` |
| 60 | `oiCvdConfirmation` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 61 | `passesFilter` | `BOOLEAN` | `bool` | `CAPTURE_SNAPSHOT` | `false` |
| 62 | `oiAnchorAgeMs` | `LONG` | `ms` | `CAPTURE_SNAPSHOT` | `false` |
| 63 | `oiDelta20Pct` | `DOUBLE` | `pct` | `CAPTURE_SNAPSHOT` | `false` |
| 64 | `oiPriceDelta20Pct` | `DOUBLE` | `pct` | `CAPTURE_SNAPSHOT` | `false` |
| 65 | `oiRegime20` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 66 | `oiPercentile50` | `DOUBLE` | `pct` | `CAPTURE_SNAPSHOT` | `false` |
| 67 | `oiFundingRatePct` | `DOUBLE` | `pct` | `CAPTURE_SNAPSHOT` | `false` |
| 68 | `oiMarkIndexBasisPct` | `DOUBLE` | `pct` | `CAPTURE_SNAPSHOT` | `false` |
| 69 | `oiLeverageScore` | `INT` | `score_0_100` | `CAPTURE_SNAPSHOT` | `false` |
| 70 | `oiLeverageEnvironment` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 71 | `exitIsApplicable` | `BOOLEAN` | `bool` | `CAPTURE_SNAPSHOT` | `false` |
| 72 | `exitClassification` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 73 | `exitConfidencePct` | `INT` | `pct` | `CAPTURE_SNAPSHOT` | `false` |
| 74 | `exitViolenceScore` | `INT` | `score` | `CAPTURE_SNAPSHOT` | `false` |
| 75 | `exitPriceSeverity` | `INT` | `score` | `CAPTURE_SNAPSHOT` | `false` |
| 76 | `exitOiSeverity` | `INT` | `score` | `CAPTURE_SNAPSHOT` | `false` |
| 77 | `exitEffortSeverity` | `INT` | `score` | `CAPTURE_SNAPSHOT` | `false` |
| 78 | `exitDeltaSeverity` | `INT` | `score` | `CAPTURE_SNAPSHOT` | `false` |
| 79 | `exitLeverageBonus` | `INT` | `score` | `CAPTURE_SNAPSHOT` | `false` |
| 80 | `exitSmpeMitigation` | `INT` | `score` | `CAPTURE_SNAPSHOT` | `false` |
| 81 | `ofActiveRegime` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 82 | `ofNetDelta` | `DOUBLE` | `base` | `CAPTURE_SNAPSHOT` | `false` |
| 83 | `ofDeltaPct` | `DOUBLE` | `pct` | `CAPTURE_SNAPSHOT` | `false` |
| 84 | `ofPriceDeltaPct` | `DOUBLE` | `pct` | `CAPTURE_SNAPSHOT` | `false` |
| 85 | `ofEffortVsResult` | `STRING` | `text` | `CAPTURE_SNAPSHOT` | `false` |
| 86 | `ofMomentumLabel` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 87 | `ofDirectionalEfficiencyBias` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 88 | `ofPersistenceLabel` | `STRING` | `text` | `CAPTURE_SNAPSHOT` | `false` |
| 89 | `ofConvictionBullPct` | `INT` | `pct` | `CAPTURE_SNAPSHOT` | `false` |
| 90 | `ofBuyVol` | `DOUBLE` | `base` | `CAPTURE_SNAPSHOT` | `false` |
| 91 | `ofSellVol` | `DOUBLE` | `base` | `CAPTURE_SNAPSHOT` | `false` |
| 92 | `ofTotalVol` | `DOUBLE` | `base` | `CAPTURE_SNAPSHOT` | `false` |
| 93 | `ofAvg20Vol` | `DOUBLE` | `base` | `CAPTURE_SNAPSHOT` | `false` |
| 94 | `ofEffortRatio` | `DOUBLE` | `ratio` | `CAPTURE_SNAPSHOT` | `false` |
| 95 | `ofFlowEfficiency` | `DOUBLE` | `ratio` | `CAPTURE_SNAPSHOT` | `false` |
| 96 | `ofFlowEffLabel` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 97 | `ofDirectionalEfficiency` | `DOUBLE` | `ratio` | `CAPTURE_SNAPSHOT` | `false` |
| 98 | `ofEffSlope` | `DOUBLE` | `delta` | `CAPTURE_SNAPSHOT` | `false` |
| 99 | `ofVolSlope` | `DOUBLE` | `ratio` | `CAPTURE_SNAPSHOT` | `false` |
| 100 | `ofPersistenceCount` | `INT` | `bars` | `CAPTURE_SNAPSHOT` | `false` |
| 101 | `card7SideStreakBars` | `INT` | `bars` | `CAPTURE_SNAPSHOT` | `false` |
| 102 | `invVsFlowLabel` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 103 | `invVsFlowBias` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 104 | `isLeveragedStandoff` | `BOOLEAN` | `bool` | `CAPTURE_SNAPSHOT` | `false` |
| 105 | `rawStructuralScore` | `INT` | `score_0_100` | `CAPTURE_SNAPSHOT` | `false` |
| 106 | `structuralDirectionScore` | `INT` | `score_0_100` | `CAPTURE_SNAPSHOT` | `false` |
| 107 | `structuralDirectionLabel` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 108 | `flowScore` | `INT` | `score_0_100` | `CAPTURE_SNAPSHOT` | `false` |
| 109 | `flowLabel` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 110 | `rawTacticalScore` | `INT` | `score_0_100` | `CAPTURE_SNAPSHOT` | `false` |
| 111 | `tacticalDirectionScore` | `INT` | `score_0_100` | `CAPTURE_SNAPSHOT` | `false` |
| 112 | `tacticalDirectionLabel` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 113 | `inventoryScore` | `INT` | `score_0_100` | `CAPTURE_SNAPSHOT` | `false` |
| 114 | `inventoryLabel` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 115 | `crowdingSide` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 116 | `crowdingRiskScore` | `INT` | `score_0_100` | `CAPTURE_SNAPSHOT` | `false` |
| 117 | `crowdingRiskLabel` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 118 | `tradeabilityScore` | `INT` | `score_0_100` | `CAPTURE_SNAPSHOT` | `false` |
| 119 | `tradeabilityTier` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 120 | `campaignStage` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 121 | `intentState` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 122 | `consensusState` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 123 | `totalConfidence` | `INT` | `score_0_100` | `CAPTURE_SNAPSHOT` | `false` |
| 124 | `confidenceLabel` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 125 | `tradeConviction` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 126 | `brkSmpeRegimePts` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 127 | `brkSmpeDomPts` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 128 | `brkCvdTrendPts` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 129 | `brkWhalePosPts` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 130 | `brkCounterFlowBars` | `INT` | `bars` | `CAPTURE_SNAPSHOT` | `false` |
| 131 | `brkDecayPts` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 132 | `brkFlowRegimePts` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 133 | `brkFlowEffPts` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 134 | `brkDirEffBiasPts` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 135 | `brkPersistencePts` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 136 | `brkMomentumPts` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 137 | `brkRawFlowScore` | `INT` | `score_0_100` | `CAPTURE_SNAPSHOT` | `false` |
| 138 | `brkFlowDevPts` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 139 | `brkOiRegimePts` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 140 | `brkCapDeltaPts` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 141 | `brkOi20RegimePts` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 142 | `brkWhaleAlignPts` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 143 | `brkFundingMagPts` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 144 | `brkBasisAlignPts` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 145 | `brkSkewAlignPts` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 146 | `brkOiDivergencePts` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 147 | `brkGlobalLsRatio` | `DOUBLE` | `ratio` | `CAPTURE_SNAPSHOT` | `false` |
| 148 | `brkDirectionalEdge` | `DOUBLE` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 149 | `brkIsAlignedWithCrowding` | `BOOLEAN` | `bool` | `CAPTURE_SNAPSHOT` | `false` |
| 150 | `brkCrowdingDeduction` | `DOUBLE` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 151 | `brkStructuralFloor` | `INT` | `pts` | `CAPTURE_SNAPSHOT` | `false` |
| 152 | `valtMoveMode` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 153 | `valtPeriod` | `INT` | `bars` | `CAPTURE_SNAPSHOT` | `false` |
| 154 | `valtTargetVolPct` | `DOUBLE` | `pct` | `CAPTURE_SNAPSHOT` | `false` |
| 155 | `valtHighIntensityPct` | `DOUBLE` | `pct` | `CAPTURE_SNAPSHOT` | `false` |
| 156 | `valtRawIntensityYardstick` | `DOUBLE` | `pct` | `CAPTURE_SNAPSHOT` | `false` |
| 157 | `valtVolScaleFactor` | `DOUBLE` | `ratio` | `CAPTURE_SNAPSHOT` | `false` |
| 158 | `valtLatestRawMovePct` | `DOUBLE` | `pct` | `CAPTURE_SNAPSHOT` | `false` |
| 159 | `valtIntensityRatio` | `DOUBLE` | `ratio` | `CAPTURE_SNAPSHOT` | `false` |
| 160 | `valtIsDeadMarket` | `BOOLEAN` | `bool` | `CAPTURE_SNAPSHOT` | `false` |
| 161 | `valtIsHighIntensity` | `BOOLEAN` | `bool` | `CAPTURE_SNAPSHOT` | `false` |
| 162 | `confirmedStage` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 163 | `confirmedBearSubStage` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `false` |
| 164 | `pendingStage` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `true` |
| 165 | `pendingBearSubStage` | `STRING` | `enum` | `CAPTURE_SNAPSHOT` | `true` |
| 166 | `pendingCount` | `INT` | `scans` | `CAPTURE_SNAPSHOT` | `false` |
| 167 | `warningFlags` | `STRING` | `pipe_enum` | `CAPTURE_SNAPSHOT` | `false` |
| 168 | `isChoppy` | `BOOLEAN` | `bool` | `CAPTURE_SNAPSHOT` | `false` |
| 169 | `isAPlusLongSignal` | `BOOLEAN` | `bool` | `CAPTURE_SNAPSHOT` | `false` |
| 170 | `isAPlusShortSignal` | `BOOLEAN` | `bool` | `CAPTURE_SNAPSHOT` | `false` |
| 171 | `isNearEarlyBull` | `BOOLEAN` | `bool` | `CAPTURE_SNAPSHOT` | `false` |
| 172 | `mktBtcLivePrice` | `DOUBLE` | `quote` | `PASSIVE_CONTEXT` | `true` |
| 173 | `mktBtcConfirmedStage` | `STRING` | `enum` | `PASSIVE_CONTEXT` | `true` |
| 174 | `mktBtcFlowRegime` | `STRING` | `enum` | `PASSIVE_CONTEXT` | `true` |
| 175 | `mktBtcOiRegime` | `STRING` | `enum` | `PASSIVE_CONTEXT` | `true` |
| 176 | `mktBtcChange24hPct` | `DOUBLE` | `pct` | `PASSIVE_CONTEXT` | `true` |
| 177 | `mktBtcFundingRatePct` | `DOUBLE` | `pct` | `PASSIVE_CONTEXT` | `true` |
| 178 | `universeSize` | `INT` | `symbols` | `PASSIVE_CONTEXT` | `true` |
| 179 | `choppyCount` | `INT` | `symbols` | `PASSIVE_CONTEXT` | `true` |
| 180 | `squeezeRiskCount` | `INT` | `symbols` | `PASSIVE_CONTEXT` | `true` |
| 181 | `medianTradeability` | `INT` | `score_0_100` | `PASSIVE_CONTEXT` | `true` |
| 182 | `barElapsedRatio` | `DOUBLE` | `ratio_0_1` | `CAPTURE_SNAPSHOT` | `true` |
| 183 | `effortPace` | `DOUBLE` | `x_baseline_per_full_bar` | `CAPTURE_SNAPSHOT` | `true` |
| 184 | `closedEffortRatio` | `DOUBLE` | `x_baseline` | `CLOSED_BAR` | `true` |
| 185 | `oiDeltaStreakScans` | `INT` | `scans_signed` | `CAPTURE_SNAPSHOT` | `false` |

### 5.3 Key Differences Between ML Harvest Columns & Live Rule DSL

- **Causal timing split:** Columns `3–4, 7–8, 18–29, 184` are strictly `CLOSED_BAR`; columns `172–181` are `PASSIVE_CONTEXT` (`MarketContextSnapshot`, excluding `BTC_CONTEXT`-only rows from `universeSize`); all other columns (including `ofEffortRatio`, `valtLatestRawMovePct`, Card 3/6/7/8 states) are `CAPTURE_SNAPSHOT` taken at `effectiveCapturedAtMs`.
- **Funding rate unit difference:** Col `34` `lastFundingRate` is a raw decimal **ratio** (e.g. `0.0001`), whereas Col `67` `oiFundingRatePct` and Rule DSL `FUNDING_RATE` are **percent** (`0.01` = `0.01%`).
- **Renamed field:** `card7SideStreakBars` (Col `101`) maps to `WyckoffDebugState.currentRegimeAgeBars` (renamed explicitly so it is not confused with confirmed stage age).
- **Boolean/flag fields absent from ML CSV:** `cleanBullChecklist.isClean`, `cleanBearChecklist.isClean`, `SHORT_TRAP` alias boolean (derivable from `consensusState == "SHORT TRAP" || ofActiveRegime == "SHORT TRAP"`).
- **Derived `engineEvalIncludesOpenCandle` (Col `12`):** `!latestClosedIsLastCandle` — `true` whenever `klines.last()` is still open at `effectiveCapturedAtMs - 2_000L`.
- **`sourceUniverseReason` (Col `6`):** `"PINNED"`, `"PRESET:<UniversePreset.name>"`, or `"BTC_CONTEXT"`.
- **No forward labels:** Strictly causal `t0` snapshot — zero forward returns, MFE/MAE, or target labels.

### 5.4 `PaperBotEngine` Rules (`data/rule/PaperBotEngine.kt`, `RuleModels.kt`, `RuleEvaluator.kt`)

#### Hard Clamping & Defaults (`PaperBotAction` & `PaperBotEngine`)
- `isolatedMarginOnly = true` (always forced)
- `MAX_LEVERAGE = 5` (`coerceIn(1, 5)`)
- `MIN_SL_PCT = 0.5`, `MAX_SL_PCT = 10.0`
- `MIN_TP_PCT = 0.1`
- `MIN_POSITION_RISK_PCT = 0.1`, `MAX_POSITION_RISK_PCT = 1.0`
- `DEFAULT_INVALIDATION_THRESHOLD = 50` (`.coerceAtLeast(1)`)
- `DEFAULT_INVALIDATION_CONFIRMATION_SCANS = 2` (`.coerceAtLeast(1)`)
- `DEFAULT_DISABLE_DCA = true` (`ScannerPreferences.isBotDisableDca()` default)
- `MIN_DCA_ENTRIES = 1`, `MAX_DCA_ENTRIES = 4`, `DEFAULT_MAX_DCA_ENTRIES = 2`
- `MIN_DCA_STEP_PCT = 0.1`, `MAX_DCA_STEP_PCT = 10.0`, `DEFAULT_MIN_DCA_STEP_PCT = 0.8`
- `DEFAULT_DCA_RISK_PCT = 0.5`
- `MAX_HOLD_MINUTES = 10_080` (7 days)
- `INITIAL_EQUITY_USD = 1000.0`, `MAX_SINGLE_MARGIN_FRACTION = 0.25`, `MAX_OPEN_POSITIONS = 100`
- `DEFAULT_MAX_CONCURRENT_POSITIONS = 6`, `DEFAULT_MAX_POSITIONS_PER_RULE = 2`
- `DEFAULT_TAKER_FEE_RATE_PCT = 0.05` (0.05% per side), `FUNDING_INTERVAL_MS = 28_800_000L` (8h)
- `MAX_CLOSED_POSITIONS = 1000`, `MAX_SKIP_LOG_ENTRIES = 50` (sidecar `paper_bot_positions_skip_log.json`, separate from `/bot_archive` and `/bot_trades`)

#### `(symbol, timeframe)` Slot Ownership & Exclusivity (`openPosition`)
- Looks up `existing = _openPositions.value.firstOrNull { it.symbol == currentRow.symbol && it.timeframe == currentRow.timeframe }`.
- **If `existing != null`:**
  - Different `ruleId` → **rejected** (`"open position owned by ${existing.ruleName}"`) and logged to `skipLog`.
  - Different `side` → **rejected** (`"opposite side ${existing.side} position already open"`) and logged to `skipLog`.
  - Same `ruleId` & `side` → attempts controlled DCA scale-in only if `existing.entryCount < minOf(existing.maxDcaEntries, if (disableDca) 1 else action.maxDcaEntries)` and `adverseMovePct >= maxOf(existing.minDcaStepPct, action.minDcaStepPct)` and sufficient free cash / valid `ExchangeInfoCache.validateOrderSizing`. *(DCA bypasses `maxConcurrentPositions` and `maxOpenPositionsPerRule` caps.)*
- **If `existing == null`:** enforces contract status `== "TRADING"`, `maxConcurrentPositions`, `maxOpenPositionsPerRule` (`0` = unlimited), free equity `>= desiredMarginUsd` (no partial-fill shrinking), and `ExchangeInfoCache.validateOrderSizing` (`qty >= minQty`, `effectiveNotional >= minNotional`). **No `IS_DEAD_MARKET` or 24h liquidity gate exists inside `PaperBotEngine`.**

#### `cooldownScans` (`RuleEvaluator.kt` & `ScannerRuntime.kt`)
- Keyed in-memory by `Triple(rule.id, symbol, timeframe)`.
- When `remaining > 0`: decrements `remaining - 1` on every evaluation (whether conditions match or not). If conditions match while `remaining > 0`, returns `matched = true, suppressedByCooldown = true, actionsToTrigger = emptyList(), skipReason = COOLDOWN_ACTIVE`.
- When `remaining == 0` and conditions match: arms `cooldownRemaining[key] = rule.cooldownScans` immediately — **even if `PaperBotEngine.openPosition` subsequently rejects/skips the order.**

#### `exitOnContradictoryFlags`, `invalidationThreshold` & Contradiction Scoring (`evaluateScanCycleForRow` & `computeContradictionScore`)
- Exit priority order per scan cycle (after funding settlement):
  1. `STOP_LOSS` / `LIQUIDATION` / `TAKE_PROFIT` (`evaluateTriggerReason` checks SL before `roePct <= -100.0` liquidation)
  2. `MAX_HOLD` (`(nowMs - openedAtMs) >= effectiveMaxHoldMinutes * 60_000L`)
  3. `RULE_EXIT` (when `exitConditions` is non-empty and `ruleEvaluator.evaluateConditions(...)` returns `true`)
  4. `SIGNAL_INVALIDATED` (only when `exitOnContradictoryFlags == true`): computes `score = computeContradictionScore(pos, row)`. If `score >= threshold`, increments `contradictionStreak + 1`; else resets to `0`. Closes when `nextStreak >= confirmationScans`. If `exitOnContradictoryFlags == false`, forces `contradictionScore = 0` and `contradictionStreak = 0`.
- Live rule overrides: `evaluateScanCycleForRow` pulls `exitConditions`, `exitOnContradictoryFlags`, `invalidationThreshold`, `invalidationConfirmationScans`, and `maxHoldMinutes` from the current live `TelemetryRule`'s matching `PaperBotAction` if present, falling back to the position's entry snapshot.
- **`computeContradictionScore(pos, row)` exact additive weights:**
  - **`SIDE_LONG`:**
    - `row.isAPlusShortSignal && !thesis.aPlusShort` → `+50`
    - `currentStage in ["EARLY / ESTABLISHED BEAR", "LATE-STAGE BEAR / SQUEEZE RISK"] && thesis.stage != currentStage` → `+50`
    - `currentStage == "DISTRIBUTION" && thesis.stage != "DISTRIBUTION"` → `+30`
    - `currentStage == "BULL EXHAUSTION" && thesis.stage != "BULL EXHAUSTION"` → `+30`
    - `standoffNow && !standoffAtEntry` → `+25`
    - `currentFlow == "LONG TRAP" && thesis.flowRegime != "LONG TRAP"` → `+25`
    - `currentFlow == "EXPANSIVE SELLING" && thesis.flowRegime != "EXPANSIVE SELLING"` → `+20`
    - `currentFlow == "THIN-BID DROP" && thesis.flowRegime != "THIN-BID DROP"` → `+20`
    - `LONG_TRAP in currentFlags && LONG_TRAP !in thesis.warningFlags` → `+20`
  - **`SIDE_SHORT`:**
    - `row.isAPlusLongSignal && !thesis.aPlusLong` → `+50`
    - `currentStage in ["EARLY BULL", "ESTABLISHED BULL", "LATE-STAGE BULL"] && thesis.stage != currentStage` → `+50`
    - `SQUEEZE_RISK in currentFlags && SQUEEZE_RISK !in thesis.warningFlags` → `+25`
    - `standoffNow && !standoffAtEntry` → `+25`
    - `currentFlow == "SHORT TRAP" && thesis.flowRegime != "SHORT TRAP"` → `+25`
    - `currentFlow == "EXPANSIVE BUYING" && thesis.flowRegime != "EXPANSIVE BUYING"` → `+20`
    - `currentFlow == "ASK ABSORPTION" && thesis.flowRegime != "ASK ABSORPTION"` → `+20`
