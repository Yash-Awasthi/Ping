import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.FileInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    // Release SBOM: `cyclonedxDirectBom` writes build/reports/cyclonedx-direct/bom.json.
    alias(libs.plugins.cyclonedx)
    // Screenshot baselines: `verifyRoborazziDebug` fails when a screen renders differently.
    alias(libs.plugins.roborazzi)
    // Style gate: `ktlintCheck` blocks the build; the rule set is fixed in .editorconfig.
    alias(libs.plugins.ktlint)
    // Baseline profile: `generateBaselineProfile` records the hot startup paths on a device and
    // writes app/src/release/generated/baselineProfiles/baseline-prof.txt.
    alias(libs.plugins.androidx.baselineprofile)
}

// Release builds are arm-only: the release workflow passes -ParmOnlyNative (see the packaging block).
// Declared as a task input too, so toggling the flag repackages instead of reusing a stale APK.
val armOnlyNative = providers.gradleProperty("armOnlyNative").isPresent

tasks.withType<com.android.build.gradle.tasks.PackageApplication>().configureEach {
    inputs.property("armOnlyNative", armOnlyNative)
}

android {
    namespace = "com.ping.app"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.ping.app"
        minSdk = 26 // BLE + Nearby Connections baseline; the foss flavour raises it below
        targetSdk = 37
        versionCode = 8
        versionName = "0.7.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Two builds of one app. `play` keeps Google Nearby Connections as the preferred transport;
    // `foss` is what F-Droid builds and ships no Play Services code at all, so BLE L2CAP is its
    // only transport and Android 10 is its floor.
    flavorDimensions += "transport"
    productFlavors {
        create("play") {
            dimension = "transport"
        }
        create("foss") {
            dimension = "transport"
            minSdk = 29 // BLE L2CAP arrived with Android 10; there is nothing else in this build.
        }
    }

    // Release signing — reads keystore.properties (gitignored) if present. The repository root is
    // reached with a path, not with `rootProject`: reading another project's state is what
    // Isolated Projects rejects, and this module sits one directory below the root.
    val repoRoot = layout.projectDirectory.dir("..").asFile
    val keystorePropsFile = repoRoot.resolve("keystore.properties")
    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("release") {
                val props = Properties().apply { load(FileInputStream(keystorePropsFile)) }
                storeFile = repoRoot.resolve(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            isDebuggable = true
            isMinifyEnabled = false
            buildConfigField("boolean", "ENABLE_LOGGING", "true")
            // JaCoCo instrumentation for the unit-test variant only: the floors in verifyCoverage
            // are read from this report, and no shipped APK is instrumented.
            enableUnitTestCoverage = true
        }
        release {
            // MediaPipe is kept whole in proguard-rules.pro; R8 once stripped its JNI-reached classes.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            buildConfigField("boolean", "ENABLE_LOGGING", "false")
            if (keystorePropsFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    // Per-ABI APKs — MediaPipe native libs dominate size; a universal APK is huge.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = true
        }
    }

    androidResources {
        generateLocaleConfig = true
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    testOptions {
        // Benchmarks run only on request: ./gradlew :app:testPlayDebugUnitTest -Pbench
        val bench = providers.gradleProperty("bench").isPresent
        unitTests.all { t -> t.useJUnitPlatform { if (!bench) excludeTags("bench") } }
        // Robolectric needs the merged resources to inflate themes and read strings.
        unitTests.isIncludeAndroidResources = true
    }

    sourceSets {
        getByName("androidTest").assets.directories.add("$projectDir/schemas")
    }

    lint {
        checkReleaseBuilds = true
        abortOnError = true
        // A warning is a bug that has not bitten yet: treat them as errors so the tree stays
        // clean instead of growing a baseline nobody reads.
        warningsAsErrors = true
        // Both only say a newer library exists. Upgrades are deliberate work items (M1.1 in
        // plan.md), pinned in libs.versions.toml with the reason and the exit condition. The tool
        // versions are pinned the same way, and dependency verification has to learn every new
        // artifact before a bump can build, so a "newer version exists" note is not actionable here.
        disable += listOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
        // Dead strings and drawables have no other guard: the build would happily ship them. Enabled
        // explicitly so a future `disable` edit cannot take the check away without saying so.
        enable += listOf("UnusedResources")
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        // The ABI splits only steer the per-ABI APKs; AGP still packs every ABI a dependency ships
        // into the universal APK, and x86/x86_64 nearly doubled it. Release builds drop them with
        // -ParmOnlyNative, so debug keeps the emulator's x86_64 libraries. verifySplits fails the
        // build when the two disagree, so a release cannot quietly ship the fat universal APK.
        if (armOnlyNative) {
            jniLibs {
                excludes += listOf("lib/x86/**", "lib/x86_64/**")
            }
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

kotlin {
    jvmToolchain(25)
    compilerOptions {
        jvmTarget = JvmTarget.JVM_21
        optIn.add("kotlin.RequiresOptIn")
    }
}

dependencies {
    // The generator that records the baseline profile (a device-only test module).
    baselineProfile(project(":baselineprofile"))

    // Core
    implementation(libs.androidx.core.ktx)
    // Installs the baseline profile at install time (API 28+) instead of waiting for a dexopt.
    implementation(libs.profileinstaller)

    // Lifecycle
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)

    // Room
    implementation(libs.room3.runtime)
    ksp(libs.room3.compiler)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    // Coroutines
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)

    // Google Nearby Connections (offline BLE + Wi-Fi Direct transport). Play Services is
    // closed source, so only the play flavour sees it; foss packs the BLE L2CAP link instead.
    "playImplementation"(libs.play.services.nearby)

    // Contact card and file-room wire JSON
    implementation(libs.kotlinx.serialization.json)

    // Timber
    implementation(libs.timber)

    // CameraX — front-camera preview + frame analysis for hand gesture detection
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.compose)

    // MediaPipe Tasks Vision — HandLandmarker (21 landmarks used to build the gesture fingerprint)
    implementation(libs.mediapipe.tasks.vision)

    // Unit tests — pure JVM logic only (gesture fingerprint, crypto primitives).
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)

    // Screenshot tests: Robolectric renders the Compose screens on the JVM, Roborazzi writes the
    // PNG. They run in the unit-test task, so a layout regression fails CI without a device.
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    testImplementation(libs.compose.ui.test)
    testImplementation(libs.androidx.test.ext.junit)
    // Robolectric screenshot tests are JUnit 4 classes; the vintage engine runs them on the
    // JUnit Platform next to the existing Jupiter tests.
    testRuntimeOnly(libs.junit.vintage)

    // Instrumented tests: Room DAOs against an in-memory database (needs a device or emulator).
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.room3.testing)
    // Compose UI assertions, so a screen's permission-denied state can be proven to render.
    androidTestImplementation(libs.compose.ui.test)
    debugImplementation(libs.compose.ui.test.manifest)

    // Compose
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    implementation(libs.activity.compose)
    implementation(libs.hilt.lifecycle.viewmodel.compose)
    implementation(libs.navigation3.runtime)
    implementation(libs.navigation3.ui)
    implementation(libs.lifecycle.viewmodel.navigation3)
    implementation(libs.lifecycle.runtime.compose)
}

