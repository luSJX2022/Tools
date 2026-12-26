plugins {
    alias(libs.plugins.android.library)
    // 番剧页 / 播放器是 Compose 界面
    alias(libs.plugins.kotlin.compose)
    // AnimeStore / ResolveAccountStore 等状态的 @Serializable 数据用
    alias(libs.plugins.kotlin.serialization)
}

// 第八个物理拆出的插件模块：影视/播放器（番剧源 + 链接解析 + media3 播放器 + 下载）。
// 包名保持 com.qzkt.timetable.data.anime / ui.anime / ui.player，宿主侧引用无需改动。
android {
    namespace = "com.qzkt.timetable.anime"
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
        // Robolectric 测试（DashMergeMediaSourceFactoryTest 等）需要真实安卓资源；
        // B 站签名等框架方法与 app 同款按返回默认值处理
        unitTests.isIncludeAndroidResources = true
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
    implementation(libs.compose.foundation)
    // PlayerScreen 全屏切换 / Resolve 系列的 BackHandler 与系统栏控制
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    // 封面图
    implementation(libs.coil.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    // 播放器（media3）：ExoPlayer + 会话服务 + OkHttp 数据源 + HLS/DASH
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.media3.session)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.hls)
    implementation(libs.media3.dash)
    // 番剧源 / 解析器走 OkHttp（出网 DNS 由宿主注入）
    implementation(libs.okhttp)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    // android.jar 的 org.json 是空实现，解析测试必须换真货（与 app 同款配置）
    testImplementation(libs.org.json)
    // AnimeSearchTest 等用 runTest
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
}
