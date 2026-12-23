import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.louxuanchen.miuixwidget"
    compileSdk = 37
    compileSdkMinor = 2
    ndkVersion = "30.0.16248370"
    rootProject.file(".toolchain/android-ndk-r30").takeIf { it.isDirectory }?.let {
        ndkPath = it.absolutePath
    }

    defaultConfig {
        applicationId = "io.github.ericfl1998.hyperwidgets"
        minSdk = 35
        targetSdk = 36
        versionCode = 19
        versionName = "1.3.14"
        ndk {
            abiFilters += "arm64-v8a"
        }
        externalNativeBuild {
            cmake {
                arguments += "-DANDROID_STL=c++_static"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "4.4.4"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/*.kotlin_module",
            )
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("io.github.libxposed:service:102.0.0")

    implementation("top.yukonga.miuix.kmp:miuix-ui:0.9.5-rc03")
    implementation("top.yukonga.miuix.kmp:miuix-glass-android:0.9.5-rc03")
    implementation("top.yukonga.miuix.kmp:miuix-preference-android:0.9.5-rc03")
    implementation("top.yukonga.miuix.kmp:miuix-material:0.9.5-rc03")
    implementation("androidx.activity:activity-compose:1.12.4")
}
