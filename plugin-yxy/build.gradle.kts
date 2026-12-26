plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    // ElectricityHistoryStore 的快照用 @Serializable 存 DataStore
    alias(libs.plugins.kotlin.serialization)
}

// 第五个物理拆出的插件模块：易校园（签名接口出网 + Keystore 会话存储 + 电费 WebView）。
// 包名保持 com.qzkt.timetable.yxy / plugin.yxy，app 侧引用无需改动。
android {
    namespace = "com.qzkt.timetable.campus"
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
    // 易校园签名接口走 OkHttp（出网 DNS 由宿主注入）
    implementation(libs.okhttp)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    // android.jar 的 org.json 是空实现，签名测试必须换真货（与 app 同款配置）
    testImplementation(libs.org.json)
}
