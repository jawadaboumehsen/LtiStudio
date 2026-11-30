- to memorize donk breake the project arch and moduarization, and system desgin

## Architecture: core:designsystem vs core:ui

Add to `core:designsystem` when:
- Defining theme tokens (colors, alpha, typography, dimensions, motion)
- Creating branded variants of Material 3 components
- Adding app-wide icons (`AppIcons.kt`)
- Building stateless, reusable UI primitives and glass layout scaffolding
- Something every feature might need

Examples:
- Glass color scheme and design tokens (`Color.kt`, `Alpha.kt`, `Dimens.kt`, `Motion.kt`, `Type.kt`, `GlassMaterialStyles.kt`)
- Base glass surfaces and containers (`GlassSurface.kt`, `GlassCard.kt`, `GlassPanel.kt`)
- Interactive glass controls (`GlassButton.kt`, `GlassTextField.kt`, `GlassSlider.kt`, `GlassToggle.kt`)
- Layout scaffolding (`GlassLayout.kt`, `GlassTopBar.kt`, `GlassStatusBar.kt`, `GlassBottomSheet.kt`)
- Progress & timeline visualization (`GlassStepper.kt`, `GlassProgressBar.kt`)
- Developer tools (`GlassPerformanceMonitor.kt`)

Add to `core:ui` when:
- Building complex widgets that combine multiple components
- Creating stateful composables with ViewModels
- Adding utility functions for navigation, effects, lifecycle
- Platform-specific UI utilities (share, file pickers)

Examples:
- Code editor and file tree components (`GlassCodeEditor.kt`, `GlassFileTree.kt`)
- Chat input and message bubbles (`GlassChatInput.kt`, `GlassMessageBubble.kt`)
- Scrollable tab rows and small chips (`GlassScrollableTabRow.kt`, `GlassSmallChip.kt`)

## Design System Architecture & Centralized Tokens

> [!IMPORTANT]
> The design system is mid-consolidation to one source of truth per concern (color, layers,
> effects, components) — see `specs/006-design-system-consolidation/`. The token/component names
> documented below are the pre-consolidation state and are being replaced; check that spec before
> treating this section as current. For recomposition/allocation performance rules (not
> correctness), see `rules/jetpackcomposerule.md`. If you're adding a `GlassStyles` role,
> migrating a component off `GlassEffects.*` onto `Modifier.glass`, or touching the real
> production shell chrome (`IdeTopAppBar`/`IdeStatusBar`/`IdePipelineRail`/`IdeNavigatorPanel`/
> `Modifier.ideCardSurface`), read `rules/glass-context.md` first.

LtiRom Studio uses a professional IDE design built around a centralized token system in `core/designsystem/src/commonMain/kotlin/org/ide/lti/core/designsystem/theme/`.

### 1. Color System (`Color.kt`)

All colors are anchored to a brand seed color and dynamic Material 3 color generation:
- `LtiSeedColor` = `#38BDF8` (Light Sky Blue, matches `BrandColors.LogoGradientEnd`)
- `DarkGlassColorScheme` / `LightGlassColorScheme`: dynamically generated via `dynamicGlassColorScheme()` and `com.materialkolor.dynamicColorScheme()`.

**`GlassColorScheme` Tokens:**
```kotlin
@Immutable
data class GlassColorScheme(
    val glassSurface: Color,
    val glassSurfaceElevated: Color,
    val canvasSurface: Color,
    val glassTint: Color,
    val glassTintSecondary: Color,
    val glassBorder: Color,
    val glassBorderHighlight: Color,
    val onGlass: Color,
    val onGlassSecondary: Color,
    val onGlassMuted: Color,
    val glassHighlight: Color,
    val glassShadow: Color,
    val glassAccent: Color,
    val focusRing: Color,
    val syntax: SyntaxColorScheme,
)
```

**`SyntaxColorScheme` Tokens:**
```kotlin
@Immutable
data class SyntaxColorScheme(
    val keyword: Color,
    val function: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val type: Color,
    val annotation: Color,
    val plain: Color,
)
```

**Key Color Tokens & Helpers:**
- `syntax`: Dynamic theme-aware syntax palette derived via `com.materialkolor` HCT color science with verified WCAG AA contrast against `canvasSurface`.
- `canvasSurface`: Dedicated flat, fully-opaque background token for the editor/terminal content area, distinct from translucent glass chrome.
- `focusRing`: Dedicated WCAG focus ring token derived from `colorScheme.primary` at full (1.0f) opacity.
- `onGlass` / `onGlassSecondary` / `onGlassMuted`: Text and icon colors guaranteeing WCAG contrast against `glassSurface`.
- Specialized token objects:
  - `WindowControlColors.CloseHover`: Native window close button hover color (`#E81123`).
  - `BrandColors.LogoGradientEnd`: Brand logo sky-blue gradient stop (`#38BDF8`).
  - `PerformanceMonitorColors`: `Good` (`#4EC9B0`), `Warning` (`#D7BA7D`), `Degraded` (`#CE9178`), `Bad` (`#F48771`).
  - `ToggleColors`: `ActiveLight` (`#34C759`), `ActiveDark` (`#30D158`).
  - `PreviewSampleColors`: `Blue`, `Purple`, `Orange`, `Green`.
  - `GlassLayoutColors.PanelShadow`: Panel shadow color token (`#26000000`).

### 2. Alpha & Opacity Tokens (`Alpha.kt`)

All opacity values are centralized in `AlphaTokens` (no raw float literals in UI code):
- `AlphaTokens.UltraFaint` (0.03f), `Faint` (0.05f), `Subtle` (0.10f), `Glow` (0.15f), `Hover` (0.20f)
- `AlphaTokens.Faded` (0.25f), `Muted` / `Scrim` (0.30f), `Ambient` (0.35f), `Medium` / `Disabled` (0.40f)
- `AlphaTokens.Soft` (0.45f), `Half` / `Border` / `Elevated` (0.50f), `Strong` (0.55f), `Prominent` (0.60f), `IconTint` (0.75f)

### 3. Dimension Tokens (`Dimens.kt`)

All layout metrics are centralized in `Dimens.kt`:
- `Spacing`: `None` (0dp), `Hairline` (1dp), `ExtraExtraSmall` (2dp), `ExtraSmall` (4dp), `Five` (5dp), `Compact` (6dp), `Small` (8dp), `MediumSmall` (10dp), `SmallMedium` (12dp), `Fourteen` (14dp), `Medium` (16dp), `Large` (20dp), `ExtraLarge` (24dp), `ExtraExtraLarge` (32dp), `DialogPadding` (24dp), `PanelPadding` (8dp), `TabHorizontal` (20dp).
- `CornerRadius`: `None` (0dp), `ExtraSmall` (4dp), `Compact` (6dp), `Small` (6dp), `MediumSmall` (8dp), `Medium` (12dp), `ExtraLarge` (28dp), `Pill` (50dp), `Card` (16dp), `Dialog` (16dp), `Panel` (12dp).
- `ComponentSize`: `TopBarHeight` (44dp), `StatusBarHeight` (22dp), `StatusBarHeightAlt` (24dp), `BottomTabsHeight` (64dp), `BottomTabItemHeight` (56dp), `ButtonMinWidth` (64dp), `ButtonMinHeight` (40dp), `IconButtonSize` (40dp), `TopBarButtonSize` (28dp), `SidePanelRailButtonSize` (36dp), `LogoBadgeSize` (28dp), `SearchCapsuleHeight` (28dp), `SearchCapsuleMinWidth` (160dp), `SearchCapsuleMaxWidth` (280dp), `SegmentedToggleHeight` (28dp), `SegmentedButtonSize` (24dp), `TopBarDividerHeight` (18dp), `WindowControlWidth` (36dp), `WindowControlHeight` (28dp), `PanelHeaderAction` (24dp), `PanelHeaderActionTouchTarget` (32dp), `TabBarHeight` (36dp), `TabItemHeight` (32dp), `OtpBoxSize` (48dp), `ToggleTrackWidth` (64dp), `ToggleTrackHeight` (28dp), `ToggleThumbWidth` (40dp), `ToggleThumbHeight` (24dp), `ToggleDragWidth` (20dp), `SliderTrackHeight` (6dp), `SliderThumbWidth` (40dp), `SliderThumbHeight` (24dp), `DragHandleWidth` (32dp), `DragHandleHeight` (4dp), `ProgressBarHeight` (4dp), `PerformanceMonitorWidth` (220dp), `MinPanelWidth` (180dp), `MaxPanelWidth` (600dp), `MinPanelHeight` (100dp), `MaxPanelHeight` (600dp), `ToggleButtonTopPadding` (48dp), `ToggleButtonEndPadding` (8dp), `ToggleButtonSpacing` (4dp), `DividerWidth` (8dp), `SetupSidebarWidth` (240dp), `ActionCardHeight` (120dp), `EmptyStateBadgeSize` (56dp), `SpinnerSize` (28dp), `ShortcutHelpWidth` (320dp), `StatusDotSize` (8dp), `ScrollEdgeFadeHeight` (24dp).
- `StrokeWidth`: `Hairline` (0.5dp), `Standard` (1dp), `Focused` (2dp), `Active` (3dp).
- `IconSize`: `Indicator` (6dp), `Small` (12dp), `WindowControl` (13dp), `Search` (14dp), `Segmented` (15dp), `Medium` (16dp), `SidePanelRail` (18dp), `PanelHeaderAction` (18dp), `Large` (24dp), `ExtraLarge` (28dp), `ActionCard` (32dp), `Avatar` (80dp).
- `Elevation`: `None` (0dp), `Raised` (4dp), `Panel` (8dp).

### 4. Motion & Animation Tokens (`Motion.kt`)

All animation durations, physics, and easing curves are centralized in `Motion.kt`:
- `MotionDuration`: `Fast` (150ms), `Moderate` (200ms), `Standard` (300ms).
- `MotionSpring`: `StiffnessInteractive` (300f), `DampingRatioMediumBouncy` (0.5f), `DampingRatioNoBouncy` (1.0f).
- `MotionEasing`: `Standard` (`CubicBezierEasing(0.4f, 0.0f, 0.2f, 1.0f)`), `EmphasizedDecelerate` (`CubicBezierEasing(0.4f, 0.4f, 0.17f, 0.9f)`).
- `MotionThreshold`: `Fine` (0.001f), `Offset` (0.5f).

### 5. Typography (`Type.kt`)

- `appTypography()`: Material 3 `Typography` configured with the unified Outfit font family across multiple weights (Black, Bold, SemiBold, Medium, Normal, Light, Thin, ExtraLight, ExtraBold).

### 6. Theme Setup (`Theme.kt`)

The unified entry point for styling is `LtiTheme`:
```kotlin
@Composable
fun LtiTheme(
    modifier: Modifier = Modifier,
    appTheme: AppTheme = AppTheme.Blue,      // Light, Dark, Blue
    effectsEnabled: Boolean? = null,         // null = inherit from GlassSceneHost
    reducedMotion: Boolean? = null,          // null = inherit
    content: @Composable () -> Unit,
)
```

- `LtiTheme` reuses the Haze state from an enclosing `GlassSceneHost` (`LocalHazeState`) and only
  creates its own when there is none, so nested themes (e.g. a screen re-wrapping `LtiTheme`) keep
  sampling the same scene.
- Effects and reduced motion are monotonic: an enclosing "off" can never be switched back on by a
  nested theme or host.
- `GlassTheme` accessors: `appTheme`, `isDark`, `hazeState`, `localContentHazeState`,
  `effectsEnabled`, `reducedMotionPolicy` (`GlassReducedMotionPolicy.System` / `Reduced`),
  `syntaxColors`, `diagnosticColors`, `shapes`, `typography`. Colors come from
  `MaterialTheme.colorScheme` (`colorSchemeFor(appTheme)`).

### 7. Design System Guardrails & Detekt Enforcement

To prevent design system drift and ensure strict token adherence, two automated enforcement layers are active:

1. **Gradle Guardrail Task (`verifyDesignSystemGuardrails`):**
   - Run via: `./gradlew verifyDesignSystemGuardrails`
   - Scans UI code outside `theme/` for raw `Color(0x...)` and `alpha = 0.x` literals.
   - Scans UI code outside `theme/` for raw `.dp` / `Dp(...)` dimension literals.
   - Verifies that `feature/*`, `lti-shared`, `lti-desktop`, and `catalog` do not import a raw Material3
     component that has a Glass equivalent (e.g. `material3.Button`, `TextField`, `Switch`, `Slider`,
     `Card`, `IconButton`, `AlertDialog`, `NavigationBar`/`NavigationRail`, `Tab`/`TabRow`,
     `ModalBottomSheet`) — use the corresponding `Glass*` component from `core:designsystem`/`core:ui`
     instead. Primitives with no styled container of their own (`Text`, `Icon`, `MaterialTheme`) are
     not restricted.

2. **Custom Detekt Rule Set (`:detekt-rules`):**
   - Configured in `config/detekt/detekt.yml` under `lti-design-system:`.
   - Rules: `NoRawColorLiteral`, `NoRawAlphaLiteral`, `NoRawDimensionLiteral`, `NoRawMotionLiteral`,
     `NoUnprotectedTextClip`, `NoWeightInScrollableContainer`.

Busy spinners are `GlassSpinner` (8 steps a second), never `CircularProgressIndicator` (guardrail): a spinner animating at the display rate redraws the whole glass window every frame, 159% of a core against 23% during a real build.

## Haze Glass System

All glass (blur, refraction, tint) is rendered by the vendored **Haze** library
under `core/designsystem/haze/`: `:core:designsystem:haze:core`,
`:core:designsystem:haze:utils`, `:core:designsystem:haze:blur`,
`:core:designsystem:haze:glass`, `:core:designsystem:haze:blur-material3`,
`:core:designsystem:haze:glass-material3`, and `:core:designsystem:haze:materials`.
These remain separate libraries; the `haze/` container has no implementation or aggregate
dependency. Haze libraries depend only on each other and external libraries, never on
design-system components or application modules. Packages remain `dev.chrisbanes.haze.*`.
Application component guardrails scan `core/designsystem/src`, excluding vendored Haze.
Vendored from upstream Haze `2.1.0` (`ca21ff2060e52e1882afdb94f9b055f7fc834bd9`, Shatterproof Glass).

The old `:backdrop` module (`drawBackdrop`, `LayerBackdrop`, `BackdropEffectScope`) is
gone - do not reintroduce it.

### How a frame is wired

```
GlassSceneHost(effectsEnabled)          // owns the scene HazeState + effects policy (per window)
└─ LtiTheme(appTheme, ...)              // reuses that HazeState; provides GlassTheme.*
   ├─ GlassBackdrop()                   // Canvas + Modifier.hazeSource(GlassTheme.hazeState)
   └─ screens                           // chrome/cards use Modifier.glassSurface(...)
```

Real root: `lti-shared/.../LtiSharedApp.kt`.

1. **Source - `GlassBackdrop()`** (`component/layout/GlassBackdrop.kt`): the per-theme aura canvas,
   registered with `Modifier.hazeSource(GlassTheme.hazeState)`. Place it **once**, behind all
   content, at the app root.
2. **Scene - `GlassSceneHost`** (`theme/GlassSceneHost.kt`): provides the wallpaper `HazeState`
   (`LocalHazeState`), a separate `LocalContentHazeState` for floating controls over scrolling
   content, and the resolved `effectsEnabled`.