// ---------------------------------------------------------------------------
// Download the MediaPipe hand-landmarker model into assets/ before build.
// Skips when already present. For offline builds, place the file manually at
//   app/src/main/assets/hand_landmarker.task
// ---------------------------------------------------------------------------
tasks.register("downloadHandModel") {
    description = "Download hand_landmarker.task from the MediaPipe model hub"
    group = "ping"
    val modelFile = file("src/main/assets/hand_landmarker.task")
    val handModelUrl =
        "https://storage.googleapis.com/mediapipe-models/" +
            "hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task"
    val handModelSha256 = "fbc2a30080c3c557093b5ddfc334698132eb341044ccee322ccf8bcf3607cde1"
    inputs.property("url", handModelUrl)
    inputs.property("sha256", handModelSha256)
    outputs.file(modelFile)
    doLast {
        fun sha256(f: File): String =
            f.inputStream().use { inp ->
                val md = MessageDigest.getInstance("SHA-256")
                val buf = ByteArray(1 shl 16)
                while (true) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
                md.digest().joinToString("") { "%02x".format(it) }
            }
        if (modelFile.exists() && modelFile.length() > 0) {
            val have = sha256(modelFile)
            if (have != handModelSha256) {
                throw GradleException(
                    "hand_landmarker.task SHA-256 is $have, expected $handModelSha256. Delete it to re-download.",
                )
            }
            println("hand_landmarker.task already present — skipping download.")
            return@doLast
        }
        modelFile.parentFile.mkdirs()
        try {
            println("Downloading hand_landmarker.task from $handModelUrl …")
            val conn = URI(handModelUrl).toURL().openConnection() as HttpURLConnection
            conn.connectTimeout = 30_000
            conn.readTimeout = 300_000
            conn.connect()
            if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
            conn.inputStream.use { inp -> modelFile.outputStream().use { out -> inp.copyTo(out) } }
            val got = sha256(modelFile)
            if (got != handModelSha256) throw IOException("SHA-256 mismatch: got $got, expected $handModelSha256")
            println("Downloaded ${modelFile.length()} bytes to ${modelFile.absolutePath}")
        } catch (e: Exception) {
            modelFile.takeIf { it.exists() }?.delete()
            throw IOException(
                "Failed to download hand_landmarker.task. For offline builds place it at:\n" +
                    "  ${modelFile.absolutePath}",
                e,
            )
        }
    }
}

