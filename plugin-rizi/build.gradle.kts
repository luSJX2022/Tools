plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

// 第一个物理拆出的插件模块（方案二 Official Plugins 层）：倒数日。
// 页面 + 数据 + 桌面小组件 + 插件声明都在这里，包名保持 com.qzkt.timetable.*，
// app 侧（QzApp / QzktApp / 清单里的 receiver FQN）引用无需任何改动。
android {
    namespace = "com.qzkt.timetable.rizi"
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
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    // android.jar 的 org.json 是空实现，RiziStore 的 JSON 往返测试必须换真货（与 app 同款配置）
    testImplementation(libs.org.json)
}