3. **Consumers - `Modifier.glassSurface(role, shape, ...)`** (`component/layout/IdeShellSurface.kt`):
   the one modifier every glass surface goes through.
   - Effects on: `Modifier.hazeGlass(input = sceneHazeInput(hazeState), style = ...)` with the style
     from `GlassMaterialStyles.baseStyle(theme, ...)` (`clearStyle` for `FloatingControl`). The glass
     colours come from `GlassMaterialStyles` for the current `AppTheme`; the `surfaceColor` argument
     is **not** used on this path.
   - Effects off: a plain opaque `Modifier.background(surfaceColor)` fallback.
   - `GlassRole`: `Shell` (top bar, navigator, rail, status bar), `TextCard` (cards/panels with
     text), `FloatingControl` (chips, sliders, toggles - Clear optics).
   - `Modifier.ideShellSurface(...)` is `glassSurface(role = GlassRole.Shell, ...)`.
4. **Source selection - `sceneHazeInput()`** (`theme/ControlSourceKey.kt`): consumers sample
   `HazeSourceSelection.Behind`, excluding sources tagged with a `ControlSourceKey` (e.g. a toggle's
   own thumb). `toggleThumbSelection(key)` lets one control see its own source.

### Rules

- Never call `hazeGlass`/`hazeSource` from feature code - use `glassSurface` / `ideShellSurface` or
  a `Glass*` component.
- Glass applies to every `AppTheme`; optics are not branched per theme (only the style colours).
- Keep long-form content on readable surfaces; glass belongs on chrome and controls.
- Chromatic aberration, if ever used, stays modest (Haze guidance 0.1-0.25).

### Verification

- `GlassChromeDiagnosticScreenshotTest` (`core/designsystem/src/desktopTest`):
  `testNavigatorPanelOnBlueInIdeAppFrameShowsGlassOptics` asserts real optics (light passes through
  vs a flat background; blur reduces stripe-edge contrast), plus compared golden images.
- `feature/setup` `SetupThemeScreenshotTest`: compared golden `setup_screen_blue_effects_on.png`.

## Core Glass Components (`core:designsystem/component`)

All glass components render through `Modifier.glassSurface` (Haze, see above) and integrate with `GlassTheme`. Shapes are Haze shapes from `GlassShapes` (`HazePanel`, `HazeCard`, `HazeFlat`, ...).

### 1. `GlassSurface.kt`

Base glass surface component: a container drawn with `Modifier.glassSurface`.
- Parameters: `modifier`, `shape` (default `GlassShapes.HazePanel`), `surfaceColor`, `tint`, `captureBacking`, `borderColor`, `borderWidth`, `content`.

```kotlin
GlassSurface(modifier = Modifier.size(ComponentSize.ActionCardHeight)) {
    Text("Base surface", color = MaterialTheme.colorScheme.onSurface)
}
```

### 2. `GlassCard.kt`

Container card with rounded corners and content padding.
- Default shape: `GlassShapes.HazeCard`.
- Parameters: `modifier`, `shape`, `surfaceColor`, `tint`, `captureBacking`, `contentPadding`, `content`.

```kotlin
GlassCard(
    modifier = Modifier.fillMaxWidth(),
    contentPadding = Spacing.Medium,
) {
    Column {
        Text("Card Title", style = MaterialTheme.typography.titleMedium, color = GlassTheme.colors.onGlass)
        Text("Card body text", style = MaterialTheme.typography.bodyMedium, color = GlassTheme.colors.onGlassSecondary)
    }
}
```

### 3. `GlassPanel.kt`

Panel component optimized for IDE tool windows, explorer trees, and sidebars.
- Default shape: `GlassShapes.HazePanel`.
- Companion composables:
  - `GlassPanelHeader(title, modifier, icon, actions)`: Standardized header row with title and action buttons.
  - `GlassPanelHeaderAction(icon, contentDescription, onClick)`: Compact header action button.
  - `GlassPanelContainer(modifier, header, content)`: Vertical container layout combining header and panel body.

```kotlin
GlassPanel(
    width = 280.dp,
    contentPadding = Spacing.PanelPadding,
) {
    GlassPanelContainer(
        header = {
            GlassPanelHeader(
                title = "EXPLORER",
                actions = {
                    GlassPanelHeaderAction(
                        icon = AppIcons.SettingsOutlined,
                        contentDescription = "Settings",
                        onClick = { }
                    )
                }
            )
        }
    ) {
        FileTreeContent()
    }
}
```

### 4. `GlassLayout.kt` & `GlassSidePanelRail`

Two-glass-surface IDE architecture (chrome "picture frame" surface wrapping an inner content surface):

```
┌────────────────────────────────────────────────────────┐
│ topBar() - GlassTopBar (40dp fixed, Surface 1 Chrome)  │
├────┬──────────────────────────────────────────────┬────┤
│ ▣  │  Explorer │   Editor   │  AI Assistant       │ ✦  │
│rail│  (left)   ├────────────┤     (right)         │rail│
│(1) │           │  Terminal  │                     │(1) │
│    │           │  (bottom)  │                     │    │
│    │  (Surface 2 Content Glass Surface, own bg)   │    │
├────┴──────────────────────────────────────────────┴────┤
│ statusBar() - GlassStatusBar (22dp, Surface 1 Chrome)  │
└────────────────────────────────────────────────────────┘
```

- **Surface 1 (Chrome):** Outer `GlassSurface` containing `topBar`, `leftRail`, `rightRail`, and `statusBar` as one glass surface for uniform chrome luma.
- **Surface 2 (Content):** Inner `GlassSurface` with `surfaceColor = glassColors.canvasSurface` and `tint = Color.Transparent`, containing `leftPanel`, `mainContent`, `bottomPanel`, and `rightPanel`.
- **`GlassSidePanelRail`**: Standalone vertical icon strip for side panel tool windows with inner hairline divider.
- **`GlassSidePanelTabs`**: Convenience wrapper delegating to `GlassSidePanelRail` and hosting the active tab content.
- State controller: `LtiLayoutState` (`rememberLtiLayoutState()`).
  - Controls panel visibility: `showLeft`, `showRight`, `showBottom`.
  - Controls panel weights: `leftWeight`, `rightWeight`, `bottomWeight`.
  - Methods: `toggleLeft()`, `toggleRight()`, `toggleBottom()`, `setLeftPanelVisible()`, `setRightPanelVisible()`, `setBottomPanelVisible()`.
- Composable parameters: `state`, `modifier`, `leftRail`, `leftPanel`, `mainContent`, `bottomPanel`, `rightPanel`, `rightRail`, `topBar`, `statusBar`, `showToggleButtons`, `appearance`.

### 5. `GlassTopBar.kt` & `GlassStatusBar.kt`

- **`GlassTopBar.kt`**:
  - 40dp height top bar with app logo gradient (`BrandColors.LogoGradientEnd`), layout panel toggle icons, search bar slot, notification/settings triggers, and desktop window controls (minimize, maximize/restore, close with `#E81123` hover).
  - Supports `drawOwnChrome: Boolean = true` (when `false`, transparently delegates background, shape, and borders to parent `GlassLayout` frame).
  - Uses `LocalWindowControlActions` to trigger platform window actions.
- **`GlassStatusBar.kt`**:
  - 22dp height bottom bar displaying Git branch, file status, cursor position (line/column), indentation, encoding, and line endings (`LineEnding.LF`, `CRLF`, `CR`).
  - Supports `drawOwnChrome: Boolean = true` (when `false`, delegates styling to parent `GlassLayout` frame).
  - State controller: `GlassStatusBarState` (`rememberGlassStatusBarState()`).

## Interactive Components (`core:designsystem/component`)

### 1. `GlassButton.kt`

Interactive buttons with fluid press lighting (`InteractiveHighlight`), Haze glass surfaces, and disabled state handling.
- Variants (`GlassButtonVariant`):
  - `GlassButtonVariant.Primary`: Accent tint fill, elevated surface.
  - `GlassButtonVariant.Secondary`: Secondary surface tint fill.
  - `GlassButtonVariant.Standard`: Standard glass surface with subtle tint.
  - `GlassButtonVariant.Text`: Transparent background without glass overhead.
- Composables:
  - `GlassButton(onClick, modifier, enabled, shape, variant, ...)`
  - `GlassPrimaryButton(onClick, modifier, enabled, content)`
  - `GlassTextButton(onClick, modifier, enabled, content)`
  - `GlassIconButton(onClick, modifier, size, shape, checked, selected, enabled, content)`
  - `GlassIconToggleButton(selected, onSelectedChange, modifier, size, shape, enabled, content)`

```kotlin
// Primary button
GlassPrimaryButton(onClick = { doSave() }) {
    Text("Save Changes")
}

// Icon toggle button for toolbars
GlassIconToggleButton(
    selected = isMuted,
    onSelectedChange = { isMuted = it }
) {
    Icon(
        imageVector = if (isMuted) AppIcons.VolumeOff else AppIcons.VolumeUp,
        contentDescription = "Toggle Mute"
    )
}
```

### 2. `GlassDialog.kt`

Modal dialogs and loading indicators with Haze blur and scrim.
- Composables:
  - `GlassDialog(onDismissRequest, confirmButton, modifier, title, dismissButton, shape, properties, content)`
  - `GlassLoadingDialog(visibilityState: LoadingDialogState, modifier)` (`LoadingDialogState.Hidden` / `LoadingDialogState.Shown`)

```kotlin
var showDialog by remember { mutableStateOf(false) }

if (showDialog) {
    GlassDialog(
        onDismissRequest = { showDialog = false },
        title = "Confirm Action",
        confirmButton = {
            GlassPrimaryButton(onClick = { showDialog = false }) {
                Text("Confirm")
            }
        },
        dismissButton = {
            GlassTextButton(onClick = { showDialog = false }) {
                Text("Cancel")
            }
        }
    ) {
        Text("Are you sure you want to proceed?", color = GlassTheme.colors.onGlass)
    }
}
```

### 3. `GlassIcon.kt`

Standalone interactive glass icon container:
- `GlassIcon(onClick, modifier, isInteractive, tint, surfaceColor, icon)`

### 4. Glass modifiers

- `Modifier.glassSurface(role, shape, ...)` / `Modifier.ideShellSurface(...)` (`component/layout/IdeShellSurface.kt`): the only way to draw a glass surface - see **Haze Glass System**.
- `Modifier.glassOutlineBorder(color, width, shape)` (`component/primitives/GlassModifiers.kt`): hairline border drawn inset so it never spills outside capsules or rounded rectangles.

## Input & Navigation Components (`core:designsystem/component`)

### 1. `GlassTextField.kt`

Inputs with subtle glass blur, animated focus border transitions, and password/OTP specializations.
- Composables:
  - `GlassTextField(value, onValueChange, modifier, enabled, readOnly, textStyle, label, placeholder, helperText, errorText, leadingIcon, trailingIcon, ...)`
  - `GlassPasswordField(label, value, showPassword, showPasswordChange, onValueChange, modifier, readOnly, singleLine, hint, showPasswordTestTag, autoFocus, ...)`
  - `GlassOtpTextField(onOtpTextCorrectlyEntered, modifier, realOtp, otpCount)`

```kotlin
var username by remember { mutableStateOf("") }

GlassTextField(
    value = username,
    onValueChange = { username = it },
    label = "Username",
    placeholder = "Enter username",
    leadingIcon = {
        Icon(AppIcons.Person, contentDescription = null, tint = GlassTheme.colors.onGlassSecondary)
    }
)
```

### 2. `GlassSlider.kt`

- `GlassSlider(value, onValueChange, valueRange, visibilityThreshold, modifier)`: Drag-interpolated slider with velocity-squish thumb effect on a glass track.

### 3. `GlassToggle.kt`

- `GlassToggle(checked, onCheckedChange, modifier, state)`: Toggle switch with animated thumb offset and track highlighting (`GlassToggleState`, `rememberGlassToggleState`).

### 4. `GlassTabBar.kt` & `GlassBottomTabs.kt`

- `GlassTabBar(tabs, onTabSelected, modifier, selectedIndex)`: Horizontal tab bar with pill indicator and tab items (`GlassTab`).
- `GlassBottomTabs(...)`: Bottom navigation tabs with interactive spotlight positioning.

### 5. `GlassNavigation.kt`

- `GlassNavigationBar`, `GlassNavigationBarItem`: Material 3 glass bottom navigation bar.
- `GlassNavigationRail`, `GlassNavigationRailItem`: Material 3 glass vertical navigation rail.

### 6. `GlassStepper.kt` (`core:designsystem/component/progress`)

Liquid glass step-progress visualizer for multi-stage pipelines (Setup Doctor, ROM Build Pipeline, Workspace Provisioning).
- Orientation: `GlassStepperOrientation.Horizontal`, `GlassStepperOrientation.Vertical`.
- Statuses (`GlassStepStatus`):
  - `PENDING`: Waiting to run, muted outline, step number displayed.
  - `RUNNING`: Actively executing, accent outline, animated spinner indicator.
  - `SUCCESS`: Completed successfully, green accent, checkmark indicator.
  - `WARNING`: Completed with non-fatal warnings, amber status icon.
  - `FAILED`: Errored stage, red error indicator, retry action button (`onRetryStep`).
  - `SKIPPED`: Cache hit / bypassed, muted checkmark indicator.
  - `CANCELLED`: User or signal cancellation, muted stop badge.
  - `INTERRUPTED`: Daemon / connection dropped mid-execution, warning indicator.
  - `RESTORED`: Snapshot restored from previous session, cyan recovery badge.
- Model: `GlassStepInfo(id, shortTitle, status, statusLabel)`.
- Helpers: `GlassStepperDefaults.defaultStatusLabel(status)`.
- Composables:
  - `GlassStepper(steps, modifier, orientation, isBusy, onRetryStep, onStepClick)`

## Modal & Developer Utilities

### 1. `GlassBottomSheet.kt`

Bottom sheet modal with drag-to-dismiss gesture handling and spring physics.
- State controller: `GlassBottomSheetState` (`rememberGlassBottomSheetState()`)
  - State values (`GlassBottomSheetValue`): `Collapsed`, `Expanded`.
  - Methods: `expand()`, `collapse()`, `toggle()`.
- Composables:
  - `GlassBottomSheet(state, onDismissRequest, modifier, shape, scrimColor, dismissThreshold, content)`
  - `GlassBottomSheetScaffold(visible, onDismissRequest, modifier, title, headerContent, content)`
  - `GlassBottomSheetExample()`

```kotlin
var showSheet by remember { mutableStateOf(false) }

GlassBottomSheetScaffold(
    visible = showSheet,
    onDismissRequest = { showSheet = false },
    title = "Settings Sheet"
) {
    Column(Modifier.padding(Spacing.Medium)) {
        Text("Sheet Content", color = GlassTheme.colors.onGlass)
        Spacer(Modifier.height(Spacing.SmallMedium))
        GlassPrimaryButton(onClick = { showSheet = false }) {
            Text("Close")
        }
    }
}
```

### 2. `GlassPerformanceMonitor.kt`

