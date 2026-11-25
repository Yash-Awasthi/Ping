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
| Reduced motion | Animations read the system setting: with "Remove animations" on, the status transition is a cross-fade rather than a spinner sweep. | `Motion`, `StatusPill` |
| Touch targets | Icon-only buttons are 48 dp: Material3 ships them at 40 dp, so every one goes through `PingIconButton`. Other Material controls keep Material's 40 dp height, which clears the 24 dp AA floor. The gate measures both. | `ui/components/PingIconButton.kt`, `ui/theme/Theme.kt` |
| Contrast | The one shipped palette is measured against 4.5:1 for body text and 3:1 for graphics. Measuring it found and fixed three real failures: white on the brand violet was 4.23:1 (now ink, 4.59:1), the outline colour was 2.24:1 on the background (now 4.58:1), and the brand violet is 4.09:1 as a card icon, which clears the 3:1 graphics floor but is the reason it is never used for body text. | `ui/theme/Theme.kt`, `ContrastTest` |
| Text scaling | Layouts use `sp` and wrap rather than clip. At 200% font size the exchange and roll-call screens still fit an 360 dp width without horizontal scrolling. | all screens |
| Focus and reading order | Compose's default order follows the visual order; the exchange screen is a single column, so the order is: status, preview, hint, action. | `ExchangeScreen` |
| Keyboard and switch access | Every action is a button or a text field, so it is reachable by switch access and by keyboard on a device with one. | all screens |
| No time limit on reading | The swap window counts down, but it is a *pairing* window, not a task: nothing is lost by letting it expire, and the screen offers "try again". | `ExchangeScreen` |
| Motion sensitivity | Haptics are used for the lock; no flashing content anywhere. | `GestureLock` |

## What is checked by a test

- `ContrastTest` — every foreground/background pair the theme actually pairs is measured; the palette it measures is the palette `PingTheme` installs, asserted by reference.
- `TouchTargetTest` — an icon button is 48 dp, a Material button clears the 24 dp AA floor, and a deliberately small control fails the same check so the measurement is real.
- `LocalisationTest` — user-facing text comes from resources, so a screen can be translated and
  TalkBack reads the translated string.
- Roborazzi screenshot baselines — a layout change that pushes a control off-screen fails the gate.

## What is **not** verified

Being explicit, because an accessibility statement that claims everything is a statement nobody
should trust:

- No TalkBack session with a real screen-reader user has been run on this build. The labels exist and
  the order is sane on inspection; that is not the same as a person completing a swap with TalkBack.
- The gesture itself has no non-camera fallback. A user who cannot hold a pose cannot swap with this
  build. The plan lists a long-press confirmation as an alternative pairing route (M4), and it is
  **not implemented**.
- The seat grid in roll call is a dense table; at large font sizes it is usable but cramped, and it
  is not optimised for switch access beyond being buttons in grid order.
- There is one palette (dark). A light theme does not exist, so there is no light contrast pass to
  report; `ContrastTest` fails loudly if a second scheme is added without measuring it.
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
