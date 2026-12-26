# Kotion 插件架构（toolsapp 框架/插件分离重构）

本文记录「框架与插件分离」重构方案在 toolsapp（`D:\C\qzkt`）里的 MVP 落地结果与后续迁移路径。

> 本文讲的是**框架内部怎么设计的**。想**写一个自己的插件**，看
> [第三方插件开发指南.md](第三方插件开发指南.md) —— 那是给插件作者的实操文档。

## 一、分层与现有实现的对应

| 方案分层 | 本项目落地 | 说明 |
| --- | --- | --- |
| Core | `:core` 模块（`core/src/main/kotlin/com/qzkt/kotion/`） | 纯 Kotlin、无 Android 依赖：插件协议、PluginAPI、事件总线、拓扑排序加载、错误隔离、命名空间配置、`Kotion.API_VERSION` |
| Official Plugins | `:plugin-rizi` / `:plugin-keycheck` / `:plugin-parcel` / `:plugin-cidaren` / `:plugin-yxy` Gradle 模块 | 物理拆出的插件：倒数日、密钥守护、快递信息（出网 + WebView + 模块自有资源）、四级词库（出网 + 模块自有 assets）、易校园（签名接口 + Keystore 会话），包名与资源路径不变，经 PluginAPI 注册 |
| App Entry | `QzApp` + `QzktApp` | `QzApp.AppContainer.kotion` 持有 `PluginHost`；`KotionBootstrap` 负责组装与配置式加载 |

另有 `:ui-common` 模块承载公共 UI 底座（玻璃组件 / GlassIcons / UiTokens / QzktTheme /
ComposableToolScreen 页面工件），宿主与插件共用；SplashOverlay 因引用宿主 R 资源留在 app。

方案的「解析输入 / 生成 AST」在本项目无对应物（toolsapp 没有 AST 管线），core 聚焦插件框架本身；方案的渲染器 / 导出器 / lint 等扩展点，对应到本项目的工具入口（ToolDescriptor）与命令（Command）。

## 二、插件协议与扩展点

```kotlin
interface KotionPlugin {
    val name: String          // 全局唯一，与 PluginLog.PLUGINS / 工具列表一致
    val version: String
    val dependsOn: List<String>   // 拓扑排序（方案八.2）
    val priority: Int             // 同层先加载大者
    val requiresApi: Int          // 版本门槛（方案八.1，对应 astVersion）
    fun setup(api: PluginAPI)
}

interface PluginAPI {
    val apiVersion: Int
    val config: PluginConfigView   // 只能看到自己的命名空间（方案八.3）
    val logger: PluginLogger       // 自动带插件名 tag，落到 PluginLog → app.log
    fun registerTool(tool: ToolDescriptor)
    fun registerCommand(name: String, command: Command)
    fun on(event: String, handler: (EventContext) -> Unit)
}
```

- 插件只能通过 `setup(api)` 扩展，不得绕过 API 直接引用宿主内部对象（方案核心约束）。
- `ToolDescriptor.artifact` 是 `PluginArtifact` 标记接口：core 不解释平台工件；`:ui-common` 的
  `ComposableToolScreen` 承载 Compose 页面工厂，路由处向下转型调用。

## 三、事件机制（方案四的映射）

| 方案事件 | 本项目事件 | 触发时机 |
| --- | --- | --- |
| onParseStart / onTransform / onRender / onValidate / onExport | `Events.ON_APP_CREATE` / `ON_PLUGIN_LOADED` / `ON_TOOL_REGISTERED` / `ON_TOOL_OPEN` / `ON_CONFIG_CHANGED` | 应用生命周期与工具注册/打开 |

事件处理器异常在 `EventBus` 内隔离：只记 `ERROR/<插件名>` 日志，不影响其他处理器与宿主。

## 四、插件加载（方案五）

1. **编程式**：`BuiltInPlugins.all` 现在返回空列表——**插件不再随宿主内置**，一律从插件市场安装
   （外置装载器 `ExternalPlugins` 扫 `filesDir/kotion/plugins/`，用 DexClassLoader 加载制品里的
   `classes.dex`，按同名 `.json` 清单里的 `entries` 实例化入口类）。宿主只负责把插件提供的
   工具工件挂到注册表上。
2. **配置式**：`filesDir/kotion/plugins.json`（可选）：

   ```json
   {
     "disabled": ["倒数日"],
     "sections": { "rizi": { "任意键": "值" } }
   }
   ```

   文件缺失或损坏一律退回默认配置（全部启用、空命名空间），不会让应用启动失败。
