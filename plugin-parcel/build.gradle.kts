plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    // ExpressStore / ParcelStore 的状态用 @Serializable 存 DataStore
    alias(libs.plugins.kotlin.serialization)
}

// 第三个物理拆出的插件模块：快递信息（拼多多取快递，带网络出网 + WebView 登录）。
// 包名保持 com.qzkt.timetable.ui.tools / data.tools / plugin.parcel，app 侧引用无需改动。
android {
    namespace = "com.qzkt.timetable.parcel"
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

    testOptions {
        // PddExpressApi / PddProfile 用 android.util.Base64 等框架方法：
        // 与 app 模块同款配置，单测里返回默认值而不是抛 "not mocked"
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    api(project(":core"))
    api(project(":ui-common"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.material3)
    // 拼多多接口走 OkHttp（出网 DNS 由宿主注入）
    implementation(libs.okhttp)
    // 身份码二维码（QRCodeWriter）
    implementation(libs.zxing.core)
    // 包裹图片
    implementation(libs.coil.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    // android.jar 的 org.json 是空实现（optBoolean 恒 false），解析测试必须换真货（与 app / plugin-yxy 同款配置）
    testImplementation(libs.org.json)
}
