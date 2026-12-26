# 插件市场 / 仓库规范

## 1. 现状与目标

APK 当前的“市场”是一次 GitHub Releases 拉取：能拿到安装包地址，但**没有版本语义、
没有完整性校验、没有签名、没有与宿主 API 的兼容筛选**。v2 规范把这些补齐，
并保留“GitHub Releases 只是分发方式”的弹性——仓库可以是 Git 仓库、对象存储或任意 HTTP 目录。

## 2. 仓库布局

```
repository.json                                  仓库元信息与信任锚
index.json                                       插件索引（全部可安装版本）
packages/<name>/<version>/plugin.apk             制品
```

## 3. 制品形态（plugin.apk）

制品是 **zip**，不是「套壳 APK」，根目录放两个文件：

```
classes.dex      插件字节码（宿主用 DexClassLoader 加载）
manifest.json    插件清单，entry.class 指向实现 KotionPlugin 的类
```

宿主装载流程：把制品落盘成 `filesDir/kotion/plugins/<name>.apk`，
再写一份同名 `<name>.json`（`{"entries": [入口类]}`），
外置装载器扫目录时按文件名找清单、按 `entries` 实例化入口类。

清单里的 `entry.class` 与索引里的 `entries` 是同一个信息的两份拷贝：
索引里写了就用索引的，没写就从制品包的 `manifest.json` 读。

**限制**：动态装载器只加载字节码，不加载插件资源。插件界面里若引用了
自己模块的 `R.drawable` / `R.layout`，资源 id 在宿主里查不到，运行时直接崩——
这类插件暂时不能作为外置制品发布（要发布得先补插件资源加载能力）。

## 4. repository.json（信任锚）

```json
{
  "repoVersion": 1,
  "name": "luSJX2022/Tools",
  "owner": "luSJX2022",
  "homepage": "https://example.invalid",
  "updatedAt": "2026-01-01T00:00:00Z",
  "keys": [
    { "id": "k1", "alg": "ed25519", "publicKey": "<base64 32 字节>", "comment": "发布主密钥" }
  ]
}
```

- `keys` 是仓库的**信任根**：索引签名与制品签名都用这里的公钥验证；
- 公钥必须是 32 字节 ed25519 公钥的 base64；
- 宿主本地另有 `kotion/trusted-keys.json`（用户 pin 的密钥）。
  **信任方式决定哪些公钥算数**（见第 9 节）：pinned 模式下只认用户 pin 的密钥，
  仓库自述的密钥一律不认——否则「仓库说自己可信」就等于「谁都能自己发一个仓库」。

## 5. index.json（索引）

```json
{
  "repoVersion": 1,
  "name": "luSJX2022/Tools",
  "owner": "luSJX2022",
  "baseUrl": "https://example.invalid/repo/",
  "updatedAt": "2026-01-01T00:00:00Z",
  "sigAlg": "ed25519",
  "signature": "<base64 签名>",
  "plugins": [
    {
      "name": "hello-kotion",
      "displayName": "Hello Kotion",
      "description": "示例插件",
      "homepage": "https://example.invalid/hello",
      "license": "MIT",
      "tags": ["demo"],
      "versions": [
        {
          "version": "1.0.0",
          "url": "packages/hello-kotion/1.0.0/plugin.apk",
          "sha256": "<64 位十六进制>",
          "size": 123456,
          "api": { "minVersion": 1, "maxVersion": 3 },
          "astVersion": 2,
          "sigAlg": "ed25519",
          "signature": "<base64 签名>",
          "publishedAt": "2026-01-01T00:00:00Z",
          "changelog": "首个版本",
          "dependencies": [{ "name": "core-utils", "version": "^1.0.0" }],
          "provides": [{ "id": "hello.greet", "version": "1.0.0" }]
        }
      ]
    }
  ]
}
```

必填：`repoVersion`、`plugins[].name`、`plugins[].versions[].{version,url,sha256}`。

可选扩展字段：`plugins[].versions[].entries` —— 外置插件入口类全限定名数组。
留空时宿主从制品包内的 `manifest.json` 读 `entry.class`；显式写上则对裸 `.dex` 制品也管用。
该字段同样被条目签名覆盖。

