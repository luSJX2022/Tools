import base64
import json
import unittest

from kotion.ed25519 import public_key_from_seed, sign, verify
from kotion.repo import (
    RepoError,
    canonical_json,
    select_release,
    validate_index,
    validate_meta,
    verify_index_signature,
    verify_release_signature,
)

# RFC 8032 测试向量 1
SEED = bytes.fromhex(
    "9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60"
)
PUB = bytes.fromhex(
    "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a"
)
SIG = bytes.fromhex(
    "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e06522490155"
    "5fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b"
)

INDEX = {
    "repoVersion": 1,
    "name": "demo",
    "owner": "someone",
    "baseUrl": "https://example.invalid/repo/",
    "plugins": [
        {
            "name": "hello-kotion",
            "displayName": "Hello",
            "description": "示例",
            "versions": [
                {
                    "version": "1.0.0",
                    "url": "https://example.invalid/repo/hello-kotion-1.0.0.apk",
                    "sha256": "a" * 64,
                    "size": 1024,
                    "api": {"minVersion": 1, "maxVersion": 3},
                    "astVersion": 2,
                },
                {
                    "version": "1.2.0",
                    "url": "https://example.invalid/repo/hello-kotion-1.2.0.apk",
                    "sha256": "b" * 64,
                    "api": {"minVersion": 2},
                    "astVersion": 2,
                },
                {
                    "version": "2.0.0",
                    "url": "https://example.invalid/repo/hello-kotion-2.0.0.apk",
                    "sha256": "c" * 64,
                    "api": {"minVersion": 9},
                    "astVersion": 2,
                },
            ],
        }
    ],
}


class Ed25519Test(unittest.TestCase):
    def test_rfc8032_vector(self):
        self.assertEqual(public_key_from_seed(SEED), PUB)
        self.assertTrue(verify(PUB, SIG, b""))
        self.assertFalse(verify(PUB, SIG, b"tampered"))

    def test_sign_roundtrip(self):
        key = public_key_from_seed(SEED)
        signature = sign(b"hello", SEED, key)
        self.assertTrue(verify(key, signature, b"hello"))
        self.assertFalse(verify(key, signature, b"hellp"))


class CanonicalJsonTest(unittest.TestCase):
    def test_key_order_independent(self):
        left = canonical_json({"b": 1, "a": [2, {"d": 4, "c": 3}]})
        right = canonical_json({"a": [2, {"c": 3, "d": 4}], "b": 1})
        self.assertEqual(left, right)

    def test_no_whitespace(self):
        self.assertEqual(canonical_json({"a": 1, "b": 2}), b'{"a":1,"b":2}')


class IndexValidationTest(unittest.TestCase):
    def test_valid_index(self):
        index = validate_index(INDEX)
        self.assertEqual(len(index.plugins), 1)
        self.assertEqual(len(index.plugins[0].versions), 3)

    def test_bad_sha256_rejected(self):
        doc = json.loads(json.dumps(INDEX))
        doc["plugins"][0]["versions"][0]["sha256"] = "zz"
        with self.assertRaises(RepoError) as ctx:
            validate_index(doc)
        self.assertEqual(ctx.exception.code, "INVALID_SHA256")

    def test_duplicate_plugin_rejected(self):
        doc = json.loads(json.dumps(INDEX))
        doc["plugins"].append(doc["plugins"][0])
        with self.assertRaises(RepoError) as ctx:
            validate_index(doc)
        self.assertEqual(ctx.exception.code, "DUPLICATE_PLUGIN")

    def test_missing_versions_rejected(self):
        doc = json.loads(json.dumps(INDEX))
        del doc["plugins"][0]["versions"]
        with self.assertRaises(RepoError) as ctx:
            validate_index(doc)
        self.assertEqual(ctx.exception.code, "MISSING_VERSIONS")

    def test_future_repo_version_rejected(self):
        doc = json.loads(json.dumps(INDEX))
        doc["repoVersion"] = 99
        with self.assertRaises(RepoError) as ctx:
            validate_index(doc)
        self.assertEqual(ctx.exception.code, "UNSUPPORTED_REPO_VERSION")