tasks.configureEach {
    val n = name
    if ((n.startsWith("merge") && n.endsWith("Assets")) ||
        n.startsWith("lint") ||
        (n.startsWith("generate") && n.contains("Lint"))
    ) {
        dependsOn("downloadHandModel")
    }
}

// Release integrity: an ABI split that carried another ABI's native libraries would ship twice the
// size and could load the wrong machine code, and the universal build must cover exactly the ABIs
// the release promises (arm-only when -ParmOnlyNative is set). Fails the build rather than
// trusting the packaging.
val verifySplits =
    tasks.register("verifySplits") {
        description = "Checks every APK of the released variant carries only the ABI its name promises."
        // The packaged variant: the release workflow ships debug-signed builds when it has no key.
        val flavour = providers.gradleProperty("splitsFlavor").getOrElse("play")
        val variant = providers.gradleProperty("splitsVariant").getOrElse("release")
        val abiSplit = layout.buildDirectory.dir("outputs/apk/$flavour/$variant")
        val promised = listOf("arm64-v8a", "armeabi-v7a")
        val armOnly = armOnlyNative
        // The APKs are read, not produced, so this only needs ordering, not input tracking.
        dependsOn(
            "assemble" + flavour.replaceFirstChar { it.uppercase() } + variant.replaceFirstChar { it.uppercase() },
        )
        outputs.upToDateWhen { false }
        doLast {
            val dir = abiSplit.get().asFile
            val apks = dir.listFiles { f -> f.isFile && f.name.endsWith(".apk") }.orEmpty().sortedBy { it.name }
            if (apks.isEmpty()) {
                throw GradleException(
                    "no $flavour $variant APKs in $dir — run assemble${flavour.replaceFirstChar { it.uppercase() }}" +
                        "${variant.replaceFirstChar { it.uppercase() }} first",
                )
            }
            var universalSeen = false
            apks.forEach { apk ->
                val abis =
                    ZipFile(apk).use { zip ->
                        zip
                            .entries()
                            .asSequence()
                            .map { it.name }
                            .filter { it.startsWith("lib/") }
                            .mapNotNull { it.split('/').getOrNull(1)?.takeIf { abi -> abi.isNotBlank() } }
                            .toSortedSet()
                    }
                val universal = apk.name.contains("-universal-")
                universalSeen = universalSeen || universal
                val expected =
                    if (universal && !armOnly) {
                        abis
                    } else {
                        val abi = promised.firstOrNull { apk.name.removePrefix("app-$flavour-").startsWith("$it-") }
                        if (universal) promised.toSortedSet() else listOfNotNull(abi).toSortedSet()
                    }
                if (expected.isEmpty()) throw GradleException("${apk.name}: no ABI in the file name matches $promised")
                if (abis != expected) {
                    throw GradleException(
                        "${apk.name} carries native libraries for $abis, expected $expected" +
                            if (universal && !armOnly) "" else " (run with -ParmOnlyNative for a release)",
                    )
                }
                println("${apk.name}: lib/ for $abis")
            }
            if (!universalSeen) {
                throw GradleException(
                    "no universal APK in $dir: the release ships one for phones whose ABI is unclear",
                )
            }
        }
    }

