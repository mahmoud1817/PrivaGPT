import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val offlineOcr = providers.gradleProperty("privaOfflineOcr").orNull == "true"
val pinnedOcrAar = "cz.adaptech.tesseract4android:tesseract4android:4.9.0"
if (offlineOcr) {
    val pinnedArtifact = configurations.detachedConfiguration(dependencies.create("$pinnedOcrAar@aar"))
        .apply { isTransitive = false }
    val verifyOcrAar = tasks.register("verifyOfflineOcrAar") {
        inputs.files(pinnedArtifact)
        doLast {
            val digest = MessageDigest.getInstance("SHA-256")
            pinnedArtifact.singleFile.inputStream().buffered().use { data ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = data.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            val sha = digest.digest().joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
            check(sha == "bce5d6413a1a5ae3d7240033fbbc851ba3217d0a08d9769400e17a077f42cb2a") {
                "The pinned offline OCR AAR checksum does not match; refusing to compile."
            }
        }
    }
    tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(verifyOcrAar) }
}

val standaloneTest = providers.gradleProperty("privaStandalone").orNull == "true"

// Only explicitly provisioned debug builds may attempt the experimental accelerator.
val npuJniRoot = providers.gradleProperty("privaQualcommNpuJniDir").orNull?.let(::file)
if (npuJniRoot != null) {
    val expected = listOf(
        "libLiteRtDispatch_Qualcomm.so", "libQnnHtp.so", "libQnnHtpPrepare.so",
        "libQnnSystem.so", "libQnnHtpV79Stub.so", "libQnnHtpV79Skel.so"
    )
    val actual = npuJniRoot.resolve("arm64-v8a").listFiles()?.map { it.name }?.toSet()
    require(actual == expected.toSet() && expected.all {
        npuJniRoot.resolve("arm64-v8a/$it").let { lib -> lib.isFile && lib.length() > 0 }
    }) { "privaQualcommNpuJniDir must contain the six licensed and matching arm64-v8a runtime files." }
}

android {
    sourceSets.getByName("main").java.srcDir(if (offlineOcr) "src/ocr-enabled/java" else "src/ocr-disabled/java")
    // Keep OCR notices in the source distribution, outside the demo APK.
    if (npuJniRoot != null) sourceSets.getByName("debug").jniLibs.srcDir(npuJniRoot)
    namespace = "com.privagpt.mobile"
    compileSdk = 36

    defaultConfig {
        val packageId = if (standaloneTest) "com.privagpt.mobile.preview" else "com.privagpt.mobile"
        applicationId = packageId
        // Static shortcut intent attributes resolve string resources, not manifest placeholders.
        resValue("string", "shortcut_target_package", packageId)
        manifestPlaceholders["privaAppLabel"] = if (standaloneTest) "PrivaGPT Preview" else "@string/app_name"
        minSdk = 29
        targetSdk = 36
        versionCode = if (standaloneTest) 11 else 1
        versionName = if (standaloneTest) "1.0.10" else "1.0.0"

        buildConfigField("boolean", "PRIVA_EXPERIMENTAL_NPU", "false")
        buildConfigField("boolean", "PRIVA_OFFLINE_OCR", offlineOcr.toString())
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    androidResources {
        localeFilters += listOf("en", "ar")
    }

    // The in-app language picker works offline, including installs from App Bundles.
    bundle {
        language {
            enableSplit = false
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = false
        }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "PRIVA_EXPERIMENTAL_NPU", (npuJniRoot != null).toString())
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
        aidl = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/DEPENDENCIES",
                "META-INF/androidx/**/LICENSE.txt",
                "okhttp3/internal/publicsuffix/NOTICE"
            )
        }
        jniLibs {
            // Store native .so libraries uncompressed at 16 KiB-aligned ZIP/ELF boundaries for all builds.
            useLegacyPackaging = false
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    if (offlineOcr) implementation(pinnedOcrAar)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.security.crypto)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)

    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)

    implementation(libs.llamatik.android)
    implementation(libs.litertlm.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))

    debugImplementation(libs.androidx.compose.ui.tooling)
}
