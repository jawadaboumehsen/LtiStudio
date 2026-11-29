# UI Moments in the Compose design system

The reference's 36 interactions live in `core/designsystem/component/moments`, with their palette, dimensions and typography in `theme/MomentTokens.kt`. No Swift, web view, new backend, assets downloaded at runtime, or extra Gradle module is involved.

## Reusable components

`UiMoment` identifies each of the 36 visual components. `MomentVisual(moment, phase = { ... })` renders a caller-owned pose without starting a timer. It reads the pose in draw, so gesture/animation state does not recompose the surrounding UI every frame. `MomentAnimation(moment, clock = ...)` supplies autoplay, optionally using a caller-owned shared clock.

| Row | Components |
| --- | --- |
| 1 | Bars Fade, Bloom Toggle, Snap Grid, Card Fan, Gooey Tab Bar, Blocks Scale |
| 2 | Stretch Toggle, Merge Drops, Paper Plane, Detent Dial, Domino Row, Pebble Rating |
| 3 | Jelly Pad, Swipe Confirm, Bookmark, Depth Stack, Menu Morph, Elastic String |
| 4 | Ripple Pad, Worm Dots, Download Ring, Leaf Tabs, Bell Toggle, Ink Switch |
| 5 | Rocker Switch, Scrub Wave, Squash Play, Rubber Search, Odometer, Tide Progress |
| 6 | Eclipse Half, Magnet Grid, Checklist, Flip Coin, Radial Menu, Dot Revolve |

Production controls expose application meaning separately from illustration timing:

- `MomentSwitch`: controlled `checked`/`onCheckedChange`, enabled state, switch semantics and Stretch/Bloom/Ink/Rocker styles. It animates changes requested by the caller; it never toggles itself.
- `MomentActivityIndicator`: Bars Fade, Blocks Scale, Eclipse Half or Dot Revolve. These styles mean indeterminate work and never simulate a successful result.
- `MomentProgressIndicator`: real nullable progress, Download Ring or Tide styles, progress semantics. Missing/non-finite progress remains indeterminate. A full ring does not announce installation success.

## Actual app adoption

| Component | Application use |
| --- | --- |
| Dot Revolve | `GlassLoadingStatus`, used by loading/saving states across the app |
| Bars Fade | Loading-placeholder headers while section data is arriving |
| Eclipse Half | Busy `GlassButton` controls, including checks and installation actions |
| Download Ring | Tools' `OperationProgressCard`, driven by its actual operation percentage |
| All 36 | Settings → Motion lab, for inspection and reuse |

The remaining illustrative styles are available through the design-system API and the in-app lab; they are not substituted for unrelated workspace actions. In particular, a decorative Send/Sent loop does not drive publishing, and a decorative confirmation/checklist does not bypass a real build check.

## Motion and lifecycle

The opt-in gallery uses one monotonic frame clock for every tile and the progress line. Integer cycle counts synchronize the complete board every twelve seconds. Pose calculations use that clock while text layouts and drawing paths are retained. The clock stops when the gallery leaves composition. Normal production loading indicators retain the app's low-frequency update policy rather than creating a display-rate animation throughout Studio.

Tap a tile to expand it, tap the expanded card to close, or swipe/press arrow keys to browse. The previous/next buttons wrap from 01 to 36. Tap the title to restart, or the footer status to pause/resume. Escape closes the expanded card; R restarts. These controls also have semantic labels and button roles. Reduced motion freezes decorative loops and removes the expansion spring.

The 1080 × 1350 reference canvas scales uniformly to fit the available desktop content area, including shorter windows. Real Settings controls and operation labels keep their ordinary layout and semantics.

Reference: [UI Moments](https://www.vibecodeapp.com/templates/ui-moments) and the detailed brief supplied in this chat. The Compose implementation uses local system typography and Canvas geometry. No pixel-perfect equivalence or measured 60-fps result is claimed.

## Verification

The targeted suite covers all 36 renderers and expanded cards, a full twelve-second animation cycle, wrapping navigation, swipes, pause/resume/reset, controlled switch state, all four switch/loading styles, finite and indeterminate progress, and entering/leaving the Settings lab. It also runs the existing reduced-motion tool-install progress fixture. These are 11 tests; they do not constitute a full application regression suite.

The Gradle-launched desktop app was inspected at 1200 × 816. The full board fits, cards expand, arrow keys and swipes navigate, Escape returns to the board, and the footer pauses the loop. Inspection found a Windows system-font title overlap, corrected by fitting the title within its own column and right-aligning the captions. No screenshot baselines were regenerated.

The rebuilt app confirmed that correction. Both Appearance switches changed the real glass/motion preferences, and both were restored to their original enabled values. Leaving and reopening Motion lab rendered the board again.

The design-system guardrail, architecture and detekt checks pass (the reference palette and sizes are `MomentColors` in `theme/Color.kt` and `MomentDimens` in `theme/Dimens.kt`; `MomentTokens` names them). Existing Skiko version warnings remain outside this change. Device, firmware, publication and installation flows were not triggered to demonstrate decorative components.
