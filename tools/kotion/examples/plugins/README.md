# 示例清单

| 目录 | 说明 |
|---|---|
| `hello-kotion/` | AST v2 完整示例：能力依赖 + 事件订阅 + 工具命令 + 配置 schema |
| `legacy-v1/` | AST v1 旧形态（无 `astVersion`），验证迁移链 |

打包成插件包时把 `manifest.json` 放在包根目录即可，CLI 与宿主都按
`manifest.json` → `plugin.json` → `kotion.json` 的顺序查找。

```bash
# 校验
python3 -m kotion.cli validate examples/plugins/hello-kotion/manifest.json

# 迁移轨迹（v1 -> v2）
python3 -m kotion.cli validate examples/plugins/legacy-v1/manifest.json
```
