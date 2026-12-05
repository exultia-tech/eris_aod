plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.erisaod.deck"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.erisaod.deck"
        minSdk = 31
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    flavorDimensions += "edition"
    productFlavors {
        create("launcher") {
            dimension = "edition"
            applicationIdSuffix = ".launcher"
            versionNameSuffix = "-rev1-launcher"
            buildConfigField("boolean", "IS_OS_EDITION", "false")
            buildConfigField("String", "EDITION_NAME", "\"ERIS_AOD // REV 1 [LCH]\"")
            resValue("string", "app_name", "ERIS_AOD")
        }
        create("cyberdeckOs") {
            dimension = "edition"
            applicationIdSuffix = ".os"
            versionNameSuffix = "-rev1-os"
            buildConfigField("boolean", "IS_OS_EDITION", "true")
            buildConfigField("String", "EDITION_NAME", "\"ERIS_AOD // REV 1 [OS]\"")
            resValue("string", "app_name", "ERIS_AOD OS")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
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
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    debugImplementation(libs.androidx.ui.tooling)
}
