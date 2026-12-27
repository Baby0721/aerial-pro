#!/usr/bin/env python3
"""Generate the in-app update files for a GitHub Release.

The TV app reads:
  - version.txt : one plain version string, NO trailing newline (a trailing LF makes the
    last segment parse as 0 and the comparison fail).
  - notes.json  : {"releases":[{"v":"x.y","zh":[...],"en":[...]}]}, newest first.

Upstream release bodies are converted with tools/release-notes.py. A local custom-notes
file (plain bullets, one per line) is merged into the current version's entry, so the
Aerial Pro customization (flip clock, rename, update source) is visible to users upgrading
from an older build.

Usage:
  python3 tools/make-update-files.py \
      --version 2.36 \
      --upstream-json upstream-releases.json \
      --custom-notes custom-notes.txt \
      --out-dir dist

If --version is omitted it is read from app/build.gradle.kts (versionName).
"""
import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RELEASE_NOTES = ROOT / "tools" / "release-notes.py"


def read_version_from_gradle() -> str:
    text = (ROOT / "app" / "build.gradle.kts").read_text(encoding="utf-8")
    m = re.search(r'versionName\s*=\s*"([^"]+)"', text)
    if not m:
        raise SystemExit("could not find versionName in app/build.gradle.kts")
    return m.group(1).removeprefix("v").strip()


def semver_key(v: str):
    parts = []
    for seg in re.split(r"[._-]", v.removeprefix("v")):
        num = re.match(r"\d+", seg)
        parts.append(int(num.group()) if num else 0)
    return tuple(parts)


def parse_custom_notes(path: Path):
    """Return (zh, en) bullet lists. Lines starting with 'en:' go to English; the rest Chinese.

    Markdown headings and empty lines are ignored; leading '- ' / '* ' bullets are stripped.
    """
    zh, en = [], []
    for raw in path.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        line = re.sub(r"^\s*[-*]\s+", "", line).strip()
        if not line:
            continue
        m = re.match(r"^(?:en|english)\s*[:：]\s*(.+)$", line, flags=re.IGNORECASE)
        if m:
            en.append(m.group(1).strip())
        else:
            zh.append(line)
    return zh, en


def load_upstream(upstream_json: Path | None):
    """Run release-notes.py over the fetched upstream releases JSON."""
    if not upstream_json or not upstream_json.exists():
        return []
    proc = subprocess.run(
        [sys.executable, str(RELEASE_NOTES)],
        input=upstream_json.read_bytes(),
        capture_output=True,
        check=True,
    )
    data = json.loads(proc.stdout.decode("utf-8"))
    return data.get("releases", [])


def dedupe_append(target: list, additions: list):
    seen = set(target)
    for item in additions:
        if item and item not in seen:
            target.append(item)
            seen.add(item)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--version", help="versionName, e.g. 2.37 (defaults to gradle)")
    ap.add_argument("--upstream-json", help="upstream releases JSON (gh api output)")
    ap.add_argument("--custom-notes", help="plain bullet file for this release")
    ap.add_argument("--out-dir", default="dist")
    args = ap.parse_args()

    version = (args.version or read_version_from_gradle()).removeprefix("v").strip()
    if not re.fullmatch(r"\d+(\.\d+)*", version):
        raise SystemExit(f"invalid version: {version!r}")

    releases = load_upstream(Path(args.upstream_json) if args.upstream_json else None)

    custom_zh, custom_en = [], []
    if args.custom_notes:
        custom_zh, custom_en = parse_custom_notes(Path(args.custom_notes))

    # Merge local customization into the current version's entry.
    current = next((r for r in releases if r.get("v") == version), None)
    if current is None:
        current = {"v": version, "zh": [], "en": []}
        releases.append(current)
    dedupe_append(current.setdefault("zh", []), custom_zh)
    dedupe_append(current.setdefault("en", []), custom_en)

    # If the upstream body had no parseable bullets and no custom notes, keep a minimal line
    # so the update panel still has something to show for this version.
    if not current["zh"] and not current["en"]:
        current["zh"] = [f"已更新到 {version}。"]

    releases.sort(key=lambda r: semver_key(r.get("v", "0")), reverse=True)

    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)

    # version.txt MUST end without a newline; the app parses the last segment as an int.
    (out_dir / "version.txt").write_bytes(version.encode("utf-8"))

    notes = {"releases": releases}
    (out_dir / "notes.json").write_text(
        json.dumps(notes, ensure_ascii=False, separators=(",", ":")),
        encoding="utf-8",
    )

    last_byte = (out_dir / "version.txt").read_bytes()[-1:]
    if last_byte == b"\n":
        raise SystemExit("version.txt must not end with a newline")
    print(f"version.txt: {version} ({(out_dir / 'version.txt').stat().st_size} bytes, no trailing LF)")
    print(f"notes.json: {len(releases)} releases, current={version}")


if __name__ == "__main__":
    main()
