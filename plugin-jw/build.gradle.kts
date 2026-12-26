plugins {
    alias(libs.plugins.android.library)
    // 教务页（academic / grades）是 Compose 界面
    alias(libs.plugins.kotlin.compose)
    // model（CourseSession / Term / SyncReport）与解析结果的 @Serializable 数据用
    alias(libs.plugins.kotlin.serialization)
}

// 第七个物理拆出的插件模块：教务接口层（JwAdapter 双适配器 + 课表/成绩/考试解析 + 数据模型）。
// 包名保持 com.qzkt.timetable.jw / model，宿主的课表同步、教务页、成绩页、选课按原 import 使用，无需改动。
android {
    namespace = "com.qzkt.timetable.jw"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":core"))
    // 教务页（academic / grades）的玻璃组件底座
    api(project(":ui-common"))

    // 教务页是 Compose 界面
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.material3)
    // AcademicScreen / ExamsScreen 用 Box / LazyColumn；inline 函数体需要显式 classpath
    implementation(libs.compose.foundation)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    // 教务接口走 OkHttp（出网 DNS 由宿主注入），页面解析用 Jsoup
    implementation(libs.okhttp)
    implementation(libs.jsoup)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    // android.jar 的 org.json 是空实现（optBoolean 恒 false），解析测试必须换真货（与 app / plugin-yxy / plugin-parcel 同款配置）
    testImplementation(libs.org.json)
}
