// Android classes that the SDK hides: the call recorder compiles against them, and the phone brings the real ones.
plugins {
    alias(libs.plugins.library)
}

android {
    namespace = "local.phone.hidden"
    compileSdk = libs.versions.app.build.compileSDKVersion.get().toInt()

    defaultConfig {
        minSdk = libs.versions.app.build.minimumSDK.get().toInt()
    }
}
