plugins {
    id("com.android.application")
}

android {
    namespace = "dev.bako.launcher"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.bako.launcher"
        minSdk = 26
        targetSdk = 35
        versionCode = 140
        versionName = "1.4.0"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
