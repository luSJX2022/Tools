import json
import os
import unittest

from kotion.model import (
    CapabilityRequirement,
    CapabilitySpec,
    DependencySpec,
    PluginSpec,
)
from kotion.resolver import SkipReason, resolve

HERE = os.path.dirname(os.path.abspath(__file__))
GOLDEN = os.path.join(HERE, "golden", "resolution_vectors.json")


def spec(name, **kwargs):
    return PluginSpec(name=name, **kwargs)


class DependencyOrderTest(unittest.TestCase):
    def test_dependency_precedes_dependent(self):
        base = spec("base")
        top = spec("top", dependencies=[DependencySpec("base")])
        res = resolve([top, base])
        self.assertEqual(res.order, ["base", "top"])
        self.assertTrue(res.ok)

    def test_priority_breaks_ties(self):
        a = spec("alpha", priority=10)
        b = spec("beta", priority=1)
        res = resolve([b, a])
        self.assertEqual(res.order, ["alpha", "beta"])

    def test_name_breaks_priority_ties(self):
        res = resolve([spec("beta"), spec("alpha")])
        self.assertEqual(res.order, ["alpha", "beta"])

    def test_version_constraint_blocks_dependency(self):
        base = spec("base", version="1.0.0")
        top = spec("top", dependencies=[DependencySpec("base", "^2.0.0")])
        res = resolve([top, base])
        self.assertEqual(res.skipped["top"], SkipReason.MISSING_DEPENDENCY)
        self.assertEqual(res.order, ["base"])

    def test_optional_dependency_missing_is_warning(self):
        top = spec("top", dependencies=[DependencySpec("missing", optional=True)])
        res = resolve([top])
        self.assertEqual(res.order, ["top"])
        self.assertEqual(res.skipped, {})


class FilterTest(unittest.TestCase):
    def test_disabled_plugin_skipped(self):
        res = resolve([spec("off", enabled=False)])
        self.assertEqual(res.skipped["off"], SkipReason.DISABLED)
        self.assertEqual(res.order, [])

    def test_api_version_too_high(self):
        res = resolve([spec("new", requires_api=5)], host_api_version=2)
        self.assertEqual(res.skipped["new"], SkipReason.API_VERSION)

    def test_ast_version_unsupported(self):
        res = resolve([spec("future", ast_version=99)], supported_ast_versions=(1, 2))
        self.assertEqual(res.skipped["future"], SkipReason.AST_VERSION)

    def test_duplicate_name(self):
        res = resolve([spec("dup", version="1.0.0"), spec("dup", version="2.0.0")])
        self.assertEqual(res.skipped["dup"], SkipReason.DUPLICATE_NAME)


class CascadeTest(unittest.TestCase):
    def test_dependent_of_missing_is_skipped(self):
        # c 根本不存在，不会出现在候选集里；
        # b 因缺依赖被跳过，a 因依赖 b 被连带跳过。
        a = spec("a", dependencies=[DependencySpec("b")])
        b = spec("b", dependencies=[DependencySpec("c")])
        res = resolve([a, b])
        self.assertEqual(res.skipped["b"], SkipReason.MISSING_DEPENDENCY)
        self.assertEqual(res.skipped["a"], SkipReason.MISSING_DEPENDENCY)
        self.assertEqual(res.order, [])
        missing_issue = [
            i for i in res.issues
            if i.code == "MISSING_DEPENDENCY" and i.plugin == "b"
        ]
        self.assertTrue(missing_issue)
        self.assertEqual(missing_issue[0].detail["dependency"], "c")

    def test_dependent_of_disabled_is_skipped(self):
        a = spec("a", dependencies=[DependencySpec("b")])
        b = spec("b", enabled=False)
        res = resolve([a, b])
        self.assertEqual(res.skipped["a"], SkipReason.MISSING_DEPENDENCY)


class ConflictTest(unittest.TestCase):
    def test_lower_priority_loser_is_skipped(self):
        a = spec("a", priority=10, conflicts=[DependencySpec("b")])
        b = spec("b", priority=1)
        res = resolve([a, b])
        self.assertEqual(res.skipped["b"], SkipReason.CONFLICT)
        self.assertEqual(res.order, ["a"])

    def test_same_priority_keeps_lexicographically_smaller(self):
        a = spec("aaa", conflicts=[DependencySpec("bbb")])
        b = spec("bbb")
        res = resolve([a, b])
        self.assertEqual(res.skipped["bbb"], SkipReason.CONFLICT)
        self.assertEqual(res.order, ["aaa"])


