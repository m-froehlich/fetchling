// SPDX-License-Identifier: Apache-2.0
// The diagnostic log that Fetchling and the demo share.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "de.froehlichmedia.fetchling.diagnostics"
    compileSdk = 35
    
    defaultConfig {
        minSdk = 26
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
}

dependencies {
    implementation(project(":design"))
    
    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
}
