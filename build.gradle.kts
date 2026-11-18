// Top-level build file — configuration for all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.roborazzi) apply false
}

// Dependency locking: every configuration's resolved versions are fixed in app/gradle.lockfile,
// so a rebuild reproduces the same dependency graph even if a repository publishes a newer
// version. Refresh after an intended upgrade with `./gradlew resolveAndLockAll --write-locks`.
allprojects {
    dependencyLocking {
        lockAllConfigurations()
    }
}

// Resolving every locked configuration is what `--write-locks` writes. Declared here rather than
// in the app module so the settings-level and build-level configurations are covered too.
tasks.register("resolveAndLockAll") {
    notCompatibleWithConfigurationCache("Traverses every configuration to write the lockfile")
    doFirst {
        require(gradle.startParameter.isWriteDependencyLocks) {
            "Run with --write-locks: ./gradlew resolveAndLockAll --write-locks"
        }
    }
    doLast {
        project.allprojects.forEach { p ->
            p.configurations.filter { it.isCanBeResolved }.forEach { cfg ->
                runCatching { cfg.resolve() }
            }
        }
    }
}
