import java.util.Properties

plugins {
    id("com.google.gms.google-services")
    id("com.google.firebase.crashlytics")
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val environmentProperties = Properties().apply {
    val file = rootProject.file(".env")
    if (file.exists()) file.inputStream().use { load(it) }
}
fun buildConfigValue(name: String): String =
    (System.getenv(name) ?: localProperties.getProperty(name) ?: environmentProperties.getProperty(name) ?: "")
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")

android {
    namespace = "com.kaleel.earnitv2"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.kaleel.earnitv2"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "FEEDBACK_SUPABASE_URL", "\"${buildConfigValue("FEEDBACK_SUPABASE_URL")}\"")
        buildConfigField("String", "FEEDBACK_SUPABASE_ANON_KEY", "\"${buildConfigValue("FEEDBACK_SUPABASE_ANON_KEY")}\"")
        buildConfigField("String", "POSTHOG_PROJECT_TOKEN", "\"${buildConfigValue("POSTHOG_PROJECT_TOKEN")}\"")
        buildConfigField("String", "POSTHOG_HOST", "\"${buildConfigValue("POSTHOG_HOST")}\"")
    }

    signingConfigs {
        create("release") {
            storeFile = file(localProperties.getProperty("KEYSTORE_PATH"))
            storePassword = localProperties.getProperty("KEYSTORE_PASSWORD")
            keyAlias = localProperties.getProperty("KEY_ALIAS")
            keyPassword = localProperties.getProperty("KEY_PASSWORD")
        }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "ENABLE_ENTITLEMENT_SIMULATOR", "true")
            buildConfigField("boolean", "GRANT_BETA_ENTITLEMENT", "false")
        }
        create("internal") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".internal"
            versionNameSuffix = "-internal"
            matchingFallbacks += listOf("debug")
            buildConfigField("boolean", "ENABLE_ENTITLEMENT_SIMULATOR", "true")
            buildConfigField("boolean", "GRANT_BETA_ENTITLEMENT", "true")
            // installInternal -PreleaseType: as fast as the released app, without the developer tools. It keeps the
            // app id and key, so it installs over the usual internal build and back without losing data.
            if (providers.gradleProperty("releaseType").isPresent) {
                isDebuggable = false
                isMinifyEnabled = true
                isShrinkResources = true
                buildConfigField("boolean", "ENABLE_ENTITLEMENT_SIMULATOR", "false")
                proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
                configure<com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension> { mappingFileUploadEnabled = false }
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            buildConfigField("boolean", "ENABLE_ENTITLEMENT_SIMULATOR", "false")
            buildConfigField("boolean", "GRANT_BETA_ENTITLEMENT", "false")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        // The release build with its own app id, a debug key and no live services, for measuring speed.
        create("benchmark") {
            initWith(getByName("release"))
            applicationIdSuffix = ".benchmark"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
            configure<com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension> { mappingFileUploadEnabled = false }
            for (key in listOf("FEEDBACK_SUPABASE_URL", "FEEDBACK_SUPABASE_ANON_KEY", "POSTHOG_PROJECT_TOKEN", "POSTHOG_HOST")) {
                buildConfigField("String", key, if (key == "POSTHOG_HOST") "\"https://benchmark.invalid\"" else "\"benchmark\"")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// The internal build on the test phone reads as v2.1 so it can't be mistaken for the Play build.
androidComponents {
    onVariants(selector().withBuildType("internal")) { variant ->
        variant.outputs.forEach { it.versionName.set("2.1-internal") }
    }
}

dependencies {
    implementation(platform("com.google.firebase:firebase-bom:34.17.0"))
    implementation("com.google.firebase:firebase-analytics")
    implementation("com.google.firebase:firebase-crashlytics")
    implementation("com.posthog:posthog-android:3.77.1")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
