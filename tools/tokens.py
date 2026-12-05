#!/usr/bin/env python3
"""Estimate the plugin's size the way the Plugin Hub review bot counts it.

The Hub's automatic review skips any plugin over 200k tokens, which leaves it
waiting on a human. The bot skips comments, resources, test sources and the
README, so this reads only src/main/java, strips comments, collapses
whitespace outside string literals, and takes chars/4. That raw figure runs
low against the bot, so it is scaled by CALIBRATION, measured once on GIM
Utilities: the bot reported 204k tokens on runelite/plugin-hub#20149 where the
raw estimate was RAW_AT_BOT_COUNT (GIM commit 4432260, PR #79).

Usage:
  python3 tools/tokens.py              # working tree, delta vs origin/main
  python3 tools/tokens.py --base REF   # delta vs another git ref
  python3 tools/tokens.py --top 15     # also list the biggest files
  python3 tools/tokens.py --check      # exit 1 over the limit (preflight)
"""
import argparse
import os
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = "src/main/java"
BOT_COUNT = 204_000
RAW_AT_BOT_COUNT = 178_162
CALIBRATION = BOT_COUNT / RAW_AT_BOT_COUNT
LIMIT = 200_000
WARN_AT = 190_000


def comment_end(src, i):
    """Index just past the comment starting at i, or None when none starts there."""
    n = len(src)
    if src.startswith("//", i):
        j = src.find("\n", i)
        return n if j < 0 else j
    if src.startswith("/*", i):
        j = src.find("*/", i + 2)
        return n if j < 0 else j + 2
    return None


def literal_end(src, i):
    """Index just past the text block or string/char literal starting at i, or None."""
    n = len(src)
    if src.startswith('"""', i):
        j = src.find('"""', i + 3)
        return n if j < 0 else j + 3
    quote = src[i]
    if quote not in "\"'":
        return None
    j = i + 1
    while j < n and src[j] != quote:
        j += 2 if src[j] == "\\" else 1
    return min(j + 1, n)


def strip(src):
    """Drop comments and collapse whitespace runs outside literals."""
    out = []
    i, n = 0, len(src)
    pending_space = False
    while i < n:
        end = comment_end(src, i)
        if end is not None or src[i].isspace():
            pending_space = True
            i = end if end is not None else i + 1
            continue
        if pending_space and out:
            out.append(" ")
        pending_space = False
        end = literal_end(src, i) or i + 1
        out.append(src[i:end])
        i = end
    return "".join(out)


def worktree_files():
    files = {}
    for dirpath, _, names in os.walk(os.path.join(ROOT, SRC)):
        for name in names:
            if name.endswith(".java"):
                path = os.path.join(dirpath, name)
                with open(path, encoding="utf-8") as f:
                    files[os.path.relpath(path, ROOT)] = f.read()
    return files


def ref_files(ref):
    names = subprocess.run(
        ["git", "ls-tree", "-r", "--name-only", ref, SRC],
        cwd=ROOT, capture_output=True, text=True, check=True).stdout.split()
    files = {}
    for name in names:
        if name.endswith(".java"):
            files[name] = subprocess.run(
                ["git", "show", f"{ref}:{name}"],
                cwd=ROOT, capture_output=True, text=True, check=True).stdout
    return files


def raw_tokens(files):
    return {name: len(strip(src)) / 4 for name, src in files.items()}


def verdict(estimate):
    """The one-line result preflight prints, and whether it is a failure."""
    if estimate > LIMIT:
        return f"over the Hub's automatic-review limit: ~{estimate:,.0f} tokens > {LIMIT:,}", True
    if estimate >= WARN_AT:
        return f"WARNING near the Hub's automatic-review limit: ~{estimate:,.0f} tokens (warn at {WARN_AT:,}, limit {LIMIT:,})", False
    return f"~{estimate:,.0f} tokens, under the Hub's {LIMIT:,} automatic-review limit", False


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--base", default="origin/main")
    parser.add_argument("--top", type=int, default=0)
    parser.add_argument("--check", action="store_true", help="only the verdict; exit 1 over the limit")
    args = parser.parse_args()

    now = raw_tokens(worktree_files())
    estimate = sum(now.values()) * CALIBRATION
    line, over = verdict(estimate)
    if args.check:
        print(line)
        return 1 if over else 0

    print(f"raw chars/4:     {sum(now.values()):,.0f}")
    print(f"bot estimate:    {estimate:,.0f}  (limit {LIMIT:,}, target < {WARN_AT:,})")
    try:
        base = sum(raw_tokens(ref_files(args.base)).values())
        delta = estimate - base * CALIBRATION
        print(f"vs {args.base}: {base * CALIBRATION:,.0f} -> delta {delta:+,.0f}")
    except (subprocess.CalledProcessError, OSError):
        print(f"(no base ref {args.base})", file=sys.stderr)
    if args.top:
        print()
        for name, tok in sorted(now.items(), key=lambda kv: -kv[1])[:args.top]:
            print(f"{tok * CALIBRATION:9,.0f}  {os.path.basename(name)}")
    print(line)
    return 1 if over else 0


if __name__ == "__main__":
    sys.exit(main())