// Coverage floors per package, measured on 2026-11-24 (275 unit tests) and only ever raised: a
// change that lowers one of these numbers has removed tests, and the release path must not drift.
val verifyCoverage =
    tasks.register("verifyCoverage") {
        description = "Fails when a package's unit-test line coverage drops below its floor."
        val report = layout.buildDirectory.file("reports/coverage/test/play/debug/report.xml")
        dependsOn("createPlayDebugUnitTestCoverageReport")
        outputs.upToDateWhen { false }
        doLast {
            // Inline so the task carries no script objects: the build runs with --configuration-cache.
            val coverageFloors =
                mapOf(
                    "com/ping/app/auth" to 59, // measured 59.7
                    "com/ping/app/utils" to 68, // measured 69.8 — PAKE and crypto helpers
                    "com/ping/app/room" to 62, // measured 63.8
                    "com/ping/app/rollcall" to 16, // measured 16.8, mostly UI
                    "com/ping/app/model" to 100, // measured 100.0 — the vCard reader/writer
                )
            val xml = report.get().asFile
            if (!xml.isFile) {
                throw GradleException("no coverage report at $xml — run createPlayDebugUnitTestCoverageReport")
            }
            val text = xml.readText()
            val lines = Regex("<package name=\"([^\"]+)\"").findAll(text).map { it.groupValues[1] }.toSet()

            fun pct(pkg: String): Double? {
                val start = text.indexOf("<package name=\"$pkg\"")
                if (start < 0) return null
                val end = text.indexOf("</package>", start)
                if (end < 0) return null
                val counter =
                    Regex("<counter type=\"LINE\" missed=\"([0-9]+)\" covered=\"([0-9]+)\"/>")
                        .findAll(text.substring(start, end))
                        .lastOrNull() ?: return null
                val missed = counter.groupValues[1].toDouble()
                val covered = counter.groupValues[2].toDouble()
                if (missed + covered == 0.0) return null
                return 100.0 * covered / (missed + covered)
            }
            val violations =
                coverageFloors.mapNotNull { (pkg, floor) ->
                    val pct = pct(pkg) ?: return@mapNotNull "$pkg is missing from the report"
                    println("%-24s %5.1f%% (floor %d%%)".format(pkg, pct, floor))
                    if (pct + 0.05 < floor) "$pkg at %.1f%%, floor %d%%".format(pct, floor) else null
                }
            // A package that fell out of the report entirely is also a regression.
            if (lines.isEmpty()) throw GradleException("coverage report $xml lists no packages")
            if (violations.isNotEmpty()) {
                throw GradleException(
                    "coverage fell below the floors:\n" + violations.joinToString("\n") { "  $it" } +
                        "\nAdd tests; raise a floor only with a measured reason in plan.md.",
                )
            }
        }
    }

