# CalmCast 1.1.0 (build 9) · System bar audit

Collocation uses the same safe app viewport, pinned CalmSheet headers and inset-aware CalmDialog. Its player hides bottom navigation. Compact widths and large font scales switch the five tabs to labelled accessibility icons.

## What caused the overlap

The sheet could expand to the height of its Android window. The Material drag handle sits outside the sheet content, so adding top padding to the list alone left the handle exposed. Some sheet titles shared the scrolling area with their options.

## Window boundaries

| Scope inspected | Where the fix applies |
| --- | --- |
| Welcome, Home, Explore, Library, Settings, podcast, shelf, player, breathing, full transcript, mood history, on-device subtitles, preferences | The root Scaffold in App.kt draws its background edge to edge and insets and clips its children with safeDrawingPadding. The root owns the system insets for the mini-player, snackbar and tabs. Each destination receives the remaining space. |
| Full transcript | When vertical space is limited, search controls, the bounded list and pagination can scroll together. |
| Player options and its subpanels, Episode options, Sort & filter | CalmSheet in WindowLayout.kt applies safe drawing insets outside Material’s drag anchors. This caps the whole expanded sheet to the available height and keeps short sheets bottom aligned. Only the body scrolls. The handle, title, close control, optional back control and Done stay together. |
| New collection, mood check-in, preference picker, confirmation | CalmDialog in WindowLayout.kt insets the card within its own Android window. The text area scrolls. A short window or large text allows the whole card to scroll so actions remain reachable. |
| System icons | The splash uses light icons on a dark background. The activity chooses icon brightness from the active palette. Overlay windows use the background with the sheet scrim or dialog dim applied. Light and dark reference colors are covered by tests. |

The Compose layer reads status, navigation, caption, keyboard and display cutout insets at layout time. Scaffold and NavigationBar disable their duplicate inset padding inside the protected root. Remaining fixed margins are spacing within the layout. The manifest has one activity. All app-owned sheet and dialog windows are created in WindowLayout.kt. Android controls its own file picker, permission prompts and notification shade.

## Regression checks

InsetTest uses Robolectric's Android system bar presets and checks the activity's actual dispatched insets against the measured Compose bounds. Tests pull the sheet down and back to full expansion, bring the last option into view, compare the handle and header positions, and exercise the close controls. The player flow opens Episode options, then the New collection dialog, and scrolls to On-device subtitles in Subtitle settings. Explore exercises Reset filters and the close action.

All 12 inset tests passed on simulated Android 11 and Android 16 with mdpi displays. Each Android version ran the player flow in all four configurations below and the filter flow in both portrait configurations. The coordinates are measured pixels, with the origin at the top left. The bottom and right boundaries are exclusive.

| Window | Navigation | Usable horizontal range | Usable vertical range | Episode options row after scrolling |
| --- | --- | --- | --- | --- |
| 320 × 480 | Three buttons | 0–320 | 24–432 | 348–432 |
| 480 × 320 | Gestures | 0–480 | 24–296 | 212–296 |
| 320 × 480 | Gestures | 0–320 | 24–456 | 372–456 |
| 480 × 320 | Three buttons at left | 42–480 | 24–320 | 236–320 |

The full Player options sheet placed its handle area at y=24–72 and its header and close button at y=72–120. Their positions were unchanged after dragging and scrolling. See [JUnit results and measured bounds](evidence/android-host-tests.xml).

**Device verification remains open.** These tests simulate system bars. No physical phone was connected. Actual system icon rendering, keyboard behavior, manufacturer-specific bars and cutouts still need a device pass. The [manual checklist](TESTING.md#system-bar-regression-checks) covers these cases.
