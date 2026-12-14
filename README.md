# Patience

Klondike solitaire for Android.

- **Engine:** Rust (`engine/`): deal, rules, scoring, undo, hints and auto-finish, all unit tested.
- **App:** Kotlin + Jetpack Compose (`app/`). It calls the engine through a small JNI bridge.
- **Monitoring:** Sentry error and performance monitoring, which can be switched off.

## Playing

- **Tap** a card to send it to the best legal spot (foundation first, then the tableau).
- **Drag** a card, or a face-up run, to put it exactly where you want.
- **Tap the stock** to draw. When the stock is empty, tap it again to turn the waste back over.
- **Undo**, **Hint** and **New** are in the bottom bar. **Finish** lights up once every card is
  face up and plays the rest of the game for you.
- **Settings:** choose draw one or draw three, turn crash and performance reporting on or off,
  and see your stats.

Scoring follows the classic Windows rules: +10 to a foundation, +5 waste→tableau, +5 for turning a
card over, −15 foundation→tableau, and −100 (draw one) or −20 (draw three) for each pass through
the stock. Your game, time and stats are saved when the app goes to the background.

## Building

You need the Android SDK and NDK, JDK 17, and Rust with the Android targets and
[`cargo-ndk`](https://github.com/bbqsrc/cargo-ndk):

```sh
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android i686-linux-android
cargo install cargo-ndk
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/<version>

./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug           # build and install on a connected device
```

Gradle runs `cargo ndk` itself (the `cargoBuild` task) before every build.

To run the engine tests:

```sh
cd engine && cargo test
```

CI (`.github/workflows/android.yml`) runs the engine tests and builds debug and release APKs.
You can download them from the run's **patience-apks** artifact. If no release keystore is set
up, the release APK is signed with the debug key. To sign with your own key, set
`PATIENCE_KEYSTORE`, `PATIENCE_KEYSTORE_PASSWORD`, `PATIENCE_KEY_ALIAS` and `PATIENCE_KEY_PASSWORD`.

## Sentry

Sentry error and performance monitoring is built in. It covers crashes, ANRs, native crashes,
and engine panics, which are rethrown as Java exceptions. For performance, it traces app start,
activity and user-interaction transactions, plus custom `game.*` transactions for dealing,
restoring, saving and auto-finishing. Gameplay breadcrumbs are attached to error reports.

- **Turn it on** by giving the build a DSN, either `./gradlew assembleDebug -Psentry.dsn=https://…`
  or the `SENTRY_DSN` environment variable. In CI, set it as the `SENTRY_DSN` repository secret.
  Use `-Psentry.tracesSampleRate=0.2` to sample fewer traces (the default is `1.0`).
- **Turn it off** for a whole build by leaving the DSN empty, which is the default. Players can
  also turn it off in **Settings → Crash & performance reports**. No personal data is sent.

## Layout

```
engine/            Rust crate: game.rs (rules), api.rs (JSON facade), jni_bridge.rs
app/src/main/java/io/github/rgibert/patience/
  engine/          JNI bindings + Kotlin models
  ui/              Compose screen, cards, view model, settings
  telemetry/       Sentry setup and helpers
```
