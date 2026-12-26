# 事件总线

## 1. 既有能力与增强点

v1 的 `EventBus` 只有三件事：`on`、`emit`、`removeOwner`。插件之间要互通时立刻会碰到四个问题：

1. 事件名是裸字符串，`tool.opened` 和 `tools.opened` 拼错无人察觉；
2. 没有通配，订阅“所有工具事件”只能逐个注册；
3. 一个订阅者抛异常会中断整条投递链；
4. 订阅与插件生命周期没有绑定关系，插件停用后订阅残留。

v2 在保持 `on/emit/removeOwner` 形状不变的前提下补齐这四点。

## 2. 事件命名规范

`{域}.{对象}.{动作}`，全小写、点分层级：

| 事件 | 含义 | 触发方 |
|---|---|---|
| `app.create` | 应用启动完成 | 宿主 |
| `app.config.changed` | 配置变更（sticky） | 宿主 |
| `plugin.loaded` | 插件加载完成 | 宿主 |
| `plugin.activated` / `plugin.deactivated` | 插件激活/停用 | 宿主 |
| `tool.opened` / `tool.registered` | 工具打开/注册 | 宿主 |
| `command.executed` | 命令执行完成 | 宿主 |
| `schedule.tick` | 课表时钟推进 | 宿主 |

规则：

- 插件自定义事件必须带插件名前缀（`book.chapter.read`），避免跨插件命名冲突；
- 事件名只允许小写字母、数字、`-.` 三类字符；
- 订阅方不得假定发送顺序（除宿主保证的同源顺序）。

## 3. 订阅与投递

```kotlin
val bus = EventBusV2(logger, executor)   // executor 为空时同步投递

bus.on("tool.opened", owner = "book", priority = 10) { ctx ->
    logger.i("工具被打开: " + ctx.data["toolId"])
}

val result = bus.emit("tool.opened", source = "host", data = mapOf("toolId" to id))
// result.delivered / result.failed
```

- `owner` 是插件名，宿主在停用插件时统一调用 `removeOwner(owner)` 回收订阅；
- `priority` 越大越先收到，默认 0；同优先级按注册顺序，保证确定性；
- `emit` 返回投递结果：成功数、失败数，便于诊断“事件没人接”还是“接收方炸了”。

## 4. 通配订阅

| 模式 | 匹配 | 不匹配 |
|---|---|---|
| `a.b.c` | `a.b.c` | `a.b`、`a.b.c.d` |
| `a.*` | `a.b` | `a.b.c`、`a` |
| `a.**` | `a.b`、`a.b.c`、`a.b.c.d` | `a`、`b.c` |

规则：`*` 匹配且仅匹配一段；`**` 匹配剩余所有段且只能出现在最后一段。
判定实现见 `EventBusV2.Companion.matches`，Python 侧未实现通配（CLI 只做静态检查），
两侧共用同一份匹配规则的说明，Kotlin 侧有 `EventBusV2Test` 覆盖。

## 5. 异常隔离

一个订阅者抛异常不会影响其他订阅者：异常被捕获、计入 `EmitResult.failed`、
写入 `PluginLogger`，投递继续。宿主自己的订阅者（工具打开埋点等）不会因为第三方插件崩溃而丢失。

## 6. 异步投递

传入 `Executor`（Android 上用主线程 `Executor` 或工作线程池）后 `emit` 变为异步：
投递在 executor 上执行，`emit` 立即返回 `EmitResult(0,0,0)`。
需要“投递完成后再继续”的场景（例如插件要等另一个插件处理完事件）请用同步模式（executor 为空）。

Android 侧建议：
- UI 相关事件（`tool.opened`）走主线程 executor；
- 数据处理事件（`command.executed`）走 IO 线程池；
- 不要在事件回调里做长耗时任务，否则会阻塞同源事件的其他订阅者。

## 7. sticky 事件

`emitSticky` 会记住最后一次值；之后注册并带 `replay = true` 的订阅者会立即收到历史值。
适用于“订阅者可能晚于事件发生”的场景，例如配置变更、当前课表快照。

## 8. 事件目录

宿主维护一张事件目录（事件名 → 描述、是否 sticky、载荷字段），
插件清单里声明的 `events.subscribes` 会在安装时被校验：
订阅宿主未定义的事件前缀会给出告警，订阅不存在的具体事件名则拒绝安装。

## 9. 代码位置

- 实现：`kotlin/src/main/kotlin/com/qzkt/kotion/v2/EventBusV2.kt`
- 测试：`kotlin/src/test/kotlin/com/qzkt/kotion/v2/EventBusV2Test.kt`
- 既有 `com.qzkt.kotion.EventBus` 保留，v2 宿主通过 `EventBusV2` 承载新语义；
  迁移期内两个总线可并存，由宿主桥接既有 5 个常量事件。
