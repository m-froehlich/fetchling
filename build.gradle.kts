// Plugins are declared here with `apply false` and applied per module.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
}

// Puts the finished APKs of both apps into one place: build/release/. The originals stay where F-Droid looks for them.
subprojects {
    plugins.withId("com.android.application") {
        val collect = tasks.register<Copy>("collectRelease") {
            from(layout.buildDirectory.dir("outputs/apk/release")) {
                include("*.apk")
            }
            into(rootProject.layout.buildDirectory.dir("release"))
        }
        tasks.matching { it.name == "assembleRelease" }.configureEach {
            finalizedBy(collect)
        }
    }
}
