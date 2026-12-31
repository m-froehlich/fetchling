import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

// The signing credentials live in a keystore.properties that Git ignores. Without it the release APK is unsigned, as on
// F-Droid's build server.
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}

android {
    namespace = "de.froehlichmedia.fetchling"
    compileSdk = 35
    
    defaultConfig {
        applicationId = "de.froehlichmedia.fetchling"
        minSdk = 26
        targetSdk = 35
        versionCode = 6
        versionName = "1.0.3"
    }
    
    buildFeatures {
        buildConfig = true
    }
    
    signingConfigs {
        if (keystorePropertiesFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }
    
    // F-Droid's reproducible build check accepts neither Google's encrypted dependency block nor the embedded Git revision.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            vcsInfo.include = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystorePropertiesFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    
    applicationVariants.all {
        if (buildType.name == "release") {
            outputs.all {
                (this as com.android.build.gradle.internal.api.BaseVariantOutputImpl).outputFileName = "Fetchling.apk"
            }
        }
    }
    
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    
    kotlinOptions {
        jvmTarget = "17"
    }
    
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    
    lint {
        warningsAsErrors = true
        // Newer versions of SDK and libraries are a decision of their own, not a defect of the change at hand.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
    }
}

dependencies {
    implementation(project(":contract"))
    implementation(project(":design"))
    implementation(project(":diagnostics"))
    implementation(libs.okhttp)
    
    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
}
