# Screenshots: before the M5.4 interface pass

Five PNGs, one per main screen, taken before the M5.4 interface pass. They are a read-only record
of the UI as it looked at the commit below. Do not edit them by hand.

- `home.png` - home screen with the share, room, practice and roll call entry points.
- `contacts.png` - contacts list with three fixture contacts.
- `profile.png` - profile screen for the fixture profile.
- `exchange.png` - exchange screen in its first state, camera permission not granted.
- `practice.png` - practice screen at its initial state.

## Render configuration

Rendered on the JVM by Robolectric (SDK 34, NATIVE graphics) and written by Roborazzi from
`app/src/test/java/com/ping/app/ui/screenshots/ScreenshotTest.kt`. Window qualifiers are
`w411dp-h891dp-xxhdpi`, the theme is `PingTheme` with the app's single shipped dark color scheme,
and the data is the fixture contacts and profile defined in that test.

## Provenance

Recorded at commit `32f544af044e01be5fc729ad5ccb2af65ebd3cf5`, where `:app:verifyRoborazziDebug`
compared all five against the code with 0 pixel differences.

These files are byte-identical copies of `app/src/test/screenshots/`:

- `home.png` <- `com.ping.app.ui.screenshots.ScreenshotTest.home.png`
- `contacts.png` <- `com.ping.app.ui.screenshots.ScreenshotTest.contacts.png`
- `profile.png` <- `com.ping.app.ui.screenshots.ScreenshotTest.profile.png`
- `exchange.png` <- `com.ping.app.ui.screenshots.ScreenshotTest.exchange.png`
- `practice.png` <- `com.ping.app.ui.screenshots.ScreenshotTest.practice.png`

## Refreshing

Run `./gradlew :app:verifyRoborazziDebug` first to confirm the checked-in baselines still match
the code, then run `scripts/baselines.sh` to copy them here again.

The live gate is CI's `verifyRoborazziDebug`, which compares the code against
`app/src/test/screenshots/`. These copies are documentation only and are not checked by CI.
