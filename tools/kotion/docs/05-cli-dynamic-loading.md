# CLI 与动态加载

## 1. 定位

CLI 做三件事：**离线预检**、**插件安装与状态管理**、**触发宿主热加载**。
它不参与运行时逻辑——运行时语义由宿主内的 SDK 决定，两侧通过
《插件清单 AST》和《依赖解析》两份规范保持一致。

```
kotion [--root <dir>] <command> [args]
```

默认 `--root` 为 `~/.kotion`，可用环境变量 `KOTION_HOME` 覆盖；
Android 侧指到 App 的 `filesDir`（即既有 `kotion/plugins` 所在目录的父目录）。

## 2. 命令表

| 命令 | 作用 | 关键参数 |
|---|---|---|
| `validate <file>` | 校验清单文件或插件包（zip/apk），输出 AST 摘要 | — |
| `plan` | 对已安装插件做依赖预检：激活顺序、跳过原因、问题清单 | `--api-version`, `--json` |
| `list` | 列出已安装插件及启用状态 | `--json` |
| `info <name>` | 单个插件详情（AST 全量） | — |
| `install <archive>` | 安装插件包 | `--name`, `--sha256` |
| `uninstall <name>` | 卸载插件 | — |
| `enable/disable <name>` | 切换启用状态（写宿主配置） | — |
| `repo add/list/verify` | 登记本地仓库、列出、校验索引与制品签名 | `--json` |
| `search <keyword>` | 在仓库索引中检索 | `--repo` |
| `sign` | 用发布者私钥给仓库索引签名（发布侧） | `--key-id`, `--seed` |

退出码：`0` 成功、`1` 校验/安装失败、`2` 参数错误。

## 3. 目录布局

```
<root>/kotion/plugins/<name>/...    已安装插件（App 的 ExternalPlugins.DIR）
<root>/kotion/plugins.json          宿主配置 {disabled, sections}（与 App 共用）
<root>/kotion/state.json            CLI 状态 {installed, repos}
<root>/kotion/trusted-keys.json     信任锚（公钥）
<root>/kotion/cache/                下载缓存
```

`plugins.json` 与 App 共用，写入时**保留未知字段**，只修改 `disabled`，
避免 CLI 与 App 互相覆盖配置。

## 4. 安装是事务

```python
staging = tempfile.mkdtemp(prefix=".staging-", dir=plugins_dir)
archive.extractall(staging)
os.rename(staging, plugins_dir / name)      # 同分区原子改名
```

流程：**校验 sha256 → 解包到临时目录 → 原子改名 → 写 state.json**。
任何一步失败都不留半成品目录；已存在的同名插件会先备份再替换，失败可回滚。

## 5. 动态加载链路

宿主侧新增重载入口，三种触发方式共用同一条链路：

```kotlin
val loader = DynamicLoader(File(filesDir, "kotion/plugins"))
val diff = loader.diff(currentVersions)     // added / removed / changed
for (name in diff.removed) host.deactivate(name)
for (name in diff.added + diff.changed) {
    host.install(specs)
    host.activateAll { handle -> setupPlugin(handle) }
}
```

触发方式：

1. **CLI 推装**：`kotion install` 写入插件目录后，通过 App 注册的广播
   `com.qzkt.timetable.plugin.RELOAD` 通知宿主（adb / `am broadcast` 可直接触发）；
2. **文件监听**：宿主用 `FileObserver` 监听插件目录，变化后延时去抖再重载
   （避免安装过程中的多次中间态触发）；
3. **手动刷新**：设置页“重新加载插件”按钮。

重载语义：

| 差异 | 动作 |
|---|---|
| added | 安装 → 解析 → 激活 |
| changed（版本变化） | 先停用旧实例，再安装新版本并激活 |
| removed | 停用并卸载，释放资源与订阅 |

重载只影响受影响的插件，其余插件保持运行；重载失败时保留旧实例，
把错误写进诊断面板。

## 6. 预检先于安装

`kotion plan` 在安装前后都可执行：

```bash
kotion plan --json
```

```json
{
  "order": ["core-utils", "hello-kotion"],
  "skipped": { "old-clock": "CONFLICT" },
  "skipDetail": { "old-clock": "与 hello-kotion 冲突" },
  "issues": [
    { "code": "CONFLICT", "level": "error", "plugin": "old-clock",
      "message": "与 hello-kotion 存在互斥声明，已跳过优先级较低者",
      "detail": { "other": "hello-kotion" } }
  ]
}
```

CI 里可以直接用 `kotion plan` 的退出码判断“插件集是否健康”，
比等到 App 启动失败再排查快一个数量级。

## 7. 安全边界

- CLI 只操作 `<root>` 下的目录，不触碰其他路径；
- 安装包先校验 sha256（仓库索引提供），再解包；
- 解包前检查条目路径，禁止 `..` 穿越与绝对路径条目；
- CLI 不执行插件代码，代码加载只发生在宿主进程内；
- 仓库签名与信任锚见《插件仓库规范》。

## 8. 代码位置

- CLI：`python/kotion/cli.py`（子命令 + JSON 输出）
- 存储与事务安装：`python/kotion/store.py`
- 动态扫描与差异：`kotlin/src/main/kotlin/com/qzkt/kotion/v2/DynamicLoader.kt`
- 宿主重载编排：`kotlin/src/main/kotlin/com/qzkt/kotion/v2/PluginHostV2.kt`
- 测试：`python/tests/test_cli.py`
