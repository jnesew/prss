# Build and test PRSS

[PRSS](../README.md) · [Release preparation](RELEASING.md) · [Dependency checks](SECURITY.md)

## Build and install

Use a patched JDK 17, Android SDK Platform 37.2, Build Tools 37.0.0 and
platform-tools. Set `JAVA_HOME` and `ANDROID_HOME` to those installations.
The app supports API 26 and later and targets API 36. Review Android 17
background refresh and navigation behavior before raising the target.

Run from the repository root in Bash. The first build needs network access
for the pinned Gradle wrapper and verified dependencies.

```sh
./build-local.sh
adb devices -l
adb -s SERIAL install -r dist/PRSS-debug.apk
```

Replace `SERIAL` with the chosen test device. Debug and release builds share
the same package ID and have different signers. Use a separate test device
or profile for development. Uninstalling or clearing data loses saved articles.

## Automated checks

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:lintRelease :app:assembleRelease :app:assembleDebugAndroidTest
python3 -B -m unittest discover -s scripts -p 'test_*.py'
```

The JVM tests cover feed parsing, authentication, redirects, retention and URL
redaction. The Python tests check audit and release tooling. The release task
checks [library notices](LICENSES.md) and writes an unsigned, optimized APK to
`app/build/outputs/apk/release/app-release-unsigned.apk`. Keep checksum
verification enabled. See [security checks](SECURITY.md) before distribution.

## Device checks

Use a disposable emulator with synthetic data. Install the debug build above,
then run the platform tests. Look for a final `PASS` in the output.

```sh
adb -s SERIAL install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s SERIAL shell am instrument -w \
  io.github.jnesew.prss.test/io.github.jnesew.prss.MigrationInstrumentation
```

These checks exercise Android Keystore, SQLite retention, offline restoration,
OPML, paging and screen state. For release acceptance, test the actual signed
APK on Android 8.0 and a recent Android version. Check a fresh install and,
when available, an upgrade from the previous release. Save an article, trigger
cleanup, disconnect and reopen it. Verify the text and read state survive.
Check private feed refresh, scheduled work, OPML filtering, larger text,
landscape layout and screen reader feedback.
