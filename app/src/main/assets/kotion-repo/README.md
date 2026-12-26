# Kotion 插件市场

Kotion 插件体系 v2 的插件市场仓库。App 内「设置 → 插件 → 插件市场」默认从这里拉取插件索引与制品。

- 仓库地址：https://gitee.com/luSJX/kotion-repo
- raw 基址：https://gitee.com/luSJX/kotion-repo/raw/master/

## 目录结构

```
repository.json                          信任锚：仓库元信息 + ed25519 公钥
index.json                               插件索引（索引级 + 条目级签名）
packages/<name>/<version>/plugin.apk     插件制品（zip：classes.dex + manifest.json）
```

## 本仓库提供的插件

| 插件 | 版本 | 说明 |
| --- | --- | --- |
| 倒数日 | 1.0.0 | 纪念日、生日、出行的天数倒数，支持每年重复。 |
| 密钥守护 | 1.0.0 | TOTP 动态口令与 WireGuard 密钥校验，敏感信息只留在本地。 |
| 四级词库 | 1.0.0 | 本地四级词库练习与 AI 解析，出网走框架出口。 |
| 易校园 | 1.0.0 | 校园服务与电费查询，签名接口出网。 |
| 图书 | 1.0.0 | 本地书架、在线书源与阅读器。 |
| 快递信息 | 1.0.0 | 取件码、身份码与包裹进度，拼多多取快递。 |
| 教务 | 1.0.0 | 教务系统接入：课表、成绩、考试安排与选课。 |

## 索引与制品

- `index.json` 列出全部可安装插件与版本，每个版本条目带 `size`、`sha256` 与 ed25519 签名。
- 宿主校验顺序：下载 → 比对 size 与 sha256 → 验签 → 落盘安装；任一步失败即拒绝安装。
- 制品是 zip，根目录放 `classes.dex`（插件字节码）与 `manifest.json`（清单，
  `entry.class` 指向实现 `com.qzkt.kotion.KotionPlugin` 的类）。
- 可选扩展字段 `versions[].entries`：外置插件入口类全限定名；留空时宿主从制品包内的
  `manifest.json` 读 `entry.class`。

## 信任模型

| 模式 | 行为 |
| --- | --- |
| pinned | 只信任用户手动 pin 的公钥，仓库自述的密钥一律不认 |
| TOFU（默认） | 首次访问记住仓库公钥，之后公钥变化即拒绝整个仓库 |
| 开放 | 只校验 sha256，不验签（内网镜像 / 离线场景） |

远程仓库不可达时会先显示上次拉取成功的本地索引缓存（断网也能列出云端插件与版本，装插件仍需联网），没有缓存才回落到随 App 内置的示例仓库，两种情况市场页都会提示；公钥变化、签名无效属于信任失败，直接报错，不回落也不用缓存。

## 发布新插件

发布脚本位于 App 仓库的 `tools/kotion/tools/publish_gitee.py`，令牌只从环境变量 `GITEE_TOKEN` 读取，不进命令行、不落盘。

```bash
export GITEE_TOKEN=<Gitee 私人令牌>
python tools/kotion/tools/publish_gitee.py --owner luSJX --repo kotion-repo --source tools/kotion/examples/market-repo
```

制品本身由 `tools/kotion/tools/build_plugin_artifacts.py` 从插件模块的 AAR 打出来，
索引与签名由 `tools/kotion/tools/make_market_repo.py` 生成。

## 校验仓库

```bash
cd tools/kotion
python -c "import sys; sys.path.insert(0,'python'); from kotion.cli import main; sys.argv=['kotion','repo','verify','examples/market-repo']; main()"
```

> 签名密钥为测试用固定种子派生（`sha256("kotion-demo-seed")`），仅用于演示与自测，**不要用于真实发布**。
> 教务以插件（`jw`）形式发布：宿主不再内置教务页签，用户从市场装上「教务」插件后，
> 工具页才会出现对应入口。影视仍是 App 自身的一级功能，没有单独的插件条目。
