"""生成跨语言 golden 向量：Python 发布侧算一遍，Kotlin 宿主侧必须算出同样的字节。

输出：core/src/test/resources/golden/repo_vectors.json
    - canonical：若干段原始 JSON 文本 + 期望的规范化结果与 sha256
    - ed25519：公钥 / 消息 / 签名（base64），用于验签与反向验签
    - repo：示例仓库的 repository.json / index.json 原文与发布公钥

用法：
    python3 tools/make_golden_vectors.py [仓库目录] [输出文件]
"""

import base64
import hashlib
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
# 仓库根目录（HERE = <root>/tools/kotion/tools）
ROOT = os.path.abspath(os.path.join(HERE, "..", "..", ".."))

sys.path.insert(0, os.path.join(ROOT, "tools", "kotion", "python"))

from kotion.ed25519 import public_key_from_seed, sign  # noqa: E402
from kotion.repo import canonical_json  # noqa: E402

# RFC 8032 $7.1 TEST 1：空消息
RFC_VECTOR_1 = {
    "name": "RFC 8032 test 1",
    "publicKey": "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a",
    "message": "",
    "signature": (
        "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555f"
        "b8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b"
    ),
}

# 覆盖各种边界：键排序、嵌套、Unicode（含补充平面）、转义、数字、布尔
DOCS = [
    ("空对象", "{}"),
    ("键排序", '{"b":1,"a":2,"C":3}'),
    ("嵌套", '{"z":{"y":[1,2,{"x":true}]},"a":null}'),
    ("数组顺序", '[3,1,2]'),
    ("中文", '{"名称":"倒数日","版本":"1.0.0"}'),
    (
        "补充平面字符",
        '{"emoji":"\U0001F600","中文":"\u4e2d\u6587"}',
    ),
    ("转义", '{"a":"line1\\nline2\\ttab\\"quote\\\\slash"}'),
    ("控制字符", '{"a":"\\u0001\\u001f"}'),
    ("数字", '{"i":42,"neg":-7,"big":123456789012345678901234567890}'),
    ("浮点", '{"f":1.5,"g":1.50,"h":1e3,"i":0.0001,"j":0.00001,"k":1e16,"l":1e15}'),
    ("负浮点", '{"f":-0.5,"g":-1.25e-7}'),
    ("布尔与空", '{"t":true,"f":false,"n":null}'),
    (
        "真实条目",
        json.dumps(
            {
                "version": "1.0.0",
                "url": "packages/hello-kotion/1.0.0/plugin.apk",
                "sha256": "bd17a4240454ae935e14e1260b2cf596bd94279801b9c02a0045e904ce57ee1f",
                "size": 808,
                "api": {"minVersion": 1, "maxVersion": 3},
                "astVersion": 2,
                "dependencies": [{"name": "base-utils", "version": "^1.0.0"}],
            },
            ensure_ascii=False,
        ),
    ),
]


def main(argv):
    repo_dir = (
        os.path.abspath(argv[1])
        if len(argv) > 1
        else os.path.join(ROOT, "tools", "kotion", "examples", "repo")
    )
    out_path = (
        os.path.abspath(argv[2])
        if len(argv) > 2
        else os.path.join(ROOT, "core", "src", "test", "resources", "golden", "repo_vectors.json")
    )

    canonical_vectors = []
    for name, doc_text in DOCS:
        parsed = json.loads(doc_text)
        canonical = canonical_json(parsed)
        canonical_vectors.append(
            {
                "name": name,
                "docText": doc_text,
                "canonical": canonical.decode("utf-8"),
                "sha256": hashlib.sha256(canonical).hexdigest(),
            }
        )

    # ed25519 向量：RFC 官方的一条 + 用演示种子签的几条
    seed = hashlib.sha256(b"kotion-demo-seed").digest()
    public_key = public_key_from_seed(seed)
    ed_vectors = [
        {
            "name": RFC_VECTOR_1["name"],
            "publicKey": base64.b64encode(bytes.fromhex(RFC_VECTOR_1["publicKey"])).decode(),
            "message": base64.b64encode(bytes.fromhex(RFC_VECTOR_1["message"])).decode(),
            "signature": base64.b64encode(bytes.fromhex(RFC_VECTOR_1["signature"])).decode(),
        }
    ]
    for message in (b"", b"hello", "插件市场".encode("utf-8")):
        signature = sign(message, seed, public_key)
        ed_vectors.append(
            {
                "name": "demo seed / " + (message.decode("utf-8") or "<empty>"),
                "publicKey": base64.b64encode(public_key).decode(),
                "message": base64.b64encode(message).decode(),
                "signature": base64.b64encode(signature).decode(),
            }
        )

    meta_path = os.path.join(repo_dir, "repository.json")
    index_path = os.path.join(repo_dir, "index.json")
    with open(meta_path, encoding="utf-8") as handle:
        meta_text = handle.read()
    with open(index_path, encoding="utf-8") as handle:
        index_text = handle.read()
    meta = json.loads(meta_text)
    index = json.loads(index_text)
    key_b64 = meta["keys"][0]["publicKey"]

    # 示例仓库的索引也要进向量：Python 算的规范化字节就是 Kotlin 必须复现的字节
    index_payload = {k: v for k, v in index.items() if k != "signature"}
    canonical_vectors.append(
        {
            "name": "示例仓库 index.json",
            "docText": index_text,
            "canonical": canonical_json(index_payload).decode("utf-8"),
            "sha256": hashlib.sha256(canonical_json(index_payload)).hexdigest(),
            "exclude": "signature",
        }
    )

    data = {
        "canonical": canonical_vectors,
        "ed25519": ed_vectors,
        "repo": {
            "metaText": meta_text,
            "indexText": index_text,
            "publicKey": key_b64,
        },
    }
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    with open(out_path, "w", encoding="utf-8") as handle:
        json.dump(data, handle, ensure_ascii=False, indent=2, sort_keys=True)
        handle.write(chr(10))
    print("已生成 golden 向量: " + out_path)
    print("  canonical 向量 %d 条，ed25519 向量 %d 条" % (len(canonical_vectors), len(ed_vectors)))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
