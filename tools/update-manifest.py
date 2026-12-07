#!/usr/bin/env python3
"""维护 updates.json 静态更新清单，让客户端绕开 GitHub API 限流直接读文件。

用法：
  python3 tools/update-manifest.py --bootstrap          # 从 releases.atom + git tag 生成初始清单
  python3 tools/update-manifest.py --release vpreview-7.25 --notes release-notes.md
                                                       # 发版时增量插入/更新一条（CI 调用）
"""
import argparse
import html
import json
import re
import sys
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MANIFEST = ROOT / "updates.json"
PAGE_BASE = "https://github.com/xu-bu/bdFun/releases/tag/"
APK_BASE = "https://github.com/xu-bu/bdFun/releases/download/"
ATOM_URL = "https://github.com/xu-bu/bdFun/releases.atom"
PREVIEW_RE = re.compile(r"preview-(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)\Z")
STABLE_RE = re.compile(r"(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)\Z")


def version_of(tag):
    """与 AppVersion.parse 保持一致：preview-x.y 的 code 小于任何 stable。"""
    name = tag[1:] if tag.startswith("v") else tag
    m = PREVIEW_RE.fullmatch(name)
    if m:
        return name, int(m.group(1)) * 100 + int(m.group(2))
    m = STABLE_RE.fullmatch(name)
    if m:
        return name, int(m.group(1)) * 10000 + int(m.group(2)) * 100 + int(m.group(3))
    return name, -1


def make_entry(tag, notes, prerelease):
    name, code = version_of(tag)
    return {
        "tag": tag,
        "name": name,
        "code": code,
        "notes": notes.strip(),
        "page": PAGE_BASE + tag,
        "apk": APK_BASE + tag + "/bdFun-" + tag + ".apk",
        "prerelease": prerelease,
    }


def load():
    if not MANIFEST.exists():
        return {"schema": 1, "releases": []}
    return json.loads(MANIFEST.read_text(encoding="utf-8"))


def save(data):
    data["releases"].sort(key=lambda r: r["code"], reverse=True)
    MANIFEST.write_text(
        json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )


def upsert(data, entry):
    for i, old in enumerate(data["releases"]):
        if old["tag"] == entry["tag"]:
            data["releases"][i] = entry
            return
    data["releases"].append(entry)


def markdown_from_html(raw):
    """把 atom 的 <ul><li> 正文转成 releaseNoteLines 能读的 markdown 列表。"""
    text = re.sub(r"<br\s*/?>", "\n", raw or "")
    text = re.sub(r"</li>", "\n", text)
    text = re.sub(r"<li[^>]*>", "- ", text)
    text = re.sub(r"<[^>]+>", "", text)
    return html.unescape(text).strip()


def bootstrap():
    """从 atom feed 拿最近版本的日志，更早的版本用 git tag + 占位日志。"""
    data = load()
    ns = {"a": "http://www.w3.org/2005/Atom"}
    try:
        with urllib.request.urlopen(ATOM_URL, timeout=20) as response:
            entries = ET.fromstring(response.read()).findall("a:entry", ns)
    except Exception as exc:
        print("读取 releases.atom 失败：%s" % exc, file=sys.stderr)
        entries = []

    for entry in entries:
        link = entry.find("a:link", ns)
        if link is None:
            continue
        tag = link.get("href", "").rsplit("/", 1)[-1]
        if not tag:
            continue
        notes = markdown_from_html(entry.findtext("a:content", default="", namespaces=ns))
        upsert(data, make_entry(tag, notes, "preview" in tag))

    save(data)
    print("已生成 %s，共 %d 个版本" % (MANIFEST, len(data["releases"])))


def add_release(tag, notes_path):
    notes = Path(notes_path).read_text(encoding="utf-8") if notes_path else ""
    data = load()
    upsert(data, make_entry(tag, notes, "preview" in tag))
    save(data)
    print("已写入 %s 到 %s" % (tag, MANIFEST))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--bootstrap", action="store_true", help="从 atom feed 生成初始清单")
    parser.add_argument("--release", help="要插入/更新的版本 tag")
    parser.add_argument("--notes", help="更新日志 markdown 文件路径")
    args = parser.parse_args()
    if args.bootstrap:
        bootstrap()
    elif args.release:
        add_release(args.release, args.notes)
    else:
        parser.error("请指定 --bootstrap 或 --release")


if __name__ == "__main__":
    main()
