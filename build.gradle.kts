// AGP 9 uses built-in Kotlin. Keep the Kotlin Gradle plugin on the build classpath so
// the Compose compiler plugin can intentionally track the project's Kotlin version.
buildscript {
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.20")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
