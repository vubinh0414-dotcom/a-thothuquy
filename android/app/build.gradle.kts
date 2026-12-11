plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.thothuquy.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.thothuquy.app"
        minSdk = 28
        targetSdk = 34
        versionCode = 3
        versionName = "0.3"
    }

    // Khóa ký cố định (nằm trong repo) để các bản build sau cài đè lên bản trước được, không mất dữ liệu.
    signingConfigs {
        create("fixed") {
            storeFile = file("thothuquy.p12")
            storePassword = "thothuquy"
            keyAlias = "thothuquy"
            keyPassword = "thothuquy"
            storeType = "pkcs12"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("fixed")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    // Dùng chung giao diện web với bản iPhone (thư mục Web ở gốc repo).
    sourceSets {
        getByName("main") {
            assets.srcDir("../../Web")
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    // Đọc chữ trong ảnh (bản có sẵn model, chạy offline).
    implementation("com.google.mlkit:text-recognition:16.0.1")
}
