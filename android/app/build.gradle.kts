plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.github.edward0626.todaynotes"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.edward0626.todaynotes"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // Google 登入授權（取得 drive.appdata 的 access token）
    implementation("com.google.android.gms:play-services-auth:21.2.0")
    // 背景定期同步
    implementation("androidx.work:work-runtime:2.9.1")
}
