#!/usr/bin/env python3
"""Audit the delivered YCSOpen router's bounded repository-learning contract."""

from __future__ import annotations

import argparse
import json
import re
import subprocess
from pathlib import Path, PurePosixPath


REQUIRED_CATEGORIES = {
    "build",
    "runtime",
    "lifecycle",
    "config",
    "concurrency",
    "security",
    "diagnostics",
    "compatibility",
    "agent-tools",
    "repo-specific",
}
REQUIRED_DIMENSIONS = {
    "implementation_anchors",
    "mechanical_controls",
    "risk_promotion",
    "runtime_forward_eval_fixture",
    "cross_repository_closure",
    "drift_self_improve",
}
REQUIRED_CAPABILITY_FIELDS = {
    "id",
    "category",
    "task_family",
    "trigger_examples",
    "authority",
    "entrypoints",
    "state_or_resource_model",
    "proof",
    "route_eval_ids",
    "disposition",
    "current_state",
    "evidence",
    "merge_split_rationale",
    "reason",
}


def read_json(path: Path, problems: list[str]) -> dict:
    try:
        value = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as error:
        problems.append(f"unreadable JSON {path}: {error}")
        return {}
    if not isinstance(value, dict):
        problems.append(f"JSON object required: {path}")
        return {}
    return value


def confined_existing_path(repo: Path, raw: str, problems: list[str], label: str) -> None:
    candidate = Path(raw.split("#", 1)[0])
    if candidate.is_absolute():
        problems.append(f"{label} must be repository-relative: {raw}")
        return
    resolved = (repo / candidate).resolve()
    try:
        resolved.relative_to(repo.resolve())
    except ValueError:
        problems.append(f"{label} escapes repository root: {raw}")
        return
    if not resolved.exists():
        problems.append(f"{label} missing: {raw}")


def nonempty_list(value: object) -> bool:
    return isinstance(value, list) and any(str(item).strip() for item in value)


def require_existing_paths(repo: Path, value: object, problems: list[str], label: str) -> None:
    if not nonempty_list(value):
        problems.append(f"{label} must be a nonempty path list")
        return
    for raw in value:
        confined_existing_path(repo, str(raw), problems, label)


def confined_existing_revision_path(
    repo: Path, revision: str, raw: str, problems: list[str], label: str
) -> None:
    candidate = PurePosixPath(raw.split("#", 1)[0])
    if candidate.is_absolute():
        problems.append(f"{label} must be repository-relative at fixed revision: {raw}")
        return
    if not candidate.parts or candidate == PurePosixPath("."):
        problems.append(f"{label} must name a path at fixed revision: {raw}")
        return
    if ".." in candidate.parts:
        problems.append(f"{label} escapes fixed revision: {raw}")
        return
    if subprocess.run(
        ["git", "-C", str(repo), "cat-file", "-e", f"{revision}:{candidate.as_posix()}"],
        check=False,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    ).returncode:
        problems.append(f"{label} missing from fixed revision: {raw}")


def require_existing_revision_paths(
    repo: Path, revision: str, value: object, problems: list[str], label: str
) -> None:
    if not nonempty_list(value):
        problems.append(f"{label} must be a nonempty path list")
        return
    for raw in value:
        confined_existing_revision_path(repo, revision, str(raw), problems, label)


def revision_exists(repo: Path, revision: str) -> bool:
    return subprocess.run(
        ["git", "-C", str(repo), "cat-file", "-e", f"{revision}^{{commit}}"],
        check=False,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    ).returncode == 0


