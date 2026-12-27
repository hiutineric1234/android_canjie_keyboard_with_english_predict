plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.cangjievoice.ime"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.cangjievoice.ime"
        minSdk = 24
        targetSdk = 34
        versionCode = 11
        versionName = "1.10.0"
    }

    buildTypes {
        // Both local installs use the existing development certificate to preserve app data.
        // Keep production signing separate from personal, locally installable builds.
        for (variant in listOf("standard", "offline")) {
            create(variant) {
                signingConfig = signingConfigs.getByName("debug")
                isDebuggable = false
                matchingFallbacks += "release"
            }
        }
        // Full-feature distribution APK. Keep it independent of development installs.
        // The signing key stays outside Gradle, the project, and the APK.
        release {
            applicationIdSuffix = ".online"
            isDebuggable = false
            isMinifyEnabled = false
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

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    androidResources {
        noCompress += listOf("db", "ttf")
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.autofill:autofill:1.1.0")
    implementation("androidx.work:work-runtime:2.7.0")
    implementation("com.google.mlkit:digital-ink-recognition:19.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.xerial:sqlite-jdbc:3.46.1.0")
}
