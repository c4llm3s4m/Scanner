---
name: compose-expressive-terminal-ui
description: UI and visual design standards for PerpRadarScanner using Jetpack Compose Material 3 1.5.0 Expressive, dark trading terminal color tokens, tabular numerals (tnum), native Canvas candlestick charts, and tablet-first layouts. Use when creating or modifying UI screens, components, charts, or theme files.
---

# Compose Expressive Terminal UI

## 1. Dark Trading Terminal Palette (`ui/theme/Color.kt` & `Theme.kt`)
Always use the centralized palette tokens in `PerpRadarDarkColorScheme`—never hardcode ad-hoc hex colors in UI components:
- **Surfaces & Borders:** `AppBackground` (`0xFF121316`), `DebugPanelBg` (`0xFF181A1F`), `CardBackground` (`0xFF22242A`), `ElevatedBorder` (`0xFF2E313A`).
- **Directional & Semantic Accents:** `GreenPositive` (`0xFF00C853`), `EmeraldBull` (`0xFF10B981`), `CoralNegative` (`0xFFFF5252`), `RedBear` (`0xFFEF4444`), `GoldNeutral` (`0xFFFFB300`), `AmberWarning` (`0xFFF59E0B`), `OrangeTrap` (`0xFFF97316`), `AccentBlue` (`0xFF3B82F6`), `CyanAbsorption` (`0xFF00E5FF`), `SkyExit` (`0xFF38BDF8`).
- **Text Hierarchy:** `LightText` (`0xFFF3F4F6`), `GrayText` (`0xFF9CA3AF`), `MutedText` (`0xFF6B7280`).

## 2. Tabular Numerals (`tnum`)
- Every numeric readout—prices, percentages, OI deltas, scores (`Struct`, `Tact`, `Inv`, `Crowd`, `Trade`), VALT thresholds, timestamps, countdowns, and filter counts—MUST merge `TabularStyle` (`fontFeatureSettings = "tnum"` from `ui/theme/Type.kt`):
  ```kotlin
  style = MaterialTheme.typography.bodyMedium.merge(TabularStyle)
  ```
- This prevents horizontal jitter during 1-second WebSocket price/delta ticks and countdown updates.

## 3. Material 3 `1.5.0` Expressive Components
- `PerpRadarScannerTheme` configures `motionScheme = MotionScheme.expressive()`.
- Prefer Expressive components and motion specs where appropriate:
  - Connected `ButtonGroup` + `ToggleButton` (`ButtonGroupDefaults.connectedLeadingButtonShapes()` / `connectedMiddleButtonShapes()` / `connectedTrailingButtonShapes()`, `ToggleButtonSize.ExtraSmall`) for timeframe selectors (`1m`..`1D`) and compact mode toggles (`Body Only` / `Full Candle`).
  - `SplitButtonLayout` (`SplitButtonDefaults.LeadingButton` / `TrailingButton`) for primary actions paired with menu options (e.g., Scan Now + Cadence selector).
  - `MaterialTheme.motionScheme.fastSpatialSpec()` for expressive spring transitions.
- Keep touch targets dense yet legible; wrap multi-control rows with `FlowRow` (`itemVerticalAlignment = Alignment.CenterVertically`) so badges and chips never clip on narrower viewports.

## 4. Native `Canvas` Candlestick Chart (`MinimalCandleChart.kt`)
- **Zero Extra Network Calls:** Render exclusively from `ScannerRowState.recentKlines` (up to 50 cached bars from `SymbolSession`) with the forming candle updated in-place from WebSocket ticks.
- **Pane Proportions & Visuals:**
  - `Surface(color = CardBackground, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, ElevatedBorder))` at ~`216.dp` height.
  - Top header shows timeframe/index/live badge, `Δ%`, `VolΔ%`, and `O / H / L / C` using `TabularStyle`.
  - Price pane occupies ~78% height, separated by a hairline `ElevatedBorder` divider from the ~22% volume strip below.
  - Use `rememberTextMeasurer()` with `TabularStyle` for right-aligned price axis labels (3 subtle horizontal gridlines) and live-price / crosshair pills.
  - Support tap and horizontal drag (`detectTapGestures` + `detectHorizontalDragGestures`) for candle inspection, clearing selection on drag end/cancel or re-tap.

## 5. Tablet & Adaptive Layout Priorities
- **Tablet-First Two-Pane Spotlights:** Use `BoxWithConstraints` (`maxWidth >= 600.dp`) to place Early Bull and Early Bear spotlight panels side-by-side (`Row` with `weight(1f)`), collapsing to a stacked `Column` on compact screens.
- **Sticky & Scrollable Table:** Keep `ScannerTableHeader` pinned as a `LazyColumn` `stickyHeader` synchronized with the rows' horizontal `ScrollState`, and wrap `FlowRow` badge containers inside table cells/spotlight headers so `A+ LONG` / `A+ SHORT` and warning pills never collide with symbol titles or prices.
- **Edge-to-Edge Insets:** Preserve `Scaffold(contentWindowInsets = WindowInsets.safeDrawing)` and proper sheet navigation-bar padding (`navigationBarsPadding()` / `imePadding()`).
