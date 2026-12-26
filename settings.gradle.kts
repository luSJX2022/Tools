// 说明：这里刻意把阿里云/腾讯云的 Maven 镜像排在 mavenCentral() 前面。
// Kotlin 的 kotlin-compiler-embeddable 在 Maven Central 上是一个 301 跳转到 GitHub Releases
// 的条目，而本机到 GitHub 的 TLS 握手过不去（PKIX path building failed），
// Gradle 遇到这种网络错误不会自动回退到下一个仓库，所以必须让镜像先被命中。
pluginManagement {
    repositories {
        google()
        maven("https://maven.aliyun.com/repository/public")
        maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven.aliyun.com/repository/public")
        maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
        mavenCentral()
    }
}

rootProject.name = "tools"

include(":app")
// Kotion 插件框架核心（纯 Kotlin，无 Android 依赖），见 core/src/main/kotlin/com/qzkt/kotion
include(":core")
// 公共 UI 底座：玻璃组件 / 图标 / 设计令牌 / 主题（包名不变，宿主与插件共用）
include(":ui-common")
// 第一个物理拆出的插件：倒数日（页面 + 数据 + 小组件 + 插件声明）
include(":plugin-rizi")
// 第二个物理拆出的插件：密钥守护（TOTP + WireGuard 密钥校验）
include(":plugin-keycheck")
// 第三个物理拆出的插件：快递信息（拼多多取快递）
include(":plugin-parcel")
// 第四个物理拆出的插件：四级词库（本地题库 + AI 解析）
include(":plugin-cidaren")
// 第五个物理拆出的插件：易校园（签名接口出网）
include(":plugin-yxy")
// 第六个物理拆出的插件：图书（本地书架 + 在线书源 + 阅读器）
include(":plugin-book")
// 第七个物理拆出的插件：教务接口层（适配器 + 解析器 + 数据模型，能力插件）
include(":plugin-jw")
// 第八个物理拆出的插件：影视/播放器（番剧源 + 链接解析 + media3，能力插件）
include(":plugin-anime")