def audit(repo: Path, router: str) -> list[str]:
    problems: list[str] = []
    repo = repo.resolve()
    root = repo / "skills" / router
    required_files = [
        root / "SKILL.md",
        root / "agents" / "openai.yaml",
        root / "references" / "capability-coverage.json",
        root / "references" / "skill-depth.md",
        root / "references" / "skill-depth.json",
        root / "evals" / "evals.json",
    ]
    for path in required_files:
        if not path.is_file():
            problems.append(f"required artifact missing: {path.relative_to(repo)}")
    if problems:
        return problems

    coverage = read_json(root / "references" / "capability-coverage.json", problems)
    depth = read_json(root / "references" / "skill-depth.json", problems)
    evals_payload = read_json(root / "evals" / "evals.json", problems)
    payloads = (coverage, depth, evals_payload)
    if any("REPLACE_WITH_" in json.dumps(payload, ensure_ascii=False) for payload in payloads):
        problems.append("learning artifact contains an unresolved template placeholder")

    if coverage.get("schema_version") != 2:
        problems.append("capability coverage schema_version must be 2")
    revision = str(coverage.get("fixed_revision", ""))
    valid_revision = bool(re.fullmatch(r"[0-9a-f]{40}", revision))
    if not valid_revision:
        problems.append("capability coverage must name the full fixed revision")
    elif not revision_exists(repo, revision):
        problems.append("capability coverage fixed revision does not name an existing commit")
        valid_revision = False
    if depth.get("fixed_revision") != revision:
        problems.append("depth fixed revision does not match capability coverage")
    if evals_payload.get("fixed_revision") != revision:
        problems.append("eval fixed revision does not match capability coverage")

    categories = coverage.get("categories")
    if not isinstance(categories, list):
        problems.append("capability coverage categories must be a list")
        categories = []
    category_by_name = {str(row.get("name", "")): row for row in categories if isinstance(row, dict)}
    if set(category_by_name) != REQUIRED_CATEGORIES:
        problems.append("capability coverage must declare exactly the ten required categories")

    surfaces = coverage.get("surface_inventory")
    capabilities = coverage.get("capabilities")
    if not isinstance(surfaces, list) or not isinstance(capabilities, list):
        problems.append("surface inventory and capabilities must both be lists")
        surfaces, capabilities = [], []
    surface_by_id = {str(row.get("id", "")): row for row in surfaces if isinstance(row, dict)}
    capability_by_id = {str(row.get("id", "")): row for row in capabilities if isinstance(row, dict)}
    for name, category in category_by_name.items():
        if category.get("status") not in {"covered", "not-applicable"}:
            problems.append(f"category {name} has invalid status")
        require_existing_paths(repo, category.get("evidence"), problems, f"category {name} evidence")
        for surface_id in category.get("surface_ids", []):
            surface = surface_by_id.get(str(surface_id))
            if not surface or surface.get("category") != name:
                problems.append(f"category {name} has invalid surface mapping: {surface_id}")
        for capability_id in category.get("capability_ids", []):
            capability = capability_by_id.get(str(capability_id))
            if not capability or capability.get("category") != name:
                problems.append(f"category {name} has invalid capability mapping: {capability_id}")
    if set(surface_by_id) != {str(item) for row in category_by_name.values() for item in row.get("surface_ids", [])}:
        problems.append("surface inventory is not exactly owned by category rows")
    if set(capability_by_id) != {str(item) for row in category_by_name.values() for item in row.get("capability_ids", [])}:
        problems.append("capability inventory is not exactly owned by category rows")

    evals = evals_payload.get("evals")
    if evals_payload.get("fixture_visibility") != "public":
        problems.append("eval suite must be explicitly labelled as public fixtures")
    hidden_forward_eval = evals_payload.get("hidden_forward_eval")
    if not isinstance(hidden_forward_eval, dict) or hidden_forward_eval.get("availability") != "not-provisioned":
        problems.append("eval suite must state the hidden forward-eval disposition")
    if not isinstance(evals, list):
        problems.append("eval suite must contain an eval list")
        evals = []
    eval_by_id = {str(row.get("id", "")): row for row in evals if isinstance(row, dict)}
    if len(eval_by_id) != len(evals):
        problems.append("eval ids must be nonempty and unique")
    for eval_id, row in eval_by_id.items():
        if row.get("status") not in {"executed-pass", "executed-fail", "prepared-not-executed"}:
            problems.append(f"eval {eval_id} has invalid status")
        if row.get("visibility") != "public-fixture":
            problems.append(f"eval {eval_id} must be labelled as a public fixture")
        for field in ("prompt", "expected_route", "forbidden_routes", "invariants", "proof", "oracle_source"):
            value = row.get(field)
            if isinstance(value, list):
                valid = nonempty_list(value)
            else:
                valid = bool(str(value).strip())
            if not valid:
                problems.append(f"eval {eval_id} lacks {field}")
        confined_existing_path(repo, str(row.get("oracle_source", "")), problems, f"eval {eval_id} oracle source")

    for surface_id, surface in surface_by_id.items():
        if surface.get("status") not in {"present", "not-present", "not-authorized"}:
            problems.append(f"surface {surface_id} has invalid status")
        require_existing_paths(repo, surface.get("entrypoints"), problems, f"surface {surface_id} entrypoint")
        require_existing_paths(repo, surface.get("evidence"), problems, f"surface {surface_id} evidence")
        for capability_id in surface.get("capability_ids", []):
            if capability_id not in capability_by_id:
                problems.append(f"surface {surface_id} references unknown capability {capability_id}")

    for capability_id, capability in capability_by_id.items():
        missing = [field for field in REQUIRED_CAPABILITY_FIELDS if field not in capability]
        if missing:
            problems.append(f"capability {capability_id} lacks required fields: {', '.join(sorted(missing))}")
            continue
        for list_field in ("trigger_examples", "authority", "entrypoints", "proof", "evidence"):
            if not nonempty_list(capability.get(list_field)):
                problems.append(f"capability {capability_id} lacks {list_field}")
        require_existing_paths(repo, capability.get("authority"), problems, f"capability {capability_id} authority")
        require_existing_paths(repo, capability.get("entrypoints"), problems, f"capability {capability_id} entrypoint")
        require_existing_paths(repo, capability.get("evidence"), problems, f"capability {capability_id} evidence")
        route_ids = capability.get("route_eval_ids", [])
        if not isinstance(route_ids, list) or not route_ids:
            problems.append(f"capability {capability_id} lacks route evals")
        for route_id in route_ids if isinstance(route_ids, list) else []:
            if route_id not in eval_by_id:
                problems.append(f"capability {capability_id} references unknown eval {route_id}")
        if capability.get("disposition") == "router":
            if capability.get("primary_home") != router:
                problems.append(f"router capability {capability_id} has an invalid primary home")
            if not any(eval_by_id.get(str(route_id), {}).get("status") == "executed-pass" for route_id in route_ids):
                problems.append(f"router capability {capability_id} lacks an executed route probe")

    if set(depth.get("dimensions", {})) != REQUIRED_DIMENSIONS:
        problems.append("depth contract must declare exactly six dimensions")
    if depth.get("router") != router:
        problems.append("depth contract router identity does not match requested router")
    if valid_revision:
        require_existing_revision_paths(
            repo,
            revision,
            depth.get("implementation_anchor_paths"),
            problems,
            "depth implementation anchor",
        )
    if depth.get("delivered_packages") != [router]:
        problems.append("depth contract must scope this learning delivery to its router package")
    records = depth.get("skills")
    if not isinstance(records, list) or [row.get("name") for row in records if isinstance(row, dict)] != [router]:
        problems.append("depth contract must contain exactly the delivered router record")
    else:
        record = records[0]
        if record.get("level") not in {"L1", "L2", "L3"}:
            problems.append("router record has invalid validation level")
        for authority in record.get("authority", []):
            confined_existing_path(repo, str(authority), problems, "router authority")
        require_existing_paths(repo, record.get("entrypoints"), problems, "router entrypoint")
        if not all(str(control).startswith(("executed-pass:", "executed-fail:", "observed-not-executed:")) for control in record.get("mechanical_controls", [])):
            problems.append("router mechanical controls require execution statuses")
        for eval_id in record.get("forward_eval_ids", []):
            if eval_id not in eval_by_id:
                problems.append(f"router references unknown forward eval {eval_id}")

    router_text = (root / "SKILL.md").read_text(encoding="utf-8")
    for marker in ("skill-depth", "evals/evals.json", "audit_skill_depth.py"):
        if marker not in router_text:
            problems.append(f"router does not link {marker}")
    if router not in (repo / "skills" / "SKILL.md").read_text(encoding="utf-8"):
        problems.append("repository entry skill does not link the router")
    return problems


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--repo", required=True, type=Path)
    parser.add_argument("--router", required=True)
    args = parser.parse_args()
    problems = audit(args.repo, args.router)
    print(json.dumps({"status": "failed" if problems else "ok", "problems": problems}, indent=2))
    return 1 if problems else 0


if __name__ == "__main__":
    raise SystemExit(main())
