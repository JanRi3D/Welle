import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// The release key lives outside the repository. The release workflow writes this file;
// without it a release build is signed with the debug key and can still be installed.
val releaseKey = Properties().also { key ->
    rootProject.file("keystore.properties").takeIf { it.isFile }?.inputStream()?.use(key::load)
}

android {
    namespace = "me.ri3d.welle"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }
    // The last NDK that can still build for API 16.
    ndkVersion = "23.2.8568313"

    defaultConfig {
        applicationId = "me.ri3d.welle"
        minSdk = 16
        targetSdk = 36
        versionCode = 20000
        versionName = "2.0.0"

        ndk {
            // The car radio is armeabi-v7a, the rest is for newer devices and the emulator.
            // -Pwelle.abi=x86 builds for one of them only, which is quicker.
            abiFilters += providers.gradleProperty("welle.abi").orNull?.split(',') ?: listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
        }
        externalNativeBuild {
            cmake {
                arguments += "-DANDROID_STL=c++_static"
            }
        }
        // Lets several test builds live side by side on one device: -Pwelle.suffix=.one
        providers.gradleProperty("welle.suffix").orNull?.let { applicationIdSuffix = it }
    }

    signingConfigs {
        named("debug") {
            enableV1Signing = true // the only scheme Android 4 knows
            enableV2Signing = true
        }
        if (releaseKey.getProperty("storeFile") != null) {
            create("release") {
                storeFile = rootProject.file(releaseKey.getProperty("storeFile"))
                storePassword = releaseKey.getProperty("storePassword")
                keyAlias = releaseKey.getProperty("keyAlias")
                keyPassword = releaseKey.getProperty("keyPassword")
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    // The language can be chosen in the app, so a bundle must always bring all of them.
    bundle {
        language {
            enableSplit = false
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    packaging {
        // Only Android 4 loads Conscrypt, and Android 4 has no 64-bit devices.
        jniLibs.excludes += setOf("lib/arm64-v8a/libconscrypt_jni.so", "lib/x86_64/libconscrypt_jni.so")
    }

    lint {
        // All views are made in code, and without AndroidX there is only @TargetApi.
        disable += setOf("ViewConstructor", "UseRequiresApi")
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.conscrypt)
    testImplementation(libs.junit)
    testImplementation(libs.json)
}
