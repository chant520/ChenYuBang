plugins {
    id("com.android.library")
    kotlin("android")
}

android {
    namespace = "com.chenyubang.docscan"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

// OpenCV 4.5.2 官方 AAR 的 classes.jar（core/imgproc/photo/android）+ 单独提供的 arm64 .so。
// .class 不能直接编译，走 jar 依赖；native 库在 src/main/jniLibs/arm64-v8a。
dependencies {
    implementation(files("libs/classes.jar"))
    testImplementation("junit:junit:4.13.2")
}
