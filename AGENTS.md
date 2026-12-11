# PerpRadarScanner — Agent Instructions

## Tech Stack
- **Language & Build:** Kotlin `2.2.10`, JVM Toolchain 17, AGP `9.5.3`, Kotlin Serialization (`kotlinx-serialization-json`), Coroutines (`1.10.2`), OkHttp (`4.12.0`).
- **UI Framework:** Jetpack Compose (Compose BOM `2026.02.01`) with **Material 3 `1.5.0` Expressive** (`MotionScheme.expressive()`, `ButtonGroup`, `ToggleButton`, `SplitButtonLayout`).
- **SDK Targets:** `compileSdk = 37`, `minSdk = 28`, `targetSdk = 37`.

## Core Package Layout (`com.siam.perpradarscanner`)
- `data.model` — Immutable DTOs, `Timeframe` enum (`1m`, `5m`, `15m`, `30m`, `1h`, `4h`, `1D`), `SymbolSession`, card state models (`Card3SmpeState`, `Card6OiFlowRegimeState`, `Card7OrderFlowRegimeState`, `Card8FlowConsensusState`), `ValtVolatilityState`, `ScannerRowState`, `ScannerFilter`.
- `data.engine` — Deterministic telemetry engines (`SmpeEngine`, `ValtEngine`, `OiFlowRegimeEngine`, `OrderFlowWyckoffEngine`, `FlowConsensusEngine`, `UniverseResolver`) and `ScannerEvaluator` (stage hysteresis, warning flags, `CLEAN` checklists, `A+` evaluators).
- `data.rule` — Typed, declarative rule definitions and `TelemetryField` evaluators cleanly binding rule predicates to immutable row/card telemetry without reflection or ad-hoc duplication.
- `data.network` — `BinanceFuturesClient`, `BinanceRateLimiter`, and `BinanceMarkPriceWsClient` (combined 1s `!markPrice@arr@1s` + `!miniTicker@arr` WebSocket stream).
- `data.pref` & `data.alert` — `ScannerPreferences`, `SignalAlertNotifier`, `DiagnosticReportFormatter`.
- `service` — `ScannerForegroundService` for optional background scanning.
- `ui` — `ui.theme` (dark trading terminal palette & `TabularStyle`), `ui.screens` (`ScannerScreen`), `ui.viewmodel` (`ScannerViewModel`), and `ui.components` (tables, spotlights, expressive controls, `MinimalCandleChart`, detail/selector sheets).

## Deterministic Core Guardrails
1. **Tier Hierarchy Invariant (`A+ ⊆ CLEAN`)**:
   - Every setup passing `evaluateAPlusLongSignal` MUST also pass `evaluateCleanEarlyBull`.
   - Every setup passing `evaluateAPlusShortSignal` MUST also pass `evaluateCleanEarlyBear`.
   - Never allow flow regimes or early-stage trap classifications (e.g., `SHORT TRAP` in `EARLY BULL`, `LONG TRAP` in `EARLY BEAR`) to pass `A+` while failing the parent `CLEAN` tier.
2. **Hysteresis Integrity**:
   - Stage changes and bear sub-stage transitions (`EARLY_BEAR` vs `ESTABLISHED_BEAR`) are governed by `StageHysteresisTracker` (`pendingCount >= 2`).
   - Evaluators such as `evaluateCleanEarlyBear` and `evaluateAPlusShortSignal` MUST consume `confirmedStage` and `confirmedBearSubStage`—never infer `EARLY_BEAR` directly from raw `crowdingRiskScore`.
3. **Hard Bot Risk Limits**:
   - Any execution/sizing/bot configuration MUST enforce `MAX_LEVERAGE = 5` and **isolated margin only** (never cross margin).
   - Never bypass VALT dead-market checks, `isLeveragedStandoff`, trap flags, or `latestRawMovePct` extension limits.
4. **No REST Bloat**:
   - Do NOT introduce extra REST polling or per-symbol history fetches when data is already cached in `SymbolSession` (e.g., `MinimalCandleChart` reuses the cached 50 `klines`).
   - Respect `BinanceRateLimiter` weight budgets. Live prices and `TF Δ%` update in-place via the 1s combined WebSocket stream without triggering full table re-sorts on every tick.

## Mandatory Verification Workflow
For every code change, complete all three steps in order before finishing:
1. **Static Inspection:** Run `studio_analyze_file` on every modified/created Kotlin file and resolve all errors.
2. **Unit Tests:** Run `:app:testDebugUnitTest` via `studio_gradle_build` and ensure 100% pass rate (0 failures, 0 skipped regressions).
3. **Device Install / Build:** Run `:app:installDebug` via `studio_gradle_build` (and if no device/emulator is connected, verify `:app:assembleDebug` and report the device status explicitly).
