# 插件生命周期

## 1. 设计目标

v1 只有 `PluginState` 四个状态，无法表达“已安装但未加载”“挂起”“卸载”，也无法阻止非法迁移。
v2 引入显式状态机 + 阶段迁移表 + 资源回收账本，让“插件当前处于什么状态、为什么停在那里、谁负责清理”三件事都可回答。

## 2. 阶段定义

| 阶段 | 含义 | 进入条件 | 退出到 |
|---|---|---|---|
| `DISCOVERED` | 发现插件（目录扫描 / 清单出现） | — | VALIDATED / FAILED / SKIPPED |
| `VALIDATED` | 清单与 AST 校验通过、签名与完整性校验通过 | 清单可解析且 AST 版本受支持 | RESOLVED / FAILED / SKIPPED |
| `RESOLVED` | 依赖与能力解析通过，进入激活顺序 | 依赖解析器判定可激活 | INSTALLED / FAILED / SKIPPED |
| `INSTALLED` | 制品已落盘（外部插件） | 制品校验通过 | LOADED / FAILED / UNINSTALLED |
| `LOADED` | 代码已加载、实例化完成 | `setup` 前的准备完成 | ACTIVE / DEACTIVATING / FAILED |
| `ACTIVE` | 已激活：`setup(api)` 执行完毕，能力可用 | 注册工具/命令/lint/订阅成功 | SUSPENDED / DEACTIVATING / FAILED |
| `SUSPENDED` | 挂起：资源已释放，实例保留，可恢复 | 用户禁用 / 依赖被临时摘除 | ACTIVE / DEACTIVATING / FAILED |
| `DEACTIVATING` | 正在停用，回收资源中 | 主动停用 | UNLOADED / FAILED |
| `UNLOADED` | 已卸载：资源清空，可再次加载 | 资源回收完毕 | ACTIVE / INSTALLED / UNINSTALLED |
| `UNINSTALLED` | 已卸载安装，终态 | 用户卸载 | — |
| `FAILED` | 失败，可回到 DISCOVERED 重试 | 任一阶段抛出 | DISCOVERED |
| `SKIPPED` | 被跳过（禁用/版本/依赖/冲突/循环），可重试 | 解析器判定 | DISCOVERED |

## 3. 阶段迁移表

允许的迁移集中定义在 `LifecycleController.allowed`，非法迁移抛 `IllegalPhaseTransitionException`，
而不是静默忽略——半初始化状态的插件继续提供服务比直接失败更危险。

```kotlin
DISCOVERED  -> VALIDATED, FAILED, SKIPPED
VALIDATED   -> RESOLVED, FAILED, SKIPPED
RESOLVED    -> INSTALLED, FAILED, SKIPPED
INSTALLED   -> LOADED, FAILED, UNINSTALLED
LOADED      -> ACTIVE, FAILED, DEACTIVATING
ACTIVE      -> SUSPENDED, DEACTIVATING, FAILED
SUSPENDED   -> ACTIVE, DEACTIVATING, FAILED
DEACTIVATING-> UNLOADED, FAILED
UNLOADED    -> ACTIVE, INSTALLED, UNINSTALLED
UNINSTALLED -> (终态)
FAILED      -> DISCOVERED
SKIPPED     -> DISCOVERED
```

## 4. 钩子

```kotlin
interface PluginLifecycleHooks {
    fun onInstall(handle: PluginHandle) {}
    fun onActivate(handle: PluginHandle) {}
    fun onDeactivate(handle: PluginHandle) {}
    fun onUnload(handle: PluginHandle) {}
}
```

- `onInstall`：制品落盘并通过完整性校验后触发，适合做一次性初始化（建表、下载词表）。
- `onActivate`：`setup(api)` 之前触发，插件此时可以注册工具与订阅。
- `onDeactivate`：停止服务、取消定时任务，但**不**释放已注册的资源（由宿主统一回收）。
- `onUnload`：实例即将丢弃，可做最后的持久化。

## 5. 资源回收账本

插件在 `setup()` 里注册的每一样东西（工具、命令、lint 规则、事件订阅）都必须登记到句柄的
`resources` 里，宿主在停用时按**注册逆序**执行，保证依赖倒序释放：

```kotlin
handle.resources.add { host.unregisterTool(toolId) }
handle.resources.add { host.unregisterCommand(commandId) }
handle.resources.add { eventBus.removeOwner(pluginName) }
```

事件订阅有 owner 维度，宿主停用插件时统一调用 `eventBus.removeOwner(name)`，
不需要插件自己解绑——这是“忘记解绑导致幽灵订阅”这一类问题的根治办法。

## 6. 失败与跳过语义

- **失败（FAILED）**：插件自身出错（`setup` 抛异常、资源初始化失败）。其余插件继续运行。
  失败信息记录在 `PluginHandle.failure` 与 `message` 中，UI 直接展示。
- **跳过（SKIPPED）**：不是插件的问题，是环境问题（禁用、宿主版本过低、依赖缺失、冲突、成环）。
  跳过原因用 `SkipReason` 枚举表达，共 9 种，见《依赖解析》一文。

两者都必须出现在诊断面板里，且能区分“可重试”与“需人工介入”。

## 7. 与既有 PluginState 的桥接

既有 `PluginState` 只有 4 态，不能直接删除（外部依赖它做 UI 着色）。桥接规则：

| v2 阶段 | 映射到 v1 `PluginState` |
|---|---|
| ACTIVE / LOADED | `LOADED` |
| FAILED | `FAILED` |
| SKIPPED（因禁用） | `SKIPPED_DISABLED` |
| SKIPPED（因宿主 API 版本） | `SKIPPED_API_VERSION` |
| SKIPPED（依赖/冲突/循环/重名） | `FAILED`（v1 无对应态，取最接近语义） |
| DISCOVERED / VALIDATED / RESOLVED / INSTALLED / SUSPENDED / DEACTIVATING / UNLOADED / UNINSTALLED | `LOADED`（过程态对用户无意义） |

## 8. 代码位置

- 状态机：`kotlin/src/main/kotlin/com/qzkt/kotion/v2/PluginLifecycle.kt`
- 宿主编排：`kotlin/src/main/kotlin/com/qzkt/kotion/v2/PluginHostV2.kt`
- 单元测试：`kotlin/src/test/kotlin/com/qzkt/kotion/v2/PluginLifecycleTest.kt`
- 自检：`kotlin/src/main/kotlin/com/qzkt/kotion/v2/SelfCheck.kt`（`checkLifecycle()`）
