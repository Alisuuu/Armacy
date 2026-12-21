import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.android.baselineprofile)
    alias(libs.plugins.ktfmt)
}

android {
    namespace = "com.xyzterm.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.alisu.armacy"
        minSdk = 26

        targetSdk = 37

        // versioning
        versionCode = 1
        versionName = "1.0.0-beta1"
        vectorDrawables { useSupportLibrary = true }
        ndk { abiFilters += "arm64-v8a" }
    }

    buildFeatures {
        viewBinding = true
        compose = false
        buildConfig = true
        resValues = true
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging { jniLibs { useLegacyPackaging = true } }

    signingConfigs {
        val localAlisuKeystore = file("../keystore/alisu.keystore")
        val parentAlisuKeystore = file("../../keystore/alisu.keystore")
        val resolvedAlisuKeystore =
            when {
                localAlisuKeystore.isFile -> localAlisuKeystore
                parentAlisuKeystore.isFile -> parentAlisuKeystore
                else -> null
            }

        create("release") {
            val isGitHubActions = System.getenv("GITHUB_ACTIONS") == "true"

            val propertiesFilePath =
                if (isGitHubActions) {
                    "/tmp/signing.properties"
                } else {
                    "/home/rohit/Android/xed-signing/signing.properties"
                }

            val propertiesFile = File(propertiesFilePath)
            if (propertiesFile.exists()) {
                val properties = Properties()
                properties.load(propertiesFile.inputStream())
                keyAlias = properties["keyAlias"] as String?
                keyPassword = properties["keyPassword"] as String?
                storeFile =
                    if (isGitHubActions) {
                        File("/tmp/xyzterm.keystore")
                    } else {
                        (properties["storeFile"] as String?)?.let { File(it) }
                    }

                storePassword = properties["storePassword"] as String?
            } else if (resolvedAlisuKeystore != null) {
                storeFile = resolvedAlisuKeystore
                storePassword = "alisu123"
                keyAlias = "alisu"
                keyPassword = "alisu123"
            } else {
                println("Signing properties file not found at $propertiesFilePath, falling back to testkey.keystore")
                storeFile = file(layout.buildDirectory.dir("../testkey.keystore"))
                storePassword = "testkey"
                keyAlias = "testkey"
                keyPassword = "testkey"
            }
        }
        getByName("debug") {
            if (resolvedAlisuKeystore != null) {
                storeFile = resolvedAlisuKeystore
                storePassword = "alisu123"
                keyAlias = "alisu"
                keyPassword = "alisu123"
            } else {
                storeFile = file(layout.buildDirectory.dir("../testkey.keystore"))
                storePassword = "testkey"
                keyAlias = "testkey"
                keyPassword = "testkey"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isCrunchPngs = true
            resValue("string", "app_name", "Armacy")

            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")

            signingConfig = signingConfigs.getByName("release")
        }

        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-DEBUG"
            resValue("string", "app_name", "Armacy-Debug")
        }
    }
}

kotlin { jvmToolchain(21) }

dependencies {
    implementation(libs.androidx.profileinstaller)
    coreLibraryDesugaring(libs.desugar)

    implementation(project(":core:main"))
    implementation(project(":core:resources"))
    implementation(libs.androidx.appcompat)
    implementation(project(":features:terminal"))
    baselineProfile(project(":baselineprofile"))
}
