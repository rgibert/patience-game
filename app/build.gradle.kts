import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("io.sentry.android.gradle")
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}

/**
 * Build-time value lookup. Precedence: -P<gradleProp> > <ENV> env > local.properties <localKey>.
 * Returned escaped for use inside a BuildConfig string literal.
 */
fun buildValue(gradleProp: String, env: String, localKey: String): String =
    (
        providers.gradleProperty(gradleProp).orNull
            ?: providers.environmentVariable(env).orNull
            ?: localProperties.getProperty(localKey)
            ?: ""
    ).trim()
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")

// Optional Sentry DSN. Sentry stays disabled when none is supplied.
val sentryDsn = buildValue("sentryDsn", "SENTRY_DSN", "sentry.dsn")

// Fraction of transactions sent for performance monitoring.
val sentryTracesSampleRate = buildValue("sentryTracesSampleRate", "SENTRY_TRACES_SAMPLE_RATE", "sentry.tracesSampleRate")
    .toDoubleOrNull() ?: 1.0

// Org auth token for uploading ProGuard/R8 mappings. Never commit it; CI reads
// it from the SENTRY_AUTH_TOKEN secret. Without it, mappings aren't uploaded.
val sentryAuthToken = providers.environmentVariable("SENTRY_AUTH_TOKEN").orNull
    ?: localProperties.getProperty("sentry.authToken")

val releaseKeystorePath = providers.environmentVariable("PATIENCE_KEYSTORE_FILE").orNull

fun versionCodeFor(versionName: String): Int {
    val match = Regex("""^(\d+)\.(\d+)\.(\d+)""").find(versionName)
        ?: throw GradleException(
            "appVersionName \"$versionName\" must start with major.minor.patch",
        )
    val (major, minor, patch) = match.destructured
    return major.toInt() * 1_000_000 + minor.toInt() * 1_000 + patch.toInt()
}

// Set by CI: the tag's version on tagged builds, the short commit SHA otherwise.
val suppliedVersionName = (
    providers.gradleProperty("appVersionName").orNull
        ?: providers.environmentVariable("APP_VERSION_NAME").orNull
)?.trim()?.removePrefix("v")?.ifEmpty { null }

val appVersionName = suppliedVersionName ?: "0.1.0"

val appVersionCode = (
    providers.gradleProperty("appVersionCode").orNull
        ?: providers.environmentVariable("APP_VERSION_CODE").orNull
)
    ?.toIntOrNull()
    ?: versionCodeFor(appVersionName)

// Short commit SHA for local debug builds, which get no version from CI.
val gitSha = runCatching {
    providers.exec {
        commandLine("git", "rev-parse", "HEAD")
        isIgnoreExitValue = true
    }.standardOutput.asText.get()
}.getOrNull().orEmpty().trim().take(7).ifEmpty { "dev" }

// ---- Rust engine ------------------------------------------------------------------------------
// Built for every ABI by cargo-ndk before each Android build. The engine's tests run with the
// unit tests, and rustfmt + clippy run with lint.
val rustAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
val engineDir = rootProject.file("engine")
val rustJniLibs = layout.buildDirectory.dir("rustJniLibs")
val minSdkVersion = 24

val cargoBuild by tasks.registering(Exec::class) {
    group = "build"
    description = "Builds the Rust solitaire engine for every Android ABI with cargo-ndk."
    workingDir = engineDir
    val outDir = rustJniLibs.get().asFile
    commandLine(
        listOf("cargo", "ndk") +
            rustAbis.flatMap { listOf("-t", it) } +
            listOf("-P", minSdkVersion.toString(), "-o", outDir.absolutePath, "build", "--release"),
    )
    inputs.dir(engineDir.resolve("src"))
    inputs.file(engineDir.resolve("Cargo.toml"))
    inputs.files(engineDir.resolve("Cargo.lock")).optional()
    outputs.dir(outDir)
}

val cargoTest by tasks.registering(Exec::class) {
    group = "verification"
    description = "Runs the Rust engine's unit tests."
    workingDir = engineDir
    commandLine("cargo", "test", "--locked")
}

val cargoFmtCheck by tasks.registering(Exec::class) {
    group = "verification"
    description = "Checks the Rust engine's formatting."
    workingDir = engineDir
    commandLine("cargo", "fmt", "--check")
}

val cargoClippy by tasks.registering(Exec::class) {
    group = "verification"
    description = "Lints the Rust engine with clippy."
    workingDir = engineDir
    commandLine("cargo", "clippy", "--locked", "--all-targets", "--", "-D", "warnings")
}

android {
    namespace = "io.github.rgibert.patience"
    compileSdk = 35
    // Must match the NDK installed by .github/actions/setup.
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "io.github.rgibert.patience"
        minSdk = minSdkVersion
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName

        buildConfigField("String", "SENTRY_DSN", "\"$sentryDsn\"")
        buildConfigField("double", "SENTRY_TRACES_SAMPLE_RATE", sentryTracesSampleRate.toString())

        ndk { abiFilters += rustAbis }
    }

    signingConfigs {
        // Release signing is optional. CI supplies these environment variables
        // from repository secrets; without them the release APK is unsigned.
        if (!releaseKeystorePath.isNullOrBlank()) {
            create("release") {
                storeFile = file(releaseKeystorePath)
                storePassword = providers.environmentVariable("PATIENCE_KEYSTORE_PASSWORD").orNull
                keyAlias = providers.environmentVariable("PATIENCE_KEY_ALIAS").orNull
                keyPassword = providers.environmentVariable("PATIENCE_KEY_PASSWORD").orNull
            }
        }
    }

    buildTypes {
        // APP_VERSION is what the app shows (Settings, Sentry release).
        // Tagged builds show the release version in both build types; untagged
        // debug builds show the commit SHA.
        debug {
            buildConfigField("String", "APP_VERSION", "\"${suppliedVersionName ?: gitSha}\"")
        }
        release {
            buildConfigField("String", "APP_VERSION", "\"$appVersionName\"")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets["main"].jniLibs.srcDir(rustJniLibs)

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

tasks.named("preBuild") { dependsOn(cargoBuild) }
tasks.withType<Test>().configureEach { dependsOn(cargoTest) }
tasks.matching { it.name == "lintDebug" }.configureEach { dependsOn(cargoFmtCheck, cargoClippy) }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.06.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")

    // sentry-android includes the NDK integration, which catches native (Rust) crashes.
    implementation("io.sentry:sentry-android:8.68.0")

    testImplementation("junit:junit:4.13.2")
    // The Android stubs' org.json does nothing in JVM tests; use the real one.
    testImplementation("org.json:json:20250517")
}

// The Sentry Gradle plugin is used only to upload ProGuard/R8 mappings so
// release stack traces are readable. The SDK is declared above and initialised
// manually, so auto-install and bytecode instrumentation stay off.
sentry {
    org.set("gibert")
    projectName.set("patience")
    authToken.set(sentryAuthToken)
    includeProguardMapping.set(true)
    autoUploadProguardMapping.set(!sentryAuthToken.isNullOrBlank())
    autoInstallation {
        enabled.set(false)
    }
    tracingInstrumentation {
        enabled.set(false)
    }
    includeSourceContext.set(false)
    telemetry.set(false)
}
