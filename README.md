# Dual Space

Android app that runs a second copy of apps already installed on the phone (WhatsApp, Telegram, etc.) inside a virtual space, using the open-source BlackBox engine (ALEX5402/NewBlackbox, Apache-2.0).

- Package: `com.muraly.dualspace`
- UI: Kotlin + classic Views (Material 3). Add app, open, add-to-home-screen shortcut, remove clone.
- Multiple spaces (virtual users), switchable from the menu; install any APK file straight into a space.

## How the build works

`.github/workflows/android.yml` clones the engine into `engine/` on every run, reuses the engine's own Gradle wrapper, version catalog and `gradle.properties` (so Gradle/AGP/Kotlin versions match what the engine was written for), then builds `:app:assembleDebug`, signs it with the committed `debug.keystore` (same key every build, so updates install over the old version) and publishes `DualSpace.apk` as a GitHub Release.

Push to the `master` branch (what `newrepo` creates) or run the workflow by hand.

## If the first build fails

All engine calls are in `DualApp.kt` and `Engine.kt`. The assumed imports are:

```
top.niunaijun.blackbox.BlackBoxCore
top.niunaijun.blackbox.app.configuration.ClientConfiguration
```

If the compiler says they do not exist, search the cloned engine for `class BlackBoxCore` and `class ClientConfiguration` and fix the two import lines. The engine's own `app` module (engine/app) shows the correct usage.

## Limits

- Banking and Play Integrity apps usually refuse to run in a clone.
- "Continue with Google" login may fail inside a clone; use email login.
- Sideload only. The engine needs targetSdk 28, which Play Store rejects.