3. **加载流程**（`PluginHost.load`）：同名去重 → 禁用/版本门槛 → dependsOn 拓扑排序
   （同层 priority 大者先，声明顺序稳定）→ 逐个隔离 setup。缺失依赖、依赖环、setup 抛异常
   的插件都被标记 `FAILED` / `SKIPPED_*` 并回滚其注册，主程序不受影响（方案八.4）。

## 五、路由接入（方案七.5；旧入口兜底已移除）

- 工具页的插件入口**完全由插件注册表生成**：宿主筛出「已启用 + 带页面工件」的工具，
  按 `ToolsModel.orderSlots` 排好（宿主自带入口位置固定，第三方插件按注册顺序垫底）。
  第三方插件装上即出现在工具页，宿主不为它写任何代码。
- 插件工具点进去走宿主的一条**通用路由** `plugin_tool/{toolId}`：按 id 查注册表，
  有页面工厂就用插件提供的；插件被禁用或加载失败时显示「插件未启用」占位页，
  开关恢复后整体重建宿主、自动回到插件页面。
- `ToolsScreen` 的工具列表只显示**已安装插件**提供的入口（`book` / `cidaren` / `yxy` / `parcel` /
  `keycheck` / `rizi` / `academic`）；没装的插件不占位置，列表末尾给一个「插件市场」入口。
  链接解析 / 影视是宿主自身的一级功能，不受插件安装状态影响；**教务也已插件化**（市场插件 `jw`，
  工具 id = `academic`），宿主不再为它写页签、路由与工具入口。
- **宿主钩子**：插件模块的出网 DNS 与日志出口以前是在插件 `setup()` 里接的（内置时自然接上）。
  插件改成市场安装后，`setup` 由外置装载器触发，构造器只能是无参的，拿不到宿主的实现，
  出网会退回系统 DNS。宿主因此在装载完成后统一覆盖一次（`KotionBootstrap.installHostHooks`），
  两种加载方式行为一致。
- **宿主 ↔ 插件的桥**：插件不能反向依赖宿主模块（依赖方向固定为 `app → plugin-jw`），
  宿主的数据与导航以接口形式交给插件：`plugin-jw` 定义 `AcademicHost`
  （课表内容 / 选课内容 / 打开网页登录 / 读登录态 / 存会话 cookie），
  宿主实现 `HostAcademicHost` 并在**组合期**注入到 `academicHostBridge`。
  插件页第一次组合时桥必须已经有值，否则会停在不可观察的空状态里。
- 旧调用方（小组件、同步、备份等）不感知本次重构。

## 五之二、插件分发（插件市场）

- 仓库：`https://gitee.com/luSJX/kotion-repo`（公开，raw 免鉴权），App 默认地址写在
  `AppSettings.DEFAULT_PLUGIN_REPO_URL`；地址留空 = 随包内置的仓库副本（离线可用）。
- 制品：zip，根目录 `classes.dex` + `manifest.json`（入口类在 `entry.class`）。
  由 `tools/kotion/tools/build_plugin_artifacts.py` 从插件模块的 AAR 打出来，
  索引与签名由 `tools/kotion/tools/make_market_repo.py` 生成，发布用
  `tools/kotion/tools/publish_gitee.py`（令牌只从环境变量 `GITEE_TOKEN` 读）。
- 安装：拉取 → 验条目签名 → 下载 → 比 size 与 sha256 → 读入口类 → 落盘
  `filesDir/kotion/plugins/<name>.apk` + 同名 `.json` 清单，随后宿主重建，装上即用。
- 离线：远端拉成功一次就把 `repository.json` / `index.json` 原文缓存到
  `filesDir/kotion/market/repo-cache.json`（同一个仓库地址才用）。之后远端拉不到时先用这
  份缓存（照样重新解析、重新验签），列表与版本照常能看，装插件仍需联网；没有缓存才回落到
  内置副本。信任类失败既不回落也不用缓存。

## 六、验证方式

```bash
gradlew.bat :core:test          # 拓扑排序、错误隔离、配置命名空间、事件隔离等单测
gradlew.bat :app:compileDebugKotlin   # 全 app 编译
```

## 七、下一步（按需推进）

