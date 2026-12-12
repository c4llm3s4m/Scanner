---
name: perp-radar-telemetry-rules
description: Domain rules and testing standards for PerpRadarScanner signal evaluators, two-path A+ LONG/SHORT invariants, SQUEEZE_RISK vs EARLY BULL SHORT TRAP semantics, typed TelemetryField rules, and boundary unit tests. Use when modifying ScannerEvaluator, data.rule predicates, warning flags, CLEAN checklists, or CleanSetupEvaluatorTest.
---

# PerpRadar Telemetry Rules

## 1. Tier Hierarchy Invariant (`A+ ⊆ CLEAN`)
- `A+ LONG` must always be a strict subset of `CLEAN EARLY BULL`.
- `A+ SHORT` must always be a strict subset of `CLEAN EARLY BEAR`.
- Flow regime parity:
  - `evaluateCleanEarlyBull` accepts: `EXPANSIVE BUYING`, `THIN-ASK DRIFT`, `BID ABSORPTION`, and `SHORT TRAP`.
  - `evaluateCleanEarlyBear` accepts: `EXPANSIVE SELLING`, `THIN-BID DROP`, `ASK ABSORPTION`, and `LONG TRAP`.
- Hysteresis parity:
  - `evaluateCleanEarlyBear` requires an explicit `confirmedBearSubStage: BearSubStage` parameter (no raw-crowding default fallback) and checks `confirmedStage == "EARLY / ESTABLISHED BEAR" && confirmedBearSubStage == BearSubStage.EARLY_BEAR` on Gate 1.
  - All call sites (`ScannerEvaluator.buildRowState`, `ScannerViewModel.recomputeAllRowsValt`, and unit tests) must pass the confirmed hysteresis sub-stage.

## 2. Two-Path `A+ LONG` & `A+ SHORT` Invariants
### `evaluateAPlusLongSignal`
- **Core Gates:**
  - `confirmedStage == "EARLY BULL"`
  - `structuralDirectionScore >= 80`, `tacticalDirectionScore >= 70`, `inventoryScore >= 70`, `tradeabilityScore >= 70`, `crowdingRiskScore <= 35`
  - `card7.activeRegime in {"THIN-ASK DRIFT", "EXPANSIVE BUYING", "SHORT TRAP"}`
  - `!valtState.isDeadMarket && valtState.volScaleFactor >= 1.0 && valtState.rawIntensityYardstick >= 0.75`
  - `!card8.isLeveragedStandoff`
  - `WarningFlag.LONG_TRAP !in warningFlags && WarningFlag.SQUEEZE_RISK !in warningFlags`
  - `valtState.latestRawMovePct <= 2.0`
- **Two-Path OI Participation (either Path A or Path B):**
  - **Path A (Fresh Longs):** `card6.activeRegime == "NEW LONGS" && card6.oiDelta20Pct >= 1.0`
  - **Path B (Persistent Directional Expansion + Peak Alignment):**
    `card6.oiRegime20 == "NEW LONG EXPANSION" && card6.activeRegime in {"NEW LONGS", "NEUTRAL"} && card6.oiDelta20Pct >= 2.0 && card8.inventoryScore >= 90 && card8.tradeabilityScore >= 90`
    - Rejects `NEW SHORT EXPANSION`, `SHORT EXIT`, `LONG EXIT`, and `NEW SHORTS`.

### `evaluateAPlusShortSignal`
- **Core Gates:**
  - `confirmedStage == "EARLY / ESTABLISHED BEAR" && confirmedBearSubStage == BearSubStage.EARLY_BEAR`
  - `structuralDirectionScore <= 20`, `tacticalDirectionScore <= 30`, `inventoryScore <= 30`, `tradeabilityScore >= 70`, `crowdingRiskScore <= 35`
  - `card7.activeRegime in {"THIN-BID DROP", "EXPANSIVE SELLING", "LONG TRAP"}`
  - `!valtState.isDeadMarket && valtState.volScaleFactor >= 1.0 && valtState.rawIntensityYardstick >= 0.75`
  - `!card8.isLeveragedStandoff`
  - `WarningFlag.SQUEEZE_RISK !in warningFlags && card8.consensusState != "SHORT TRAP"`
  - `valtState.latestRawMovePct <= 2.0`
- **Two-Path OI Participation (either Path A or Path B):**
  - **Path A (Fresh Shorts):** `card6.activeRegime == "NEW SHORTS" && card6.oiDelta20Pct >= 1.0`
  - **Path B (Persistent Directional Expansion + Peak Bearish Alignment):**
    `card6.oiRegime20 == "NEW SHORT EXPANSION" && card6.activeRegime in {"NEW SHORTS", "NEUTRAL"} && card6.oiDelta20Pct >= 2.0 && card8.inventoryScore <= 10 && card8.tradeabilityScore >= 90`
    - Rejects `NEW LONG EXPANSION`, `LONG EXIT`, `NEW LONGS`, and `SHORT EXIT`.

