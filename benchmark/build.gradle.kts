plugins {
    // The application plugin already puts the test plugin on the classpath, so the version is not
    // restated here: two versions of the same plugin classpath is a build error.
    id("com.android.test")
    alias(libs.plugins.ktlint)
}

// Benchmark module: it instruments the app from outside, so it is a test-only APK with no code of
// its own shipped anywhere. Kept out of the normal gate — these tests need a device and take
// minutes per metric — and run with `./gradlew :benchmark:connectedBenchmarkAndroidTest`.
android {
    namespace = "com.ping.app.benchmark"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        minSdk = 26
        targetSdk = 37

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // An emulator is not a phone: its frame pacing and disk speed are not representative, and
        // the library refuses to run there unless it is told the numbers are for a trend, not a
        // budget. The results file says so too (docs/perf.md).
        testInstrumentationRunnerArguments["androidx.benchmark.suppressErrors"] = "EMULATOR,LOW-BATTERY,UNLOCKED"

        // The app has two transport flavours; the benchmark measures the one that ships to Play and
        // GitHub, because that is the build whose numbers matter.
        missingDimensionStrategy("transport", "play")
    }

    buildTypes {
        // The baselineprofile plugin already created app:benchmarkRelease for this purpose: release
        // rules, a debug key so it installs without the release keystore, profileable, and no
        // coverage instrumentation. Measuring any other variant would measure a different app.
        create("benchmarkRelease") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    // Benchmark modules measure the app, so they are instrumented into the app's process.
    targetProjectPath = ":app"
    experimentalProperties["android.experimental.self-instrumenting"] = true

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

// This project locks its own configurations: Isolated Projects forbids configuring another
// project's locking, and a benchmark result that moves because a dependency moved is not a result.
dependencyLocking {
    lockAllConfigurations()
}

tasks.register("resolveAndLockAll") {
    notCompatibleWithConfigurationCache("Traverses every configuration to write the lockfile")
    doFirst {
        require(gradle.startParameter.isWriteDependencyLocks) {
            "Run with --write-locks: ./gradlew :benchmark:resolveAndLockAll --write-locks"
        }
    }
    doLast {
        configurations.filter { it.isCanBeResolved }.forEach { cfg ->
            runCatching { cfg.resolve() }
        }
    }
}

dependencies {
    implementation(libs.benchmark.macro.junit4)
    implementation(libs.benchmark.junit4)
    implementation(libs.uiautomator)
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.runner)
}
