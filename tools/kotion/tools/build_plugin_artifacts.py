"""把 App 内置插件模块打成可发布的插件制品。

为什么要单独打一遍：
- App 内置插件是 Gradle 库模块，代码直接编进宿主 APK，市场拿不到它们；
- 插件市场要的是「宿主之外也能装载」的独立制品。宿主的动态装载器
  （app/.../plugin/ExternalPlugins.kt）用 DexClassLoader 加载文件，
  制品必须自带 classes.dex（字节码）与 manifest.json（入口类与清单）；
- 资源型插件要小心：装载器不加载插件资源，制品里的 R.drawable / R.layout 在宿主里
  查不到资源 id，运行时直接崩。快递信息目前能上架，是因为它的模块仍编在宿主里，
  入口类会被 DexClassLoader 按 parent-first 解析到宿主那份，资源也就跟着宿主走；
  真正把模块拆出宿主之前，这层依赖不能断。

产物结构（zip，根目录两个文件）：
    classes.dex      插件字节码
    manifest.json    插件清单（entry.class 指向实现 KotionPlugin 的类）

用法：
    python3 tools/build_plugin_artifacts.py [--out <仓库目录>]
"""

import argparse
import hashlib
import json
import os
import subprocess
import sys
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", "..", ".."))

# 可发布的内置插件。
# id / display 对应插件清单里的 name / displayName；
# entry 是实现 com.qzkt.kotion.KotionPlugin 的入口类全限定名；
# tool 是它在宿主里注册的工件 id（能力型插件没有工件，留空）。
PLUGINS = [
    {
        "id": "rizi",
        "display": "倒数日",
        "module": "plugin-rizi",
        "entry": "com.qzkt.timetable.plugin.rizi.RiziPlugin",
        "version": "1.0.0",
        "tool": "rizi",
        "description": "纪念日、生日、出行的天数倒数，支持每年重复。",
        "tags": ["tool", "countdown"],
    },
    {
        "id": "keycheck",
        "display": "密钥守护",
        "module": "plugin-keycheck",
        "entry": "com.qzkt.timetable.plugin.keyguard.KeyGuardPlugin",
        "version": "1.0.0",
        "tool": "keycheck",
        "description": "TOTP 动态口令与 WireGuard 密钥校验，敏感信息只留在本地。",
        "tags": ["tool", "security"],
    },
    {
        "id": "cidaren",
        "display": "四级词库",
        "module": "plugin-cidaren",
        "entry": "com.qzkt.timetable.plugin.cidaren.CidarenPlugin",
        "version": "1.0.0",
        "tool": "cidaren",
        "description": "本地四级词库练习与 AI 解析，出网走框架出口。",
        "tags": ["tool", "english"],
    },
    {
        "id": "yxy",
        "display": "易校园",
        "module": "plugin-yxy",
        "entry": "com.qzkt.timetable.plugin.yxy.YxyPlugin",
        "version": "1.0.0",
        "tool": "yxy",
        "description": "校园服务与电费查询，签名接口出网。",
        "tags": ["tool", "campus"],
    },
    {
        "id": "book",
        "display": "图书",
        "module": "plugin-book",
        "entry": "com.qzkt.timetable.plugin.book.BookPlugin",
        "version": "1.0.0",
        "tool": "book",
        "description": "本地书架、在线书源与阅读器。",
        "tags": ["tool", "reader"],
    },
    {
        "id": "parcel",
        "display": "快递信息",
        "module": "plugin-parcel",
        "entry": "com.qzkt.timetable.plugin.parcel.ParcelPlugin",
        "version": "1.0.0",
        "tool": "parcel",
        "description": "取件码、身份码与包裹进度，拼多多取快递。",
        "tags": ["tool", "parcel"],
    },
    {
        "id": "jw",
        "display": "教务",
        "module": "plugin-jw",
        "entry": "com.qzkt.timetable.plugin.jw.JwPlugin",
        "version": "1.0.0",
        "tool": "academic",
        "description": "教务系统接入：课表、成绩、考试安排与选课。",
        "tags": ["tool", "academic"],
    },
]

API_MIN = 1
API_MAX = 3
AST_VERSION = 2


def log(message):
    print(message)


