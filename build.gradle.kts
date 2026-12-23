plugins {
    alias(libs.plugins.android).apply(false)
    alias(libs.plugins.library).apply(false)
    id("io.github.takahirom.roborazzi") version "1.83.0" apply false
    alias(libs.plugins.kotlinSerialization).apply(false)
    alias(libs.plugins.kotlinParcelize).apply(false)
    alias(libs.plugins.detekt).apply(false)
}
