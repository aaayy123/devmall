"""Shared commit/PR validator: do not execute a PR title as a shell command."""
import argparse
import re
from pathlib import Path

p = argparse.ArgumentParser()
g = p.add_mutually_exclusive_group(required=True)
g.add_argument("--file", type=Path)
g.add_argument("--title")
a = p.parse_args()
s = (a.file.read_text(encoding="utf-8-sig") if a.file else a.title).splitlines()
pattern = r"(feat|fix|docs|style|refactor|perf|test|build|ci|chore|security|revert)(\([a-z][a-z0-9-]*\))?!?: \S.*"
if not s or not re.fullmatch(pattern, s[0]) or len(s[0]) > 100:
    p.exit(1, "Expected <type>(<scope>): <summary> (max 100 characters).\n")
print("Conventional title OK")
