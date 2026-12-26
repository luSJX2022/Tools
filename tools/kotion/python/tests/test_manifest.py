import unittest

from kotion.manifest import (
    AST_VERSION_CURRENT,
    ManifestError,
    migrate,
    parse_bundle,
    parse_manifest,
)

V2 = {
    "astVersion": 2,
    "name": "hello-kotion",
    "displayName": "Hello Kotion",
    "version": "1.2.0",
    "description": "示例插件",
    "author": {"name": "someone"},
    "api": {"minVersion": 1, "maxVersion": 3},
    "entry": {"class": "com.example.HelloPlugin"},
    "permissions": ["events:subscribe", "config:read"],
    "dependencies": [{"name": "core", "version": "^1.0.0"}],
    "provides": [{"id": "hello.greet", "version": "1.0.0"}],
    "requires": [{"id": "core.util", "version": ">=1.0.0"}],
    "conflicts": [{"name": "other", "version": "*"}],
    "priority": 5,
    "events": {"subscribes": ["tool.opened"], "emits": ["hello.greeted"]},
    "tools": [{"id": "hello.tool", "title": "Hello", "route": "hello"}],
    "commands": [{"id": "hello.cmd", "title": "Say hi"}],
    "configSchema": {"sections": [{"key": "general"}]},
    "lifecycle": {"autoActivate": True},
}


class MigrationTest(unittest.TestCase):
    def test_legacy_without_ast_version_is_v1(self):
        doc = {
            "name": "legacy",
            "version": "0.1.0",
            "dependsOn": ["core"],
            "requiresApi": 1,
            "priority": 2,
        }
        migrated, steps = migrate(doc)
        self.assertEqual(migrated["astVersion"], AST_VERSION_CURRENT)
        self.assertEqual(steps, ["v1->v2"])
        self.assertEqual(migrated["dependencies"][0]["name"], "core")
        self.assertEqual(migrated["dependencies"][0]["version"], "*")
        self.assertEqual(migrated["api"]["minVersion"], 1)

    def test_future_version_rejected(self):
        with self.assertRaises(ManifestError) as ctx:
            migrate({"astVersion": 99, "name": "x", "version": "1.0.0"})
        self.assertEqual(ctx.exception.code, "UNSUPPORTED_AST_VERSION")

    def test_legacy_manifest_parses_to_ast(self):
        ast = parse_manifest(
            {"name": "legacy", "version": "0.1.0", "dependsOn": ["core"], "requiresApi": 1}
        )
        self.assertEqual(ast.ast_version, 2)
        self.assertEqual(ast.name, "legacy")
        self.assertEqual(ast.api_min, 1)
        self.assertEqual(ast.dependencies[0].name, "core")
        self.assertEqual(ast.migration_steps, ["v1->v2"])


class ParseTest(unittest.TestCase):
    def test_parse_v2(self):
        ast = parse_manifest(V2)
        self.assertEqual(ast.name, "hello-kotion")
        self.assertEqual(ast.version, "1.2.0")
        self.assertEqual(ast.api_min, 1)
        self.assertEqual(ast.api_max, 3)
        self.assertEqual(ast.priority, 5)
        self.assertEqual(ast.provides[0].id, "hello.greet")
        self.assertEqual(ast.requires[0].id, "core.util")
        self.assertEqual(ast.subscribe_events, ["tool.opened"])
        self.assertTrue(ast.auto_activate)

    def test_spec_conversion(self):
        ast = parse_manifest(V2)
        plugin_spec = ast.to_spec()
        self.assertEqual(plugin_spec.name, "hello-kotion")
        self.assertEqual(plugin_spec.requires_api, 1)
        self.assertEqual(plugin_spec.dependencies[0].name, "core")

    def test_bundle(self):
        asts = parse_bundle({"entries": [V2, {"name": "b", "version": "1.0.0"}]})
        self.assertEqual(len(asts), 2)
        self.assertEqual(asts[1].name, "b")

    def test_invalid_name(self):
        with self.assertRaises(ManifestError) as ctx:
            parse_manifest({"name": "Bad Name", "version": "1.0.0"})
        self.assertEqual(ctx.exception.code, "INVALID_NAME")

    def test_invalid_version(self):
        with self.assertRaises(ManifestError) as ctx:
            parse_manifest({"name": "ok-name", "version": "not-a-version"})
        self.assertEqual(ctx.exception.code, "INVALID_VERSION")

    def test_duplicate_tool(self):
        doc = dict(V2)
        doc["tools"] = [{"id": "a"}, {"id": "a"}]
        with self.assertRaises(ManifestError) as ctx:
            parse_manifest(doc)
        self.assertEqual(ctx.exception.code, "DUPLICATE_TOOL")

    def test_unknown_permission_warns(self):
        doc = dict(V2)
        doc["permissions"] = ["events:subscribe", "unknown:perm"]
        ast = parse_manifest(doc)
        self.assertTrue(any("unknown:perm" in w for w in ast.warnings))

    def test_invalid_version_range_rejected(self):
        doc = dict(V2)
        doc["dependencies"] = [{"name": "core", "version": ">>1.0"}]
        with self.assertRaises(ManifestError) as ctx:
            parse_manifest(doc)
        self.assertEqual(ctx.exception.code, "INVALID_VERSION_RANGE")

    def test_unknown_fields_ignored(self):
        doc = dict(V2)
        doc["futureField"] = {"whatever": True}
        ast = parse_manifest(doc)
        self.assertEqual(ast.name, "hello-kotion")


if __name__ == "__main__":
    unittest.main()
