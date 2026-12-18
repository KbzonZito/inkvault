plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val appVersion = providers.gradleProperty("appVersion").get()
// "-dev.123" en CI desde main, "-test.abc123" en APK locales; vacío en releases
val versionSuffix = providers.environmentVariable("VERSION_SUFFIX").getOrElse("")

android {
    namespace = "dev.martinvergara.pizarra"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "dev.martinvergara.pizarra"
        minSdk = 29 // el render de baja latencia (front buffer) necesita Android 10
        targetSdk = 36
        // 1.2.3 → 1020399; 1.2.3-rc.4 → 1020304, so release candidates come before their release
        val (major, minor, patch) = appVersion.substringBefore('-').split(".").map { it.toInt() }
        val rc = Regex("""-rc\.(\d+)$""").find(appVersion)?.groupValues?.get(1)?.toInt()
        versionCode = (major * 10_000 + minor * 100 + patch) * 100 + (rc ?: 99)
        versionName = appVersion + versionSuffix
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Firma de release: la misma clave que Bookloft (secretos de GitHub o ~/.config/biblioteca).
    // Sin ella usa la clave de debug, y ese APK no se instala encima de la app.
    val keystorePath = System.getenv("KEYSTORE_PATH")
    signingConfigs {
        create("release") {
            if (keystorePath != null) {
                storeFile = file(keystorePath)
                storeType = "pkcs12"
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // Convive con la versión instalada desde GitHub
            applicationIdSuffix = ".debug"
            resValue("string", "app_name", "Inkvault Dev")
        }
        release {
            signingConfig = signingConfigs.getByName(if (keystorePath != null) "release" else "debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            resValue("string", "app_name", "Inkvault")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        resValues = true
        buildConfig = true
    }

    androidResources {
        generateLocaleConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.datastore.preferences)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons.extended)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.material.kolor)
    implementation(libs.ink.authoring)
    implementation(libs.ink.brush)
    implementation(libs.ink.geometry)
    implementation(libs.ink.rendering)
    implementation(libs.ink.strokes)
    implementation(libs.androidx.documentfile)
    // Installs the baseline profile (src/main/baseline-prof.txt) so startup code is compiled ahead of time
    implementation(libs.androidx.profileinstaller)
    debugImplementation(libs.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
