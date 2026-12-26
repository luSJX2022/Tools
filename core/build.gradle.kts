import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

// 目标字节码与 app 模块保持一致（app 是 Java 17）。
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // v2 运行时（com.qzkt.kotion.v2）用 kotlinx.serialization 的 Json API 解析插件清单，
    // 不是 @Serializable 注解，所以不需要 serialization 编译器插件。
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}
