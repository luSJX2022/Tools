# 现状基线：APK 反编译结论与六项差距映射

> 基线来源：`app-debug.apk (5).1`（`com.qzkt.timetable`，33 MB，29 个 dex）。
> 取证方式：解包 APK + 自写 DEX 解析器（`tools/dexdump.py`）直接读取 class/method/field 表，
> 不依赖 jadx/apktool（沙箱内不可用），结论可复现。

## 1. 应用与插件体系

| 项 | 结论 | 证据 |
|---|---|---|
| 应用包名 | `com.qzkt.timetable` | dex 内 `com.qzkt.timetable.plugin.*` 系列类 |
| 插件 SDK 包 | `com.qzkt.kotion` | 28 个类，含 `Kotion`/`PluginHost`/`KotionPlugin` |
| 宿主 API 版本 | `Kotion.API_VERSION: Int` | `Lcom/qzkt/kotion/Kotion;` 静态字段 |
| 内置插件 | book、rizi、anime、parcel、cidaren、keyguard、jw、yxy | `com.qzkt.timetable.plugin.*` |
| 外部插件目录 | `kotion/plugins` | `ExternalPlugins.DIR` 常量 |
| 宿主插件配置 | `kotion/plugins.json` | `KotionBootstrap.PluginsConfigFile(disabled, sections)` |
| 外部插件加载 | `.apk` 包 → `DexClassLoader` → 反射 `newInstance` | dex 内 `Ldalvik/system/DexClassLoader;` |
| 现有市场来源 | GitHub Releases：`api.github.com/repos/luSJX2022/Tools/releases/latest` | dex 字符串 |
| 插件管理界面 | `SettingsScreen.kt` 的 `PluginsSection` | `onTogglePlugin` / `onRemoveExternalPlugin` |

## 2. 既有 SDK API（v1 事实基线）

```kotlin
// com.qzkt.kotion
interface KotionPlugin {
    fun getName(): String
    fun getVersion(): String
    fun getDependsOn(): List<String> = emptyList()
    fun getRequiresApi(): Int = 0
    fun getPriority(): Int = 0
    fun setup(api: PluginAPI)
}

interface PluginAPI {
    val apiVersion: Int
    val config: PluginConfigView
    val logger: PluginLogger
    fun on(event: String, handler: Function1<...>)
    fun registerCommand(name: String, cmd: Command)
    fun registerLintRule(id: String, rule: LintRule)
    fun registerTool(tool: ToolDescriptor)
}

class PluginHost(config, logger, eventBus) {
    companion object { fun load(plugins, config, logger): PluginHost }
    private fun install(plugins: List<KotionPlugin>)
    private fun topoSort(plugins: List<KotionPlugin>): List<KotionPlugin>
    fun emit(event: String, source: String, data: Map<String, Any?>)
    fun getPlugins(): List<PluginInfo>
    fun getPluginErrors(): List<PluginError>
    fun getCommands(): Map<String, Command>
    fun getTools(): Map<String, ToolDescriptor>
    fun registerLintRule(id: String, rule: LintRule)
    fun runLintChecks(): List<LintIssue>
    fun markExternalPlugins(external: Collection<String>)
    fun recordPreloadFailures(failures: List<...>)
}

enum class PluginState { LOADED, FAILED, SKIPPED_API_VERSION, SKIPPED_DISABLED }

class EventBus(logger) {
    fun on(event: String, handler: Function1<...>)
    fun emit(event: String, source: String, data: Map<String, Any?>): EventContext
    fun removeOwner(owner: String)
}

object Events {
    const val ON_APP_CREATE = ...; const val ON_CONFIG_CHANGED = ...
    const val ON_PLUGIN_LOADED = ...; const val ON_TOOL_OPEN = ...
    const val ON_TOOL_REGISTERED = ...
}
```

外部插件清单当前形态：`ExternalPlugins.Manifest(entries: List<...>)`，由 `parseManifest(File)` 从插件包内读取。

## 3. 六项差距映射

| # | 需求 | APK 现状 | 缺口 | 本交付物 |
|---|---|---|---|---|
| 1 | 完整插件生命周期 | `PluginState` 仅 4 态（LOADED/FAILED/SKIPPED_API_VERSION/SKIPPED_DISABLED），无安装、激活、停用、卸载阶段，无阶段迁移校验 | 无状态机、无钩子、无资源回收、失败不可观测 | `docs/01-lifecycle.md` + `kotlin/.../PluginLifecycle.kt` |
| 2 | 事件总线 | `EventBus` 只有 `on/emit/removeOwner` | 无通配、无优先级、无异常隔离、无异步、无 sticky | `docs/02-event-bus.md` + `kotlin/.../EventBusV2.kt` |
| 3 | 插件依赖解析 | `topoSort` 只按 `dependsOn` 名字排序，无版本约束、无能力、无冲突/循环诊断 | 依赖语义弱、失败不可诊断 | `docs/03-dependency-resolution.md` + `python/kotion/resolver.py` + `kotlin/.../DependencyResolver.kt` |
| 4 | AST 版本机制 | 无 AST 概念；清单只有隐式结构；无版本协商 | 无法兼容新旧清单、无法声明能力 | `docs/04-manifest-ast.md` + `python/kotion/manifest.py` + `kotlin/.../ManifestAst.kt` |
| 5 | CLI 动态加载 | 无 CLI；仅 `ExternalPlugins.load(context)` 一次性加载 | 无增量安装、无热加载、无预检 | `docs/05-cli-dynamic-loading.md` + `python/kotion/cli.py` + `kotlin/.../DynamicLoader.kt` |
| 6 | 插件市场/仓库规范 | 直接拉 GitHub Releases，无索引格式、无校验、无签名 | 无完整性/信任模型、无选版规则 | `docs/06-repository-spec.md` + `python/kotion/repo.py` + `schema/*.json` |

## 4. 兼容性承诺

1. **不破坏 v1 插件**：v1 插件（实现 `KotionPlugin`）继续可用，宿主把它的声明面映射成 AST v1 再迁移。
2. **不改动既有类签名**：新增能力全部落在 `com.qzkt.kotion.v2` 新包，既有 `com.qzkt.kotion` 类保持不变，
   `PluginState` 与新状态机之间由 `PluginInfo` 适配层桥接。
3. **行为等价**：Python 与 Kotlin 两套实现共用同一份 golden 向量
   （`python/tests/golden/resolution_vectors.json` ⇄ `kotlin/src/test/resources/golden/`），
   语义不一致会被测试直接暴露。
