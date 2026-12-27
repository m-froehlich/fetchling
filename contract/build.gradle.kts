// SPDX-License-Identifier: Apache-2.0
// The interface of the Download Bridge Contract (SPEC.md), compiled from the AIDL files for the app and the demo.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "de.froehlichmedia.downloadbridge"
    compileSdk = 35
    
    defaultConfig {
        minSdk = 26
    }
    
    buildFeatures {
        aidl = true
    }
    
    sourceSets {
        getByName("main") {
            aidl.srcDir("aidl")
        }
    }
    
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