def read_local_properties(root):
    """读 local.properties 里的 sdk.dir（Android SDK 路径）。"""
    path = os.path.join(root, "local.properties")
    if not os.path.isfile(path):
        return ""
    with open(path, "r", encoding="utf-8") as handle:
        for line in handle:
            if line.strip().startswith("sdk.dir"):
                return line.split("=", 1)[1].strip()
    return ""


def find_java(root):
    """优先用仓库自带的 JDK，其次 JAVA_HOME，最后 PATH 里的 java。"""
    bundled = os.path.join(root, ".toolchain", "jdk-21", "bin", "java.exe")
    if os.path.isfile(bundled):
        return bundled
    bundled = os.path.join(root, ".toolchain", "jdk-21", "bin", "java")
    if os.path.isfile(bundled):
        return bundled
    home = os.environ.get("JAVA_HOME", "")
    if home:
        candidate = os.path.join(home, "bin", "java.exe")
        if os.path.isfile(candidate):
            return candidate
    return "java"


def find_android_jar(root):
    """挑 SDK 里版本号最高的 android.jar。"""
    sdk = read_local_properties(root)
    if not sdk:
        raise SystemExit("找不到 local.properties 里的 sdk.dir")
    platforms = os.path.join(sdk, "platforms")
    if not os.path.isdir(platforms):
        raise SystemExit("SDK 里没有 platforms 目录: " + platforms)
    best = None
    for name in os.listdir(platforms):
        jar = os.path.join(platforms, name, "android.jar")
        if os.path.isfile(jar):
            key = name.replace("android-", "")
            if best is None or key > best[0]:
                best = (key, jar)
    if best is None:
        raise SystemExit("SDK 里找不到 android.jar")
    return best[1]


def find_r8_jar():
    """找 AGP 内置的 R8（builder jar 里打包了 com.android.tools.r8）。

    不用 SDK 里的 d8：它的 R8 版本偏旧，遇到新 Kotlin 的 metadata 会刷一堆
    "malformed kotlin.Metadata" 警告。AGP 自带的 R8 与构建宿主用的是同一个，
    产物口径一致。
    """
    gradle_home = os.environ.get("GRADLE_USER_HOME") or os.path.join(
        os.path.expanduser("~"), ".gradle"
    )
    base = os.path.join(
        gradle_home, "caches", "modules-2", "files-2.1", "com.android.tools.build", "builder"
    )
    if not os.path.isdir(base):
        return ""
    best = ""
    for version in os.listdir(base):
        for root, _dirs, names in os.walk(os.path.join(base, version)):
            for name in names:
                if name.startswith("builder-") and name.endswith(".jar"):
                    candidate = os.path.join(root, name)
                    if candidate > best:
                        best = candidate
    return best


def dex_classes(classes_jar, out_dir, java, r8_jar, android_jar):
    """class 文件 → dex。用 AGP 内置 R8 的 D8。"""
    if not os.path.isdir(out_dir):
        os.makedirs(out_dir)
    cmd = [
        java,
        "-cp",
        r8_jar,
        "com.android.tools.r8.D8",
        "--min-api",
        "26",
        "--release",
        "--lib",
        android_jar,
        "--output",
        out_dir,
        classes_jar,
    ]
    result = subprocess.run(cmd, capture_output=True, text=True)
    if result.returncode != 0:
        raise SystemExit("dex 失败:\n" + result.stdout + result.stderr)
    dex = os.path.join(out_dir, "classes.dex")
    if not os.path.isfile(dex):
        raise SystemExit("dex 没生成: " + dex)
    if result.stderr.strip():
        log("  (R8 提示) " + result.stderr.strip().splitlines()[0])
    return dex


def build_manifest(plugin):
    """制品内的插件清单（宿主按 entry.class 找入口类）。"""
    manifest = {
        "astVersion": AST_VERSION,
        "name": plugin["id"],
        "version": plugin["version"],
        "displayName": plugin["display"],
        "description": plugin["description"],
        "author": {"name": "luSJX2022"},
        "api": {"minVersion": API_MIN, "maxVersion": API_MAX},
        "entry": {"class": plugin["entry"]},
        "permissions": ["tool:register", "command:register"],
        "provides": [],
        "requires": [],
        "dependencies": [],
        "events": {"subscribes": [], "emits": []},
        "tools": [{"id": plugin["tool"], "title": plugin["display"]}] if plugin["tool"] else [],
        "commands": [],
        "configSchema": {"sections": []},
        "lifecycle": {"autoActivate": True},
    }
    return json.dumps(manifest, ensure_ascii=False, indent=2, sort_keys=True) + "\n"