// Screenshot baselines live in the source tree so a layout change is reviewed as a diff of two
// PNGs. Record with the `screenshots` workflow, which runs on the same image that verifies them;
// a local record renders text with this host's fonts and will not match.
roborazzi {
    outputDir.set(file("src/test/screenshots"))
}

// Baseline profile: the generator writes into src/release, so the profile is a reviewable
// file in the tree instead of a build output that only exists on the machine that ran the device run.
baselineProfile {
    saveInSrc = true
}

// Dependency locking for this module's configurations (see the root build script for why this is
// per project instead of `allprojects`). Refresh with `:app:resolveAndLockAll --write-locks`.
dependencyLocking {
    lockAllConfigurations()
}

tasks.register("resolveAndLockAll") {
    description = "Resolves every locked configuration of :app so --write-locks can write them."
    notCompatibleWithConfigurationCache("Traverses every configuration to write the lockfile")
    doFirst {
        require(gradle.startParameter.isWriteDependencyLocks) {
            "Run with --write-locks: ./gradlew :app:resolveAndLockAll --write-locks"
        }
    }
    doLast {
        configurations.filter { it.isCanBeResolved }.forEach { cfg ->
            runCatching { cfg.resolve() }
        }
    }
}

// The privacy claim is a manifest fact, so it is checked on the artefact rather than on the source:
// every packaged APK's own AndroidManifest.xml is scanned for the INTERNET permission. The source
// removes it with tools:node="remove", which is exactly what a careless dependency can undo.
tasks.register("verifyNoInternet") {
    description = "Fails when a packaged APK asks for android.permission.INTERNET."
    inputs.files(
        listOf("play/debug", "play/release", "foss/debug", "foss/release").map {
            layout.buildDirectory.dir("outputs/apk/$it")
        },
    )
    // The APKs are package<Variant> outputs: say so, or Gradle 9.9 fails the build on an
    // implicit dependency between this check and the packaging it reads.
    dependsOn("assemblePlayDebug", "assemblePlayRelease", "assembleFossDebug", "assembleFossRelease")
    doLast {
        // Everything the action needs comes from `inputs` and literals: a closure over a script
        // object would break the configuration cache, which every CI step runs with.
        val apks =
            inputs.files.files.flatMap { dir ->
                dir.listFiles { f -> f.name.endsWith(".apk") }.orEmpty().toList()
            }
        if (apks.isEmpty()) {
            throw GradleException("no packaged APKs to check — run assemblePlayDebug and assembleFossDebug")
        }
        val offenders =
            apks.filter { apk ->
                ZipFile(apk).use { zip ->
                    val entry =
                        zip.getEntry("AndroidManifest.xml")
                            ?: throw GradleException("$apk has no AndroidManifest.xml")
                    val manifest = zip.getInputStream(entry).use { it.readBytes() }
                    // Binary XML keeps its string pool in UTF-8 or UTF-16LE (the header says which),
                    // and permission names are raw strings there, so both encodings are searched.
                    listOf(Charsets.UTF_8, Charsets.UTF_16LE).any { enc ->
                        val needle = "android.permission.INTERNET".toByteArray(enc)
                        (0..(manifest.size - needle.size)).any { i ->
                            needle.indices.all { k -> manifest[i + k] == needle[k] }
                        }
                    }
                }
            }
        if (offenders.isNotEmpty()) {
            throw GradleException(
                "android.permission.INTERNET is in ${offenders.joinToString(", ") { it.name }}.\n" +
                    "Ping is an offline app: keep the tools:node=\"remove\" line in AndroidManifest.xml " +
                    "and drop the dependency that declares it.",
            )
        }
        println("no INTERNET permission in ${apks.size} packaged APK(s)")
    }
}

