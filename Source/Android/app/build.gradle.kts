plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.androidx.baselineprofile)
}

// Haoke community build identity (浩科优化版). Base: official Dolphin 2609b.
// versionCode keeps the upstream ordering: the 2609b code in upstream's scheme (first-parent commit
// count * 2; derived as official 2609a 43114 + 2 * the 10 hotfix commits = 43134) times 100 plus
// the Haoke build number, so it never depends on a full git history.
// -PhaokeStage=qa (default) builds the isolated QA test package that can coexist with the
// official app and with a future formal Haoke build; -PhaokeStage=formal is for the formal stage.
val haokeUpstreamVersion = "2609b"
val haokeUpstreamVersionCode = 43134
val haokeBuild = 7
val haokeIsQa = (project.findProperty("haokeStage")?.toString() ?: "qa") != "formal"
val haokeFormalCertSha256 = "00b08cf5d8ee48b38113b0f2a6bf24bee83fb262ec0286a2d0fa8fe3c2e19dcc"
val haokeQaCertSha256 = "a1519f2f24b603f1cd5ab4e76ec440c5275036a8dfcc439eb1ab868f35d0ddb2"

@Suppress("UnstableApiUsage")
android {
    compileSdk = 37
    ndkVersion = System.getenv("HAOKE_NDK_VERSION")?.takeIf { it.isNotBlank() }
        ?: project.findProperty("haokeNdkVersion")?.toString()?.takeIf { it.isNotBlank() }
        ?: "30.0.16248370"

    buildFeatures {
        compose = true
        viewBinding = true
        buildConfig = true
        resValues = true
    }

    compileOptions {
        // Flag to enable support for the new language APIs
        isCoreLibraryDesugaringEnabled = true

        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        // This is important as it will run lint but not abort on error
        // Lint has some overly obnoxious "errors" that should really be warnings
        abortOnError = false

        //Uncomment disable lines for test builds...
        //disable "MissingTranslation"
        //disable "ExtraTranslation"
    }

    defaultConfig {
        applicationId = "org.dolphinemu.dolphinemu"
        minSdk = 24
        targetSdk = 37

        // Upstream derives these from git (getBuildVersionCode()/getGitVersion()), which breaks in a
        // shallow checkout and cannot express the Haoke build number.
        versionCode = haokeUpstreamVersionCode * 100 + haokeBuild

        versionName = "$haokeUpstreamVersion-Haoke.$haokeBuild" + if (haokeIsQa) "-QA" else ""

        buildConfigField("String", "GIT_HASH", "\"${getGitHash()}\"")
        buildConfigField("String", "BRANCH", "\"${getBranch()}\"")
        buildConfigField("String", "HAOKE_UPDATE_SOFTWARE_ID", "\"bb2c161d7f24a99c\"")
        buildConfigField("String", "HAOKE_UPDATE_CHANNEL", if (haokeIsQa) "\"qa\"" else "\"stable\"")
        buildConfigField(
            "String",
            "HAOKE_CERT_SHA256",
            "\"${if (haokeIsQa) haokeQaCertSha256 else haokeFormalCertSha256}\""
        )

        // Launcher label follows the system primary language through localized resources.
        manifestPlaceholders["haokeAppLabel"] =
            if (haokeIsQa) "@string/app_name_qa" else "@string/app_name"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val ksPath = project.findProperty("keystore")?.toString()
                ?: System.getenv("HAOKE_KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank()) {
                storeFile = file(ksPath)
                storePassword = project.findProperty("storepass")?.toString()
                    ?: System.getenv("HAOKE_STORE_PASS")
                    ?: ""
                keyAlias = project.findProperty("keyalias")?.toString()
                    ?: System.getenv("HAOKE_KEY_ALIAS")
                    ?: ""
                keyPassword = project.findProperty("keypass")?.toString()
                    ?: System.getenv("HAOKE_KEY_PASS")
                    ?: storePassword
            }
        }
    }

    // Define build types, which are orthogonal to product flavors.
    buildTypes {
        // Signed by release key, allowing for upload to Play Store.
        release {
            val hasSigningKeystore = project.hasProperty("keystore")
                || !System.getenv("HAOKE_KEYSTORE_PATH").isNullOrBlank()
            if (hasSigningKeystore) {
                signingConfig = signingConfigs.getByName("release")
            }

            resValue("string", "app_name_suffixed", "Dolphin Emulator")
            // Separate package so the Haoke build never replaces the official app or its data.
            applicationIdSuffix = if (haokeIsQa) ".haoke.qa" else ".haoke"
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }

        // Signed by debug key disallowing distribution on Play Store.
        // Attaches "debug" suffix to version and package name, allowing installation alongside the release build.
        debug {
            resValue("string", "app_name_suffixed", "Dolphin Debug")
            manifestPlaceholders["haokeAppLabel"] = "@string/app_name_suffixed"
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            isJniDebuggable = true
        }
    }

    externalNativeBuild {
        cmake {
            path = file("../../../CMakeLists.txt")
            version = "3.25.0+"
        }
    }
    namespace = "org.dolphinemu.dolphinemu"

    defaultConfig {
        ndk {
            // We only officially support arm64-v8a and x86_64.
            // If you want to try building other ABIs anyway, you need -DENABLE_GENERIC=ON.
            abiFilters += listOf("arm64-v8a", "x86_64") //, "armeabi-v7a", "x86"
        }

        externalNativeBuild {
            cmake {
                arguments(
                    "-DANDROID_STL=c++_static",
                    "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON",
                    "-DCMAKE_BUILD_TYPE=RelWithDebInfo"
                    // , "-DENABLE_GENERIC=ON"
                )

                // Uncomment the line below if you don't want to build the C++ unit tests
                //targets("main", "hook_impl", "main_hook", "gsl_alloc_hook", "file_redirect_hook")
            }
        }
    }

    packaging {
        jniLibs.useLegacyPackaging = true
    }
}

