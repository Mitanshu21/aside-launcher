import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.aside"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.aside"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "1.2"
    }

    // Upload key lives outside the repo (default ~/.aside-keys/keystore.properties,
    // override with -PasideKeystore=/path/to/keystore.properties). Never commit it.
    val keystorePropsFile = file(
        (project.findProperty("asideKeystore") as String?)
            ?: "${System.getProperty("user.home")}/.aside-keys/keystore.properties"
    )
    val uploadSigning = if (keystorePropsFile.isFile) {
        val props = Properties().apply { keystorePropsFile.inputStream().use { load(it) } }
        signingConfigs.create("upload") {
            storeFile = file(props.getProperty("storeFile"))
            storePassword = props.getProperty("storePassword")
            keyAlias = props.getProperty("keyAlias")
            keyPassword = props.getProperty("keyPassword")
        }
    } else null

    buildTypes {
        debug {
            // Lets a dev build sit next to the Play Store install on the same phone.
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Play-ready when the upload key is present; otherwise debug-signed so it still installs.
            signingConfig = uploadSigning ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// Kept to the bare minimum: the launcher uses the Android framework plus Play's tiny
// in-app review library, which keeps the APK small and startup fast.
dependencies {
    // Google Play in-app review: the one-time rating popup (IPC to the Play Store, no internet permission).
    implementation("com.google.android.play:review:2.0.2")
}
