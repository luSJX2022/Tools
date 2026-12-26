"""市场仓库的回归测试。

市场仓库里放的是真实插件制品（classes.dex + manifest.json），
比示例仓库多一层校验：制品得是合法 zip、dex 头要对、
清单里的入口类得真的出现在 dex 里——不然宿主装上去只会显示「加载失败」。
"""

import hashlib
import json
import os
import unittest
import zipfile

from kotion.repo import (
    validate_index,
    validate_meta,
    verify_index_signature,
    verify_release_signature,
)

REPO_DIR = os.path.abspath(
    os.path.join(os.path.dirname(__file__), "..", "..", "examples", "market-repo")
)


def load(name):
    with open(os.path.join(REPO_DIR, name), "r", encoding="utf-8") as handle:
        return json.load(handle)


@unittest.skipUnless(os.path.isdir(REPO_DIR), "市场仓库尚未生成（先跑 make_market_repo.py）")
class MarketRepoTest(unittest.TestCase):

    @classmethod
    def setUpClass(cls):
        cls.meta = load("repository.json")
        cls.index = load("index.json")
        cls.key = cls.meta["keys"][0]["publicKey"]

    def test_信任锚与索引都合法(self):
        validate_meta(self.meta)
        validate_index(self.index)
        self.assertTrue(verify_index_signature(self.index, self.key))

    def test_每个版本条目的签名有效(self):
        for plugin in self.index["plugins"]:
            for release in plugin["versions"]:
                self.assertTrue(
                    verify_release_signature(release, self.key),
                    "%s@%s 签名应有效" % (plugin["name"], release["version"]),
                )

    def test_制品摘要与体积和索引一致(self):
        for plugin in self.index["plugins"]:
            for release in plugin["versions"]:
                path = os.path.join(REPO_DIR, release["url"].replace("/", os.sep))
                self.assertTrue(os.path.isfile(path), path)
                with open(path, "rb") as handle:
                    data = handle.read()
                self.assertEqual(release["sha256"], hashlib.sha256(data).hexdigest())
                self.assertEqual(release["size"], len(data))

    def test_制品结构与入口类对得上(self):
        for plugin in self.index["plugins"]:
            for release in plugin["versions"]:
                path = os.path.join(REPO_DIR, release["url"].replace("/", os.sep))
                with zipfile.ZipFile(path) as archive:
                    names = archive.namelist()
                    self.assertIn("classes.dex", names)
                    self.assertIn("manifest.json", names)
                    dex = archive.read("classes.dex")
                    manifest = json.loads(archive.read("manifest.json").decode("utf-8"))
                self.assertTrue(dex.startswith(b"dex\n"), "dex 头不对")
                entry_class = manifest["entry"]["class"]
                self.assertEqual(release["entries"], [entry_class])
                # dex 里存的是类型描述符 L<类名>;
                descriptor = ("L" + entry_class.replace(".", "/") + ";").encode("utf-8")
                self.assertIn(descriptor, dex, "入口类没出现在 dex 里")

    def test_清单字段符合宿主约束(self):
        for plugin in self.index["plugins"]:
            for release in plugin["versions"]:
                path = os.path.join(REPO_DIR, release["url"].replace("/", os.sep))
                with zipfile.ZipFile(path) as archive:
                    manifest = json.loads(archive.read("manifest.json").decode("utf-8"))
                self.assertEqual(manifest["astVersion"], release["astVersion"])
                self.assertEqual(manifest["api"], release["api"])
                self.assertEqual(manifest["version"], release["version"])


if __name__ == "__main__":
    unittest.main()