class CapabilityTest(unittest.TestCase):
    def test_capability_binding(self):
        provider = spec("provider", provides=[CapabilitySpec("x.y", "1.2.0")])
        consumer = spec("consumer", requires=[CapabilityRequirement("x.y", ">=1.0.0")])
        res = resolve([consumer, provider])
        self.assertEqual(res.order, ["provider", "consumer"])
        self.assertEqual(res.providers["x.y"], "provider")

    def test_missing_capability_skips_consumer(self):
        consumer = spec("consumer", requires=[CapabilityRequirement("x.y")])
        res = resolve([consumer])
        self.assertEqual(res.skipped["consumer"], SkipReason.MISSING_CAPABILITY)

    def test_optional_capability_only_warns(self):
        consumer = spec(
            "consumer", requires=[CapabilityRequirement("x.y", optional=True)]
        )
        res = resolve([consumer])
        self.assertEqual(res.order, ["consumer"])
        self.assertTrue(
            any(i.code == "OPTIONAL_CAPABILITY_MISSING" for i in res.issues)
        )

    def test_highest_version_provider_wins(self):
        low = spec("low", provides=[CapabilitySpec("x.y", "1.0.0")])
        high = spec("high", provides=[CapabilitySpec("x.y", "2.0.0")])
        consumer = spec("consumer", requires=[CapabilityRequirement("x.y")])
        res = resolve([consumer, low, high])
        self.assertEqual(res.providers["x.y"], "high")


class CycleTest(unittest.TestCase):
    def test_cycle_detected(self):
        a = spec("a", dependencies=[DependencySpec("b")])
        b = spec("b", dependencies=[DependencySpec("a")])
        res = resolve([a, b])
        self.assertEqual(res.skipped["a"], SkipReason.CYCLE)
        self.assertEqual(res.skipped["b"], SkipReason.CYCLE)
        self.assertEqual(res.order, [])
        self.assertTrue(any(i.code == "CYCLE" for i in res.issues))

    def test_dependent_of_cycle_is_skipped(self):
        a = spec("a", dependencies=[DependencySpec("b")])
        b = spec("b", dependencies=[DependencySpec("a")])
        c = spec("c", dependencies=[DependencySpec("a")])
        res = resolve([a, b, c])
        self.assertIn("c", res.skipped)


class GoldenVectorTest(unittest.TestCase):
    def test_golden_vectors(self):
        with open(GOLDEN, "r", encoding="utf-8") as handle:
            vectors = json.load(handle)
        for vector in vectors:
            specs = []
            for item in vector["plugins"]:
                specs.append(
                    PluginSpec(
                        name=item["name"],
                        version=item.get("version", "1.0.0"),
                        requires_api=item.get("requiresApi", 0),
                        priority=item.get("priority", 0),
                        enabled=item.get("enabled", True),
                        ast_version=item.get("astVersion", 2),
                        dependencies=[
                            DependencySpec(
                                d["name"], d.get("version", "*"), d.get("optional", False)
                            )
                            for d in item.get("dependencies", [])
                        ],
                        provides=[
                            CapabilitySpec(c["id"], c.get("version", "1.0.0"))
                            for c in item.get("provides", [])
                        ],
                        requires=[
                            CapabilityRequirement(
                                c["id"], c.get("version", "*"), c.get("optional", False)
                            )
                            for c in item.get("requires", [])
                        ],
                        conflicts=[
                            DependencySpec(c["name"], c.get("version", "*"))
                            for c in item.get("conflicts", [])
                        ],
                    )
                )
            res = resolve(
                specs,
                host_api_version=vector.get("hostApiVersion", 1),
                supported_ast_versions=tuple(vector.get("supportedAstVersions", [1, 2])),
            )
            self.assertEqual(res.order, vector["order"], vector["name"])
            self.assertEqual(res.skipped, vector.get("skipped", {}), vector["name"])


if __name__ == "__main__":
    unittest.main()
