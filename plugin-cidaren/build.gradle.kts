plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

// 第四个物理拆出的插件模块：四级词库（本地题库 + AI 解析出网）。
// 包名保持 com.qzkt.timetable.cidaren / plugin.cidaren，assets 保持 cidaren/ 路径，
// app 侧（QzApp 的 cidarenStore、context.assets 读取）引用无需改动。
android {
    namespace = "com.qzkt.timetable.ciku"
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
    // AI 解析走 OkHttp（出网 DNS 由宿主注入）
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    // android.jar 的 org.json 是空实现，引擎测试必须换真货（与 app 同款配置）
    testImplementation(libs.org.json)
}
