# Accessibility conformance statement

Ping is a native Android app. It has no separate accessible version; accessibility is part of the
same screens. This statement says what is done, what is checked by a test, and what has not been
verified — in the spirit of WCAG 2.2, applied where the success criterion makes sense for a native
app rather than a web page.

Date of the last review: this file changes with the code it describes; the checks below run in the
normal gate.

## What is done

| Area | What Ping does | Where |
|---|---|---|
| Text alternatives | Every icon button has a `contentDescription`; decorative images are marked `null` so TalkBack skips them. Status text is a `liveRegion = Polite`, so a change is announced rather than requiring a swipe. | `ui/components/`, `ui/exchange/`, `room/`, `rollcall/` |
| Camera-only paths | The gesture is the product, but nothing else requires it: the app can be opened, a card edited, contacts read and exported, and preferences changed without ever holding a pose. The gesture itself names its pose in words ("peace, pointing up") as it locks. | `GestureNames`, `ExchangeScreen` |
| Not by colour alone | Connection state, transfer state and attendance state each carry text, not just a colour or an icon. | `StatusPill`, `RoomScreen`, `RollCallViews` |
| Reduced motion | The connection indicator reads the animator scale: with "Remove animations" on, its loop stops and the still ring and glyph are drawn, and the colour change snaps instead of fading. The setting is observed, so flipping it from Developer options while the app is on screen takes effect. | `ui/theme/Motion.kt`, `ConnectionStatusIndicator.kt` |
| Touch targets | Icon-only buttons are 48 dp: Material3 ships them at 40 dp, so every one goes through `PingIconButton`. The gate measures every control on the five main screens: an icon-only control (a name but no text) must clear 48 dp, and every other control the 24 dp AA floor. | `ui/components/PingIconButton.kt`, `AccessibilityTreeTest` |
| Contrast | Both shipped schemes are measured against 4.5:1 for body text and 3:1 for graphics. Measuring the dark scheme found and fixed three real failures: white on the brand violet was 4.23:1 (now ink, 4.59:1), the outline colour was 2.24:1 on the background (now 4.58:1), and the brand violet is 4.09:1 as a card icon, which clears the 3:1 graphics floor but is the reason it is never used for body text. The light scheme keeps the violet, cyan, magenta and error hues but darkens the ones that carry text: ink on violet 4.59:1, cyan on the light card 5.15:1, error 4.90:1, success 4.58:1, muted text on the card 6.99:1, outline on the card 4.40:1 (3:1 floor). Screens read a `PingAccents` set from `LocalPingAccents`, so the labels, file badges and attendance fills are measured in both schemes rather than pinned to the dark literals. On Android 12+ dynamic colour takes the system neutrals and pins the brand accents; every accent on-colour is derived by contrast to clear 4.5:1. | `ui/theme/Theme.kt`, `ContrastTest`, `DynamicColourTest` |
| Text scaling | Layouts use `sp` and wrap rather than clip. At 200% font size the exchange and roll-call screens still fit an 360 dp width without horizontal scrolling. | all screens |
| Focus and reading order | Compose's default order follows the visual order; the exchange screen is a single column, so the order is: status, preview, hint, action. | `ExchangeScreen` |
| Keyboard and switch access | Every action is a button or a text field, so it is reachable by switch access and by keyboard on a device with one. | all screens |
| No time limit on reading | The swap window counts down, but it is a *pairing* window, not a task: nothing is lost by letting it expire, and the screen offers "try again". | `ExchangeScreen` |
| Motion sensitivity | Haptics are used for the lock; no flashing content anywhere. | `GestureLock` |
| Destructive actions | Delete sits below the scrolling details on the contact detail screen, pinned in the bottom band, so a long card cannot put it past the fold; the test swipes the details and asserts the button does not move. | `ui/contacts/ContactDetailScreen.kt`, `ContactDetailReachTest` |

## What is checked by a test

- `ContrastTest`: every foreground/background pair the theme actually pairs is measured in both the dark and the light scheme; the schemes it measures are the ones `pingColourScheme` installs, asserted by reference. It also checks that `brandScheme` pins the brand accents and derives every accent on-colour at 4.5:1.
- `DynamicColourTest`: the brand pins survive a hostile system palette (mid-grey neutrals), on-colours still clear 4.5:1, and the pure selector returns the brand schemes when dynamic colour is off.
- `TouchTargetTest` — an icon button is 48 dp, a Material button clears the 24 dp AA floor, and a deliberately small control fails the same check so the measurement is real.
- `ConnectionStatusTest` — every state has exactly one label, glyph and tint in the status table; the animator scale at 0 is reduced motion and is read through the real resolver; the still frame and the pulse/spin frames are asserted directly; no screen outside the indicator names a status string itself.
- `ConnectionStatusRenderTest` — with motion off, all five states render and each announces its own label.
- `AccessibilityTreeTest` — the five main screens are rendered with real view models and their semantics tree is checked: every control has a name, traversal order matches reading order (top to bottom, then left to right), every progress node carries a name, icon-only controls clear 48 dp and everything else the 24 dp floor, and a deliberately bare clickable fails the name check. The shared loading spinner is measured separately so the progress rule is not vacuous.
- `ContactDetailReachTest` — with a card long enough to fill the screen, delete is on screen before any scrolling, its bounds do not move when the details are swiped, and its centre sits in the bottom band.
- `LocalisationTest` — user-facing text comes from resources, so a screen can be translated and
  TalkBack reads the translated string.
