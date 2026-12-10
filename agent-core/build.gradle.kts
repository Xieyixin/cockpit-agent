plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
    `java-library`
}

// 纯 Kotlin/JVM 模块,不依赖 Android,方便单测和移植。
group = "com.leo.agent"
version = "0.1.0"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // 核心只依赖协程和 JSON 序列化,并把它们暴露给调用方。
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")

    // 单元测试。
    testImplementation(kotlin("test-junit"))
}

tasks.test {
    useJUnit()
}
