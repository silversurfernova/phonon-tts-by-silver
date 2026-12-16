plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Release signing comes from the environment, so no key or password is ever in the repo:
// SIGNING_STORE_FILE, SIGNING_STORE_PASSWORD, SIGNING_KEY_ALIAS, SIGNING_KEY_PASSWORD.
// Without them, the release build is signed with the debug key (fine for testing).
val releaseStore: String? = System.getenv("SIGNING_STORE_FILE")?.takeIf { file(it).isFile }

android {
    // The code keeps the upstream Phonon package names; the app itself has its own ID.
    namespace = "ai.gradium.phonon.tts"
    compileSdk = 36
    defaultConfig {
        applicationId = "io.github.silversurfernova.voice"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }
    signingConfigs {
        if (releaseStore != null) create("release") {
            storeFile = file(releaseStore)
            storePassword = System.getenv("SIGNING_STORE_PASSWORD")
            keyAlias = System.getenv("SIGNING_KEY_ALIAS")
            keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
        }
    }
    // One APK per CPU type, plus one universal APK that runs on all of them.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            isUniversalApk = true
        }
    }
    // JNA brings libraries for old CPU types the speech engine isn't built for; leave them out so
    // the app doesn't install on a phone where it can't run.
    packaging { jniLibs { excludes += listOf("lib/armeabi/**", "lib/mips/**", "lib/mips64/**") } }
    // The model is already compressed weights; storing it uncompressed makes the first start quick.
    androidResources { noCompress += listOf("gguf", "safetensors") }
    buildTypes {
        release {
            isMinifyEnabled = true
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation("net.java.dev.jna:jna:5.17.0@aar")
}
