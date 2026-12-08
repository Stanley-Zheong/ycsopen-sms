#!/usr/bin/env python3
"""Repository-native quick validation for a packaged YCSOpen skill."""

from __future__ import annotations

import argparse
import json
import re
from pathlib import Path


def validate(package: Path) -> list[str]:
    skill_file = package / "SKILL.md"
    problems: list[str] = []
    try:
        text = skill_file.read_text(encoding="utf-8")
    except OSError as error:
        return [f"unreadable SKILL.md: {error}"]

    match = re.match(r"\A---\s*\n(?P<frontmatter>.*?)\n---\s*\n", text, re.DOTALL)
    if not match:
        return ["SKILL.md must begin with YAML frontmatter"]
    if "REPLACE_WITH_" in text:
        problems.append("SKILL.md contains an unresolved template placeholder")

    metadata: dict[str, str] = {}
    for line in match.group("frontmatter").splitlines():
        if ":" not in line:
            continue
        key, value = line.split(":", 1)
        metadata[key.strip()] = value.strip().strip('"').strip("'")

    name = metadata.get("name", "")
    description = metadata.get("description", "")
    if name != package.name:
        problems.append(f"name must equal package directory: {package.name}")
    if not description:
        problems.append("description is required")
    elif not description.startswith("Use when"):
        problems.append("description must start with 'Use when'")
    return problems


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("package", type=Path)
    args = parser.parse_args()
    problems = validate(args.package)
    print(json.dumps({"status": "failed" if problems else "ok", "problems": problems}, indent=2))
    return 1 if problems else 0


if __name__ == "__main__":
    raise SystemExit(main())
