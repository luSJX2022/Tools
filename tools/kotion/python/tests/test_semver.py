import unittest

from kotion.semver import Version, VersionError, VersionRange


class VersionParseTest(unittest.TestCase):
    def test_full(self):
        v = Version.parse("1.2.3")
        self.assertEqual((v.major, v.minor, v.patch), (1, 2, 3))
        self.assertEqual(str(v), "1.2.3")

    def test_partial_and_prefix(self):
        self.assertEqual(str(Version.parse("1.2")), "1.2.0")
        self.assertEqual(str(Version.parse("v3")), "3.0.0")

    def test_prerelease_and_build(self):
        v = Version.parse("1.0.0-alpha.1+build.5")
        self.assertTrue(v.is_prerelease)
        self.assertEqual(v.prerelease, ("alpha", 1))
        self.assertEqual(v.build, "build.5")

    def test_invalid(self):
        for text in ("", "abc", "1.2.3.4", "1..2"):
            with self.assertRaises(VersionError):
                Version.parse(text)


class VersionOrderTest(unittest.TestCase):
    def test_semver_precedence(self):
        ordered = [
            "1.0.0-alpha",
            "1.0.0-alpha.1",
            "1.0.0-alpha.beta",
            "1.0.0-beta",
            "1.0.0-beta.2",
            "1.0.0-beta.11",
            "1.0.0-rc.1",
            "1.0.0",
            "1.0.1",
            "1.1.0",
            "2.0.0",
        ]
        parsed = [Version.parse(v) for v in ordered]
        for left, right in zip(parsed, parsed[1:]):
            self.assertTrue(left < right, "%s < %s" % (left, right))

    def test_build_metadata_ignored(self):
        self.assertEqual(Version.parse("1.0.0+a"), Version.parse("1.0.0+b"))


class VersionRangeTest(unittest.TestCase):
    def assert_satisfies(self, text, version):
        self.assertTrue(
            VersionRange.parse(text).matches(version),
            "range %s should match %s" % (text, version),
        )

    def assert_not_satisfies(self, text, version):
        self.assertFalse(
            VersionRange.parse(text).matches(version),
            "range %s should not match %s" % (text, version),
        )

    def test_exact(self):
        self.assert_satisfies("1.2.3", "1.2.3")
        self.assert_not_satisfies("1.2.3", "1.2.4")

    def test_comparators(self):
        self.assert_satisfies(">=1.0.0", "1.0.0")
        self.assert_satisfies(">=1.0.0", "1.0.1")
        self.assert_not_satisfies(">=1.0.0", "0.9.9")
        self.assert_satisfies("<2.0.0", "1.9.9")
        self.assert_satisfies(">1.0.0", "1.0.1")
        self.assert_satisfies("<=1.0.0", "1.0.0")

    def test_and_groups(self):
        self.assert_satisfies(">=1.0.0 <2.0.0", "1.5.0")
        self.assert_not_satisfies(">=1.0.0 <2.0.0", "2.0.0")
        self.assert_satisfies(">=1.0.0, <2.0.0", "1.5.0")

    def test_or_groups(self):
        self.assert_satisfies("^1.0.0 || ^3.0.0", "3.2.0")
        self.assert_not_satisfies("^1.0.0 || ^3.0.0", "2.0.0")

    def test_caret(self):
        self.assert_satisfies("^1.2.3", "1.9.9")
        self.assert_not_satisfies("^1.2.3", "2.0.0")
        self.assert_satisfies("^0.2.3", "0.2.9")
        self.assert_not_satisfies("^0.2.3", "0.3.0")
        self.assert_satisfies("^0.0.3", "0.0.3")
        self.assert_not_satisfies("^0.0.3", "0.0.4")

    def test_tilde(self):
        self.assert_satisfies("~1.2.3", "1.2.9")
        self.assert_not_satisfies("~1.2.3", "1.3.0")

    def test_wildcards(self):
        self.assert_satisfies("*", "9.9.9")
        self.assert_satisfies("1.2.x", "1.2.7")
        self.assert_not_satisfies("1.2.x", "1.3.0")

    def test_hyphen_range(self):
        self.assert_satisfies("1.0.0 - 2.0.0", "1.5.0")
        self.assert_satisfies("1.0.0 - 2.0.0", "2.0.0")
        self.assert_not_satisfies("1.0.0 - 2.0.0", "2.0.1")

    def test_prerelease_requires_explicit_mention(self):
        # 范围未提到同核心版本的预发布时，预发布版本一律不满足
        self.assert_not_satisfies(">=1.0.0 <3.0.0", "2.0.0-alpha.1")
        # 范围提到 2.0.0-alpha.1，则同核心的预发布版本都可满足
        self.assert_satisfies(">=2.0.0-alpha.1 <3.0.0", "2.0.0-alpha.2")
        self.assert_satisfies(">=2.0.0-alpha.1 <3.0.0", "2.0.0-beta.1")
        self.assert_not_satisfies(">=2.0.0 <3.0.0", "2.0.0-beta.1")


if __name__ == "__main__":
    unittest.main()
