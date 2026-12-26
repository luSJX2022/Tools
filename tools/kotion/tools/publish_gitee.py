"""把插件仓库发布到 Gitee（公开仓库，App 匿名可拉）。

令牌只从环境变量读，不进命令行、不落盘、不写日志：

    GITEE_TOKEN=<Gitee 私人令牌> python3 tools/publish_gitee.py --owner luSJX2022 --repo kotion-repo

令牌需要在 Gitee「设置 → 私人令牌」里生成，勾选 projects 权限。
脚本会：
    1. 用令牌确认账号（顺带打印令牌属于谁，避免传到别人名下）
    2. 仓库不存在就建一个：公开、默认分支 master
    3. 把本地仓库目录里的文件逐个上传（contents API，已存在则走更新）
    4. 匿名回读一次 raw 链接，确认 App 侧不用凭据也能拉到
"""

import argparse
import base64
import json
import os
import sys
import urllib.error
import urllib.request

API = "https://gitee.com/api/v5"


def request(method, path, token, payload=None, timeout=60):
    """调 Gitee API。返回 (状态码, 解析后的 JSON 或原始文本)。"""
    data = None
    if payload is not None:
        data = json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(API + path, data=data, method=method)
    req.add_header("Authorization", "token " + token)
    req.add_header("Content-Type", "application/json; charset=utf-8")
    req.add_header("User-Agent", "kotion-publish")
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            body = resp.read().decode("utf-8")
            return resp.status, (json.loads(body) if body.strip() else None)
    except urllib.error.HTTPError as exc:
        return exc.code, exc.read().decode("utf-8", "replace")


def collect(source):
    """仓库目录下的全部文件（相对路径 + 绝对路径），按路径排序。"""
    out = []
    for base, _dirs, names in os.walk(source):
        for name in names:
            if name.startswith("."):
                continue
            full = os.path.join(base, name)
            rel = os.path.relpath(full, source).replace("\\", "/")
            out.append((rel, full))
    out.sort()
    return out


def upload_one(owner, repo, rel, full, token):
    with open(full, "rb") as handle:
        content = base64.b64encode(handle.read()).decode("ascii")
    payload = {
        "message": "发布插件市场仓库：" + rel,
        "content": content,
        "branch": "master",
    }
    status, body = request(
        "POST", "/repos/%s/%s/contents/%s" % (owner, repo, rel), token, payload
    )
    if status in (200, 201):
        return "上传"
    # 422 = 文件已存在，改走更新接口
    status, existing = request(
        "GET", "/repos/%s/%s/contents/%s" % (owner, repo, rel), token
    )
    sha = existing.get("sha", "") if isinstance(existing, dict) else ""
    if not sha:
        print("  ! %s 上传失败：%s %s" % (rel, status, body), file=sys.stderr)
        return "失败"
    payload["sha"] = sha
    status, body = request(
        "PUT", "/repos/%s/%s/contents/%s" % (owner, repo, rel), token, payload
    )
    if status in (200, 201):
        return "更新"
    print("  ! %s 上传失败：%s %s" % (rel, status, body), file=sys.stderr)
    return "失败"


def delete_one(owner, repo, rel, token):
    """删除仓库里的一个文件。

    contents API 的删除同样要带 sha：拿的是当前版本的 sha，避免误删别人
    刚推上来的同名文件。
    """
    status, existing = request(
        "GET", "/repos/%s/%s/contents/%s" % (owner, repo, rel), token
    )
    # Gitee 对不存在的路径返回 200 + 空数组（不是 404），所以只能靠 sha 判断存在性。
    sha = existing.get("sha", "") if isinstance(existing, dict) else ""
    if not sha:
        return "不存在"
    status, body = request(
        "DELETE",
        "/repos/%s/%s/contents/%s" % (owner, repo, rel),
        token,
        {"message": "清理插件市场仓库多余文件：" + rel, "sha": sha, "branch": "master"},
    )
    if status in (200, 204):
        return "删除"
    print("  ! %s 删除失败：%s %s" % (rel, status, body), file=sys.stderr)
    return "失败"


def verify_remote(raw_base):
    """匿名回读并按索引校验制品摘要。

    这里复刻宿主端的校验顺序（下载 → 比对 sha256），只是换在发布侧跑一遍：
    线上制品与索引对不上，App 侧的表现是「安装失败」，很难排查。
    """
    import hashlib

    url = raw_base + "index.json"
    with urllib.request.urlopen(url, timeout=30) as resp:
        index = json.loads(resp.read().decode("utf-8"))
    problems = 0
    for plugin in index.get("plugins", []):
        for version in plugin.get("versions", []):
            target = raw_base + version["url"]
            with urllib.request.urlopen(target, timeout=60) as resp:
                data = resp.read()
            digest = hashlib.sha256(data).hexdigest()
            ok = digest == version.get("sha256") and len(data) == version.get("size")
            problems += 0 if ok else 1
            print(
                "  %s %s@%s（%d 字节）"
                % ("一致" if ok else "不一致", plugin["name"], version["version"], len(data))
            )
    return problems


