plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    // BookStore / CustomBookSource 的 @Serializable 数据用
    alias(libs.plugins.kotlin.serialization)
}

// 第六个物理拆出的插件模块：图书（本地 TXT/DOCX 书架 + 在线书源抓取 + 阅读器）。
// 包名保持 com.qzkt.timetable.data.book / ui.book / plugin.book，app 侧引用无需改动。
android {
    namespace = "com.qzkt.timetable.book"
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
        // NovelPagingRealBookTest 需要真实安卓资源（字体度量），与 app 模块同款配置
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    api(project(":core"))
    api(project(":ui-common"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.material3)
    // BookshelfScreen 用 rememberLauncherForActivityResult 选本地 TXT / DOCX
    implementation(libs.androidx.activity.compose)
    // 封面加载（BookshelfScreen 的 AsyncImage）
    implementation(libs.coil.compose)
    // 书源抓取走 OkHttp + Jsoup（出网 DNS 由宿主注入）
    implementation(libs.okhttp)
    implementation(libs.jsoup)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    // BookRoot 里的 viewModel() 与页面 StateFlow 收集
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    testImplementation(libs.junit)
    // NovelPagingRealBookTest：真实安卓字体环境的整本翻页实测
    testImplementation(libs.robolectric)
}