## 6. 签名规范

- 算法：**ed25519**（无状态、签名小、验签快，无额外依赖）。
- 载荷：**规范化 JSON**——键排序、无多余空白、UTF-8、剔除 `signature` 字段自身。
  签名对象 = 去掉 `signature` 后的条目本身。
- 索引级签名：对去掉 `signature` 的整个 `index.json` 做规范化后签名。
- 条目级签名：对去掉 `signature` 的单个版本条目做规范化后签名。

规范化规则必须两端一致，因此规范里直接给出算法本身（排序 + 分隔符 + 编码），
而不是含糊地说“按某种方式序列化”。

```python
def canonical_json(obj) -> bytes:
    return json.dumps(obj, sort_keys=True, separators=(",", ":"),
                      ensure_ascii=False).encode("utf-8")
```

## 7. 完整性校验

- `sha256` 覆盖**制品字节**，任何情况下都必须校验；
- `size` 与实际字节数比对，防止截断；
- 校验顺序：下载完成 → 校验 sha256 与 size → 验签 → 解包；
- 校验失败一律拒绝安装，不做“部分可用”。

## 8. 选版规则

`kotion install hello-kotion` 的选版过程：

1. 过滤：版本范围匹配（用户指定的范围，默认 `*`）、非预发布（默认排除）；
2. 过滤：`api.minVersion <= 宿主 API 版本 <= api.maxVersion`（`maxVersion` 可缺省）；
3. 过滤：`astVersion` 在宿主支持集合内；
4. 排序：按 semver 取最高版本；
5. 若该版本不可用，报错时列出“被排除的原因”，而不是只说“没有可用版本”。

## 9. 信任模型

| 模式 | 行为 | 适用 |
|---|---|---|
| pinned | 只信任用户显式 pin 的公钥（`kotion/trusted-keys.json`），仓库自述的密钥不认 | 高安全要求 |
| TOFU | 首次见到仓库时记住其公钥，之后公钥变化即拒绝 | 常规场景 |
| 开放 | 只校验 sha256，不验签 | 内网/离线镜像 |

三种模式下的“受信任公钥集合”：

- pinned：用户 pin 的公钥；仓库 `repository.json` 里声明的密钥只用来标识签名者，不提供任何信任；
- TOFU：第一次访问时把仓库 `repository.json` 里的公钥记进本地，之后每次都比对，
  **不一致就整个仓库拒绝加载**（不是只拒一条记录）；
- 开放：空集合，宿主跳过签名校验，只校验制品 sha256。

内置示例仓库（随应用打包在 `assets/kotion-repo/`）的信任锚随应用发布，
公钥变了只能靠应用更新，因此在 TOFU 模式下直接视为可信。

签名的价值在于**发布者身份**与**索引完整性**，sha256 的价值在于**传输与存储完整性**，
两者互补，不可互相替代。

## 10. 离线与镜像

- `kotion/cache/` 保存下载过的制品，可用于断网重装；
- 仓库可以是本地目录（`kotion repo add /path/to/repo`），便于内网镜像与测试；
- 离线模式下只使用本地缓存与本地目录仓库。

## 11. 发布流程（发布侧）

```bash
# 1. 准备清单与索引
kotion validate plugin.apk
# 2. 计算摘要
sha256sum plugin.apk
# 3. 写入 index.json 并对版本条目签名
kotion sign ./repo --key-id k1 --seed <base64 私钥种子>
```

私钥只存在于发布侧，宿主只保存公钥；`--seed` 传 base64 的 32 字节种子，
不落盘到仓库目录。

## 12. 校验仓库

```bash
kotion repo verify ./repo
```

输出索引签名是否有效、每个版本条目的签名是否有效，
任一无效则退出码为 1。可直接接进 CI。

## 13. 代码位置

- Python：`python/kotion/repo.py`（索引校验、选版、签名载荷）、`python/kotion/ed25519.py`（纯 Python ed25519）
- Schema：`schema/repository-index-v1.schema.json`、`schema/repository-meta-v1.schema.json`
- 测试：`python/tests/test_repo.py`（含 RFC 8032 官方测试向量）
- 示例仓库：`examples/repo/`