## 3. `SQUEEZE_RISK` vs `EARLY BULL` `SHORT TRAP` Semantics
- In `ScannerEvaluator.computeWarningFlags`:
  - `WarningFlag.SQUEEZE_RISK` represents late-stage squeeze danger (`LATE-STAGE BEAR / SQUEEZE RISK`, `LATE-STAGE BULL`, `SHORT SQUEEZE`, `CAPITULATION REVERSAL`, or exit-classification `SHORT SQUEEZE`).
  - `card8.consensusState == "SHORT TRAP"` ONLY triggers `WarningFlag.SQUEEZE_RISK` when `stageOverride != "EARLY BULL"`.
  - Rationale: An early-stage trapped-seller setup during a confirmed `EARLY BULL` campaign is bullish fuel and must NOT self-cancel `CLEAN EARLY BULL` or `A+ LONG` via `SQUEEZE_RISK`.

## 4. Typed `TelemetryField` Rule Engine Conventions (`data.rule`)
- Catalog (`data/rule/TelemetryCatalog.kt`): `@Serializable` `sealed interface TelemetryField` implemented by `@Serializable` `NumericField`, `EnumField`, and `BooleanField`, extracted directly via `TelemetryExtractor` (`readNumeric`, `readEnum`, `readBoolean`) with zero reflection.
- Rolling History (`data/rule/TelemetryHistoryBuffer.kt`): Thread-safe per-`(symbol, timeframe)` chronological buffer holding up to `MAX_HISTORY_SCANS = 10` `ScannerRowState` snapshots (`record`, `latest`, `scansAgo`, `history`, `clear`).
- Rule DSL, JSON & Evaluator (`data/rule/RuleModels.kt`, `data/rule/RuleJson.kt`, `data/rule/RuleEvaluator.kt`): `@Serializable` polymorphic `RuleCondition` (`numeric`, `enum`, `boolean`) and `RuleAction` (`alert`, `record_event`, `tag_event`, `paper_bot`) serialized via `RuleJson.json` (`classDiscriminator = "type"`). `PaperBotActionSerializer` enforces `MAX_LEVERAGE = 5`, `stopLossPct` in `0.5..10.0`, `positionRiskPct <= 1.0`, and `isolatedMarginOnly = true` even when deserializing raw JSON.
- Persistent Store & Event/Outcome Recorder (`data/rule/RuleStore.kt`, `data/rule/RuleEventRecorder.kt`): `RuleStore` persists rules atomically to `filesDir/telemetry_rules.json` with 4 seeded presets (`preset_exhaustion_fade`, `preset_aplus_harvester`, `preset_oi_squeeze_flip`, `preset_distribution_fade_sniper`). `RuleEventRecorder` persists up to 250 `RecordedRuleEvent`s and 500 `TrackedOutcomeEvent`s to `filesDir/rule_events.json`, resolves forward returns on live 1s WebSocket ticks once `nowMs >= targetAtMs`, and exports flat ML-ready CSV via `exportOutcomesCsv()`.
- Deterministic Paper Bot Engine (`data/rule/PaperBotEngine.kt`): Thread-safe virtual isolated-margin simulator (`INITIAL_EQUITY_USD = 1000.0`, capped at 100 open + 250 closed positions) persisting atomically to `filesDir/paper_bot_positions.json`. Enforces `MAX_LEVERAGE = 5`, `stopLossPct` in `0.5..10.0`, `positionRiskPct` in `0.1..1.0`, `isolatedMarginOnly = true`, 25% max single-position equity margin cap, duplicate `(ruleId, symbol, timeframe)` prevention, and deterministic live WebSocket SL/TP settlement (`-100%` isolated ROE floor).
- On-Device Natural-Language Rule Compiler (`data/rule/LiteRtRuleCompiler.kt`): Compiles natural-language prompts into draft `TelemetryRule`s via `LiteRT-LM` (`com.google.ai.edge.litertlm:litertlm-android`, single-thread executor owning `Engine`/`Conversation`, `Backend.GPU()` with `Backend.CPU()` fallback using `.litertlm` models imported into `filesDir/models/`) or `compileDeterministicFallback` when no model is installed. Always passes output through `parseAndValidateRuleJson` (enforcing `PaperBotActionSerializer` risk clamping) and requires explicit user confirmation before saving to `RuleStore`.

## 5. Boundary Unit-Test Requirements (`CleanSetupEvaluatorTest.kt`)
Every change to evaluator thresholds or warning logic MUST include unit tests covering:
1. Exact inclusive boundary passes (`Struct = 80 / 20`, `Tact = 70 / 30`, `Inv = 70 / 30` and `90 / 10`, `Trade = 70 / 90`, `Crowd = 35`, `oiDelta20Pct = 1.0 / 2.0`, `rawIntensityYardstick = 0.75`, `latestRawMovePct = 2.0`).
2. Single-condition boundary breaches (1-point / 0.01 failure for each threshold).
3. Path B wrong-direction OI rejections (`NEW SHORT EXPANSION`, `SHORT EXIT`, `LONG EXIT`, `NEW SHORTS` on Long; `NEW LONG EXPANSION`, `LONG EXIT`, `NEW LONGS`, `SHORT EXIT` on Short).
4. `EARLY BULL` + `card7.activeRegime == "SHORT TRAP"` + `card8.consensusState == "SHORT TRAP"` verifying no `SQUEEZE_RISK`, `CLEAN EARLY BULL` pass, and `A+ LONG` pass—contrasted with `LATE-STAGE BULL` still emitting `SQUEEZE_RISK`.
5. `evaluateCleanEarlyBear` rejecting Gate 1 when `confirmedBearSubStage == BearSubStage.ESTABLISHED_BEAR` even if raw `crowdingRiskScore < 40`.
