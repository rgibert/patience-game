import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// ---- Sentry configuration (error + performance monitoring) ----------------------------------
// The DSN is baked in at build time. An empty DSN builds an app with Sentry switched off; the
// player can also switch it off at runtime in Settings.
val sentryDsn: String = (findProperty("sentry.dsn") as String?)?.takeIf { it.isNotBlank() }
    ?: System.getenv("SENTRY_DSN").orEmpty()
val sentryTracesSampleRate: String = (findProperty("sentry.tracesSampleRate") as String?) ?: "1.0"

// ---- Rust engine ------------------------------------------------------------------------------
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

android {
    namespace = "io.github.rgibert.patience"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.rgibert.patience"
        minSdk = minSdkVersion
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        buildConfigField("String", "SENTRY_DSN", "\"$sentryDsn\"")
        buildConfigField("double", "SENTRY_TRACES_SAMPLE_RATE", sentryTracesSampleRate)

        ndk { abiFilters += rustAbis }
    }

    signingConfigs {
        create("release") {
            val ks = System.getenv("PATIENCE_KEYSTORE")
            if (ks != null) {
                storeFile = file(ks)
                storePassword = System.getenv("PATIENCE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("PATIENCE_KEY_ALIAS")
                keyPassword = System.getenv("PATIENCE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without a release keystore, sign with the debug key so the APK still installs.
            signingConfig = if (System.getenv("PATIENCE_KEYSTORE") != null) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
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
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

tasks.named("preBuild") { dependsOn(cargoBuild) }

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

    implementation("io.sentry:sentry-android:8.68.0")
}
