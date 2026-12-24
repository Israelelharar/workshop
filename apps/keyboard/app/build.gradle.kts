plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "il.elharar.keyboard"
    compileSdk = 34

    defaultConfig {
        applicationId = "il.elharar.keyboard"
        minSdk = 26
        targetSdk = 34
        versionCode = 34
        versionName = "5.0.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Pictures drawn in tests live outside the Java heap and pile up: a fresh process every few classes keeps the memory bounded.
        unitTests.all { it.maxHeapSize = "1536m"; it.setForkEvery(8L); it.maxParallelForks = (findProperty("forks") as String?)?.toInt() ?: 3 }
    }
    lint { abortOnError = false }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.13")
}