class SelectionTest(unittest.TestCase):
    def test_picks_highest_compatible(self):
        index = validate_index(INDEX)
        release = select_release(index, "hello-kotion", host_api_version=2)
        self.assertEqual(release.version, "1.2.0")

    def test_respects_host_api(self):
        index = validate_index(INDEX)
        release = select_release(index, "hello-kotion", host_api_version=1)
        self.assertEqual(release.version, "1.0.0")

    def test_respects_version_range(self):
        index = validate_index(INDEX)
        release = select_release(
            index, "hello-kotion", host_api_version=9, version_range="<2.0.0"
        )
        self.assertEqual(release.version, "1.2.0")

    def test_unknown_plugin(self):
        index = validate_index(INDEX)
        self.assertIsNone(select_release(index, "nope", host_api_version=1))

    def test_ast_version_filter(self):
        index = validate_index(INDEX)
        release = select_release(
            index, "hello-kotion", host_api_version=9, supported_ast_versions=(1,)
        )
        self.assertIsNone(release)


class SignatureTest(unittest.TestCase):
    def test_release_signature_roundtrip(self):
        key = public_key_from_seed(SEED)
        entry = {
            "version": "1.0.0",
            "url": "https://example.invalid/a.apk",
            "sha256": "a" * 64,
            "astVersion": 2,
        }
        signature = sign(canonical_json(entry), SEED, key)
        entry["signature"] = base64.b64encode(signature).decode()
        self.assertTrue(
            verify_release_signature(entry, base64.b64encode(key).decode())
        )

    def test_tampered_entry_fails(self):
        key = public_key_from_seed(SEED)
        entry = {
            "version": "1.0.0",
            "url": "https://example.invalid/a.apk",
            "sha256": "a" * 64,
        }
        signature = sign(canonical_json(entry), SEED, key)
        entry["signature"] = base64.b64encode(signature).decode()
        entry["sha256"] = "b" * 64
        self.assertFalse(
            verify_release_signature(entry, base64.b64encode(key).decode())
        )

    def test_index_signature_roundtrip(self):
        key = public_key_from_seed(SEED)
        doc = json.loads(json.dumps(INDEX))
        payload = {k: v for k, v in doc.items() if k != "signature"}
        doc["signature"] = base64.b64encode(sign(canonical_json(payload), SEED, key)).decode()
        self.assertTrue(
            verify_index_signature(doc, base64.b64encode(key).decode())
        )

    def test_meta_validation(self):
        meta = validate_meta(
            {
                "repoVersion": 1,
                "name": "demo",
                "keys": [
                    {
                        "id": "k1",
                        "alg": "ed25519",
                        "publicKey": base64.b64encode(PUB).decode(),
                    }
                ],
            }
        )
        self.assertEqual(meta.trusted_key_ids(), ["k1"])

    def test_meta_rejects_bad_key(self):
        with self.assertRaises(RepoError) as ctx:
            validate_meta(
                {
                    "repoVersion": 1,
                    "keys": [{"id": "k1", "publicKey": base64.b64encode(b"short").decode()}],
                }
            )
        self.assertEqual(ctx.exception.code, "INVALID_KEY")


if __name__ == "__main__":
    unittest.main()


class EntriesExtensionTest(unittest.TestCase):
    """entries 是 Kotion 的可选扩展字段：外置插件入口类。"""

    def test_entries_parsed(self):
        doc = json.loads(json.dumps(INDEX))
        doc["plugins"][0]["versions"][0]["entries"] = ["com.example.One"]
        index = validate_index(doc)
        self.assertEqual(index.plugins[0].versions[0].entries, ["com.example.One"])

    def test_entries_default_empty(self):
        index = validate_index(json.loads(json.dumps(INDEX)))
        self.assertEqual(index.plugins[0].versions[0].entries, [])

    def test_entries_survive_roundtrip(self):
        doc = json.loads(json.dumps(INDEX))
        doc["plugins"][0]["versions"][0]["entries"] = ["com.example.One"]
        index = validate_index(doc)
        self.assertEqual(index.plugins[0].versions[0].to_dict()["entries"], ["com.example.One"])

