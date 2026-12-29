plugins {
    id("com.android.application")
}

val releaseKeystore = System.getenv("BUFFY_KEYSTORE_FILE")
val hasReleaseKey = !releaseKeystore.isNullOrBlank() && file(releaseKeystore).exists()

android {
    namespace = "com.buffy.assistant"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.buffy.assistant"
        minSdk = 26
        targetSdk = 36
        versionCode = 9
        versionName = "1.1.0"
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(releaseKeystore!!)
                storePassword = System.getenv("BUFFY_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("BUFFY_KEY_ALIAS")
                keyPassword = System.getenv("BUFFY_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (hasReleaseKey) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