dependencies {
    baselineProfile(project(":benchmark"))
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.cardview)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.slidingpanelayout)
    implementation(libs.material)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.preference.ktx)
    implementation(libs.androidx.profileinstaller)

    // Kotlin extensions for lifecycle components
    implementation(libs.androidx.lifecycle.livedata.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)

    // Android TV UI libraries.
    implementation(libs.androidx.leanback)
    implementation(libs.androidx.tvprovider)
    implementation(libs.androidx.swiperefreshlayout)

    // For loading game covers from disk and GameTDB
    implementation(libs.coil)
    implementation(libs.coil.compose)

    // For loading custom GPU drivers
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.filepicker)

    // Jetpack Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.androidx.compose.runtime.livedata)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.compose.ui.tooling.preview)

    implementation(libs.accompanist)

    // Haoke: Ed25519 signature verification for signed version update notifications (MIT license).
    implementation("org.bouncycastle:bcprov-jdk18on:1.86")

    // Haoke: JVM unit tests for language selector, PO parser, GPU metadata and signed updates.
    testImplementation(libs.junit4)
    testImplementation("org.json:json:20240303")
}

fun getGitVersion(): String {
    try {
        return ProcessBuilder("git", "describe", "--always", "--long")
            .directory(project.rootDir)
            .redirectOutput(ProcessBuilder.Redirect.PIPE)
            .redirectError(ProcessBuilder.Redirect.PIPE)
            .start().inputStream.bufferedReader().use { it.readText() }
            .trim()
            .replace(Regex("(-0)?-[^-]+$"), "")
    } catch (e: Exception) {
        logger.error("Cannot find git, defaulting to dummy version number")
    }

    return "0.0"
}

fun getBuildVersionCode(): Int {
    try {
        val commitCount = Integer.valueOf(
            ProcessBuilder("git", "rev-list", "--first-parent", "--count", "HEAD")
                .directory(project.rootDir)
                .redirectOutput(ProcessBuilder.Redirect.PIPE)
                .redirectError(ProcessBuilder.Redirect.PIPE)
                .start().inputStream.bufferedReader().use { it.readText() }
                .trim()
        )

        val isRelease = ProcessBuilder("git", "describe", "--exact-match", "HEAD")
            .directory(project.rootDir)
            .redirectOutput(ProcessBuilder.Redirect.PIPE)
            .redirectError(ProcessBuilder.Redirect.PIPE)
            .start()
            .waitFor() == 0

        return commitCount * 2 + (if (isRelease) 0 else 1)
    } catch (e: Exception) {
        logger.error("Cannot find git, defaulting to dummy version code")
    }

    return 1
}

fun getGitHash(): String {
    try {
        return ProcessBuilder("git", "rev-parse", "HEAD")
            .directory(project.rootDir)
            .redirectOutput(ProcessBuilder.Redirect.PIPE)
            .redirectError(ProcessBuilder.Redirect.PIPE)
            .start().inputStream.bufferedReader().use { it.readText() }
            .trim()
    } catch (e: Exception) {
        logger.error("Cannot find git, defaulting to dummy git hash")
    }

    return "0"
}

fun getBranch(): String {
    try {
        return ProcessBuilder("git", "rev-parse", "--abbrev-ref", "HEAD")
            .directory(project.rootDir)
            .redirectOutput(ProcessBuilder.Redirect.PIPE)
            .redirectError(ProcessBuilder.Redirect.PIPE)
            .start().inputStream.bufferedReader().use { it.readText() }
            .trim()
    } catch (e: Exception) {
        logger.error("Cannot find git, defaulting to dummy git hash")
    }

    return "master"
}