Real-time developer overlay tracking glass rendering metrics and frame timing.
- Metrics data class (`GlassPerformanceMetrics`):
  - `fps`: Current frames per second
  - `avgFrameTimeMs`, `minFrameTimeMs`, `maxFrameTimeMs`: Frame render duration statistics
  - `droppedFrames`: Count of frames taking > 16.67ms (target: 60 FPS)
  - `shaderCacheSize`: Active compiled shader count
  - `activeBackdrops`: Number of active glass sources (field name predates the Haze migration)
  - `memoryUsageKB`: Estimated glass memory usage
  - `componentsRendered`: Number of glass elements
  - `performanceRating`: 3 (Excellent: 55+ FPS, <= 18ms), 2 (Good: 45+ FPS, <= 25ms), 1 (Fair: 30+ FPS, <= 35ms), 0 (Poor: < 30 FPS or > 35ms)
  - `performanceColor`: maps to `PerformanceMonitorColors.Good`, `Degraded`, `Warning`, or `Bad`.
- Performance collector: `GlassPerformanceCollector` (`recordFrame(ms)`, `computeMetrics(...)`, `reset()`).
- Overlay composables:
  - `GlassPerformanceMonitor(visible, modifier, position, collector)`
  - `MonitorPosition`: `TopStart`, `TopEnd`, `BottomStart`, `BottomEnd`.
  - `GlassPerformanceMonitorExample()`

```kotlin
var showMonitor by remember { mutableStateOf(true) }

Box(Modifier.fillMaxSize()) {
    AppContent()

    // Real-time overlay in debug / profiling builds
    GlassPerformanceMonitor(
        visible = showMonitor,
        position = MonitorPosition.TopEnd
    )
}
```

## Accessibility & Reduced Motion

### WCAG Focus Ring Token (`focusRing`)

- `focusRing: Color` is a dedicated field on `GlassColorScheme` (`core/designsystem/src/commonMain/kotlin/org/ide/lti/core/designsystem/theme/Color.kt`).
- Derived from `colorScheme.primary` at full 1.0f opacity.
- Meets WCAG 2.x AA non-text contrast requirements (>= 3.0:1) against `glassSurface` in both dark and light modes.

### Reduced Motion Support (`GlassTheme.reducedMotionPolicy`)

