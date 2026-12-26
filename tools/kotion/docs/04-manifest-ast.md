# AST 版本机制（插件清单抽象语法树）

## 1. 问题

v1 的插件声明有两种形态，但都没有版本概念：

- 代码内插件：实现 `KotionPlugin`，声明面就是几个 getter（`getName` / `getVersion` / `getDependsOn` / `getRequiresApi` / `getPriority`）；
- 外部插件：APK 包里的清单 JSON，结构由打包方自行约定。

宿主无法回答“这份声明我能不能读”，也无法在结构演进时保持兼容：
一旦给清单加字段，旧宿主会怎样？字段语义变了怎么区分？
把“声明”升格为一棵**带版本的语法树（AST）**，这些问题才有确定的答案。

## 2. AST 版本定义

| 版本 | 形态 | 说明 |
|---|---|---|
| **v1** | 代码内声明面 | `name` / `version` / `dependsOn` / `requiresApi` / `priority`。没有 `astVersion` 字段的清单一律按 v1 处理 |
| **v2** | 声明式清单 | 新增能力声明、事件订阅、工具命令声明、权限、配置 schema、宿主 API 上下界、入口类、冲突声明 |

v2 清单结构（完整字段见 `schema/plugin-manifest-v2.schema.json`）：

```json
{
  "astVersion": 2,
  "name": "hello-kotion",
  "displayName": "Hello Kotion",
  "version": "1.0.0",
  "description": "示例插件",
  "author": { "name": "someone" },
  "api": { "minVersion": 1, "maxVersion": 3 },
  "entry": { "class": "com.example.HelloPlugin" },
  "permissions": ["events:subscribe", "config:read"],
  "dependencies": [{ "name": "core-utils", "version": "^1.0.0" }],
  "provides": [{ "id": "hello.greet", "version": "1.0.0" }],
  "requires": [{ "id": "schedule.week.of", "version": ">=1.0.0" }],
  "conflicts": [],
  "priority": 0,
  "events": { "subscribes": ["tool.opened"], "emits": ["hello.greeted"] },
  "tools": [{ "id": "hello.tool", "title": "Hello", "route": "hello" }],
  "commands": [{ "id": "hello.cmd", "title": "Say hi" }],
  "configSchema": { "sections": [{ "key": "general" }] },
  "lifecycle": { "autoActivate": true }
}
```

## 3. 版本协商规则

1. 清单必须声明 `astVersion`（v1 清单可省略，按 1 处理）。
2. 宿主公布自己支持的版本集合与当前版本：
   `AstMigrator.SUPPORTED = [1, 2]`、`AstMigrator.CURRENT = 2`。
3. `astVersion > CURRENT` → 拒绝加载，标记 `SKIPPED_AST_VERSION`，
   诊断信息写明“清单 AST 版本 X 高于宿主支持的 Y”，提示用户升级宿主。
4. `astVersion < CURRENT` → 先沿迁移链升级到 CURRENT，再解析。
5. 迁移过程记录 `migratedFrom`（原始版本）与 `migrationSteps`（迁移轨迹），
   出现在诊断面板与 `PluginInfo.message` 里。

## 4. 迁移链规则

每升一个版本必须提供且只提供一个迁移函数：`vN -> vN+1`。

迁移函数的硬性要求：

- **无损**：迁移后不得丢失原声明的可表达语义；
- **幂等**：同一输入迁移两次结果一致；
- **显式**：不能靠“猜”，缺信息时报 `NO_MIGRATION_PATH` 而不是降级猜测；
- **可审计**：每一步记录步骤名，诊断面板可展示轨迹。

当前实现：

```python
MIGRATIONS = {1: _migrate_v1_to_v2}
```

v1 → v2 的映射规则：

| v1 | v2 |
|---|---|
| `name` / `version` | 原样保留 |
| `dependsOn: ["a"]` | `dependencies: [{name: "a", version: "*"}]` |
| `requiresApi: n` | `api.minVersion = n` |
| `priority` | 原样保留 |
| — | `provides`/`requires`/`conflicts`/`events`/`tools`/`commands`/`permissions`/`configSchema` 置空 |

## 5. 兼容性矩阵

| 变更类型 | 是否升 AST 版本 | 例子 |
|---|---|---|
| 新增可选字段 | 否 | v2 加 `icon` |
| 新增带默认值的字段 | 否 | v2 加 `lifecycle.autoActivate`（默认 true） |
| 字段语义变化 | **是** | `dependencies.version` 从“精确”改成“范围” |
| 字段删除 | **是** | 删掉 `entry.kind` |
| 新增必填字段 | **是** | 新增必填 `publisher` |
| 字段改名 | **是**（或保留旧名并迁移） | `dependsOn` → `dependencies` |

判定标准：**旧清单在新宿主上必须仍然可读且语义等价**；做不到就要升版本。

## 6. 校验规则与错误码

| 错误码 | 触发条件 |
|---|---|
| `INVALID_MANIFEST` | 不是 JSON 对象 |
| `INVALID_JSON` | JSON 解析失败 |
| `MISSING_FIELD` | 缺少必填字段（name / version） |
| `INVALID_NAME` | 插件名非法（只允许小写字母数字与 `._-`） |
| `INVALID_VERSION` | 版本号不是合法 semver |
| `INVALID_AST_VERSION` | `astVersion` 非整数或 < 1 |
| `UNSUPPORTED_AST_VERSION` | 高于宿主支持的最高版本 |
| `NO_MIGRATION_PATH` | 缺少对应迁移实现 |
| `INVALID_VERSION_RANGE` | 依赖/需求里的版本范围非法 |
| `INVALID_CAPABILITY_ID` | 能力 id 不是小写点分形式 |
| `INVALID_EVENT_NAME` | 事件名非法 |
| `DUPLICATE_TOOL` | 工具 id 重复 |
| `INVALID_API_RANGE` | `api.maxVersion < api.minVersion` |

未知字段一律忽略并记为告警（向前兼容）；
未知权限声明记为告警但不拒绝安装。

## 7. AST 即契约

AST 不只是描述，更是宿主与插件之间的**能力契约**：

- `provides` / `requires` 直接喂给依赖解析器，产出绑定关系与激活顺序；
- `api.minVersion` 与宿主 `Kotion.API_VERSION` 比较，决定是否跳过；
- `events.subscribes` / `events.emits` 与事件目录比对；
- `permissions` 决定插件能调用哪些宿主能力。

因此清单一经发布即成为宿主可校验的契约，而不是“文档性说明”。

## 8. 代码位置

- Python：`python/kotion/manifest.py`（`parse_manifest` / `parse_bundle` / `migrate`）
- Kotlin：`kotlin/src/main/kotlin/com/qzkt/kotion/v2/ManifestAst.kt`（`AstMigrator` / `ManifestParser`）
- Schema：`schema/plugin-manifest-v2.schema.json`
- 测试：`python/tests/test_manifest.py`、`kotlin/src/test/kotlin/com/qzkt/kotion/v2/ManifestAstTest.kt`
