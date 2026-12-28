// SPDX-License-Identifier: Apache-2.0
// Colours, icons and styles that Fetchling, the demo and the diagnostic log share. Resources only.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "de.froehlichmedia.fetchling.design"
    compileSdk = 35
    
    defaultConfig {
        minSdk = 26
    }
}
