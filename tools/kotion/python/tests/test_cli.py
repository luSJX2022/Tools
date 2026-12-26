import io
import json
import os
import shutil
import tempfile
import unittest
import zipfile
from contextlib import redirect_stdout

from kotion.cli import main

MANIFEST = {
    "astVersion": 2,
    "name": "hello-kotion",
    "displayName": "Hello Kotion",
    "version": "1.0.0",
    "api": {"minVersion": 1},
    "entry": {"class": "com.example.HelloPlugin"},
    "provides": [{"id": "hello.greet", "version": "1.0.0"}],
}


def _make_archive(directory: str, manifest: dict, name: str = "hello-kotion.apk") -> str:
    path = os.path.join(directory, name)
    with zipfile.ZipFile(path, "w") as archive:
        archive.writestr("manifest.json", json.dumps(manifest, ensure_ascii=False))
        archive.writestr("classes.dex", "fake")
    return path


class CliTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.mkdtemp(prefix="kotion-cli-")
        self.root = os.path.join(self.tmp, "home")
        self.work = os.path.join(self.tmp, "work")
        os.makedirs(self.work)

    def tearDown(self):
        shutil.rmtree(self.tmp, ignore_errors=True)

    def run_cli(self, *args):
        buffer = io.StringIO()
        with redirect_stdout(buffer):
            code = main(["--root", self.root, *args])
        text = buffer.getvalue()
        payload = None
        if text.strip():
            payload = json.loads(text)
        return code, payload

    def test_validate_manifest_file(self):
        path = os.path.join(self.work, "manifest.json")
        with open(path, "w", encoding="utf-8") as handle:
            json.dump(MANIFEST, handle)
        code, payload = self.run_cli("validate", path)
        self.assertEqual(code, 0)
        self.assertTrue(payload["ok"])
        self.assertEqual(payload["plugins"][0]["name"], "hello-kotion")

    def test_validate_archive(self):
        archive = _make_archive(self.work, MANIFEST)
        code, payload = self.run_cli("validate", archive)
        self.assertEqual(code, 0)
        self.assertEqual(payload["plugins"][0]["version"], "1.0.0")

    def test_validate_rejects_bad_manifest(self):
        path = os.path.join(self.work, "bad.json")
        with open(path, "w", encoding="utf-8") as handle:
            json.dump({"astVersion": 2, "name": "Bad Name", "version": "1.0.0"}, handle)
        code, payload = self.run_cli("validate", path)
        self.assertEqual(code, 1)
        self.assertEqual(payload["error"]["code"], "INVALID_NAME")

    def test_install_list_and_plan(self):
        archive = _make_archive(self.work, MANIFEST)
        code, payload = self.run_cli("install", archive)
        self.assertEqual(code, 0)
        self.assertEqual(payload["installed"]["name"], "hello-kotion")

        code, payload = self.run_cli("list", "--json")
        self.assertEqual(code, 0)
        self.assertEqual(len(payload), 1)
        self.assertTrue(payload[0]["enabled"])

        code, payload = self.run_cli("plan", "--json")
        self.assertEqual(code, 0)
        self.assertEqual(payload["order"], ["hello-kotion"])

    def test_install_checks_sha256(self):
        archive = _make_archive(self.work, MANIFEST)
        code, payload = self.run_cli("install", archive, "--sha256", "0" * 64)
        self.assertEqual(code, 1)
        self.assertIn("sha256", payload["error"])

    def test_disable_updates_host_config(self):
        archive = _make_archive(self.work, MANIFEST)
        self.run_cli("install", archive)
        code, _ = self.run_cli("disable", "hello-kotion")
        self.assertEqual(code, 0)
        code, payload = self.run_cli("list", "--json")
        self.assertFalse(payload[0]["enabled"])
        code, payload = self.run_cli("plan", "--json")
        self.assertEqual(payload["order"], [])
        self.assertEqual(payload["skipped"]["hello-kotion"], "DISABLED")

    def test_uninstall(self):
        archive = _make_archive(self.work, MANIFEST)
        self.run_cli("install", archive)
        code, payload = self.run_cli("uninstall", "hello-kotion")
        self.assertEqual(code, 0)
        self.assertTrue(payload["ok"])
        code, payload = self.run_cli("list", "--json")
        self.assertEqual(payload, [])


if __name__ == "__main__":
    unittest.main()