// F-Droid's build must carry no Play Services at all, and a dependency can arrive transitively, so
// this reads the packaged dex of the foss flavour rather than trusting the dependency block.
tasks.register("verifyNoPlayServices") {
    description = "Fails when a foss APK carries a Google Play Services class."
    inputs.files(listOf("foss/debug", "foss/release").map { layout.buildDirectory.dir("outputs/apk/$it") })
    dependsOn("assembleFossDebug", "assembleFossRelease")
    doLast {
        val apks =
            inputs.files.files.flatMap { dir ->
                dir.listFiles { f -> f.name.endsWith(".apk") }.orEmpty().toList()
            }
        if (apks.isEmpty()) throw GradleException("no foss APK to check — run assembleFossRelease")
        val offenders = mutableListOf<String>()
        apks.forEach { apk ->
            ZipFile(apk).use { zip ->
                val text =
                    zip
                        .entries()
                        .asSequence()
                        .filter { it.name.matches(Regex("classes[0-9]*[.]dex")) }
                        .joinToString("\u0000") { dex ->
                            zip.getInputStream(dex).use { it.readBytes() }.toString(Charsets.ISO_8859_1)
                        }
                if (text.contains("com/google/android/gms/")) offenders += apk.name
            }
        }
        if (offenders.isNotEmpty()) {
            throw GradleException(
                "Play Services is in ${offenders.joinToString(", ")}.\n" +
                    "Keep it on a playImplementation line: the foss flavour is the F-Droid build.",
            )
        }
        println("no Play Services classes in ${apks.size} foss APK(s)")
    }
}

// The other half of the offline promise: no networking stack in the shipped code. Two checks,
// because they catch different mistakes — a library that drags HTTP in (the DEX) and us writing it
// by hand (the sources).
tasks.register("verifyNoNetworkCode") {
    description = "Fails when a packaged APK carries a network client or the app's own code uses one."
    inputs.files(
        listOf("play/debug", "play/release", "foss/debug", "foss/release").map {
            layout.buildDirectory.dir("outputs/apk/$it")
        },
    )
    // The APKs are package<Variant> outputs: say so, or Gradle 9.9 fails the build on an
    // implicit dependency between this check and the packaging it reads.
    dependsOn("assemblePlayDebug", "assemblePlayRelease", "assembleFossDebug", "assembleFossRelease")
    // A Directory provider, not a raw File: it is configuration-cache safe and still an input.
    val sourceRoot = layout.projectDirectory.dir("src/main/java")
    inputs.dir(sourceRoot)
    doLast {
        // A bundled HTTP client is the mistake to catch: okhttp, ktor, retrofit and the Apache
        // client all bring their own sockets and TLS, and none of them has any business here.
        val httpClients =
            listOf(
                "okhttp3/",
                "okio/",
                "io/ktor/",
                "retrofit2/",
                "org/apache/http/",
                "com/squareup/",
            )
        // In release, no socket either. Today R8 strips every one of them from Play Services, so
        // this is the shipped truth and worth pinning. Debug is exempt on purpose: Nearby's WifiLan
        // transport ships socket code for a link-local HTTP server, which cannot reach anything
        // without INTERNET — the permission check is the real gate, this task keeps the *release*
        // DEX free of the API surface.
        val sockets =
            listOf(
                "javax/net/ssl/",
                "java/net/Socket",
                "java/net/ServerSocket",
                "java/net/DatagramSocket",
                "java/net/MulticastSocket",
                "java/nio/channels/SocketChannel",
            )
        val apks =
            inputs.files.files.flatMap { dir ->
                dir.listFiles { f -> f.name.endsWith(".apk") }.orEmpty().toList()
            }
        if (apks.isEmpty()) {
            throw GradleException("no packaged APKs to check — run assemblePlayDebug and assembleFossDebug")
        }
        val offences = mutableListOf<String>()
        apks.forEach { apk ->
            val forbidden = if (apk.name.contains("release")) httpClients + sockets else httpClients
            ZipFile(apk).use { zip ->
                val dexes = zip.entries().asSequence().filter { it.name.matches(Regex("classes[0-9]*[.]dex")) }
                val text =
                    dexes.joinToString("\u0000") { dex ->
                        // Latin-1 maps every byte to one char, so no string-pool byte is lost.
                        zip.getInputStream(dex).use { it.readBytes() }.toString(Charsets.ISO_8859_1)
                    }
                forbidden.filter { text.contains(it) }.forEach { offences += "${apk.name} references $it" }
                // The one known exception has to stay attributable: a URL reference with no
                // datatransport class in the same APK means some other library brought networking.
                val urlish = text.contains("java/net/URL") || text.contains("java/net/HttpURLConnection")
                if (urlish && !text.contains("datatransport")) {
                    offences += "${apk.name} references java.net.URL/HttpURLConnection but no datatransport class"
                }
            }
        }
        // Our own code: a source-level check, so a new import fails here rather than after a build.
        val sourceForbidden =
            // IP only: android.bluetooth.BluetoothServerSocket and friends are the radio link, not the internet.
            listOf("java.net.", "javax.net.", "okhttp3.", "io.ktor.", "retrofit2.", "HttpURLConnection")
        sourceRoot
            .asFile
            .walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .forEach { file ->
                val body = file.readText()
                sourceForbidden.filter { body.contains(it) }.forEach {
                    offences += "${file.relativeTo(sourceRoot.asFile)} uses $it"
                }
            }
        if (offences.isNotEmpty()) {
            throw GradleException(
                "network code found in an offline app:\n" + offences.joinToString("\n") { "  $it" } +
                    "\nNobody sends anything: keep the radio link the only transport.",
            )
        }
        println("no network client in ${apks.size} packaged APK(s) or in src/main/java")
    }
}

