# 插件依赖解析

## 1. 从“按名字排序”到“可诊断的依赖图”

v1 的 `topoSort` 只解决了一件事：依赖排在被依赖之前。它没有回答：

- 依赖的**版本**是否兼容？
- 能力型依赖（“我需要一个能把日期转成课表周次的插件”）如何表达？
- 两个插件互斥怎么办？
- 依赖成环怎么办？
- 某个插件为什么没跑起来？

v2 的解析器把这些问题全部变成可枚举、可诊断的规则。

## 2. 版本范围语法

| 写法 | 含义 |
|---|---|
| `1.2.3` | 精确匹配 |
| `>=1.0.0`、`>1.0.0`、`<=1.0.0`、`<1.0.0` | 比较 |
| `>=1.0.0 <2.0.0`、`>=1.0.0,<2.0.0` | AND（空格或逗号） |
| `^1.2.3` | >=1.2.3 且 <2.0.0 |
| `^0.2.3` | >=0.2.3 且 <0.3.0（0.x 走 minor 封顶） |
| `^0.0.3` | >=0.0.3 且 <0.0.4 |
| `~1.2.3` | >=1.2.3 且 <1.3.0 |
| `1.2.x` | >=1.2.0 且 <1.3.0 |
| `*` | 任意 |
| `1.0.0 - 2.0.0` | 连字符区间 |
| `^1.0.0 || ^3.0.0` | OR |

预发布规则遵循 SemVer：只有当范围里出现了**相同主版本号**的预发布版本时，
预发布版本才可能满足该范围（`>=2.0.0-alpha.1 <3.0.0` 接受 `2.0.0-beta.1`，
但 `>=2.0.0 <3.0.0` 不接受任何 2.0.0 预发布）。
默认不安装预发布版本，需显式开启。

实现：`python/kotion/semver.py` 与 `kotlin/src/main/kotlin/com/qzkt/kotion/v2/SemVer.kt`，两者行为一致。

## 3. 依赖模型

清单里有三类依赖声明：

```json
{
  "dependencies": [
    { "name": "core-utils", "version": "^1.2.0" },
    { "name": "theme-dark", "version": "*", "optional": true }
  ],
  "provides":   [ { "id": "schedule.week.of", "version": "1.0.0" } ],
  "requires":   [ { "id": "schedule.week.of", "version": ">=1.0.0" } ],
  "conflicts":  [ { "name": "legacy-clock", "version": "*" } ]
}
```

- **插件依赖**：显式点名另一个插件，带版本范围，`optional` 为真时缺失只告警。
- **能力依赖**：按能力 id 协商提供者，多个提供者时取版本最高者，
  同版本取优先级高者，再同则取名字字典序小者——保证确定性。
- **冲突**：两个插件互斥时，跳过优先级低者；优先级相同则跳过名字字典序较大者。

## 4. 解析算法（6 步）

1. **重名检测**：同名插件保留首个，其余标记 `DUPLICATE_NAME`。
2. **前置过滤**：禁用 → `DISABLED`；`requiresApi` 高于宿主 → `API_VERSION`；
   AST 版本不受支持 → `AST_VERSION`。
3. **依赖校验与级联**：必需依赖缺失 → `MISSING_DEPENDENCY`；
   依赖的依赖也被跳过 → 连带标记 `MISSING_DEPENDENCY`（级联，反复迭代直到稳定）。
4. **冲突检测**：见上，标记 `CONFLICT`。
5. **能力协商**：绑定提供者；缺失且非可选 → `MISSING_CAPABILITY`。
6. **循环检测**：在“插件依赖 + 能力提供者”合成的图上找环，环上插件全部标记 `CYCLE`，
   并给出环路路径；移除环之后**重新执行第 3 步**的级联（挂在环上的插件也会被连带跳过）。
7. **拓扑排序**：Kahn 算法；同批可选节点按 priority 降序、name 升序，
   因此同一组插件在任何设备上得到**同一激活顺序**。

## 5. 跳过原因表

| 原因 | 含义 | 可自动恢复 |
|---|---|---|
| `DISABLED` | 配置里被禁用 | 用户启用即可 |
| `API_VERSION` | 要求更高宿主 API | 升级宿主 |
| `AST_VERSION` | 清单 AST 版本不受支持 | 升级宿主或换插件版本 |
| `MISSING_DEPENDENCY` | 必需依赖缺失或不可用 | 安装依赖 |
| `MISSING_CAPABILITY` | 必需能力没有提供者 | 安装提供者 |
| `CONFLICT` | 与其他插件互斥 | 停用其中之一 |
| `CYCLE` | 依赖成环 | 插件作者修复 |
| `DUPLICATE_NAME` | 同名重复安装 | 卸载重复项 |

诊断信息（`ResolutionIssue`）带 code、plugin、message、detail，
UI 可直接展示，CLI 可用 `--json` 输出给 CI。

## 6. 三处复用同一套语义

同一份规则在三个地方被使用，避免“启动时能跑、安装时却报错”的分裂：

1. 宿主启动：`DependencyResolver.resolve(specs, hostApiVersion, supportedAstVersions)`；
2. CLI 预检：`kotion plan --json` 输出激活顺序、跳过原因、问题清单；
3. 安装前检查：装完立刻跑一次 plan，确认新插件能进入激活顺序。

## 7. 代码位置

- Python：`python/kotion/resolver.py`（含级联、冲突、能力、循环、拓扑）
- Kotlin：`kotlin/src/main/kotlin/com/qzkt/kotion/v2/DependencyResolver.kt`
- golden 向量：`python/tests/golden/resolution_vectors.json` ⇄ `kotlin/src/test/resources/golden/`
- 测试：`python/tests/test_resolver.py`、`kotlin/src/test/kotlin/com/qzkt/kotion/v2/DependencyResolverTest.kt`
