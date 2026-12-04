plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val signingFile = providers.environmentVariable("TEST_KEYSTORE")
val signingPassword = providers.environmentVariable("TEST_KEYSTORE_PASSWORD")
val preview = providers.environmentVariable("APK_TEST_PREVIEW").orNull == "true"

android {
    namespace = "com.ryunome.metronome"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.ryunome.metronome"
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        targetSdk = 35
        versionCode = providers.environmentVariable("APK_VERSION_CODE").orElse("1").get().toInt()
        versionName = "1.0.0"
    }
    if (signingFile.isPresent) {
        signingConfigs.create("testChannel") {
            storeFile = file(signingFile.get())
            storePassword = signingPassword.get()
            keyAlias = "metronome-test"
            keyPassword = signingPassword.get()
        }
    }
    buildTypes {
        debug {
            if (preview) applicationIdSuffix = ".preview"
            if (signingFile.isPresent) signingConfig = signingConfigs.getByName("testChannel")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}