1. **其余工具跟进拆分**：教务、影视等按倒数日 / 密钥守护的套路（包名不变 → 独立 `:plugin-xxx` 模块）。
   已完成：倒数日、密钥守护、快递信息、四级词库、易校园、图书、教务（工具插件：接口层 + 教务页 UI +
   「教务」工具入口；选课页与 sync/widget 留在宿主，宿主数据经 `AcademicHost` 桥注入）、影视/播放器（能力插件：data.anime + ui.anime + ui.player + PlaybackService 整域迁出，
   manifest 随库合并）。至此方案七.1 的工具拆分全部完成；宿主只剩课表域（grid / widget / reminder / sync）与壳。
   拆分套路：包名不变搬文件 → 同包隐式引用与 internal 可见性检查 →
   app 侧共享能力（PluginLog / data.net / R 资源 / assets）以钩子或参数注入、资源随模块迁移（R 改模块命名空间、
   assets 与测试夹具按归属归位）→ 旧入口兼容层当时保留（现已按用户决定移除，见五 / 七.5）。
   图书补充的三条经验：多路由工具（书架 / 书源 / 阅读器三条 navController 路由）注册为**单入口工件**（BookRoot，
   rememberSaveable 在工件内部切三页，ViewModel 绑定同一 NavBackStackEntry），旧三路由保留为兼容层；
   `BookViewModelFactory` 去 AppContainer 化改收 BookStore（MainActivity 调用处同步改），BackupManager 直接依赖
   BookStore 公共 API 零改动（app 依赖 :plugin-book 后 import 不变）；插件模块的单测一旦真正跑起来，会暴露
   android.jar 空壳的坑（org.json optBoolean 恒 false → 需 testImplementation(libs.org.json)，Base64 等框架方法
   → isReturnDefaultValues = true，均与 app / plugin-yxy 同款配置），测试与 assets 夹具务必随类一起迁移
   （快递的 ParcelCaptureTest 依赖相对路径 assets，留在 app 测试源集时因夹具缺失/路径漂移从未真正通过）。
   教务补充的新坑：跨模块后 public 属性不再 smart cast（SyncEngine 的 term.currentWeek、ExamsScreen 的
   ExamInfo.date 改空安全写法 / 局部变量），被宿主引用的 internal 顶层声明转公开（QzHttp / QzJsxsdDirect /
   QzJsxsdAdapter.HOME_PATHS / deriveFirstMonday）；测试资源夹具（exam/qz_exam_table.html）随测试迁移。
   教务页 UI 迁移又补两条：给库模块补 UI 时别忘了 `kotlin.compose` 编译器插件与 `compose-foundation`
   显式依赖（缺了会报「couldn't find inline method BoxKt.Box$default」）；宿主专属类型（SettingsStore /
   AppSettings）不能被插件引用，登录态经 `JwCredentials` 快照 + `loadSession` / `saveSessionCookie`
   两个 suspend 钩子由 MainActivity 桥接（沿用函数型钩子模式）。教务整体插件化之后，这套钩子升级成
   `AcademicHost` 桥接口（宿主实现、插件消费），课表 / 选课页面也由宿主经桥提供内容，
   插件只管自己的页面外壳与状态。
   影视再补三条：跨插件公共函数下沉 :ui-common（快递与影视登录页共用 isDeepLinkScheme /
   mergeCookieStrings，插件之间不互相依赖）；随迁测试的依赖测试配置一样都不能少
   （`kotlinx-coroutines-test` / `isReturnDefaultValues` / `isIncludeAndroidResources`，缺一就假失败）；
   宿主专属资源（播放器自定义布局 view_player_*）随模块迁移成模块自有 R。
