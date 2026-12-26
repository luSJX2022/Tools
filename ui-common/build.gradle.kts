plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

// 公共 UI 底座（方案二 Official Plugins 之"默认主题"层）：玻璃组件、图标、设计令牌、主题。
// 包名刻意保持 com.qzkt.timetable.ui.*，迁出模块后 app 内既有 import 一行都不用改。
android {
    namespace = "com.qzkt.timetable.uikit"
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
    // ComposableToolScreen 等 UI 工件实现 core 的 PluginArtifact，core 随本模块一起暴露
    api(project(":core"))
    // 所有页面（含各插件模块）都直接用 Compose 与这里的组件，用 api 整体暴露。
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    api(libs.compose.ui.graphics)
    api(libs.compose.material3)
    // LiquidGlass 毛玻璃（RenderEffect + RuntimeShader，玻璃组件的底层实现）
    api(libs.kyant.backdrop)
}
