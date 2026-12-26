# Kotion 插件体系 v2

面向 `com.qzkt.timetable` 应用插件体系（SDK 包 `com.qzkt.kotion`）的六项增强：
完整生命周期、事件总线、依赖解析、清单 AST 版本机制、CLI 动态加载、插件市场/仓库规范。

交付形态：**设计规范 + Kotlin 运行时参考实现 + JSON Schema + Python 可执行核心与 CLI + 测试**。
基线取自 APK 反编译（`com.qzkt.kotion` 现有 API 见 `docs/00-baseline.md`）。

## 需求 → 交付物

| # | 需求 | 规范 | 可运行实现 |
|---|---|---|---|
| 1 | 完整插件生命周期 | `docs/01-lifecycle.md` | `kotlin/.../PluginLifecycle.kt`、`PluginHostV2.kt` |
| 2 | 事件总线 | `docs/02-event-bus.md` | `kotlin/.../EventBusV2.kt` |
| 3 | 插件依赖解析 | `docs/03-dependency-resolution.md` | `python/kotion/{semver,resolver}.py`、`kotlin/.../DependencyResolver.kt` |
| 4 | AST 版本机制 | `docs/04-manifest-ast.md` | `python/kotion/manifest.py`、`kotlin/.../ManifestAst.kt`、`schema/plugin-manifest-v2.schema.json` |
| 5 | CLI 动态加载 | `docs/05-cli-dynamic-loading.md` | `python/kotion/{cli,store}.py`、`kotlin/.../DynamicLoader.kt` |
| 6 | 插件市场/仓库规范 | `docs/06-repository-spec.md` | `python/kotion/{repo,ed25519}.py`、`schema/repository-*.json` |

附加：`docs/00-baseline.md`（现状基线与差距映射）、`docs/07-migration-guide.md`（分步灰度落地）。

## 目录

```
kotion-plugin-sdk-v2/
├── docs/            8 篇设计规范
├── schema/          插件清单 v2、仓库索引 v1、仓库元信息 v1 的 JSON Schema
├── kotlin/
│   ├── src/main/kotlin/com/qzkt/kotion/v2/   运行时 SDK v2（可直接拷进 App 模块）
│   └── src/test/kotlin/                        JUnit4 测试 + golden 向量
├── python/
│   ├── kotion/      可移植核心：semver / resolver / manifest AST / repo / ed25519 / store / cli
│   └── tests/       73 项单元测试 + golden 向量
├── examples/        示例清单、可安装插件包、已签名示例仓库
└── tools/           dexdump.py（APK 取证脚本）、make_example_repo.py、verify.sh
```

## 快速开始

```bash
# 1. 跑通全部可执行校验（单测 + CLI 端到端 + 仓库验签）
bash tools/verify.sh

# 2. 单独使用 CLI
cd python
python3 -m kotion.cli validate ../examples/plugins/hello-kotion/manifest.json
python3 -m kotion.cli plan --json          # 依赖预检（CI 可用退出码）
python3 -m kotion.cli repo verify ../examples/repo

# 3. 接入 App
#    把 kotlin/src/main/kotlin/com/qzkt/kotion/v2/ 拷进 App 的 com.qzkt.kotion 模块
#    既有 com.qzkt.kotion 类无需改动；先跑 SelfCheck 再灰度
```

## 设计要点

- **生命周期**：12 阶段状态机 + 显式迁移表，非法迁移直接抛错；插件注册的资源登记在
  `PluginHandle.resources`，停用时逆序回收，避免幽灵订阅与残留工具。
- **事件总线**：owner 维度订阅（停用自动摘除）、通配（`*` 一段、`**` 多段）、
  优先级、异常隔离、异步投递、sticky 回放。
- **依赖解析**：semver 范围 + 插件依赖 + 能力协商 + 冲突 + 循环检测 + 级联跳过，
  同层按 priority/name 排序，**跨设备顺序确定**；9 种跳过原因全部可诊断。
- **AST 版本**：清单 AST 带版本号，宿主按支持集合协商，旧版本沿迁移链升级，
  迁移轨迹（`migratedFrom` / `migrationSteps`）可观测；未知字段向前兼容。
- **CLI 动态加载**：安装是事务（临时目录 + 原子改名），`plan` 在安装前后做同一套预检，
  宿主侧按 added/changed/removed 做增量热加载。
- **仓库规范**：`repository.json`（信任锚）+ `index.json`（索引），
  规范化 JSON + ed25519 签名的两级签名，sha256 强制校验，版本选择受宿主 API 与 AST 版本约束。

## 验证状态

| 部分 | 状态 | 说明 |
|---|---|---|
| Python 核心与 CLI | **已验证** | `bash tools/verify.sh`：73 项单元测试 + 端到端安装/预检 + 仓库验签全部通过 |
| 示例仓库 | **已验证** | 索引级与条目级 ed25519 签名经 `kotion repo verify` 校验通过（纯 Python ed25519，RFC 8032 官方向量测试） |
| JSON Schema | **已生成** | 三份 schema 与实现字段一一对应；未用 JSON Schema 校验器跑过（沙箱无该库） |
| Kotlin 参考实现 | **未编译** | 沙箱内无 JDK/Kotlin 编译器，**未能编译与运行**；已提供 `SelfCheck`（免 JUnit 自检）与 5 个 JUnit4 测试文件，并按 Python 侧同一份 golden 向量编写 |

> Kotlin 部分属“可直接落地的参考实现”，合入 App 工程后请先执行
> `SelfCheck`（`java -cp ... com.qzkt.kotion.v2.SelfCheck`）与
> `./gradlew :app:testDebugUnitTest`，再接入 `PluginHostV2`。

## 与现有 APK 的关系

- 现有 `com.qzkt.kotion` 的类（`PluginHost` / `KotionPlugin` / `PluginAPI` / `EventBus` /
  `PluginState` / `PluginArtifact` / `ToolDescriptor` 等）**保持不变**；
  v2 以新包 `com.qzkt.kotion.v2` 并入，`PluginState` 与新状态机之间有桥接映射
  （见 `docs/01-lifecycle.md` 第 7 节）。
- 外部插件仍以 `.apk` 包 + `DexClassLoader` 加载；
  清单从隐式结构升级为带 `astVersion` 的声明式清单，旧清单自动迁移。
- 现有目录 `kotion/plugins`、`kotion/plugins.json` 沿用，
  CLI 与 App 共用同一份配置，写入时保留未知字段。

## 已知限制

1. Kotlin 实现未在本环境编译验证（原因见上表）。
2. 仓库索引的“按标签/全文检索”仅做了关键字匹配，未做倒排索引。
3. 动态加载的重载触发以广播与文件监听为例，App 侧需自行注册接收器。
4. AST 迁移链目前只实现了 v1 → v2；后续版本需按《AST 版本机制》的规则追加迁移函数。
