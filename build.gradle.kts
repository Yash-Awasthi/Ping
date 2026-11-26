// Top-level build file — plugins for the whole build, plus the root project's own locking.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.androidx.baselineprofile) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.roborazzi) apply false
    alias(libs.plugins.ktlint) apply false
}

// Dependency locking fixes every resolved version in a lockfile, so a rebuild reproduces the same
// dependency graph even if a repository publishes a newer version. Each project locks its own
// configurations, because Isolated Projects forbids reaching across projects to configure them —
// `allprojects { dependencyLocking { … } }` used to do that and is now a build failure.
//
// Refresh after an intended upgrade with BOTH tasks, one per project that has a lockfile:
//   ./gradlew resolveAndLockAll :app:resolveAndLockAll --write-locks
dependencyLocking {
    lockAllConfigurations()
}

// Resolving every locked configuration is what `--write-locks` writes. Registered per project for
// the same reason as the locking above; the app module declares its own copy at the end of its
// build script.
tasks.register("resolveAndLockAll") {
    notCompatibleWithConfigurationCache("Traverses every configuration to write the lockfile")
    doFirst {
        require(gradle.startParameter.isWriteDependencyLocks) {
            "Run with --write-locks: ./gradlew resolveAndLockAll --write-locks"
        }
    }
    doLast {
        configurations.filter { it.isCanBeResolved }.forEach { cfg ->
            runCatching { cfg.resolve() }
        }
    }
}
