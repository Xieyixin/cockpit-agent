plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Android 应用配置。
android {
    namespace = "com.leo.cockpitagent"
    compileSdk = 36

    // 包名、SDK 范围和版本号。
    defaultConfig {
        applicationId = "com.leo.cockpitagent"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "0.3.0"
    }

    // Debug 不混淆,Release 预留混淆配置。
    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    // 使用 Java 17 字节码。
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // 启用 Compose。
    buildFeatures {
        compose = true
    }
}

// Kotlin 编译目标与 Java 保持一致。
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // 本地 Agent 核心、MCP 协议实现和 A2UI 协议子集。
    implementation(project(":agent-core"))
    implementation(project(":mcp-core"))
    implementation(project(":a2ui-core"))

    // Compose BOM 统一所有 Compose 库的版本。
    implementation(platform("androidx.compose:compose-bom:2025.09.01"))

    // AndroidX 基础与生命周期。
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.4")

    // Compose UI、Material 3 和图标。
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    // 协程。
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.compose.ui:ui:1.13.1")
    implementation("androidx.compose.runtime:runtime:1.13.1")

    // 仅 Debug 使用的 Compose 预览工具。
    debugImplementation("androidx.compose.ui:ui-tooling")
}