2. **命令扩展点接入** ✅ 已完成：`RiziPlugin` 注册首个命令 `rizi.stats`（返回倒数日统计 JSON：total / upcoming / past / repeat；需要宿主 context，未注入时返回提示文案）。设置页「插件」分区的命令运行器按名字调用（runCatching 包裹，输出内嵌展示）。后续插件 `api.registerCommand(name) { args -> ... }` 注册即出现在运行器里。
3. **插件管理 UI** ✅ 已完成：设置页「插件」分区（数据备份与应用日志之间）列出 `kotion.plugins`（名称 / 版本 / 状态）与启用开关（SKIPPED_DISABLED 显示关，FAILED 显示开、重开可重试），并展示 `kotion.pluginErrors`。开关切换经 `AppContainer.setPluginEnabled` 合并 disabledPlugins → `KotionBootstrap.saveConfig` 落盘 `filesDir/kotion/plugins.json` → `reload` 整体重建宿主（`AppContainer.kotion` 为 snapshot state，路由注册表即时更新）；禁用的插件不再 setup、对应工具不可用（旧入口兜底已移除，路由显示未启用占位页）。验证：`app/src/test/.../plugin/KotionBootstrapTest`（Robolectric，7 用例）覆盖配置往返落盘、禁用后 `tool(id) == null`（无兜底）、命令不注册、`rizi.stats` JSON 输出、路由注册 lint 3 用例与内置插件不带外置标记；真机 UI 手测可选。附带修复：快递拆分时遗留在 app 测试源集的 `ParcelStoreTest` 已随模块迁回 `:plugin-parcel`（`validateParcelDraft` 为 internal，跨模块不可见）。
4. **lint 式校验扩展点** ✅ 已完成（方案七.4 全部收口）：`:core` 提供 `PluginAPI.registerLintRule(id, rule)` +
   `PluginHost.runLintChecks()`（单条规则抛异常互相隔离，告警进 pluginErrors 与 PluginLog）。首条真实规则
   `tool-entry` 挂在 `KotionBootstrap.load`（工具页动态化后语义调整）：检查「注册的工具在工具页用不起来」
   ——注册了工具却没给 `ComposableToolScreen` 页面工件（工具页不显示它），或工具 id 与宿主自带入口重名
   （宿主入口优先，插件这个工具被丢掉）；
   SKIPPED_DISABLED / FAILED 的插件不注册、不在检查范围。行为测试
   `LintRuleTest` 6 用例 + `KotionBootstrapTest` 路由一致性 3 用例。至此第七节 1–4 全部完成。
5. **外置（第三方）插件接入** ✅ 已完成（方案七.1 预留的「APK 外插件 / 动态源」落地）：宿主用
   `DexClassLoader` 从 `filesDir/kotion/plugins/` 加载第三方 `.dex` / `.apk`，与内置插件走同一条
   `PluginHost.load` 管道——去重 / 禁用开关 / 失败隔离 / 插件管理页展示全部自动生效。
   - **放置**：一个插件一个 `xxx.dex`（或 `.apk`）+ 同名 `xxx.json` 清单：
     `{"entries": ["com.example.MyPlugin", "com.example.Another"]}`，entries 是实现
     `com.qzkt.kotion.KotionPlugin` 的全限定类名（一个 dex 可打包多个插件类）；无清单、JSON
     损坏或 entries 为空的文件整包跳过，错误进插件管理页与日志（tag=Kotion）。
   - **装载**：`ExternalPlugins.load`（app/plugin/）逐文件失败隔离：dex 加载失败 / 入口类缺失 /
     类型不符只停用该文件，失败以 FAILED 记录（version=未知）经 `PluginHost.recordPreloadFailures`
     进插件管理页。loader 的 parent 是宿主 PathClassLoader，`com.qzkt.kotion` 协议类从宿主侧
     解析，两边共享同一份接口（第三方 dex 不重复打包 :core）。
   - **第三方 dex 构建指引**：编译期依赖 `:core` 的 API jar（`gradlew :core:jar` 产物
     `core/build/libs/core-*.jar`，协议类 KotionPlugin / PluginAPI / ToolDescriptor / Command /
     LintRule / PluginLogger / PluginConfigView 都在这里），写出
     `class MyPlugin : KotionPlugin { override val name/version…; override fun setup(api) … }`，
     再用 `d8 --release --output out.dex <classes> --lib android.jar --lib core.jar`（d8 在
     Android SDK build-tools 下）打出 dex，连同同名清单 JSON 放进 `filesDir/kotion/plugins/`。
   - **信任边界**：外置插件 = 在本应用内执行的任意代码（可调宿主全部 API 与已注册工件），只放
     自己编译或信任来源的文件；侧载分发不受应用商店政策约束，由设备主人自行承担。
   - **移除**：插件管理页对装载成功的外置插件提供「移除」按钮（PluginInfo.external 标记 +
     ExternalPlugins.registry 名字→文件映射，确认后删 dex 与同名清单并立即重建宿主）；
     未装载成功的坏文件不在注册表里，仍需手工删 `filesDir/kotion/plugins/` 下对应文件。
   - 验证：`:app` `ExternalPluginsManifestTest`（清单解析 6 用例）+ `ExternalPluginsRegistryTest`（移除 2 用例）
     + `:core` `PluginHostTest`（预载失败与外置标记 4 用例）；dex 真机装载路径需手测。
