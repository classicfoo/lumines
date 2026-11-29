plugins {
    id("com.android.application")
}

android {
    namespace = "com.classicfoo.lumines"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.classicfoo.lumines"
        minSdk = 23
        targetSdk = 35
        versionCode = 7
        versionName = "1.0.6"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

}