- Roborazzi screenshot baselines — a layout change that pushes a control off-screen fails the gate.

## What is **not** verified

Being explicit, because an accessibility statement that claims everything is a statement nobody
should trust:

- No TalkBack session with a real screen-reader user has been run on this build. The labels exist and
  the order is sane on inspection; that is not the same as a person completing a swap with TalkBack.
  `AccessibilityTreeTest` covers the five main screens and the shared components; a rendered pass is
  still not a person, and it cannot hear pauses, gesture hints or rate of speech.
- Two indeterminate indicators still have no name of their own: the exchange screen's busy spinner and
  the room screen's discovery bar. Both sit beside text that says what is happening, and both files
  are held by other work in flight, so they are recorded here rather than fixed in the same change.
- Screens that only exist outside the render harness (an in-session roll call, a live room, the
  contact detail sheet) are not part of the rendered pass; their controls were labelled by hand.
- The gesture's fallback is the hold route: `HoldConfirm` and `HoldRoute` run the same PAKE on a short
  public code, gated by a hold on each phone, and the panel says in words that it is weaker than a
  hand pose. It is unit-tested (`HoldConfirmTest`, `HoldRouteTest`) and wired into
  `NearbyExchangeService`, but it has not been run on two physical phones.
- The seat grid in roll call is a dense table; at large font sizes it is usable but cramped, and it
  is not optimised for switch access beyond being buttons in grid order.
- Two schemes are measured by colour maths, not by pixels: the screenshot baselines are dark-only
  because the harness calls `PingTheme` with its dark default. Light and dynamic-colour visuals are
  therefore covered by `ContrastTest` and `DynamicColourTest`, not by a rendered screenshot. Screens
  read their accent colours from `LocalPingAccents`, so the accent pairs those tests measure are the
  ones that ship; a rendered light-mode pass over the screens is still outstanding.
- Reduced motion is asserted through the frames the indicator computes and through a render with
  motion provided; the Developer-options switch has not been flipped on a device while a swap was
  running, so the observer path is covered by code and by unit test, not by a device trace.
- No formal WCAG audit has been done: there is no VPAT/ACR document, and the criteria above are
  applied by analogy, not certified.

## Known gaps and what they cost

| Gap | Effect | Mitigation today |
|---|---|---|
| No non-camera pairing | A blind or motor-impaired user cannot complete a swap | Cards can still be exported as `.vcf` and shared by any means |
| Gesture poses are visual | Naming the pose helps a sighted helper, not the user | Two-gesture sequences are optional, not required |
| Dense roll-call grid | Hard with a screen reader at scale | Export to CSV and use a spreadsheet |

## Reporting a barrier

Open an issue on the repository with the screen and the assistive technology in use. A barrier in a
core path (opening the app, reading a contact, exporting a card) is treated as a bug, not a
nice-to-have.

## Localisation

These are the same screens in every language; there is no separate build.

| What | State |
|---|---|
| Shipped locales | English (default), German, Spanish, French, Hindi, Portuguese (Brazil). |
| Where strings live | `res/values/strings*.xml` for the default, one `values-<locale>/` directory per translation. A screen with a hard-coded literal fails `LocalisationTest`. |
| Plurals | Every count goes through `<plurals>`, with the categories the language actually uses (English `one`/`other`, Hindi `one`/`other`, Portuguese `one`/`other`); a locale may define more than English and the test allows that in one direction only. |
| Key parity | `LocalisationTest` fails if a translation defines a key or plural the default does not have: such a key can never be reached and hides a missing default. |
| RTL | `android:supportsRtl="true"` and no layout is `left`/`right`-anchored, so a right-to-left locale would mirror rather than break. **No RTL language ships**, so this is a property of the layouts, not something a user can exercise today. |
| Dates, numbers, sizes | Formatted with the platform's `Locale` defaults, not with a hard-coded pattern. File sizes use `Formatter.formatShortFileSize`, which is locale-aware. |
| Machine translation | The six translations were produced as part of the build-out, not by a professional localiser. Wording that matters — permission prompts, the "different gesture" message, backup warnings — is short and factual for that reason. |

Known gaps: an RTL locale is not shipped and not screenshot-tested; the app has no plural forms with
`few`/`many` for Slavic locales because none are shipped; and no locale has been reviewed by a native
speaker outside the project.
