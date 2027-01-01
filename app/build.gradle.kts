// `java` in a Kotlin build script resolves to Gradle's own java extension, not the package, so the
// fully-qualified name below has to arrive as an import.
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// The release signing key, read from a file that is not in this repository. Absent on a machine
// that has never been given the key — a checkout can still build and run the debug variant, which
// is what a contributor needs; only a release build asks for this, and says so if it is missing.
val keystoreProperties = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "ie.shoonya.yantra"
    compileSdk = 36
    // Android 16 QPR1. The Live Update APIs the focus notification needs — the promotion setter and
    // the permission behind it — landed in the minor release, not in 36 proper.
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "ie.shoonya.yantra"
        // Android 12. The app was declaring 26 and had been built for 31 the whole time: the theme
        // every screen is wrapped in is @RequiresApi(S), every widget sizes itself with
        // targetCellWidth, and the completion haptics ask for primitives that arrived in S. An
        // install on Android 8 would have found all three at once. Declaring what is true costs
        // four API levels nobody was served on and buys a build that means something.
        minSdk = 31
        targetSdk = 36
        versionCode = 19
        versionName = "0.7.6"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Every string in this app is a Kotlin literal in English — there is not one
        // stringResource call in 33k lines. AndroidX does not know that, and was shipping its own
        // translations for 85 locales into an app that speaks one. When the app grows a second
        // language this list grows with it.
        resourceConfigurations += listOf("en")
    }

    signingConfigs {
        create("release") {
            // Configured only when the key is actually present. Declaring an empty config would
            // hand AGP a storeFile of "null" and fail at packaging with a path error rather than
            // the thing that is actually wrong, which is that this machine does not have the key.
            val store = keystoreProperties.getProperty("storeFile")
            if (store != null) {
                storeFile = file(store)
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        // Local dev: install the debug build next to the release-signed app instead of over it.
        debug {
            applicationIdSuffix = ".debug"
        }

        /**
         * The build to *use*, when what you are doing is finding out what is broken.
         *
         * Release in every way that matters for living with it — signed with the real key, same
         * applicationId, so it upgrades the app in place and keeps every workspace — but with R8
         * off and `debuggable` on. That costs the one class of bug only minification produces, and
         * buys two things worth more while hunting: a stack trace that is already readable, with no
         * mapping file to find for that exact build, and `run-as`, which is what makes the app's own
         * database and workspace files reachable at all. On a release build `run-as` refuses, and a
         * live bug in the index had to be diagnosed without ever reading the index.
         *
         * Tag a release when you want the shipping configuration tested; that is what the tag build
         * is for. This one is for the week in between.
         */
        create("dogfood") {
            initWith(getByName("release"))
            isMinifyEnabled = false
            isShrinkResources = false
            isDebuggable = true
            signingConfig = signingConfigs.getByName("release")
            matchingFallbacks += listOf("release")
        }

        /**
         * Release speed, installed over the debug build — for measuring how the app really moves.
         *
         * A debug build is not debuggable by accident: it carries no R8, keeps Compose's live
         * literals and runs with the debugger hooks armed, and on a phone that makes a page's first
         * frame several times slower than the shipped app. Jank measured on it is mostly that.
         * This is release in every way that affects speed, with the debug package name and the
         * debug key, so it replaces "Yantra Debug" in place and keeps its workspaces; and no
         * release key is needed, which is why it exists at all.
         */
        create("fast") {
            initWith(getByName("release"))
            applicationIdSuffix = ".debug"
            signingConfig = signingConfigs.getByName("debug")
            isDebuggable = false
            matchingFallbacks += listOf("release")
        }

        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    /**
     * One APK per architecture, rather than one carrying every architecture.
     *
     * androidx.ink ships `libink.so` for four, and a device can only ever run one of them. Bundled
     * together they were 2.25 MB of an 8.4 MB download — a quarter of it, for code that cannot
     * execute on the machine receiving it.
     *
     * This replaces a release-only `ndk.abiFilters`. The two cannot both be set (AGP refuses the
     * configuration outright), and splitting is the better of the two anyway: `abiFilters` makes
     * one file that carries every architecture it did not exclude, where this makes a file per
     * architecture and lets the store — or the person side-loading — take only the one that runs.
     *
     * **x86_64 is kept** because it is what an emulator is, and dropping it would leave the
     * instrumented suite with nothing to run on in CI. It costs an unused artifact on a release
     * build, which is cheaper than the alternative. Plain `x86` is genuinely dead and is not built.
     *
     * No universal APK: it would be exactly the oversized file this exists to stop shipping, and
     * having it sit beside the split ones is how the wrong one comes to be the one downloaded.
     */
    splits {
        abi {
            // Off for a bundle build. AGP refuses to make an App Bundle while ABI splits are on
            // ("Please disable building multiple APKs when building an Android app bundle",
            // issuetracker 402800800), and a bundle has no use for them: Play splits it per device
            // itself. So `bundleRelease` must run in its own Gradle invocation — CI does.
            isEnable = gradle.startParameter.taskNames.none { it.contains("bundle", ignoreCase = true) }
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        // For [ie.shoonya.yantra.Diagnostics], which says in its header which build produced a
        // stack trace. A dogfood build is unminified and a release build is not, and mistaking one
        // for the other is the difference between reading a trace and hunting for a mapping file.
        buildConfig = true
    }

    lint {
        // A release build that lint has not seen is a release build nobody has checked. The
        // default already runs the fatal-severity subset on release; this makes the whole run
        // part of it, and makes the errors stop the build rather than scroll past in a log.
        checkReleaseBuilds = true
        warningsAsErrors = false
        abortOnError = true

        disable += setOf(
            // androidx.ink 1.0.0 marks MutableStrokeInputBatch.toImmutable as library-group
            // internal, and there is no public route from a mutable batch to an immutable one —
            // the ink editor and the stroke codec both need exactly that. Nothing to fix here
            // until the library exposes it; the alternative is not using the library.
            "RestrictedApi",
            // Suggests androidx-ktx extension functions in place of the platform calls. Every one
            // of these is correct and none of them is a defect; taking forty of them at once would
            // be a diff about style across files this branch has no other reason to touch.
            "UseKtx",
            // Dependency freshness is a decision, not a lint finding, and a beta is the wrong
            // moment to take a version bump nobody asked for.
            "GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion",
            // targetSdk 36 is the latest there is. This fires because compileSdkMinor is 1 and
            // lint compares against 36.1.
            "OldTargetApi",
        )
    }


    packaging {
        resources {
            // JGit needs commons-codec for hex and base64 and drags its whole data payload along.
            // 234 KB of it — 1,161 files — is Beider-Morse phonetic rules for matching Ashkenazi
            // and Polish surnames by sound. R8 strips the classes; the rule tables are java
            // resources, so nothing was removing them.
            excludes += "org/apache/commons/codec/language/**"
            // The coroutines debug agent's probe table. It is read by the debugger, which is not
            // attached to a release build.
            excludes += "DebugProbesKt.bin"
            excludes += "kotlin-tooling-metadata.json"
        }
    }
}

// The exported schemas are not just a record — MigrationTest reads them back and replays every
// migration against the real thing, so they are a test fixture and belong on the test source path.
android.sourceSets["androidTest"].assets.srcDir("$projectDir/schemas")

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    // Read an image's orientation before its metadata is dropped — see ImageImport.
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.ink.authoring)
    implementation(libs.ink.brush)
    implementation(libs.ink.strokes)
    implementation(libs.ink.geometry)
    implementation(libs.ink.rendering)
    implementation(libs.ink.storage)
    implementation(libs.ink.nativeloader)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)

    implementation(libs.glance.appwidget)
    implementation(libs.glance.material3)
    implementation(libs.work.runtime.ktx)

    // Phase 0 spike: does JGit work on Android at all? See GIT_WORKSPACES_PLAN.md §6.
    implementation(libs.jgit)

    // Reading the laptop's pairing QR (ui/pair). Google's code scanner runs the camera inside Play
    // services, so the app needs no CAMERA permission and ships no ML model: a few hundred KB,
    // against megabytes for CameraX plus bundled ML Kit barcode.
    implementation(libs.play.services.code.scanner)
    implementation(libs.play.services.base)

    testImplementation(libs.junit)
    // A real SQLite on the JVM, for one reason: a smart list's rule is compiled to SQL, and whether
    // "due before Friday" includes a task due at 23:30 on Thursday is a fact about what that SQL
    // returns, not about what it looks like. The same version Room's own compiler already brings
    // in to check queries, so it adds nothing to download.
    testImplementation(libs.sqlite.jdbc)

    // Compose UI tests exist for one reason: the states of the sign-in screen that cannot be reached
    // by hand. Reaching "signed in, app not installed yet" on a device needs a registered GitHub App
    // and a real account, so without this those screens ship unseen.
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)

    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
    // Compose's test rule brings Espresso 3.5, which asks for InputManager.getInstance — gone on
    // Android 16, so every Compose UI test failed on a current phone before it ran. 3.7 does not.
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation(libs.room.testing)
}