def remote_blobs(owner, repo, token, branch="master"):
    """远端分支上的全部文件（blob）路径。

    用于「同步式清理」：线上有、本地没有的文件都是该删的残留
    （插件下架后目录会留在仓库里，索引不再引用它）。
    """
    status, body = request(
        "GET", "/repos/%s/%s/git/trees/%s?recursive=1" % (owner, repo, branch), token
    )
    if status != 200 or not isinstance(body, dict):
        print("  ! 读取远端文件树失败：%s %s" % (status, body), file=sys.stderr)
        return []
    return [
        entry.get("path", "")
        for entry in body.get("tree", [])
        if entry.get("type") == "blob"
    ]


def main(argv):
    parser = argparse.ArgumentParser()
    parser.add_argument("--owner", required=True, help="Gitee 用户名")
    parser.add_argument("--repo", required=True, help="仓库名")
    parser.add_argument("--source", default=None, help="本地仓库目录")
    parser.add_argument("--description", default="Kotion 插件市场仓库")
    parser.add_argument(
        "--prune",
        action="append",
        default=[],
        metavar="PATH",
        help="删除仓库里的这个路径（可重复），用于清理多余文件",
    )
    parser.add_argument(
        "--prune-extra",
        action="store_true",
        help="同步式清理：删掉线上有、本地目录里没有的文件（插件下架后的残留）",
    )
    parser.add_argument(
        "--skip-upload",
        action="store_true",
        help="只做清理与校验，不重新上传（线上已经是最新时用）",
    )
    args = parser.parse_args(argv[1:])

    token = os.environ.get("GITEE_TOKEN", "").strip()
    if not token:
        print("缺少 GITEE_TOKEN 环境变量", file=sys.stderr)
        return 2

    here = os.path.dirname(os.path.abspath(__file__))
    root = os.path.abspath(os.path.join(here, "..", "..", ".."))
    source = os.path.abspath(
        args.source or os.path.join(root, "tools", "kotion", "examples", "repo")
    )
    if not os.path.isdir(source):
        print("本地仓库目录不存在：" + source, file=sys.stderr)
        return 2

    status, info = request("GET", "/user", token)
    if status != 200:
        print("令牌校验失败：%s %s" % (status, info), file=sys.stderr)
        return 1
    owner = info.get("login") or args.owner
    print("令牌所属账号：" + owner)
    if owner.lower() != args.owner.lower():
        print("  （与 --owner %s 不同，仓库会建在 %s 名下）" % (args.owner, owner))

    status, repo = request("GET", "/repos/%s/%s" % (owner, args.repo), token)
    if status == 404:
        status, repo = request(
            "POST",
            "/user/repos",
            token,
            {
                "name": args.repo,
                "path": args.repo,
                "description": args.description,
                "private": False,
                "auto_init": True,
                "default_branch": "master",
            },
        )
        if status not in (200, 201):
            print("建仓失败：%s %s" % (status, repo), file=sys.stderr)
            return 1
        print("已创建公开仓库：%s/%s" % (owner, args.repo))
    elif status == 200:
        print("仓库已存在：%s/%s" % (owner, args.repo))
        if isinstance(repo, dict) and repo.get("private"):
            print("  ! 这个仓库是私有的，App 匿名拉不到，需要改成公开", file=sys.stderr)
            return 1
    else:
        print("查询仓库失败：%s %s" % (status, repo), file=sys.stderr)
        return 1

    failed = 0
    if args.skip_upload:
        print("跳过上传（--skip-upload）")
    for rel, full in collect(source):
        if args.skip_upload:
            break
        result = upload_one(owner, args.repo, rel, full, token)
        if result == "失败":
            failed += 1
        else:
            print("  %s %s" % (result, rel))

    for rel in args.prune:
        result = delete_one(owner, args.repo, rel, token)
        if result == "失败":
            failed += 1
        print("  %s %s" % (result, rel))

    if args.prune_extra:
        local = {rel for rel, _full in collect(source)}
        for remote in remote_blobs(owner, args.repo, token):
            if remote in local:
                continue
            result = delete_one(owner, args.repo, remote, token)
            if result == "失败":
                failed += 1
            print("  %s %s（线上残留）" % (result, remote))

    raw_base = "https://gitee.com/%s/%s/raw/master/" % (owner, args.repo)
    print("")
    print("仓库地址：https://gitee.com/%s/%s" % (owner, args.repo))
    print("App 里填的仓库地址：%s" % raw_base)

    # 匿名回读：证明 App 侧不需要任何凭据
    for name in ("index.json", "repository.json"):
        url = raw_base + name
        try:
            with urllib.request.urlopen(url, timeout=30) as resp:
                print("  匿名可拉 %s -> HTTP %d（%d 字节）" % (name, resp.status, len(resp.read())))
        except Exception as exc:  # noqa: BLE001 - 只是回读校验，报错即可
            print("  ! 匿名回读失败 %s：%s" % (name, exc), file=sys.stderr)

    # 按索引逐个核对线上制品的 sha256：这是 App 真正会做的校验，提前发现不一致
    try:
        bad = verify_remote(raw_base)
        if bad:
            print("  ! %d 个制品与索引不一致，App 侧会拒绝安装" % bad, file=sys.stderr)
            failed += bad
        else:
            print("  线上制品与索引摘要全部一致")
    except Exception as exc:  # noqa: BLE001 - 回读校验失败要报出来，但不影响已完成的写入
        print("  ! 制品回读校验失败：%s" % exc, file=sys.stderr)

    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
