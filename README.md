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

You need JDK 17, the Android SDK with NDK `27.2.12479018`, and Rust with the Android targets and
[`cargo-ndk`](https://github.com/bbqsrc/cargo-ndk):

```sh
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android i686-linux-android
cargo install cargo-ndk
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/27.2.12479018

./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug           # build and install on a connected device
./gradlew testDebugUnitTest      # Rust engine tests + Kotlin unit tests
./gradlew lintDebug              # Android lint + rustfmt + clippy
```

Gradle runs `cargo ndk` itself (the `cargoBuild` task) before every build.

Build-time values are all optional. For each one, the precedence is `-P` Gradle property >
environment variable > `local.properties`:

| Value | Gradle property | Environment variable | `local.properties` |
|---|---|---|---|
| Sentry DSN | `sentryDsn` | `SENTRY_DSN` | `sentry.dsn` |
| Sentry traces sample rate (default `1.0`) | `sentryTracesSampleRate` | `SENTRY_TRACES_SAMPLE_RATE` | `sentry.tracesSampleRate` |
| Sentry auth token (mapping upload) | | `SENTRY_AUTH_TOKEN` | `sentry.authToken` |
| Version name / code | `appVersionName` / `appVersionCode` | `APP_VERSION_NAME` / `APP_VERSION_CODE` | |

### CI and releases

`.github/workflows/build.yml` runs on every pull request and every push to `main`, and can be
started by hand. Unit tests, lint and a debug build run as parallel jobs. The unit tests and lint
include the Rust engine's `cargo test`, `rustfmt` and `clippy`. A dry run of the release build
catches release setup errors. On pull requests, a comment links the test APK. Pushing a `v*` tag
also builds a release APK and publishes a GitHub release with both APKs. The shared setup is in
`.github/actions/setup` (JDK, Android SDK and NDK, Rust and cargo-ndk, Gradle).

Repository secrets:

- `SENTRY_DSN`, `SENTRY_AUTH_TOKEN`
- `PATIENCE_KEYSTORE_BASE64`, `PATIENCE_KEYSTORE_PASSWORD`, `PATIENCE_KEY_ALIAS`, `PATIENCE_KEY_PASSWORD`
  (release signing; without them the release APK is unsigned)

## Sentry

Sentry error and performance monitoring is built in. It covers crashes, ANRs, native crashes,
and engine panics, which are rethrown as Java exceptions. For performance, it traces app start,
activity and user-interaction transactions, plus custom `game.*` transactions for dealing,
restoring, saving and auto-finishing. Gameplay breadcrumbs are attached to error reports.

- **Turn it on** by supplying a DSN (see the table above). Without one, the app is built with
  Sentry off. Players can also turn it off in **Settings → Crash & performance reports**. No
  personal data is sent.
- With a Sentry auth token, release builds upload their ProGuard/R8 mapping to the
  `gibert/patience` Sentry project, so crash stack traces are readable. Without a token, the
  upload is skipped.

## Layout

```
engine/            Rust crate: game.rs (rules), api.rs (JSON facade), jni_bridge.rs
app/src/main/java/io/github/rgibert/patience/
  engine/          JNI bindings + Kotlin models
  ui/              Compose screen, cards, view model, settings
  telemetry/       Sentry setup and helpers
```
