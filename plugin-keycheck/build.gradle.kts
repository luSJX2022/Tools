plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    // KeyGuardStore 的条目用 @Serializable 存 DataStore
    alias(libs.plugins.kotlin.serialization)
}

// 第二个物理拆出的插件模块：密钥守护（TOTP 动态码 + WireGuard 密钥校验，全本地）。
// 包名保持 com.qzkt.timetable.ui.tools / plugin.keyguard，app 侧引用无需改动。
android {
    namespace = "com.qzkt.timetable.keyguard"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    api(project(":core"))
    api(project(":ui-common"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    // 访问锁：系统 BiometricPrompt（BiometricUnlock 薄封装）
    implementation(libs.androidx.biometric)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    // TOTP 二维码扫描（相机取帧 + zxing 解码）
    implementation(libs.zxing.core)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    // WireGuard X25519（KeyCheckEngine 只用它的原语）
    implementation(libs.bouncycastle.provider)

    testImplementation(libs.junit)
}
