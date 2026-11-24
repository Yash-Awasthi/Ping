plugins {
    // A test-only module: it drives the app from outside and ships nowhere.
    id("com.android.test")
    alias(libs.plugins.androidx.baselineprofile)
    alias(libs.plugins.ktlint)
}

// Generates app/src/release/generated/baselineProfiles/baseline-prof.txt, the list of
// methods Android should compile ahead of time. Run against a device:
//   ./gradlew :app:generateBaselineProfile
// The committed profile is regenerated only when the startup path changes, because a profile of a
// screen that no longer exists is dead weight in every install.
android {
    namespace = "com.ping.app.baselineprofile"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        minSdk = 26
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Profile the shipped play build; the foss build runs the same screens but without Nearby.
        missingDimensionStrategy("transport", "play")
    }

    buildTypes {
        create("benchmark") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    targetProjectPath = ":app"
    experimentalProperties["android.experimental.self-instrumenting"] = true

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

dependencyLocking {
    lockAllConfigurations()
}

tasks.register("resolveAndLockAll") {
    notCompatibleWithConfigurationCache("Traverses every configuration to write the lockfile")
    doFirst {
        require(gradle.startParameter.isWriteDependencyLocks) {
            "Run with --write-locks: ./gradlew :baselineprofile:resolveAndLockAll --write-locks"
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
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.runner)
    implementation(libs.uiautomator)
}