def write_zip(path, entries):
    """确定性打包：条目排序 + 固定时间戳。

    为什么要确定性：sha256 是索引与线上制品的对账依据，
    同一份代码每次打出来的包必须字节一致，否则重跑一次索引就失效。
    """
    directory = os.path.dirname(path)
    if directory and not os.path.isdir(directory):
        os.makedirs(directory)
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as archive:
        for name, data in sorted(entries):
            info = zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            archive.writestr(info, data)


def build_one(plugin, out_dir, java, r8_jar, android_jar, work_dir):
    """打一个插件的制品，返回 (相对路径, sha256, 字节数)。"""
    aar = os.path.join(
        ROOT, plugin["module"], "build", "outputs", "aar", plugin["module"] + "-release.aar"
    )
    if not os.path.isfile(aar):
        raise SystemExit(
            "找不到 AAR：%s\n先跑一次：gradlew :%s:assembleRelease" % (aar, plugin["module"])
        )
    with zipfile.ZipFile(aar) as archive:
        classes_jar = os.path.join(work_dir, plugin["id"] + ".jar")
        with open(classes_jar, "wb") as handle:
            handle.write(archive.read("classes.jar"))
    dex = dex_classes(classes_jar, work_dir, java, r8_jar, android_jar)
    with open(dex, "rb") as handle:
        dex_bytes = handle.read()
    if not dex_bytes.startswith(b"dex\n"):
        raise SystemExit("%s 生成的 dex 头不对" % plugin["id"])
    rel = "packages/%s/%s/plugin.apk" % (plugin["id"], plugin["version"])
    target = os.path.join(out_dir, rel.replace("/", os.sep))
    write_zip(
        target,
        [
            ("classes.dex", dex_bytes),
            ("manifest.json", build_manifest(plugin).encode("utf-8")),
        ],
    )
    with open(target, "rb") as handle:
        data = handle.read()
    return rel, hashlib.sha256(data).hexdigest(), len(data)


def main(argv):
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--out",
        default=os.path.join(ROOT, "tools", "kotion", "examples", "market-repo"),
        help="制品输出目录（仓库根）",
    )
    parser.add_argument("--only", default="", help="只打某个插件 id（逗号分隔）")
    args = parser.parse_args(argv[1:])

    out_dir = os.path.abspath(args.out)
    work_dir = os.path.join(ROOT, "build", "market-artifacts")
    if not os.path.isdir(work_dir):
        os.makedirs(work_dir)

    java = find_java(ROOT)
    android_jar = find_android_jar(ROOT)
    r8_jar = find_r8_jar()
    if not r8_jar:
        raise SystemExit("找不到 AGP 内置的 R8（builder jar），请先跑一次 gradle 构建")
    log("java      : " + java)
    log("android.jar: " + android_jar)
    log("R8        : " + r8_jar)

    wanted = [x for x in args.only.split(",") if x] or None
    results = []
    for plugin in PLUGINS:
        if wanted and plugin["id"] not in wanted:
            continue
        rel, digest, size = build_one(plugin, out_dir, java, r8_jar, android_jar, work_dir)
        log("  %-10s %8d 字节  sha256=%s  %s" % (plugin["id"], size, digest[:16], rel))
        results.append((plugin, rel, digest, size))

    # 清单放在仓库目录外面：发布脚本会把目录里的所有文件都传到 Gitee，
    # 这份构建记录是本地产物，不该进仓库。
    manifest_path = os.path.join(os.path.dirname(out_dir), "market-artifacts.json")
    payload = {
        "plugins": [
            {
                "id": plugin["id"],
                "display": plugin["display"],
                "version": plugin["version"],
                "entry": plugin["entry"],
                "module": plugin["module"],
                "url": rel,
                "sha256": digest,
                "size": size,
                "description": plugin["description"],
                "tags": plugin["tags"],
            }
            for plugin, rel, digest, size in results
        ]
    }
    with open(manifest_path, "w", encoding="utf-8") as handle:
        json.dump(payload, handle, ensure_ascii=False, indent=2, sort_keys=True)
        handle.write("\n")
    log("已生成 " + str(len(results)) + " 个插件制品 -> " + out_dir)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
