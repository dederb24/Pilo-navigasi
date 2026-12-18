plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Diisi oleh GitHub Actions: nomor build otomatis naik tiap kali build,
// sehingga APK baru selalu bisa menimpa APK lama tanpa uninstall.
val piloVersionCode = (project.findProperty("pilo.versionCode") as String?)?.toIntOrNull() ?: 1
val piloRepo = (project.findProperty("pilo.repo") as String?) ?: ""

android {
    namespace = "id.pilo.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "id.pilo.app"
        minSdk = 26
        targetSdk = 34
        versionCode = piloVersionCode
        versionName = "1.$piloVersionCode"
        buildConfigField("String", "GITHUB_REPO", "\"$piloRepo\"")
    }

    // Kunci tanda tangan TETAP (app/pilo.jks). Selama kunci ini sama,
    // Android menerima APK baru sebagai pembaruan (menimpa, tanpa uninstall).
    signingConfigs {
        create("pilo") {
            storeFile = file("pilo.jks")
            storePassword = "pilo-key-2026"
            keyAlias = "pilo"
            keyPassword = "pilo-key-2026"
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("pilo")
            isMinifyEnabled = false
        }
        debug {
            signingConfig = signingConfigs.getByName("pilo")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.osmdroid:osmdroid-android:6.1.18")
}