- Read `GlassTheme.reducedMotionPolicy == GlassReducedMotionPolicy.Reduced` (Haze's policy enum).
- Set it with `LtiTheme(reducedMotion = true)` (the app passes the persisted `AppSettingsState.reducedMotion`).
- When reduced: snap transitions (`snap()`), replace spinners with static text, and stop decorative infinite animations.

## Testing & Verification Infrastructure

### Automated Contrast Verification (`GlassContrastTest.kt`)

The repo contains an automated WCAG 2.x mathematical contrast regression test located at:
`core/designsystem/src/commonTest/kotlin/org/ide/lti/core/designsystem/theme/GlassContrastTest.kt`

Run via:
```bash
./gradlew :core:designsystem:test
```

**Verified Contrast Ratios against `glassSurface`:**
- **`DarkGlassColorScheme`:**
  - `onGlass` vs `glassSurface`: **14.37:1** (WCAG AA requirement: >= 4.5:1) — PASS
  - `onGlassSecondary` vs `glassSurface`: **10.85:1** (WCAG AA requirement: >= 4.5:1) — PASS
  - `onGlassMuted` vs `glassSurface`: **5.88:1** (WCAG AA requirement: >= 3.0:1) — PASS
  - `glassAccent` vs `glassSurface`: **10.87:1** (WCAG AA requirement: >= 3.0:1) — PASS
  - `focusRing` vs `glassSurface`: **10.87:1** (WCAG AA requirement: >= 3.0:1) — PASS
- **`LightGlassColorScheme`:**
  - `onGlass` vs `glassSurface`: **16.35:1** (WCAG AA requirement: >= 4.5:1) — PASS
  - `onGlassSecondary` vs `glassSurface`: **8.86:1** (WCAG AA requirement: >= 4.5:1) — PASS
  - `onGlassMuted` vs `glassSurface`: **4.27:1** (WCAG AA requirement: >= 3.0:1) — PASS
  - `glassAccent` vs `glassSurface`: **6.15:1** (WCAG AA requirement: >= 3.0:1) — PASS
  - `focusRing` vs `glassSurface`: **6.15:1** (WCAG AA requirement: >= 3.0:1) — PASS

> [!NOTE]
> `GlassContrastTest` is a focused mathematical test validating relative luminance and contrast formulas on color tokens. It is not a full UI rendering test suite.

## Real Integration Example (`WorkspaceScreen.kt`)

The production IDE workspace is wired together in `feature/workspace/src/commonMain/kotlin/org/ide/lti/feature/workspace/WorkspaceScreen.kt`:

```kotlin
@Composable
fun WorkspaceScreen(
    modifier: Modifier = Modifier,
) {
    val ltiLayoutState = rememberLtiLayoutState()

    GlassLayout(
        state = ltiLayoutState,
        modifier = modifier,
        leftPanel = { ExplorerPanel() },
        mainContent = { EditorPanel() },
        bottomPanel = { TerminalPanel() },
        rightPanel = { AIAssistantPanel() },
    )
}
```

And initialized at the app root in `lti-shared/src/commonMain/kotlin/org/ide/lti/shared/LtiSharedApp.kt` (simplified):

```kotlin
GlassSceneHost(effectsEnabled = appSettingsState.effectsEnabled) {
    LtiTheme(
        appTheme = AppTheme.fromId(appSettingsState.theme),
        effectsEnabled = appSettingsState.effectsEnabled,
        reducedMotion = appSettingsState.reducedMotion,
    ) {
        Box(Modifier.fillMaxSize()) {
            GlassBackdrop()                     // the single Haze source for the whole window
            RootNavGraph(navHostController = navController, startDestination = SETUP_ROUTE)
        }
    }
}
```

## Verified Component Matrix

| Component | File | Location | Interactive | Key Feature |
|-----------|------|----------|-------------|-------------|
| `GlassSurface` | `GlassSurface.kt` | `core:designsystem` | No | Base Haze glass surface container |
| `GlassCard` | `GlassCard.kt` | `core:designsystem` | No | Rounded container with standard card padding |
| `GlassPanel` | `GlassPanel.kt` | `core:designsystem` | No | Tool window / sidebar panel container & header |
| `GlassLayout` | `GlassLayout.kt` | `core:designsystem` | Yes | 4-panel resizable IDE workspace with drag dividers |
| `GlassTopBar` | `GlassTopBar.kt` | `core:designsystem` | Yes | Top bar (40dp) with window controls & actions |
| `GlassStatusBar` | `GlassStatusBar.kt` | `core:designsystem` | No | Status bar (22dp) with cursor and branch metrics |
| `GlassButton` | `GlassButton.kt` | `core:designsystem` | Yes | Interactive highlight, 4 style variants |
| `GlassPrimaryButton` | `GlassButton.kt` | `core:designsystem` | Yes | Elevated accent-filled primary action |
| `GlassTextButton` | `GlassButton.kt` | `core:designsystem` | Yes | Transparent background text action |
| `GlassIconButton` | `GlassButton.kt` | `core:designsystem` | Yes | Compact circular toolbar icon button |
| `GlassIconToggleButton` | `GlassButton.kt` | `core:designsystem` | Yes | Toggle state toolbar icon button |
| `GlassDialog` | `GlassDialog.kt` | `core:designsystem` | Yes | Frosted modal dialog with scrim |
| `GlassLoadingDialog` | `GlassDialog.kt` | `core:designsystem` | No | Centered modal circular progress indicator |
| `GlassTextField` | `GlassTextField.kt` | `core:designsystem` | Yes | Text input with animated focus/error border |
| `GlassPasswordField` | `GlassTextField.kt` | `core:designsystem` | Yes | Password input with visibility toggle icon |
| `GlassOtpTextField` | `GlassTextField.kt` | `core:designsystem` | Yes | Multi-box OTP verification input |
| `GlassIcon` | `GlassIcon.kt` | `core:designsystem` | Yes | Standalone interactive glass icon container |
| `GlassSlider` | `GlassSlider.kt` | `core:designsystem` | Yes | Velocity-squish drag thumb on glass track |
| `GlassToggle` | `GlassToggle.kt` | `core:designsystem` | Yes | Animated glass toggle switch |
| `GlassTabBar` | `GlassTabBar.kt` | `core:designsystem` | Yes | Horizontal tab bar with pill indicators |
| `GlassBottomTabs` | `GlassBottomTabs.kt` | `core:designsystem` | Yes | Bottom navigation with tinted spotlight |
| `GlassNavigationRail` | `GlassNavigation.kt` | `core:designsystem` | Yes | Vertical navigation rail for desktop |
| `GlassNavigationBar` | `GlassNavigation.kt` | `core:designsystem` | Yes | Bottom navigation bar for mobile/desktop |
| `GlassBottomSheet` | `GlassBottomSheet.kt` | `core:designsystem` | Yes | Drag-to-dismiss modal sheet with spring physics |
| `GlassPerformanceMonitor` | `GlassPerformanceMonitor.kt` | `core:designsystem` | Yes | Real-time FPS, frame time, & memory overlay |
| `GlassCodeEditor` | `GlassCodeEditor.kt` | `core:ui` | Yes | Syntax-highlighted glass code editor widget |
| `GlassFileTree` | `GlassFileTree.kt` | `core:ui` | Yes | Interactive workspace file explorer tree |
| `GlassChatInput` | `GlassChatInput.kt` | `core:ui` | Yes | AI assistant chat input with send action |
| `GlassMessageBubble` | `GlassMessageBubble.kt` | `core:ui` | No | Chat message bubble with role-based styling |
| `GlassScrollableTabRow` | `GlassScrollableTabRow.kt` | `core:ui` | Yes | Horizontally scrollable tab container |
| `GlassSmallChip` | `GlassSmallChip.kt` | `core:ui` | Yes | Compact metadata chip widget |

## Production Checklist

Before merging UI changes or releasing new features:

- [ ] **Pre-push rule gate**: `scripts/git-hooks/pre-push` runs `detekt`, `verifyDesignSystemGuardrails` and `checkArchitecture` and blocks the push on any failure. Any `run`/`build`/`clean` installs it (`./gradlew installGitHooks` sets `core.hooksPath`). Existing debt lives in `config/detekt/baseline/`; never regenerate a baseline to hide new findings.
- [ ] **Design-System Guardrails**: Run `./gradlew verifyDesignSystemGuardrails` to verify no raw color (`Color(0x...)`), alpha, dimension (`.dp`), or motion literals bypass `theme/`.
- [ ] **Detekt Static Analysis**: Run `./gradlew detekt` to verify all custom `:detekt-rules` (`lti-design-system`) pass with 0 violations.
- [ ] **WCAG Contrast Ratios**: Run `./gradlew :core:designsystem:test` to ensure `GlassContrastTest` passes all AA contrast thresholds (>= 4.5:1 text, >= 3.0:1 UI/muted/focus ring).
- [ ] **Focus Ring Visibility**: Verify that focused interactive elements use `GlassTheme.colors.focusRing` or `glassBorderHighlight` for clear keyboard focus indication.
- [ ] **Reduced Motion Support**: Verify that components check `GlassTheme.reducedMotionPolicy` to snap or simplify animations when reduced.
- [ ] **Single Haze Source**: `GlassBackdrop()` appears once at the app root; surfaces use `glassSurface`, never their own `hazeSource`/`hazeGlass`.
- [ ] **Performance Validation**: Enable `GlassPerformanceMonitor` in debug mode to verify target framerate (>= 55 FPS) and average frame time (< 18ms) during panel resizing and scrolling.
- [ ] **Manual Keyboard Navigation**: Verify Tab, Shift+Tab, Enter, and Space keys correctly navigate and activate interactive glass controls.

## Troubleshooting

**Problem: Low FPS or dropped frames during glass rendering**
- **Cause**: Too many glass surfaces stacked over frequently redrawn content.
- **Solution**: Keep glass on chrome and controls; give long scrolling content a solid surface.
- **Solution**: Profile with `GlassPerformanceMonitor` and check the Haze performance mode.

**Problem: Glass effects are not rendering (flat colors only)**
- **Cause**: Effects are off - check the persisted `AppSettingsState.effectsEnabled` and any enclosing `GlassSceneHost(effectsEnabled = false)`, which nothing below it can override.
- **Cause**: No Haze source behind the surface - `GlassBackdrop()` must be at the app root, drawn before the surfaces, on the same `GlassTheme.hazeState`.
- **Check**: run `GlassChromeDiagnosticScreenshotTest` (optics assertions) to separate a rendering bug from app configuration.

**Problem: Text is hard to read on translucent glass surfaces**
- **Cause**: Direct hardcoded text colors or insufficiently opaque surface tint.
- **Solution**: Use `GlassTheme.colors.onGlass` for primary text and `GlassTheme.colors.onGlassSecondary` for secondary text.
- **Solution**: Verify text contrast against `glassSurface` by running `./gradlew :core:designsystem:test`.

**Problem: Guardrail or Detekt rule violation during build**
- **Cause**: Direct instantiation of `Color(0x...)`, `alpha = 0.5f`, or raw `.dp` inside UI files outside `theme/`.
- **Solution**: Import the corresponding centralized token from `org.ide.lti.core.designsystem.theme.*` (`GlassTheme.colors`, `AlphaTokens`, `Spacing`, `CornerRadius`, `ComponentSize`, `MotionDuration`, etc.).

## Setup Flow & Clean Machine Architecture

Setup takes a Windows machine with an empty WSL Ubuntu to a working toolchain (spec
`specs/007-clean-machine-setup/`, `specs/009-component-tool-manager/`). The check runs in `WslToolchainProvisioner` (`core:data`), one function
per stage; a failed stage marks every later stage pending and stops.

### 1. Stages (in order)
1. **WSL 2 Runtime** (`WSL_DETECTION`): strictly requires the default WSL distribution to be usable Ubuntu LTS.
2. **Build service** (`SERVER_CONNECTIVITY`): installs/updates bundled server with its bundled Java runtime, starts it, and checks health. No system Java install is required in WSL.
3. **System packages** (`SYSTEM_PACKAGES`): checked remotely through the build service (no direct WSL fallback). Missing packages transition to manual sudo terminal handoff.
4. **Tools** (`TOOLCHAIN_COMPILATION`): app-managed `ToolManager` automatically provisions and registers configured component tools.

*Note*: No Doctor stage runs (Doctor and system diagnostics are removed), and neither Studio nor the build service requires or embeds Python (individual tools like `img2sdat` may be Python scripts invoked during builds).

### 2. Package handoff (no stored passwords)
- Missing packages produce one command from `AptCommandBuilder`: `sudo apt-get update && sudo apt-get
  install -y <exact missing list>`.
- The attempt is journaled as `BOOTSTRAP_PACKAGES` / `AWAITING_USER_ACTION` and `TerminalHandoffSheet`
  opens. The user runs the command in their own terminal and types their password there.
- "I've run it — check again" re-probes (the terminal's exit code is never trusted). When everything is
  present the attempt is archived and the check continues to the build service.
- Never: `sudo -S`, `NOPASSWD`, sudoers edits, or a password field (`SecuritySudoersGuardTest`).

### 3. Bundled build service
- `lti-desktop:stageBundledServer` depends on the included build's `:installDist` and copies it into the
  app resources as `ltirom-server/`, adding `server-version.txt` and `checksums.txt` (sha256).
- `ServerArtifactInstaller` copies it to `~/.ltirom/server/versions/<v>.partial`, runs
  `sha256sum -c checksums.txt`, renames it to `versions/<v>` and swaps the `current` link atomically.
  A failure keeps the previous version active; the active version is never deleted.
- The server runs on its bundled Java runtime without needing system JDK packages in the distro.

### 4. SetupEnvironment snapshot rule
- An operation captures one `SetupEnvironment` (distro, user, home) when it starts; every command, the
  journal and the daemon start use that snapshot. Changing the selection mid-operation never retargets it.
- A resumed handoff uses the environment journaled with its attempt, never the current selection.

### 5. Logs and Recovery
- Every check step writes `[check]` start/result lines; the activity buffer is bounded in memory and
  each attempt is also persisted to `<LOCALAPPDATA>/LtiRomGui/logs/setup/<attemptId>.log` (size-capped,
  one rotation). Export saves that file, never the truncated in-memory tail.
- Windows refuses `wsl.exe` now and then for a moment (`Wsl/E_ACCESSDENIED`, WSL service busy or restarting): the
  check logs the refusal, waits 2 s and detects once more before failing the WSL step (`WslToolchainProvisioner.detectWsl`).
- The Recovery tab shows only journal data (`ToolchainSetupState.pendingAttempt`) and real step state;
  with nothing to recover it says so.

### 6. Tool Group Catalog & Recipes
- `ToolGroupCatalog` (`core:domain`) defines 7 authoritative tool build groups:
  - `ANDROID_TOOLS` (`android-tools`): `ToolSource.Git`, `RecipeConfig.AndroidTools`. Native outputs: `adb`, `fastboot`, `mke2fs`, `e2fsdroid`, `lpmake`, `lpunpack`, `simg2img`, `avbtool`, etc.
  - `EROFS_UTILS` (`erofs-utils`): `ToolSource.Git`, `RecipeConfig.CMake`. Native outputs: `mkfs.erofs`, `dump.erofs`, `fsck.erofs`, `erofsfuse`.
  - `IMG2SDAT` (`img2sdat`): `ToolSource.Git`, `RecipeConfig.ScriptCopy`. Script output: `img2sdat`.
  - `APKTOOL` (`apktool`): `ToolSource.Git`, `RecipeConfig.GradleJar`. Jar output: `apktool.jar`.
  - `SIGNAPK` (`signapk`): `ToolSource.Git`, `RecipeConfig.GradleJar`. Jar output: `signapk.jar`.
  - `GH` (`gh`): `ToolSource.Release`, `RecipeConfig.Release`. Native output: `gh`.
  - `PAYLOAD_DUMPER_GO` (`payload-dumper-go`): `ToolSource.Release`, `RecipeConfig.Release`. Native output: `payload-dumper-go`.
  - `E2FSPROGS` (`e2fsprogs`): `ToolSource.Git` (v1.47.4), `RecipeConfig.Autotools`. Native output: `fuse2fs` (not
    required for the product; mounts an ext4 image as the user, built against `libfuse3-dev`). Every catalog group
    must have a selected version for a run to start (`paths()` pins them all), so setup builds it like the rest.
  - `F2FS_TOOLS` (`f2fs-tools`): `ToolSource.Git` (kernel.org, tag 1.17.0), `RecipeConfig.Autotools(autogen = true)`,
    static (`--disable-shared`). Outputs `fsck.f2fs` and `dump.f2fs` (a copy of it: the binary acts on its name).
    Needs the system packages `autoconf`, `automake`, `libtool` (setup asks for them like any package) and
    `fakeroot` for the readback.
- Sealed `RecipeConfig` types (`core:domain`):
  - `RecipeConfig.AndroidTools`: native build with vendor patches applied via git identity.
  - `RecipeConfig.CMake`: CMake-based build with custom args and parallel compile.
  - `RecipeConfig.Autotools`: `./configure CC=clang <args>` then one `make -j` per entry, in the source root
    (`./autogen.sh` first when `autogen`).
  - `RecipeConfig.GradleJar`: shadow JAR build via wrapper.
  - `RecipeConfig.ScriptCopy`: executable script copy and mode set.
  - `RecipeConfig.Release`: checksum-verified release archive download and member extraction.

### 7. Side-by-Side Storage Layout & Kotlin Tool Store
- Managed directory layout under `~/LtiRomTools/`:
  - `~/LtiRomTools/src/<tool>/`: Bare Git repository mirrors reused across version checkouts.
  - `~/LtiRomTools/work/<opId>/`: Disposable isolated build workspace (`src/`, `out/`).
  - `~/LtiRomTools/results/<opId>.json`: Durable operation result written before exit (survives cleanup).
  - `~/LtiRomTools/bin/<tool>/<version>/`: Immutable installed version folders with readable names containing `version.json` and outputs.
  - `~/LtiRomTools/bin/<tool>/current -> <version>`: Active version symlink.
  - `~/LtiRomTools/settings.json`: User version picks and source provenance.
  - Flat legacy `bin` and `bin.old-*` directories are deleted during store `init`.
- Kotlin/JVM Tool Store (`KotlinToolStoreAdapter`):
  - Completely owned inside the desktop app (`core:data`).
  - No server-side Python helper: all git cloning, recipes, output verification, probe execution, and symlink publication are orchestrated in Kotlin and executed remotely via `RemoteTransportPort`.
  - Server remains purely generic for process execution and streaming.

### 8. Atomic Selection Commit, Safe Switching & Automatic Tools
- `ToolManager` (`core:domain`) coordinates SDK Manager operations:
  1. `prepareMissing()`: sequential setup pass running `init` first, building uninstalled tools with recommended sources, repairing damaged installations with recorded sources, and halting on shared blockers (`MissingPackages`, `DiskFull`, `ConnectionLost`). Automatic tools compilation triggers in the background when the setup gate opens (`AutoToolsGate`).
  2. `installAndUse()`: prepares source, runs build recipe, verifies outputs and probe exit codes, and atomically commits selection to `~/LtiRomTools/settings.json`.
  3. `use()`: prepares stable `bin/` links and registers manifests; atomically swaps `current` symlink and records the pick in `settings.json`.
  4. `remove()`: deletes unreferenced versions; refuses removal of `current` or active selection (`InUse`), validating strict path containment.

### 9. Tool Pinning, Coordination & Lifecycle Admission
- Pinned tools:
  - `BuildRun.pinnedTools` and `BuildRun.toolVersions` capture real binary paths once at run creation.
  - ROM jobs pin tool paths for their entire execution lifetime; mid-run version switches affect subsequent runs only.
- App-scoped mutual exclusion (`ToolUsageCoordinator`):
  - Shared mutex between ROM job admission and tool version removal.
  - Active ROM jobs prevent removal of tool versions (`InUse`).
- Client watchdog & graceful shutdown:
  - `ClientWatchdog` on build service enforces authenticated heartbeats every 5 s; 30 s deadline cancels orphaned processes.
  - `AppShutdownCoordinator` intercepts all client exit surfaces, calls `/api/v1/client/stop` to terminate active jobs, and stops heartbeat last.

## Device Configuration (one per workspace)

- A workspace owns exactly one device configuration, stored **in the workspace folder** as `device.json` (next to `workspace.json` and `config.json`) and never in the app. `WorkspaceFolderDeviceRepository` reads/writes it through the build service, so it travels with the folder (discovered workspaces, reinstalls). Provisioning writes it from a *copy* of a catalog template (`DefaultTargetCatalog` / `TargetRepository`); the catalog is only a list of templates.
- A missing `device.json` means "no device" (offer a template); an unreadable one, or an unreachable service, is an error and is never overwritten.
- `Workspace.targetBinding.profileId` is the workspace's own id; `profileRevision` is that device's edit counter (bumped by `WorkspaceFolderDeviceRepository.save` when content changes).
- The workspace configuration (`ConfigurationSnapshot`) is written to the folder's `config.json` on every save; the app's snapshot store is only a cache. `SnapshotRepositoryImpl.getSnapshot` reads `config.json` back when the app lacks the workspace's current snapshot (e.g. after a new install). Stage editors load/save their own group through `StageSettingsSync`.
- App data (workspace records, recents, snapshot cache, studio state) is a properties file, `<LOCALAPPDATA>/LtiRomGui/settings.properties` (`appSettings()` in `core:datastore`), rewritten atomically on each change. Never Java Preferences/the registry: it refuses values over 8 KB.
- `DiscoverWorkdirWorkspacesUseCase` runs when the Setup workspace list opens: once the service is READY with a WorkDir, it finds `workspaces/*/workspace.json` through the service and rebuilds any missing app record from the folder (id, binding with `device.json`'s revision, `effectiveSnapshotId` = `config.json` id, device name for the list).
- Firmware archives live in `firmware/downloaded/`; `FirmwareArchives` (Acquire's Probe / Import archive) copies a picked file inside WSL from its `/mnt/<drive>` path and selects it as `IMPORT_ARCHIVE` with `archiveRef = firmware/downloaded/<name>`.
- `DeviceConfigReadiness.check(device, snapshot)` (`core:domain`) is the single answer to "may a build start?": identity, firmware url + SHA-256, partition layout, super partition, boot-chain sizes, signing, plus `StageSettingsValidator`. It gates the Start button (`BuildRunViewModel`, with a per-stage checklist) and `StartPipelineRunUseCase` (defensive).
- The device is edited in the Studio's Target panel (`WorkspaceDeviceSection`, `WorkspaceDeviceViewModel`). It is read-only while a run is active; edits apply to the next run.
- Stages read hardware policy from `StageContext.target` (`target.packagePolicy`); the stage-5 cache key includes the device digest, so a device edit invalidates the build.
- Not configured by the pipeline: bootloader lock state. Verified boot stays disabled by the one-time manual `fastboot --disable-verity --disable-verification` flash of stock vbmeta/vbmeta_system; the zip never packages vbmeta. Spoofing lives in the Patches/Mods stage (`prophide`), not in device config.

## ROM Pipeline (stages 1–8)

- `PipelineOrchestrator` (`core:domain`) drives `DefaultPipelineStages.with(catalog)` in order. A run can stop
  after a stage (`BuildRun.throughStage`, the Run panel's "Run through" chips). Field map:
  `specs/004-rom-stage-studio/contracts/stage-settings.md`.
- Caching: each stage has a cache key (inputs, tool pins, `CacheKeys.PIPELINE_VERSION`). Bump that version when a
  stage's commands change. Once a stage really runs, every later stage runs too: they share `work/`. Tools only some
  settings use go in `optionalToolIds` (in the key, not required); `requiredPaths` are folders and files a digest does
  not cover: a stage whose path is gone runs again.
- Work-tree stages (`WORK_GROUP`: Assemble, Debloat, Patches) come from cache only together (`workGroupCheck`):
  Debloat and the mods cannot be applied twice to one tree. `.cache/work.fp` is `<stage> <fingerprint>` of work/
  (contents, without work/package) after the last stage of a run that edits it (Build too: its `ro.lti.*` stamp and
  fstab lines are idempotent, so Build may rerun alone). The group stages up to that stage are cached when their
  input keys match and work/ is unchanged; their own output files are not compared (later stages edit them). A run
  stopping before that stage assembles again.
- Partitions: Build writes every partition of the device. One left out of Extract or Assemble refuses Build
  (`PARTITIONS_LEFT_OUT`; a run stopped earlier may use such a selection). A folded system_ext stops being a partition
  for Build, super and the package (`WorkTreeAssemblyStage.afterFolding`).
- Captured values over 512 characters are not kept between runs. A stage that needs a long value (a whole
  `build.prop`) reads it itself, never from an earlier stage that may come from cache.
- Closing the app during a build asks first (`AppShutdownPort.activeWork`: builds and any job such as a publish, the dialog in `main.kt`). `closing` is set before the service is told to stop, so a step that stop breaks ends the run as INTERRUPTED, not FAILED; a host step cut off part way is never applied again (`markHostStarted`): the run ends INTERRUPTED and the next build re-assembles. Dialogs the window raises go in `LtiSharedApp(windowDialogs = ...)`: glass components throw outside `LtiTheme`.
- One driver per run in the app (`PipelineOrchestrator.exclusive`). A step's exit code comes from its `Finished`
  event, or from `status()` when the stream ended without one.
- Sidecars: `work/configs/fs_config-<p>` and `file_context-<p>`. For system (`--mount-point /`), paths are
  relative to the image root (`system/app/X`, root `""`). Other partitions use `<p>/…`, and their root entry is `/`.
  Edit them only through `SidecarNormalizer` and `SidecarEditor`.
- Stage order is enforced in the Studio rail (`lockStages`, `StudioViewModel.selectStage`): a stage opens only when
  the device configuration and every stage before it have no validation ERROR (warnings do not lock). A locked rail
  item says what to finish first; navigating to it opens that stage instead. Each saved stage edit
  (`WorkspaceSettingsStore.changes`) re-validates, so the next stage unlocks right away.
- The build check (`DeviceConfigReadiness.check`) runs every build stage's validator (Publish is checked only in the
  Studio, never for a build). Device problems reported under a stage carry `objectId = DEVICE_OBJECT`
  (`isDeviceIssue`), so they lock and are shown as device configuration, not as that stage.
- A stage's cache file also records the run's values when it ran (`values=` JSON): a cached Build restores its run
  date, zip hash and size, so the package keeps its name on a later day and the cache still hits.
- Plugins: a version a workspace's lockfile uses cannot be uninstalled (`PluginWorkspaceUsage.usersOf`). Installing a
  newer version never moves a workspace by itself: when one would move, the update review opens (see "Mod update
  review"), and only "Update N workspace(s)" saves the reviewed locks (`ModUpdates.apply`, refused when settings or
  installed versions changed since). Older versions stay installed.
- Plugin sources (Plugins > Marketplace): an HTTPS index JSON, or a GitHub repository URL
  (`https://github.com/owner/repo`) read as its latest release (`PluginIndexAdapter`: each
  `<publisher>-<id>-<version>.lti-mod.zip` asset is an entry, the asset's `digest` is `IndexEntry.fileSha256`). The
  last good source is remembered (`MarketplaceIndexPort.lastSource`). Install downloads an `https://` package
  (`PluginInstallPort.download`: HTTPS-only redirects, size cap, sha256 checked before the package is read) into
  quarantine, then installs like an import. Entries show Installed / Update from x (`installStatus`).
- Window shortcuts (`WindowKeyShortcutHandler`) are taken only when a handler is registered; otherwise the key
  reaches the focused text field (Ctrl+C/V/X/A/Z).
- Debloat: inventory = APK folders of the assembled `work/` (`DebloatInventory`); an APK loose in `app/`,
  `priv-app/`, `overlay/` or `framework/` is its own entry, and framework entries are protected. Picks are
  `partition:path`; protected apps can never be picked. `Apk.manifests` reads every manifest with the aapt2
  inside the apktool jar (cached in `~/.ltirom/cache/aapt2-<jar hash>`), about 7 s for a ROM; `DebloatRisk` turns
  that into blockers (provides a library a kept app needs, last home screen, last keyboard, last camera), warnings (persistent,
  system UID) and notes (boot receiver, overlays). The stage refuses a blocked pick (`DEBLOAT_BREAKS_DEVICE`);
  the editor shows the reasons per app, and each app's name and bitmap icon (`Apk.labels`, aapt2
  badging; an XML icon, adaptive or vector, is a `.vec` bundle of its layers that `VectorIcons` parses and
  `drawVectorIcon` draws with Skia SVG).
- Disk usage (Studio > Workspace > Disk usage, `WorkspaceStorage`): `du -sb` of the known workspace folders; only
  folders the next build makes again can be freed, never while a run is active (a stage counts as cached only
  while its declared outputs still exist, so a freed folder is rebuilt; `firmware/raw` is not an output of Extract,
  so freeing it clears Extract's cache record instead).
- Patches scripts (`CustomizationSettings.scripts`, `ProjectScripts`): run after the plugins from `work/`; then
  `CoverageFixRequest` labels new files by the ROM's rules (`PlatformMetadata`), else like their folder. Never fix sidecars by writing
  `work/configs` between builds: Assemble's cache covers them, so the next build re-assembles and drops the fix;
  set `fillMissingSidecars` instead (what Build & Sign's Coverage button does).
- Patches/Mods: plugins installed in the app (`InstalledPluginCatalog`, `<LOCALAPPDATA>/LtiRomGui/plugins/installed`).
  Their plans are applied in the app by `PipelineStep.Host` → `ModuleHostSteps` (`FileMutationAdapter` on
  `\\wsl.localhost\<distro>\…\work`), which also writes the sidecar entries of added or deleted files.
  `TextPatch` with an empty `expectedSha256` is anchored by its unique context only (for files several plugins
  edit, like `plat_sepolicy.cil`).
  Files are replaced through `moveReplacing`: Windows refuses a replace over `\\wsl.localhost` for a moment while a
  scanner holds the file (`AccessDeniedException`, no reason given), so it is tried 5 times before it fails.
- First-party mods live outside this repo, in `../LtiRomMods` (a plain Kotlin project on the SDK, like any
  third-party mod): `./gradlew publishSdkToMavenLocal` here, then `./gradlew packageMods` there writes
  `build/mods/*.lti-mod.zip`; install them on the Plugins page. The SDK and the modules its POM names (core:common,
  core:model, core:domain, sdk:patch-mod-runtime) are published as `1.0.0-SNAPSHOT`, not the git version.
- Smali/resource edits are DSL only: `ApkJarScope.addFile(member, content)` and
  `change(member, preimage) { replace / insertAfter / insertBefore }`. Texts are exact whole lines (a trailing newline
  is an empty last line); each anchor must occur once. They compile to `SmaliEdit` hunks without line numbers
  (`@@ @@`), which the engine places by their unique text; no git patches.
- Prefer method edits for smali: `ApkJarScope.method(classDescriptor, name) { parameters / returns / strings; replace
  / insertAfter / insertBefore }` → `SmaliEdit(method = MethodMatch)`, applied by `SmaliMethodEditor`. The class is
  found in any `smali*` folder; exactly one method must match; hunks match inside it as trimmed lines, ignoring blank
  and `.line` lines; `@{name}` captures a register in anchors and writes it in added lines. No file preimage.
  Beyond name/parameters/returns/strings, a method is picked by `references("Lx;->m")` (a method, field or type an
  instruction uses, whole or part) and `opcodes("const-string", "*")` (a run of consecutive instructions, `*` = any).
  In an anchor, `@{*}` matches any text (not captured) and a `...` line skips any number of lines between two anchor
  lines (kept lines stay, removed ones go); a hunk cannot start or end with `...`.
- Hook classes are Java, not hand-written smali: `sdk:patch-mod-hooks` (`HookCompiler`, its own artifact so
  `sdk:patch-mod` stays free of bytecode libraries, see `SdkBoundaryTest`) turns the firmware's dex into
  signatures-only jars (dex2jar), compiles with javac, then d8 and baksmali in-process, and writes smali that begins
  with `# Generated by HookCompiler` (replaced on the next run; a hand-written file at a generated path refuses the
  compile). Each root is compiled again on its own against all classes, so a second top-level class of a source is
  published too; `compileModPayload` removes the generated smali of a `files/<dir>` whose `hooks/<dir>` is gone. Refuses classes in
  platform packages and any `kotlin/` reference; d8 is given only the firmware stubs (a plain `android.jar` on the
  classpath is for javac only). `compileModPayload --project <dir>` reads `payload.json`
  (`{"minRuntimeApi": 34, "firmware": [...]}`) and compiles `hooks/<smali dir>/…` into `files/<smali dir>/…`;
  LtiRomMods has `compileHooks -Pfirmware=<dir>`. A mod adds the classes with `ApkJarScope.addSmali(dir)` (SDK,
  desktop) and calls them from a `method()` edit. There is no class-merge or hook-injection operation: hooks are
  ordinary added files plus a method edit.
- When a method edit does not apply, `SmaliMethodEditor` says why: no method matches → each candidate (same name,
  or every method when none has it) with the filter that ruled it out; anchor not found → how many anchor lines
  match in a row, the line that breaks it, and the method's lines with that opcode. `XmlResourceEditor` lists the
  elements of the asked tag with the attributes the match names.
- XML resources: `ApkJarScope.xml(member) { append / insertBefore / insertAfter / replace / remove }` with
  `element(tag, "android:key" to …)` → `SmaliEdit(xml = XmlChange…)`, applied as a document by `XmlResourceEditor`
  (no DOCTYPE; an appended resource whose name or public id exists is refused).
- One edit engine: `core:domain` `plugin/edit/` (`MemberEdits` → `SmaliTextEditor`, `SmaliMethodEditor`,
  `XmlResourceEditor`; `FileEdits` for the text and property patches of a work-tree file). The build
  (`ApkJarMutationAdapter`, `FileMutationAdapter`) and the SDK's `ModCheck` (`patchmod checkMod --decoded <dir>
  [--tree <work dir>]`, LtiRomMods `./gradlew checkMods -Pdecoded=<dir> [-Ptree=<work dir>]`) both use it, so a mod
  checked against a decoded firmware applies the same way in a build. `--tree` is an assembled work tree (a folder
  per partition): the file operations (copy, replace, delete, property and text patches) are applied to it in
  memory, in order, with the build's rules (target exists, preimage hash, unique anchor, one writer per path, no
  link on the way). Run the Studio through Assemble to get a stock one; `work/` after a Patches run is already
  patched. Edits whose firmware part is not given are reported `skip`, not failed.
- Compatibility: `romMod { compatibleWith(device, firmwares…) }` → `PluginPlanTemplate.compatibility`.
  `incompatibility()` (core:domain) is the one rule: `PluginPlanResolver` refuses (`INCOMPATIBLE_TARGET`, facts
  `device.codename`/`firmware.version`) and the Patches page marks such a plugin and will not enable it.
  `PackageWriter` copies the devices into the manifest's `compatibleTargets`.
- SDK typing: settings return `SettingRef<T>` (`val on = settings.boolean(…)`, `on.isOn`, `on.ref`), partitions are
  the `Partition` enum (= `PluginPlanValidator.ALLOWED_PARTITIONS`), target facts are `Facts.*`.
- Build values: `{{platform.certificate}}` (DER hex), `{{platform.certificate.pem}}`, `{{vbmeta.size}}`,
  `{{vbmeta.publickey.offset}}`, `{{vbmeta.publickey.size}}` are filled by `ModuleHostSteps` in smali edits and in
  copied/replaced text files (also text members of copied zips).
- Build & Sign stamps `ro.lti.device/version/timestamp` into system `build.prop` with the same run timestamp as
  `build_info.txt` (the updater compares them).
- Publish (`PublishReleaseUseCase`) is never part of a run. It runs only after a confirmation dialog, keeps a
  journal in `out/publish/journal.json` (publishing again resumes), and verifies every copy or upload. A local
  export is "Exported", never "Live". GitHub uses `gh` signed in inside WSL.
- `core/data/src/desktopMain/resources/updater/update-binary` is LtiRom's prebuilt updater
  (`prebuilts/bootable/deprecated-ota/updater`), pinned by its `.sha256`.

## Build Layout & Multi-Repo Requirements

```text
LtiRomProject/
├── LtiRomGui/      (Compose Multiplatform desktop client, this repo)
└── LtiRomServer/   (Ktor build service that runs inside WSL)
```

- `LtiRomGui` and `LtiRomServer` must be siblings: `settings.gradle.kts` includes `../LtiRomServer` as
  a composite build (`rootProject.name = "ltirom-server"`).
- CI must check out both, side by side.
- You never build the server by hand: `stageBundledServer` (a dependency of `run`, `createDistributable`
  and `package*`) builds it through the included build.

## Toolkit (ROM Workbench Toolkit - Spec 010)

Spec: `specs/010-rom-workbench-toolkit/`. Everything runs as real jobs in the workspace through the build service;
nothing is shown as done before its job finished.

- Ingestion (Acquire + Extract): `FormatDetector.detect` reads the archive's first 512 bytes (`xxd -p`), never the
  file name, and Acquire records `package.manifest`. Extract unpacks the container (`FirmwareIngestion`: zip, 7z/RAR
  via `7zz`, tar/gz/xz/lz4/zstd, payload.bin, sparse chunks, block OTA, Odin `.tar.md5`), then classifies the member
  list with `FirmwareLayouts.classify`. Refused with a plain reason: incremental OTAs (payload metadata or block-OTA
  diff ops), NTPI, unknown formats. EROFS mounts with erofsfuse, ext4 with `fuse2fs -o ro,fakeroot`; F2FS (no FUSE
  driver) is dumped straight into `firmware/extracted/<p>` by `F2fs.readback(..., keepTree = true)` (dump.f2fs in
  fakeroot), its symlinks written as mode 777 (a Linux link keeps none). The filesystem comes from the
  image superblock (`FsTypes.fromSuperblock`).
- Workbenches (`core:domain` `workbench/`, Koin singles in `PlatformRepositoryModule.desktop.kt`):
  `WorkbenchRunner` (job lock, workspace paths, acknowledgements), `BootWorkbench`, `ImageWorkbench`,
  `ContentWorkbench`, `RestoreWorkbench`. The UI calls them from `BootPaneModel` / `ImagePaneModel` (Assemble),
  `ContentToolsViewModel` (Patches/Mods), the Debloat and Build view models.
- Boot: unpack with `unpack_bootimg`, the ramdisk as a folder, repack with `mkbootfs` + `RamdiskCheck` (any
  difference stops it), AVB footer re-signed with `keys/avb.pem` for the stock image's partition size
  (`firmware/extracted/<p>.img`'s footer; work/kernel's copy has none under the "erase" footer policy). "Use the stock
  image again" also deletes the override file, which Unpack would otherwise open first (Unpack takes the stock image before Assemble's `work/kernel` copy, which may be a dropped override). The result is the partition's override
  (`KernelOverrides.path`, sha256 in `AssemblySettings.kernelOverrides`); Assemble copies it and refuses it when the
  hash no longer matches. APatch via `kptools`; Magisk only by importing an image patched on the phone (there is no
  Linux magiskboot). vbmeta flags: an edited copy in `out/toolkit/`, never packaged.
- Device vs firmware (Target panel, `DeviceFirmwareCheck`): build.prop identity, boot-chain sizes from the stock
  images' AVB footers and the stock super table (raw firmware only) next to `device.json`, with "use firmware
  value". A footer size is what the stock image was signed for; confirm with `fastboot getvar partition-size`.
  The dynamic partition list is compared (as a set) with the `logical` mounts of the stock `vendor|odm/etc/fstab.*`:
  a partition the firmware has but the device lacks would be left out of super and the phone would not boot.
- Kernel facts (Assemble > Boot preparation, `BootWorkbench.kernelFacts`/`KernelFacts`): version and, from the
  embedded config, the EROFS compressions and ramdisk formats the boot kernel reads.
- Image browser "Search all partitions" (`ImageWorkbench.search`): names across every partition tree. Rows can be
  selected and copied out together (`ImageWorkbench.extractMany`). Picking a partition shows its stock and built
  superblocks side by side (`ImageWorkbench.imageInfo`, `Superblock.fields` of dump.erofs / dumpe2fs -h /
  dump.f2fs).
- Re-extract (Extract > Your own partition images, `ImageWorkbench.reextract`): unpacks one
  `firmware/extracted/<p>.img` into its tree and sidecars again, as Extract does (the user's own image first,
  sha256 checked); no whole Extract run. Its mounter's output goes to stderr (erofsfuse prints a banner).
- Build checks: `BuildChecks.kernelFilesystemSteps` refuses (`KERNEL_FILESYSTEM`) a partition built as a filesystem
  the boot kernel (`work/kernel/boot.img`, `Kernel.facts`) has no `CONFIG_<FS>_FS` for; a kernel without an
  embedded config is not judged. Super overflow is `SUPER_FULL` with each image's size (`SuperBudget.overflow`);
  Build & Sign > Partition layout shows the budget (built sizes, else the stock image as an estimate).
- Kernel facts also show dm-verity (with FEC) and fs-verity from the embedded config.
- Link check (Build, `BuildChecks.linkSteps` + `LinkCheck`): every symlink of `work/` and of the stock trees is
  resolved as the phone would (system is `/`, another partition mounted on `/<p>` hides system's folder of that
  name, links into system's empty top-level folders such as `/apex`, `/data`, `/mnt` are run-time and skipped);
  only links dangling in the build but not in stock refuse it (`BROKEN_LINKS`), unless
  `BuildWarningKind.BrokenLinks` is accepted (Build & Sign > Coverage).
- Compare (`CompareWorkbench`, Patches > Compare). Two trees (`compareSides`, `SideCompare.kt`, the view's
  `TreeCompareModel`): each side (`CompareSide`) is a partition tree (`firmware/extracted/<p>` or `work/<p>`, with
  that folder's sidecars) or an image read straight from its file (EROFS/ext4 mounted read-only, F2FS dumped,
  sparse expanded, a super member taken out: `ImageReading.kt`), in any workspace; each side is read in its own
  workspace's job. `TreeCompare` marks added, removed, content, metadata (owner, mode, caps, label, link target)
  and kind changes; files of the same size are hashed on both sides (`ImageBrowserOps.hashInMountedImage`), or only
  those whose time differs when "trust size and time" is on. Both superblocks side by side (`Superblock.compare`,
  shared field names across filesystems). A content row opens (`compareEntry`): text = line diff (`LineDiff`, an
  LCS diff, 1 MiB / 3000 lines a side), zip = entries by CRC, JAR/APK = changed dex files, then methods via
  `apktool d -r --no-debug-info` and `SmaliCompare` (classes keyed by name across `smali_classesN`; instruction
  counts both sides; a method differing only by a consistent renumbering of labels, registers or synthetic class
  indices is `renumberedOnly`, counted apart; string literals and field types are never renamed), else sizes and
  sha256. Also two files, archives, folders or decoded code of one workspace by path.
- Replacement images (Extract > Dynamic partitions, `ExtractionSettings.replacementImages`): EROFS, ext4 or F2FS, stored
  raw in `firmware/replacements/`, pinned by sha256. ext4 mounts with `fuse2fs -o ro,fakeroot` (fuse2fs checks
  permissions, erofsfuse does not; without fakeroot a root-only `lost+found` stops the stat dump).
- Build filesystems (`BuildFilesystems`: `BuildSettings.filesystem` + per-partition `partitionFilesystem`): EROFS
  (mkfs.erofs) or ext4 (`Ext4Image`: android-tools mke2fs + e2fsdroid, no journal, sized by a trial build then the
  used blocks + 1% + 64, `e2fsck -fn`, read back through fuse2fs; `lost+found` gets root's owner/label in sidecar
  copies under `out/ext4/<p>` and is skipped by the verify) or F2FS (`F2fsImage`: android-tools `make_f2fs -O ro`
  + `sload_f2fs`, not `-g android`, which forces the root to 0:0; sized by a trial's "Max image size" + 1% + 16 MiB,
  at least 32 MiB; sload labels the root by `<mount point><mount point>`, so a sidecar copy in `out/f2fs/<p>` adds
  that line; `fsck.f2fs --dry-run -f`; read back by f2fs-tools' `dump.f2fs -r -P -L` inside one `fakeroot` session,
  symlinks compared without a mode). A catalog tool used as an argument (`fakeroot sh -c … <dump.f2fs>`) takes its
  pinned path from `StageContext.toolPaths`. Other filesystems are refused (`UNSUPPORTED_FILESYSTEM`). Mount table (`MountTable`, `BuildChecks.mountTableSteps`): every fstab declaring a dynamic
  partition must also declare it as its built filesystem; the build adds lines to `work/vendor|odm/etc/fstab.*`
  (`FstabEditor.withFilesystems`) and refuses (`MOUNT_TABLE`) a gap in a boot image's first-stage fstab, which
  Assemble > Mount table fixes (`BootWorkbench.addMountLines`: EROFS, ext4 and F2FS lines for every logical partition,
  vendor_boot repacked as an override). PQ84P01's fstabs mount system as erofs or ext4, the rest erofs only.
- Device-tree mount table (Assemble > Mount table, `MountTable.deviceTree`, `BootWorkbench.deviceTreeMounts`):
  `firmware/android/fstab/<name>` nodes in the dtb of `work/kernel/{boot,vendor_boot}.img` and the dtbo overlays
  (mkdtboimg dump), as fstab lines from sources `<img>:dtb` / `dtbo.img:dt.<n>` (`status = "disabled"` as `#`).
  First-stage init reads them only when no ramdisk has an fstab, so `MountTable.parse` counts them only then; a gap
  there refuses the build (`MOUNT_TABLE`) with no automatic fix (the Studio does not edit device trees).
  PQ84P01 declares none.
- Integrity flags (Assemble > Mount table): `AssemblySettings.removeIntegrityFlags` strips `avb`, `avb_keys`,
  `verify`, `verifyatboot` from every fstab line in work/ (`FstabEditor.withoutIntegrity`); the first-stage fstab in
  vendor_boot gets the same through `BootWorkbench.editFstabs(…, FstabEdit.NO_INTEGRITY)` (a vendor_boot override).
- Project scripts: all are written and checked with `sh -n` before the first runs; Patches > Scripts has a Check
  button (`ContentWorkbench.checkScript`).
- Package options: `BuildSettings.brotliLevel` (0-11, default 6) and `partitionFreeMib` (ext4 only: extra blocks
  and 64 inodes per MiB, so the partition can be written to later; `INVALID_PACKAGE_OPTION` otherwise).
- APK signatures (Build, `BuildChecks.apkSignatureSteps` + `ApkSignatures`): an APK in work/ with no v2/v3 signing
  block and no v1 signature refuses the build (`UNSIGNED_APK`) unless `BuildWarningKind.UnsignedApks` is accepted.
- Unbuilt boot edits: `BootWorkbench` keeps a fingerprint of the unpacked ramdisk folder and dts (`BootOps.fingerprint`,
  in `state.json`, renewed on repack); `BootWorkbench.unbuiltEdits(runner, ws)` lists images edited since, shown as a
  warning in Assemble > Boot preparation.
- Keep as shipped (`BuildSettings.keepStock`, `KeptPartition`): a dynamic partition packaged from its stock image
  instead of built, so a build rebuilds only what changed. The build first compares `work/<p>` with
  `firmware/extracted/<p>` (kind, size, mode, link and md5 of every entry, never times, and both sidecar files) and refuses
  (`KEPT_PARTITION_CHANGED`) any difference; then it copies the stock image, erases the vendor's AVB footer, and the
  image goes through the same read-back verify, hash and workspace-key footer as a built one. Its filesystem is the
  stock superblock's (`KeptPartition.imageFilesystem`); the mount-table and kernel checks skip it. Build & Sign >
  Compression: per row the stock filesystem and size, the choices that differ from stock ("Changed: …",
  `changesFromStock`), "Reset to stock" (`asExtracted`), "Keep as shipped", and a level per EROFS compressor
  (`BuildFilesystems.levels`/`defaultLevel`). Images shows each built image's superblock read back.
- F2FS compression is not offered: android-tools' sload_f2fs writes it (lz4 only, no LZO), but f2fs-tools 1.17's
  dump.f2fs hangs on compressed files, so such an image could not be read back and verified.
- Verified boot (Assemble > Boot preparation > vbmeta flags): four modes in words (`VerifiedBootMode`: what is
  checked, what no longer is, whether a locked bootloader boots it); DO_NOT_USE_AB stays a separate flag.
- Mount tables as rows (Assemble > Mount table, `MountTableRows`, `FstabEditor.rows`): every fstab of vendor_boot's
  ramdisk and of work/ that has a verity or encryption flag, per mount point and filesystem. One flag is removed on
  its own: from vendor_boot at once (repacked as an override, `BootFstabs.kt`), from work/ in every build
  (`AssemblySettings.fstabFlagRemovals`, `FstabEditor.withoutFlags`, Assemble's `flagRemovalSteps`).
- Boot images list what changed since unpacked or repacked (`manifest.tsv`, `BootOps.manifest`,
  `ManifestDiff`), and say a repacked image no longer matches the stock vbmeta's digest. Kernel facts add page size,
  F2FS compressions and hardening (CFI, shadow call stack, KASLR, PAC, MTE, …).
- Labels for new files (`PlatformMetadata`, `pipeline/text/`): what a file the build adds gets when no line or
  rule says otherwise. SELinux: the ROM's own rules (`FileContextRules` over `plat_`/`system_ext_`/`product_`/
  `vendor_`/`odm_file_contexts` in work/, as restorecon reads them: exact paths first, then the last matching regex,
  `--`/`-d`/`-l` type filter, `<<none>>` = none), else the nearest listed folder. Owner, mode, capabilities: the
  device's `etc/fs_config_dirs|files` tables (`OwnerRules.decodeTable`), then Android's built-in table (`bin/`
  folders `0 2000 751`, their files `0 2000 755` except `system/bin/run-as` `0 2000 750` with CAP_SETUID/SETGID,
  everything under `vendor/` group shell), then root `0755`/`0644`.
  PQ84P01's stock sidecars match these exactly. Android 7 and older ship the rules compiled (`file_contexts.bin`):
  `CompiledFileContexts.decode` reads formats 1-5, PCRE or PCRE2. Used by mod-added files (`ModuleHostSteps`), the
  coverage fill and the toolkit; `CoverageFix.preview` says what a missing line becomes and where it comes from.
  A name holding whitespace cannot be written to fs_config or file_contexts: `CoverageResult.unbuildableNames`
  refuses the build until it is renamed or deleted.
- Image browser (Assemble): a row's details (`ImageWorkbench.details`) show its fs_config and SELinux lines, or what
  the build adds and why, and where a link resolves (`LinkCheck`). "Browse an image…" reads any EROFS/ext4/F2FS or
  super image of the workspace straight from its file (`ImageWorkbench.images` / `open` / `browse`,
  `ImageReading.kt`): mounted read-only, never unpacked into the project; only `workbench/browse` is written (a sparse
  image expanded, a super member taken out with lpunpack, an F2FS image dumped). Rename and delete are kept as
  `AssemblySettings.treeEdits` and applied by every build (see stage-settings.md); links are not renamed.
- Coverage rules (`CustomizationSettings.coverageRules`, `CoverageRule`): `<regex> <uid> <gid> <mode> <label>` lines,
  matched against the device path, tried before "like its folder" when missing sidecar lines are added
  (`CoverageFixRequest.rules`); bad lines are `INVALID_COVERAGE_RULE`. Edited in Build & Sign > Coverage.
- Debloat "named in" (`PackageMentions`): the `etc/permissions|sysconfig|default-permissions` XMLs naming each
  package; a file naming only removed apps (and declaring no library, feature or permission) is backed up and
  removed with them by `DebloatStage`.
- Debloat app map: `AppFacts.version`, `targetSdk`, `queries` (`<queries><package>`) from the manifests;
  `DebloatRisk.impact` lists the apps that need it (library), overlay it, look for it by name, share its UID, and
  what it relies on (`uses` with each library's provider, `overlays`, `looksFor`, `looksForMissing`). The editor
  shows them per app (two lines) and the space the picks would free.
- App signers (`Apk.signers`): a JDK single-file program reads each APK's first signer certificate
  from the APK Signing Block (v3, else v2) or the v1 block file, in under a second for a ROM. `AppImpact.platformSigned`
  is an app signed with framework-res's key. ktlint's indentation rule crashes ("Can not find matching rbrace") on a
  `/*` inside KDoc text: write such globs another way.
- Kernel EROFS decoders: `BuildChecks.kernelFilesystemSteps` also refuses (`KERNEL_FILESYSTEM`) an EROFS partition
  whose compression (`BuildFilesystems.erofsCompression`/`erofsDecoder`) the kernel has no `CONFIG_EROFS_FS_ZIP*` for.
- EROFS deduplication (`BuildSettings.partitionDedupe`, `BuildFilesystems.erofsDedupe`): `mkfs.erofs
  -Ededupe,fragments` (identical data stored once; PQ84P01 vendor 1275 -> 947 MiB, but minutes per image instead of
  seconds). Absent = automatic: on when the boot kernel read by `BuildChecks.kernelFilesystemSteps` (`KERNEL_KEY`) is
  6.1 or newer (`kernelDedupes`), so EROFS images are planned only after that read. Forced on with an older kernel
  refuses (`KERNEL_FILESYSTEM`). Never for uncompressed images. Build & Sign > Compression, per partition.
- EROFS compressors: Build & Sign > Compression offers `lzma`, `deflate` and `zstd` per partition only when the boot
  kernel has their decoder (`BootWorkbench.kernelFacts` -> `KernelFacts.erofsCompressions`, read by `BuildViewModel`;
  run values over 512 characters are not kept, so the build's own kernel read cannot be used). PQ84P01 reads lz4 only.
- Image browser rows show a symlink's target, fs_config capabilities (`ImageTreeEntry.capabilities`) and files with no
  fs_config line. `work/` itself is never edited from the browser (Assemble rebuilds it): a rename or delete is kept
  as a `treeEdits` entry the next build applies.
- EROFS cluster (`BuildSettings.partitionClusterKib`, `BuildFilesystems.erofsCluster`, `CLUSTER_KIB` 16/64/128):
  `mkfs.erofs -C <bytes>`; absent = one block as AOSP. PQ84P01 vendor 1275 -> 1161 MiB at 64 KiB in 40 s. Other
  values are `INVALID_PACKAGE_OPTION`; never for uncompressed images.
- Each built image's files are measured (`du -sb`, `BuildFlashableZipStage.contentSize`); Build & Sign > Images shows
  files vs image and the % saved. A package over 4 GiB gets a zip64 note in Flashable members.
- Boot ramdisks unpack and repack inside `fakeroot` (`workbench/boot/<p>/fakeroot.state`): an init_boot ramdisk
  holds `/dev/console`, `/dev/null`, `/dev/urandom` device nodes a user cannot create; without the state, mkbootfs
  wrote them as empty files. Repack also refuses an `/init` that is not an executable ELF or a link to an executable file inside the ramdisk
  (`RamdiskCheck.badInit`).
  `mkbootimgArgs` drops only the trailing newline of the args file (an empty `--cmdline` value stays; init_boot has one).
- A/B OTA (`BuildSettings.packageType` FLASHABLE / AB_OTA / BOTH, `AbOtaSteps`, `AbOtaPackage.SCRIPT`): a Python 3
  (stdlib + openssl) payload writer in WSL, written to `work/package/ab/`. Full payload, major version 2, 2 MiB
  REPLACE/REPLACE_XZ ops (xz: no check, 1 MiB dictionary), exactly as PQ84P01's stock OTA; Virtual A/B as
  `AbOtaPackage.vab` (Android 15: lz4, COW v3, factor 65536) with `estimate_cow_size`/`estimate_op_count_max` per
  dynamic partition; a version (build timestamp) per partition. It is a PARTIAL update (dynamic partitions + signed
  boot chain from the staging dir): update_engine copies the firmware partitions from the running slot, so no
  firmware image is ever packaged. Signed with the platform key (otacerts.zip must hold its certificate). The zip is
  signed twice: `props` fills `ota-property-files` / `ota-streaming-property-files` (padded to
  `OtaMetadataWriter.PROPERTY_FILES_WIDTH`) and the second fill must find nothing to change (`OTA_LAYOUT`); `verify`
  re-checks payload_properties and both signatures. OTA only: the OTA is the main package (`zipRelPath`,
  `RuntimeKeys.ZIP_*`, artifact `AB_OTA_ZIP`); both: the flashable zip is main and the OTA is `AbOtaSteps.SHA256/SIZE`.
  Verified offline: payload-dumper-go extracts every partition byte-identical, openssl verifies both signatures.
  `AbOtaPackage.vab` follows the ROM's `ro.virtual_ab.*` (vendor build.prop, `VENDOR_BUILD_PROP`) where set.
  `out/manifest.json`'s entry names it as `"ota"` (filename, size, sha256, urls; with OTA only it repeats the main
  package). Publish copies/uploads it with the package (`ReleaseFiles.ota`, steps `export-ota`/`verify-ota`) and the
  GitHub manifest gets its release URL; split parts of either package keep the manifest from being published.
- Boot dtb (`BootOps.unpackDtb` / `BootOps.repackDtb`): a vendor_boot dtb is several FDTs back to back (PQ84P01:
  10) and dtc reads only the first. Unpack keeps `dtb.orig` and the first tree as `dtb.dts` (headed by the count, hash
  in `dtb.dts.sha`); repack restores `dtb.orig` byte for byte unless dtb.dts was edited, then the edited first tree
  plus the others unchanged. Before this, every vendor_boot repack kept only the first tree.
  Unpack also compiles `dtb.dts` back and compares it with the first tree byte for byte (`dtb.roundtrip`: `same` or
  `differs`); the dts header and the device tree card say which. PQ84P01 vendor_boot: trees 0 and 9 round-trip, 1-8 come
  back 53 bytes smaller. Repacking an edited tree that `differs` warns in the Output panel (dtc rewrote the whole tree).
- `importPatched` refuses an AVB footer avbtool cannot read and a ramdisk compression the boot kernel's `CONFIG_RD_*`
  does not unpack (`RamdiskCheck.unreadableRamdisk`, `RamdiskCompression.kernelName`).
- Extract: an image with no EROFS/ext4/F2FS superblock stops the build: `EMPTY_PARTITION` when it is zeros only
  (`cmp` against /dev/zero), else `UNKNOWN_FILESYSTEM`. Validator warns `NO_DEVICE_CHECK` when `assertModels` is empty.
- Fixed partition size (`BuildSettings.partitionSizeBytes`, ext4/F2FS only, whole blocks, not with free space):
  the image is built at that size; content that does not fit refuses (`PARTITION_TOO_SMALL`, in KiB). Edited in
  Build & Sign > Compression (KiB, "Use the stock size"). Sparse output (`BuildSettings.sparseImages`): a standalone
  image of the fastboot images zip goes in as `img2simg` output. Both are in the stage-5 cache key only when set.
- Archive browser (Extract > Archive layout, `ArchiveBrowser` + `ArchiveWorkbench`): any archive (workspace or a
  picked Windows file) and the archives inside it (zip/7z/rar/tar/gz/xz/zstd/bz2 by 7zz, lz4), with size, packed
  size and method; a member is unpacked into `out/toolkit/archive-cache` only after its first 512 bytes show an
  archive (a payload.bin is never unpacked). Selected members are copied to `out/toolkit/archive/`.
- Mount table (Assemble > Mount table): `AssemblySettings.disableDataEncryption` strips the encryption flags of
  the `/data` line in every fstab of `work/` (`FstabEditor`); the phone must be formatted once. The first-stage
  fstab in vendor_boot is not edited (verity there is off through the disabled vbmeta).
- Build safety: `fsck.erofs` checks every built image; the package writes only the device's boot partitions
  (never persist/efs); leaving a boot image out warns (`BOOT_IMAGE_LEFT_OUT`); a boot or init_boot ramdisk
  without `/init` is not repacked (`RamdiskCheck.missingInit`).
- Build: coverage gate (`BuildChecks.coverageRefusal`, refuses when a work-tree file has no fs_config or
  file_contexts entry), every built image is mounted, its sidecars (owner, mode, capabilities, label) compared with
  `work/configs` and its file list with `work/<p>` (`IMAGE_VERIFY_FAILED`), per-partition compression (`BuildSettings.partitionCompression`: `lz4`, `lz4hc,12` or `none`),
  extra packages (`BuildSettings.extraPackages`: `FullPackage` fastboot images zip, `Odin` AP tar with md5 trailer,
  both from a full `super.img`; `SUPER_OVERLAP` unless accepted in `acknowledgedWarnings`).
- Debloat presets (Debloat > Remove selections, `DebloatPresetStore` -> `FileDebloatPresetStore`,
  `<LOCALAPPDATA>/LtiRomGui/debloat/presets.json`): named picks kept by the app for any workspace. Entries are package
  names where known (manifests of work/, and of the backups in `restore/debloat` for apps the last build removed), else
  `partition:path`; applying or importing matches either (`RemovalListMatcher`), so a preset finds an app whose folder
  moved on another firmware. Import also takes plain text (one package or path per line) and a package map such as
  Universal Android Debloater's `uad_lists.json` (only its `Recommended` packages; PQ84P01 has 69 of them).
  Imported or applied apps go through the same checks as a pick by hand: protected apps and ones the device needs
  (`DebloatRisk` blockers) are listed, not picked. `etc/security/` (fs-verity BuildManifest.apk) is protected.
- Debloat > App map (`DebloatMap`, `DebloatMapPane`): for one app, the apps relying on it (left, arrows in) and what it relies on (right), coloured by the loss: stops starting (a required library), loses a feature (an optional one), loses a permission (`<uses-permission>` of a `<permission>` it declares), loses a skin (an overlay). A library or permission another app also declares or provides is no arrow (the framework redeclares many permissions); the framework (`android`) is never one. Run-time links (intents, bound services, providers) are in no file, so not drawn.
- Community lists: importing a package map with ratings (`uad_lists.json`) keeps it as a preset with `RemovalList.opinions` (rating + description per package) and picks nothing; each app row shows the rating beside its own verdict. "Pick what it recommends" applies it like a preset.
- Per-phone picks: every change of the picks is kept as the preset with `RemovalList.device` = the workspace device's codename; a new workspace of that phone with no picks offers them in a banner, matched by package name.
- Connected phone (Target panel, `PhoneProbe`, `FlashPlan`, `PhoneCard`): reads a phone attached to WSL through usbipd-win with the managed adb and fastboot (`getvar all` in bootloader/fastbootd, `getprop` over adb), and reboots it into a mode and waits for it. It never writes a partition. The project images are listed built (out/images, the signed boot chain in out/package/.stage, out/extra/super.img) apart from stock (firmware/extracted); a sparse image's written-out size comes from its header. `FlashPlanner.plan` maps the ticked ones to the phone: measured sizes and names when fastboot answered, else assumed from device.json (slotted except super and `IDENTITY`). It refuses identity/calibration/key partitions always, too big, no such partition (a logical one in the bootloader: "lives inside super"), two files to one partition, super with its members, a locked bootloader, a Virtual A/B merge in flight and another product; `BOOTLOADER` partitions need a named confirmation.
- Extra packages also: `OdinTar` (the AP without the MD5 line), `OdinLz4` (the LZ4 images alone in out/package/odin), `Payload` (the A/B OTA's signed payload.bin and payload_properties.txt; without an A/B package type the build refuses `PAYLOAD_NEEDS_AB_OTA`). Every extra package gets a `.sha256` whose line is in the build log.
- Output panel (`WorkbenchLog`, a Koin single the `WorkbenchRunner` writes to; `OutputPanel` under the Studio content): every workbench job logs its start, its end or why it was refused or cancelled, and `Job.report(level, text)` adds its own lines. OK/INF/WRN/ERR counts on one collapsed line; opened: filter per level, Copy, Clear. In memory, last 2000.
- Deodexer (Patches > Deodex, `ContentWorkbench.deodex(scope, file, dryRun, keepPrecompiled)`): scope services.jar / every jar and apk in framework/ / every app / one file. A package with its dex inside has stale precompiled files (`oat/<arch>/<name>.odex|vdex|art`, a framework jar's `boot-<name>.vdex`), removed with a restore point (an app's whole oat/, a jar's files one by one) unless kept; a dry run removes nothing. Code only in a VDEX is reported with its version (no vdexExtractor). Backups listed in the card with Restore. Assemble already purges precompiled files, so work/ of PQ84P01 has none (stock: 117 framework jars with stale odex/vdex).
- Will it build? (Overview, `Preflight`, `PreflightCard`): runs Build & Sign's own check generators (left-out partitions, filesystems, coverage, links, mount tables, kernel, unsigned APKs, kept partitions, extra packages) against the current settings and work/, re-planned as each value is read like the orchestrator does; only read steps run (a tool step with a result key, the coverage host step), nothing is written. Plus `DeviceConfigReadiness` errors. Each refusal code has a fix (`Preflight.FIXES`): a settings change saved at once, or the screen that fixes it. With mods enabled it also checks each mod's file operations against the assembled tree (`CheckModules` -> `FileMutationPort.previewAfter`, in plan order, each mod against what the earlier ones edited); each mod meets what the earlier ones left: text edits, copies (checked against the copied text; binary or over
  1 MiB: not checked, not refused), replaces and deletes; APK/JAR edits are only checked by the build, said as `MODS_PARTLY_CHECKED`; after a Patches run work/ holds the mods, so it says `MODS_NOT_CHECKED` instead. "Holds the mods" (`Preflight.patched`) = Patches recorded applied operations AND `.cache/work.fp` (`WORK_RECORD`) names Patches or Build as the stage that last left work/: a run through Assemble or Debloat leaves a clean tree although Patches' old `applied.json` stays. The lab and the mod check drop the Patches plan's "modules applied" check (`withoutApplyResult`): they replace the apply step it reads.
- Studio view (Settings > Appearance > "Studio view", `AppearanceSettings.simpleStudio`, saved as `pref_simple_studio`; Expert by default): Simple shows each stage's main panes only (`CanonicalStageDescriptors.SIMPLE`, 23 of 59; each stage's first pane is one, so a stage always opens on a shown pane), plus the pane open now, so a fix's link to another pane still works (`CanonicalStageDescriptors.visible`). Hidden panes keep their settings and still apply; only the stage tab bar is filtered (`StudioShellContent(simpleView)`).
- Vendor compatibility (Build & Sign and Preflight, `BuildChecks.vintfSteps`, `VintfCheck`): runs the pinned AOSP `checkvintf` from Setup > Tools > vintf-tools. The scan maps standalone and folded partitions, gathers VINTF fragments from packaged and flattened APEX modules, and passes the shipping API level and kernel facts when available. The scan uses applicable declarations in the selected firmware ZIP's `META/misc_info.txt`, including empty-SKU flags. Additional SKU combinations discovered in the assembled tree are checked provisionally and appear in Overview. A confirmed default mismatch can still stop the build when the archive has no usable SKU metadata. Missing selected partitions stop the build with a partition finding. Preflight shows Compatible, Incompatible, Incomplete or Not run with the missing inputs listed. An acknowledgement applies to one confirmed SKU pair and diagnostic for the current firmware and assembly inputs. The mismatch stays visible in Preflight, and the acknowledgements can be cleared in Build & Sign. The existing refusal for a missing SELinux compatibility mapping still applies. To verify the scanner against a stock extraction in WSL, run `python3 scripts/probes/vintf.py <workspace>/firmware/extracted` from LtiRomGui. The probe also checks an unmatched HAL, folded partitions and an unreadable APEX in a temporary fixture. Run `python3 -B scripts/probes/test_vintf.py` on Linux or WSL for synthetic regressions without any firmware or installed checker.
- If you build now (Preflight card, under the findings, `NextBuild`): "Check now" also reads the expected effect of the next build: the settings fields and mod versions changed since the newest succeeded run that made a package (its snapshot against the current one, `RunComparison.settingsChanges` / `modChanges`), which stages run and why (`StartPipelineRunUseCase.preview`, hashes work/ like a run start, so it lands after the findings) and the time and disk estimate (`RunEstimate.describe`, shared with the Run panel). Writes nothing. Stage names: `PipelineStageSequence.label`.
- Same phone (Preflight card, `SamePhoneSettings`): the other workspaces whose device has the same codename; "Use its settings" copies assembly, debloat, customization and build, without kernel overrides, tree edits and kept partitions (they belong to the old firmware).
- Rebuild only what changed (`ReusedImage`, EROFS only): a fingerprint of work/<p> (path, kind, size, mode, link and every file's md5; never times: Assemble, Debloat and the mods remake work/ each build), both sidecars and the recipe (compression, dedupe by kernel, cluster, block size, mkfs.erofs path, pipeline version) is compared with `out/images/<p>.recipe`; same -> the last image's footer is erased and it goes through the usual verify, hash and footer steps; the recipe is removed before mkfs and written after the footer, with the finished image's size, nanosecond times and inode, so an image put there by hand is not reused. Each step
  of the fingerprint scripts is checked on its own (never only a pipeline's last status). Hashing PQ84P01's system takes 6 s. Tests plan through `built(ctx)` (fingerprints "changed").
- Why it ran (`StageOutcome.whyRan`, Run panel): each stage's cache record also keeps its named inputs (`inputs=`: pipeline version, earlier stage key, tool pins, input files, its settings section field by field via `StageInputs`, device digest); on a cache miss the differences are written to the run before the stage clears its record.
- What will run? (Run panel, `PipelineOrchestrator.preview` via `StartPipelineRunUseCase.preview`): the next run's cache decisions per stage (`StagePreview`: reused, or why it runs) made by the same code as a run (`isCached`, `workGroupCheck`, `whyRan`) with a driver that persists nothing; reads cache records and hashes work/ like a run start, writes nothing. The card adds a time estimate (`RunEstimate`): for each stage that runs, its last 5 real runs in this workspace (cache hits ignored), median summed, shortest-longest as the range; a stage never run here is named as not counted. Disk: each run records the disk's free space when it starts and when it succeeds (`RuntimeKeys.DISK_FREE_BEFORE/AFTER`, `PipelineOrchestrator.succeed`); the estimate takes the net use of the newest run that executed at least the stages that run now (peaks during a run are not measured).
- Why the build stopped (Run panel, `FailureDiagnosis`): the failed stage's message (`<step>: CODE: text`) goes through `Preflight.diagnose`, so a refusal gets the same fix as in "Will it build?" (a setting saved at once, or the screen that fixes it), plus the last output lines.
- Mod lab (Patches > Enabled ordered modules, "Check against this firmware", `Preflight.lab` -> `LabModules` host step): every operation of the enabled mods in plan order, each against what the earlier ones left, as `LabRow`s (checked, refused with the reason, APK/JAR edit checked only by the build, left out by the mod). "Also check APK/JAR edits" (`LabModules.decode`) decodes each package once and applies every mod's edits of it in plan order in memory (`componentVerdicts`, `ApkJarMutationAdapter.apply(preview = true)`: nothing rebuilt, decode discarded): checked with the methods changed, refused, or not reached after a refusal. The preflight mod check (`CheckModules`) is a summary of the same rows (`ModuleHostSteps.labRows`). A package touched by both file-level operations and APK/JAR edits (`mixedComponentTargets`) is simulated in a sandbox when APK/JAR edits are checked (`sandboxVerdicts`): each such package is copied from work/ into `.cache/lab-sandbox` (one a mod adds starts absent; links are not followed), every mod's operations on it run there in plan order as the build runs them (file operations through `FileMutationAdapter`, APK/JAR edits decoded, edited and rebuilt), an operation after a refused one on the same package is not reached, and the sandbox is deleted after; work/ is never written. Without decoding they stay unchecked and say so. Cross-mod adapter calls use unique temporary operation IDs, mapped back to the original mod and operation in each row.
- Firmware upgrade assistant (Preflight card > Same phone > "Compare first", `FirmwareUpgrade`): before taking an older workspace's settings, compares the two firmwares (`UpgradeFactsOps.readFacts`: stock images and sizes in firmware/extracted, system build.prop fingerprint/release/patch) and reports each debloat pick missing from the new extracted tree, each mod operation that no longer fits (`Preflight.lab(to, carried)`, against the new assembled tree) and what stays behind (kernel overrides, tree edits, kept partitions). Reads both workspaces, writes nothing; the new one must be extracted (and assembled for the mods).
- Build report (Run panel > Verified Artifacts > "Build report", `BuildReport`): Markdown using the run's immutable `snapshotId`; a missing snapshot is reported, never replaced with today's settings. Packages are rehashed against the recorded digests. Signing keys: the fingerprints configured now next to the ones the run recorded signing with (a change is a problem). Mods, removed apps and the changelog come from the run's record; a run without one says so. Stages and tool versions come from the run, plus the newest phone check. Copy puts it on the clipboard.
- Run record (`RunRecord`, `records/<runId>/` in the workspace): a succeeded run copies the receipts of the stages that were part of it (`modules-plan.json`, `debloat-result.json`; a cached stage counts, work/ is the tree it left) and the signing keys' fingerprints when Build was (`keys.tsv`, always written, so its presence marks a run's own record). Written to `<dir>.partial` and renamed; an existing record is kept; links are never copied. A record that cannot be written does not fail the build. Settings, scripts, mod versions and the firmware hash are already in the snapshot.
- Compare runs (History > a run > "Compare with", `RunComparison`): the earlier run is "before"; settings field by field (`StageInputs.changes`, every stage, so firmware and scripts too), mod versions (lockfile), files the mods changed and apps removed (records), tool versions, signing keys, packages by name and hash, and each stage (cached or how long, and why it ran). Only what each run kept; never today's settings or work/.
- Run inspector (History > a run > "Inspect", `RunTimeline` + `RunComparison`): where the run's time went (each stage: duration, share of the stages that ran, start offset from the run, why it ran; its 3 slowest steps), then "Since the previous successful run" (the comparison with the newest succeeded run started before it, headings one level down). Steps keep `StageStep.label`/`startedAt`/`endedAt` since this was added (a step finished while no driver watched takes the service's end time); older runs show stages only.
- Phone check (Run panel > "Check the phone", `DeviceTest`): after the package was installed (a run without a package is refused, `DeviceTest.madePackage`), the one phone booted into Android is read over adb: the build installed (`ro.lti.timestamp` = the run's `RUN_TIMESTAMP`), boot completed, SELinux and verified boot (notes), crash-log processes since boot. Kept as `records/<runId>/device-check.json` (newest wins; a run older than records gets a folder with only that file). Built, installed and device-tested stay three states (`DeviceCheckResult.installed` / `passed`). History shows each run's newest check as a badge ("Phone: passed / problems / other build"), all read in one call (`RunRecord.deviceChecks`).
- Size goal (Debloat > Remove selections, top of the suggestions, `DebloatGoal`): "free about N MiB, keep apps named ..." proposes DebloatSuggestions largest first (any whose package or name holds a keep word is kept) until the goal, with why, what is unknown (run-time links), how far short (then size trials), "Pick these" through the normal pick checks and "Undo these picks".
- Size goal, compression half (`CompressionGoal`, `CompressionGoalCard` under the goal when the apps leave it short): trials the EROFS partitions that are built, largest stock image first, the size advisor's ways, and stops once the savings cover the shortfall; per partition the smallest result against "as set now" (a trial too: the last build's image came from another tree), with build times. "Use these" writes them like the advisor's Use (compression, dedupe and cluster per partition); "Undo" restores each partition's own entries. A system trial with dedupe takes 15+ minutes.
- Mod lab before/after: in the decode check each package's edited members are diffed (`LineDiff.hunk`: common start and end cut first, 3 lines of context, long unchanged runs folded) into `ComponentPatchReceipt.diffs`, sent on the package's first `LabRow.detail` (400 lines at most) and shown by "Show changes".
- Mod lab "By package" (`LabPackage`, `labByPackage`): the same rows grouped by the file they touch, packages several
  mods edit first; each `LabRow` also carries `methods` (full signatures; `shortMember` shortens them) and `files`
  (the decoded members its edits changed, from the receipts' diffs), on the package's first row.
- Mod update review (Plugins, `ModUpdates` + `ModUpdateReview`, `UpdateReviewDialog`): installing a newer version
  that would move workspaces (`PluginWorkspaceUsage.pendingMoves`) no longer moves them at once. The dialog shows,
  per version the workspaces use, what changes: options (`SettingDefinition.describe`), files it edits (operation
  kinds per target), devices (compatibility) and dependencies; per workspace "Check it" runs the mod lab on the
  relocked versions (`Preflight.lab`). "Move N workspace(s)" runs `updateAfterInstall`; "Not now" leaves them.
- Profiles (Run panel > Profiles, `BuildProfiles`, `FileBuildProfileStore`,
  `<LOCALAPPDATA>/LtiRomGui/profiles/<workspace id>.json`): a workspace's whole `ConfigurationSnapshot` saved under a
  name; Differences = `RunComparison.settingsChanges` + `modChanges` against the current settings; "Use it" copies
  every stage's settings into the current snapshot (its id and revision stay). Build queue (`BuildQueue`, a Koin
  single on the app scope): profiles in order, each applied, checked by `Preflight.check` (a blocking finding stops
  the queue with it), started through `StartPipelineRunUseCase` and waited for; a run that does not succeed stops
  the queue. "Stop after this build" starts no other. The queue lives while the app does.
- Provenance (`out/provenance.sbom.json`, also in `records/<runId>/`): written when a run that includes Build
  succeeds. Image entries are measured from `out/images` at that point (`image.<p>.sha256` is taken before the AVB
  footer, so it never matches the file); the SBOM is listed as an artifact only when it was written. Mods are matched
  to operations by `publisher:id` (`AppliedOperationSummary.mod`).
- Reproducible packages: Build normalises times to `REPRODUCIBLE_EPOCH` before zipping. Images in `out/images` go
  through `ReusedImage.TOUCH_KEEPING_RECIPES`, which renews the reuse recipe of an image that matched it, so the
  next build can still reuse it (a hand-placed image stays unmatched).
- Detached tools and drops show real data only: Partition Explorer (a dropped image's size and superblock), Diff
  Inspector (stock vs work/ `system/build.prop`, the newest run, its provenance verified once per finished run, and
  a dropped APK's signers via `ApkCertInspector` in WSL), Copilot (the newest run's log), super layout (lpdump of the
  stock super). A dropped mod bundle opens Plugins > Import and is inspected, never installed without review.
  Shell scripts kept in Kotlin raw strings with indentation must be `.trimIndent()`ed (`sh` and Python reject it).
- Stage logs (Run panel and History, clicking a stage in the timeline): log lines do not name their stage, so each
  stage records where its output begins (`StageOutcome.logStart`, set by `RunRepositoryImpl` when it first sees the
  stage running and kept across the driver's saves); `TimelineLogFilter` cuts the run's log between two starts. A run
  without them says so instead of showing the whole log. The timeline draws the stages as the chain they are.
- Motion lab (Settings > Motion lab, `docs/ui-moments-compose.md`): its raw colours and sizes live in `theme/Color.kt`
  (`MomentColors`) and `theme/Dimens.kt` (`MomentDimens`); `MomentTokens` only names them, so the literal rules hold.
  `config/compose/stability_config.conf` lists only types that are truly immutable (a registry with a mutable map is not).
- Command palette (`DefaultStudioCommands`): every command opens or does something real. Commands for features the
  palette cannot reach (extract, root patch, rebuild super, phone reboot) and the simulated Macro Pipeline Studio were
  removed; `MacroPipelineRunner` has no built-in recipe.
- Size advisor (Build & Sign > Partition layout, `SizeAdvisor`, `SizeAdvisorCard`): per EROFS partition, trial mkfs.erofs builds in workbench/trial (as set now, 64 KiB cluster, dedupe when the kernel is 6.1+, lzma when it decodes it), size and seconds each; advice = fastest whose signed size (`SizeAdvisor.signedBytes`: + AVB hashtree and footer) fits the room left in the super group, else smallest; kept partitions are not tried; "Use this" sets the partition's own compression/dedupe/cluster.
- Changelog draft (Release metadata > Changelog, `ChangelogDraft`): from work/modules/plan.json (mods and the files they changed), work/debloat/result.json (apps removed, MB freed), build type and property overrides.
- Phone vs device configuration (Connected phone, `PhoneDeviceCheck`): fastboot product, super size and boot-chain partition sizes measured by fastboot next to device.json, with "Use phone value" into the draft.
- Debloat suggestions (Remove selections, `DebloatSuggestions`): apps nothing in the ROM relies on (`DebloatMap`) or looks for by name (`queries`), no blockers or warnings, no boot receiver, not overlays, not protected; largest first; Pick goes through `toggleRemoval`.
- Run events (`DesktopRunFileStorage`, `<id>.events.jsonl`): one JSON string per event, so a multi-line output chunk
  stays one event on disk as in memory; older plain lines are read as they are. A stage's mirrored
  `stages/<stage>.log` starts when the stage starts and gets its last output when it stops (`onStageBoundary`).
- Image export (`COPY_ONE`): a link on the way, in the image or in the export folder, that leads out of either
  refuses the copy. Browse caches (sparse expansion, super members) are bound to the source's size, times and inode
  (`.src`), not to `-nt`. An F2FS browse tree in `workbench/browse/*.f2fs` is exempt from the scratch link scan.
- Owner rules (`OwnerRules.matches`): Android's `fnmatch` without flags (`*`, `?`, `[...]`), with
  `system/<partition>/` and `<partition>/` naming the same place; a binary record without its NUL ends the table.
- Mod packages: `PackageWriter` refuses a text member over the reader's cap and writes every entry at
  `DOS_EPOCH` (1980-01-01 00:00:02 local: 00:00:00 makes the JDK add a time-zone-dependent timestamp).
  Marketplace asset names need a `major.minor` version; only `github.com/owner/repo` itself is the latest-release
  shorthand. The author trust fingerprint frames every path and content by its length.
- Content > Rebuild removes the rebuilt package's precompiled files and profiles (only its own in a shared folder
  such as framework/), each with its own restore point. Flash plan: `persist_a` is judged as `persist`, and a
  logical partition is refused in the bootloader even when it lists one. Sidecar keys end at any whitespace.
- Tool library (`tool/`): `boundTo(context)` binds adb/fastboot commands to the
  selected serial and refuses another `-s`; the generator puts adb's and fastboot's global options before the
  subcommand (not gh's: they are inherited flags); regenerate with `./gradlew :tool:codegen:generateToolAdapters`.
  The remote repository refuses binary-stdout commands (its transport is text) and applies the workspace jail to
  streams; downloads are URL-encoded, refuse HTTP errors and are moved into place only when complete.
- Tool routing (every command goes through `:tool`): `:tool:command` is a pure KMP module
  (published in `sdkModules`, a leaf over `core:common`/`core:model`) holding `ToolId`, `PureToolCommand`, the
  parsers and the generated `*Command` classes; UseCase/CLI classes stay generated in `:tool:adapter:*`. Path
  options are `ToolPath`, emitted verbatim (`java.io.File` would turn `/home/…` into `\home\…` on Windows).
  `toStep()` refuses stdin and non-zero accepted exit codes, which a `StepCommand` cannot carry; checking tools (`test`, `cmp`, `grep`, `pgrep`) use `toCheckStep()` + `PipelineStep.Tool(..., acceptedExitCodes)` (or `.requireExitZero()` for assert-0 gates). Artifact checks read the host disk, so the remote repository skips them (`SafetyCheckInterceptor(checkHostArtifacts = false)`);
  signapk's invocation check replaces the generic input check. `checkToolBoundary` (part of `checkArchitecture`)
  counts raw `StepCommand(`/`ToolExecutionRequest(`, transport and local `WslCliExecutor` calls (by declared type,
  subtypes and aliases) and `"sh", "-c"` outside `tool/` against `config/architecture/tool-boundary.baseline`, per
  file; a rise or an unlowered drop fails. Lower it only with `-PwriteToolBoundaryBaseline=true`. `tool/specs/` holds
  103 trimmed tool specs (35 original + 68 the app runs); `:tool:codegen:extractToolSpecs` falls back to WSL Ubuntu
  on Windows, and specs use `preserveOptionOrder`/`afterArguments`/`attached` so generated commands reproduce real call
  sites (`7zz` maps to `ToolId.SEVEN_ZZ` and package `sevenzz`). A `--` option is always emitted after the other
  options; `outputType: "Boolean"` (test, cmp) returns exit 0 as the answer. Only tools the app itself runs get a spec:
  not apt/apt-get (Setup shows the user the sudo command) or the autotools that `./autogen.sh` runs. Internal `sh`
  scripts are typed operations (`PureToolOperation`); `./configure`, `./autogen.sh`, `gradle` have none. A checking tool becomes a step with
  `PipelineStep.Tool(cmd.toCheckStep(ws), label)`: its accepted codes (0 and 1) complete the step and the answer is
  `ctx.exitOf(key)`; `toStep()` still refuses it. The internal shell scripts live in `:tool:command` as typed
  operations (`PureToolOperation`, `io.ltirom.tooling.operations`: `RunRecord`, `Image`, `Mounts`, `Vintf`, `ToolStore`, …), with
  `ToolStoreOperationParityTest` checking store scripts. A
  script's catalog tool (avbtool, unpack_bootimg, …) is filled in by `toStep(pinnedTools = ctx.toolPaths)` through the
  operation's `pinnedToolArguments`. Every pipeline stage, toolkit extractor, `PipelineOrchestrator` and
  `PipelineArtifactCollector` builds its steps from typed commands and operations (baseline 0 there); user project
  scripts go through `ProjectScript.check/run`, and an assert-0 check (`test -f`) uses `toCheckStep(ws).requireExitZero()`.
  An option a call needs goes into the spec, never into `positionalArgs`. Outside `:tool` nothing builds a raw
  command (baseline empty): `core/data` runs typed commands/operations through `ToolRunPort` (`RemoteToolRunAdapter`,
  bound in `ToolingModule`) or, for the host's own `wsl.exe`, `LocalWslToolRepository`; `ToolProbe` probes native binaries
  directly under their own path via a private `PureToolOperation`; the tool store's scripts are
  `ToolStoreOps`/`ToolStore` and its tests run those operations' scripts (`StoreScripts.kt`).
- Debloat backups: `restore/debloat/<partition>/<path>` plus the sidecars in `restore/debloat/configs`; points in
  `restore/index.json` (`RestoreIndex`). Restoring copies the app back and merges its sidecar lines back.
- Risky features (`RiskyFeature`: kernel override, root patch, vbmeta flags, library patch, package
  rebuild) ask once per workspace;
  the answer is kept in `facts/acknowledgements.json`.
- Paths in the workspace: `linkInWorkspace` (`ports/WorkspaceLinks.kt`) finds a link among the folders and files the
  app makes, to three levels, leaving firmware contents alone (`work/<p>/*`). Every pipeline stage checks it before
  any cache record is cleared, and Publish, archive import and cancel's cleanup before they write. Every workbench job
  also refuses a link in `workbench/` (`Job.requireNoLinks`; ramdisk and APEX contents excepted, only Disk usage goes
  without), and a write to `out/toolkit` checks `requireFolderInside`, which also judges the permitted base. A new
  workspace folder the app writes to must not hold firmware links within three levels, or be added to the scan. That check does not judge the
  final path: a command replaces a link there (`rm` first, or publish with `mv -f -T`, never `cp -f` or a bare `mv -f`
  onto it). `scripts/probes/workbench-paths.sh` holds the behaviour checks: run it under Linux or WSL when these
  commands change (`wsl.exe -d Ubuntu -- dash scripts/probes/workbench-paths.sh`); pre-push runs its source check.
- Workspace files: `facts/basic_info.json`, `facts/partition_info.json` (written by Extract), `.job.lock` (one
  workbench job at a time; a lock from an earlier app session is stale).
- Step result keys (`RuntimeKeys`): `package.manifest`, `package.checksum.result`, `package.header.hex`,
  `extract.images`, `build.coverage`.
- Tools added to the catalog for the toolkit: `7zz` (7-Zip), `sdat2img.py`, `kptools` (KernelPatch); system packages
  `lz4`, `zstd`, `cpio`, `dtc`. Not available, so not offered: Linux magiskboot, delta_generator (no Seamless OTA
  output), vdexExtractor (deodex handles plain VDEX/ODEX only), simg2simg (split writes byte parts).
- Coroutines: a broad catch around a suspending call must not swallow cancellation. Use `runCatchingCancellable` (`core:common` `utils/Cancellation.kt`) instead of `runCatching`, or put `catch (e: CancellationException) { throw e }` before `catch (e: Exception)`; a catch that cleans up and rethrows needs neither. Repositories, managers and use cases expose `suspend` functions and do not launch in constructors; the one app-wide scope is `DomainModule`'s `CoroutineScope` (no other `SupervisorJob()` scopes except app-lifetime infrastructure: `PublishSessions`, `WslToolchainProvisioner`'s shared verification, `DesktopNativeNotifier`). File I/O started from a view model runs in `withContext(Dispatchers.IO)`.
- Tests: pure logic gets `kotlin.test` with real sample data; tool-backed steps are planned against
  `SimulatedExecutionPort` with real tool output. Gates (run sequentially, app closed): `detekt`,
  `verifyDesignSystemGuardrails`, `checkArchitecture` plus the touched module's `desktopTest --rerun-tasks`.

## Credits

LtiRom Studio Glass Theme System is built on:
- Compose Multiplatform (JetBrains)
- Haze (Chris Banes) - vendored glass/blur engine
- Skia Graphics Engine (Google)
- Material 3 Design Tokens (Google)
- WCAG 2.1 Accessibility Guidelines (W3C)