// R8 is the one build step that can delete the product without breaking the build. MediaPipe's
// landmarker is reached through JNI and string lookups, so a too-narrow keep rule does not fail
// compilation — it fails at the first gesture, on a phone, in someone's hand. This reads the release
// DEX and refuses the build when the classes the gesture pipeline needs are gone.
tasks.register("verifyR8Keeps") {
    description = "Fails when R8 stripped a class the gesture pipeline loads."
    inputs.files(listOf("play/release", "foss/release").map { layout.buildDirectory.dir("outputs/apk/$it") })
    dependsOn("assemblePlayRelease", "assembleFossRelease")
    doLast {
        // Type descriptors, as the DEX string pool stores them; the trailing semicolon keeps this
        // from matching a mention in a different class's constant pool.
        val needed =
            listOf(
                "Lcom/google/mediapipe/tasks/vision/handlandmarker/HandLandmarker;",
                "Lcom/google/mediapipe/tasks/vision/handlandmarker/HandLandmarkerResult;",
                "Lcom/google/mediapipe/tasks/core/BaseOptions;",
                "Lcom/google/mediapipe/framework/image/BitmapImageBuilder;",
            )
        val apks =
            inputs.files.files.flatMap { dir ->
                dir.listFiles { f -> f.name.endsWith(".apk") }.orEmpty().toList()
            }
        if (apks.isEmpty()) throw GradleException("no release APK to check — run assembleFossRelease")
        val missing = mutableListOf<String>()
        apks.forEach { apk ->
            ZipFile(apk).use { zip ->
                val text =
                    zip
                        .entries()
                        .asSequence()
                        .filter { it.name.matches(Regex("classes[0-9]*[.]dex")) }
                        .joinToString("\u0000") { dex ->
                            // Latin-1 maps every byte to one char, so no string-pool byte is lost.
                            zip.getInputStream(dex).use { it.readBytes() }.toString(Charsets.ISO_8859_1)
                        }
                needed.filterNot { text.contains(it) }.forEach { missing += "${apk.name} lost $it" }
            }
        }
        if (missing.isNotEmpty()) {
            throw GradleException(
                "R8 removed part of the gesture pipeline:\n" + missing.joinToString("\n") { "  $it" } +
                    "\nProGuard rules in app/proguard-rules.pro must keep it.",
            )
        }
        println("gesture classes survive R8 in ${apks.size} release APK(s)")
    }
}
