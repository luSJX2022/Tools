# Kotion 插件市场

Kotion 插件体系 v2 的插件市场仓库。App 内「设置 → 插件 → 插件市场」默认从本仓库拉取插件索引与制品。

- 仓库地址：https://gitee.com/luSJX/kotion-repo
- raw 基址：https://gitee.com/luSJX/kotion-repo/raw/master/

## 目录结构

```
repository.json                          信任锚：仓库元信息 + ed25519 公钥
index.json                               插件索引（索引级 + 条目级签名）
packages/<name>/<version>/plugin.apk     插件制品
```

## 索引与制品

- `index.json` 列出全部可安装插件与版本，每个版本条目带 `size`、`sha256` 与 ed25519 签名。
- 宿主校验顺序：下载 → 比对 size 与 sha256 → 验签 → 落盘安装；任一步失败即拒绝安装，不做「部分可用」。
- 可选扩展字段 `versions[].entries`：外置插件入口类全限定名；留空时宿主从制品包内 `manifest.json` 的 `entry.class` 读。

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
python tools/kotion/tools/publish_gitee.py --repo luSJX/kotion-repo --dir tools/kotion/examples/repo
```

## 校验仓库

```bash
cd tools/kotion
python -c "import sys; sys.path.insert(0,'python'); from kotion.cli import main; sys.argv=['kotion','repo','verify','examples/repo']; main()"
```

> 签名密钥为测试用固定种子派生（`sha256("kotion-demo-seed")`），仅用于演示「拉取 → 验签 → 校验摘要 → 落盘」链路，**不要用于真实发布**。
