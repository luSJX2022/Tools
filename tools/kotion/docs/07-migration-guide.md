# 迁移指南：从 v1 到 v2

## 1. 迁移总览

| 阶段 | 目标 | 产出 |
|---|---|---|
| 第 1 步 | 把 v2 SDK 放进 App 工程 | `com.qzkt.kotion.v2` 新包，既有类不动 |
| 第 2 步 | 接入依赖解析 | 启动时用 `DependencyResolver.resolve` 取代 `topoSort` |
| 第 3 步 | 接入生命周期 | 用 `PluginHostV2` 承载阶段与资源回收 |
| 第 4 步 | 接入事件总线 | 新增订阅走 `EventBusV2`，旧事件桥接 |
| 第 5 步 | 清单升级 | 外部插件清单补 `astVersion` 与 `provides/requires` |
| 第 6 步 | CLI 与仓库 | 引入 `kotion` CLI 与仓库索引规范 |

前 4 步可以独立灰度，每一步都能单独回滚。

## 2. 第 1 步：引入 v2 SDK

把 `kotlin/src/main/kotlin/com/qzkt/kotion/v2/` 拷进 App 的 `com.qzkt.kotion` 所在模块：

```
app/src/main/java/com/qzkt/kotion/v2/
├── SemVer.kt
├── PluginSpec.kt
├── DependencyResolver.kt
├── PluginLifecycle.kt
├── EventBusV2.kt
├── ManifestAst.kt
├── DynamicLoader.kt
├── PluginHostV2.kt
└── SelfCheck.kt
```

依赖：仅 `kotlinx.serialization-json`（App 已在用）。
既有的 `com.qzkt.kotion` 类**不需要任何改动**，v2 包通过 `PluginLogger`、
`ToolDescriptor`、`Command`、`LintRule` 这些既有类型与宿主对接。

落地后先跑一次自检：

```bash
./gradlew :app:runKotionSelfCheck   # 或直接 java -cp ... com.qzkt.kotion.v2.SelfCheck
```

## 3. 第 2 步：依赖解析替换 topoSort

```kotlin
// 旧
val ordered = host.topoSort(plugins)     // 私有方法，外部不可见
// 新
val specs = plugins.map { it.toSpec() }   // KotionPlugin -> PluginSpec
val resolution = DependencyResolver.resolve(specs, Kotion.API_VERSION, AstMigrator.SUPPORTED)
val ordered = resolution.order.mapNotNull { byName[it] }
resolution.issues.forEach { log.warn(it.plugin + " " + it.message) }
```

`KotionPlugin.toSpec()` 的映射规则：

| KotionPlugin | PluginSpec |
|---|---|
| `getName()` | `name` |
| `getVersion()` | `version` |
| `getDependsOn()` | `dependencies`（范围 `*`，`optional=false`） |
| `getRequiresApi()` | `requiresApi` |
| `getPriority()` | `priority` |
| — | `astVersion = 1` |

注意：`dependsOn` 只有名字、没有版本，迁移后依赖检查从“名字存在”升级为
“名字存在且版本匹配”，旧插件若声明了不存在的依赖，会从“静默不生效”变成
“明确被跳过并给出原因”。这是预期的行为收紧，上线前建议先跑 `kotion plan` 看影响面。

## 4. 第 3 步：生命周期接入

```kotlin
val host = PluginHostV2(logger = appLogger, apiVersion = Kotion.API_VERSION)
val resolution = host.install(specs)
host.activateAll { handle ->
    val plugin = loader.instantiate(handle.source)   // 既有 DexClassLoader 逻辑
    plugin.setup(apiFor(handle.name))
    handle.resources.add { apiFor(handle.name).unregisterAll() }
}
```

停用时务必调用 `host.deactivate(name)`：它会释放 `handle.resources`、
调用 `eventBus.removeOwner(name)`、把阶段推进到 `UNLOADED`。

## 5. 第 4 步：事件总线接入

既有 5 个常量事件（`ON_APP_CREATE` / `ON_CONFIG_CHANGED` / `ON_PLUGIN_LOADED` /
`ON_TOOL_OPEN` / `ON_TOOL_REGISTERED`）在迁移期内由宿主桥接到 `EventBusV2`：

```kotlin
eventBus.on(Events.ON_TOOL_OPEN, owner = "host", priority = 100) { ctx -> ... }
```

插件侧统一要求传入 `owner`（插件名），否则插件停用后订阅不会被回收。

## 6. 第 5 步：清单升级

外部插件清单（当前是 `ExternalPlugins.Manifest(entries)`）分两步：

1. **包结构**：保留 `entries` 外壳，但每个条目补齐 `astVersion: 2`、
   `api.minVersion`、`provides`/`requires`；
2. **能力声明**：把原先靠约定（“谁先加载谁提供什么”）的能力显式写成
   `provides`/`requires`，依赖解析才能给出确定顺序。

没有 `astVersion` 的旧清单按 v1 处理并自动迁移，无需立刻重打包。

## 7. 第 6 步：CLI 与仓库

1. 把 `python/` 部署到开发机或 CI，`pip install -e python` 后可用 `kotion` 命令；
2. 用 `kotion repo add <repo目录>` 登记仓库，用 `kotion plan` 做 CI 预检；
3. 发布侧用 `tools/make_example_repo.py` 同款流程生成索引并签名。

## 8. 回滚策略

每一步都有独立开关：

| 步骤 | 开关 | 回滚 |
|---|---|---|
| 依赖解析 | `KotionConfig` 里新增 `useV2Resolver`（默认 false） | 改回旧 `topoSort` |
| 生命周期 | `useV2Lifecycle` | 忽略 `PluginHostV2`，继续用旧 `PluginHost.load` |
| 事件总线 | `useV2EventBus` | 退回旧 `EventBus` |
| 清单 AST | `useV2Manifest` | 退回旧 `parseManifest` |

## 9. 验收清单

- [ ] `kotion plan` 输出与宿主实际激活顺序一致
- [ ] 依赖缺失/成环/冲突的插件在设置页显示明确原因，而不是静默消失
- [ ] 停用一个插件后，其事件订阅全部消失（`eventBus.subscriberCount()` 归零）
- [ ] 重复安装同名插件不会导致崩溃
- [ ] 安装中断后不残留半成品目录
- [ ] 仓库索引被篡改后 `kotion repo verify` 返回非 0
- [ ] 制品 sha256 不匹配时安装被拒绝
