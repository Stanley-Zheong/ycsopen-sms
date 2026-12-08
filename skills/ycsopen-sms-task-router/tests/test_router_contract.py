import importlib.util
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch


class RouterContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.repository = Path(__file__).resolve().parents[3]
        script_path = cls.repository / "skills" / "ycsopen-sms-task-router" / "scripts" / "audit_skill_depth.py"
        spec = importlib.util.spec_from_file_location("router_audit", script_path)
        assert spec and spec.loader
        cls.audit_module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(cls.audit_module)

    def read_ledger(self, relative_path: str) -> dict:
        return json.loads((self.repository / relative_path).read_text(encoding="utf-8"))

    def audit_with_payloads(self, coverage: dict, depth: dict, evals: dict) -> list[str]:
        payloads = iter((coverage, depth, evals))

        def supplied_payload(_path: Path, _problems: list[str]) -> dict:
            return next(payloads)

        with patch.object(self.audit_module, "read_json", side_effect=supplied_payload):
            return self.audit_module.audit(self.repository, "ycsopen-sms-task-router")

    def test_router_package_exposes_complete_learning_contract(self) -> None:
        package = self.repository / "skills" / "ycsopen-sms-task-router"

        for relative_path in (
            "SKILL.md",
            "agents/openai.yaml",
            "references/capability-coverage.json",
            "references/skill-depth.md",
            "references/skill-depth.json",
            "evals/evals.json",
            "scripts/audit_skill_depth.py",
            "scripts/validate_skill_package.py",
        ):
            self.assertTrue((package / relative_path).is_file(), relative_path)

        entry_skill = (self.repository / "skills" / "SKILL.md").read_text(encoding="utf-8")
        self.assertIn("ycsopen-sms-task-router", entry_skill)

    def test_audit_rejects_missing_anchors_and_inconsistent_fixed_revisions(self) -> None:
        coverage = self.read_ledger("skills/ycsopen-sms-task-router/references/capability-coverage.json")
        depth = self.read_ledger("skills/ycsopen-sms-task-router/references/skill-depth.json")
        evals = self.read_ledger("skills/ycsopen-sms-task-router/evals/evals.json")
        coverage["capabilities"][0]["entrypoints"] = ["missing/entrypoint"]
        coverage["capabilities"][0]["evidence"] = ["missing/evidence"]
        depth["implementation_anchor_paths"] = ["missing/depth-anchor"]
        depth["fixed_revision"] = "0" * 40
        evals["fixed_revision"] = "0" * 40

        problems = self.audit_with_payloads(coverage, depth, evals)

        self.assertTrue(any("entrypoint missing: missing/entrypoint" in problem for problem in problems))
        self.assertTrue(any("evidence missing: missing/evidence" in problem for problem in problems))
        self.assertTrue(
            any(
                "depth implementation anchor missing from fixed revision: missing/depth-anchor" in problem
                for problem in problems
            )
        )
        self.assertTrue(any("depth fixed revision" in problem for problem in problems))
        self.assertTrue(any("eval fixed revision" in problem for problem in problems))

    def test_evals_are_explicitly_public_fixtures(self) -> None:
        evals = self.read_ledger("skills/ycsopen-sms-task-router/evals/evals.json")

        self.assertEqual(evals.get("fixture_visibility"), "public")
        self.assertEqual(evals.get("hidden_forward_eval", {}).get("availability"), "not-provisioned")
        self.assertTrue(all(row.get("visibility") == "public-fixture" for row in evals["evals"]))

    def test_audit_rejects_unknown_fixed_revision(self) -> None:
        coverage = self.read_ledger("skills/ycsopen-sms-task-router/references/capability-coverage.json")
        depth = self.read_ledger("skills/ycsopen-sms-task-router/references/skill-depth.json")
        evals = self.read_ledger("skills/ycsopen-sms-task-router/evals/evals.json")
        unknown_revision = "0" * 40
        coverage["fixed_revision"] = unknown_revision
        depth["fixed_revision"] = unknown_revision
        evals["fixed_revision"] = unknown_revision

        problems = self.audit_with_payloads(coverage, depth, evals)

        self.assertTrue(any("does not name an existing commit" in problem for problem in problems))

    def test_audit_rejects_implementation_anchor_missing_from_fixed_revision(self) -> None:
        coverage = self.read_ledger("skills/ycsopen-sms-task-router/references/capability-coverage.json")
        depth = self.read_ledger("skills/ycsopen-sms-task-router/references/skill-depth.json")
        evals = self.read_ledger("skills/ycsopen-sms-task-router/evals/evals.json")
        depth["implementation_anchor_paths"] = ["skills/ycsopen-sms-task-router/SKILL.md"]

        problems = self.audit_with_payloads(coverage, depth, evals)

        self.assertTrue(
            any(
                "depth implementation anchor missing from fixed revision: skills/ycsopen-sms-task-router/SKILL.md"
                in problem
                for problem in problems
            )
        )

    def test_audit_rejects_escaping_fixed_revision_implementation_anchors(self) -> None:
        coverage = self.read_ledger("skills/ycsopen-sms-task-router/references/capability-coverage.json")
        depth = self.read_ledger("skills/ycsopen-sms-task-router/references/skill-depth.json")
        evals = self.read_ledger("skills/ycsopen-sms-task-router/evals/evals.json")
        depth["implementation_anchor_paths"] = ["../AGENTS.md", "/etc/passwd"]

        problems = self.audit_with_payloads(coverage, depth, evals)

        self.assertTrue(
            any(
                "depth implementation anchor escapes fixed revision: ../AGENTS.md" in problem
                for problem in problems
            )
        )
        self.assertTrue(
            any(
                "depth implementation anchor must be repository-relative at fixed revision: /etc/passwd"
                in problem
                for problem in problems
            )
        )

    def test_ci_validates_changed_router_skills(self) -> None:
        workflow = (self.repository / ".github" / "workflows" / "ci.yml").read_text(encoding="utf-8")
        skills_job = workflow.split("  skills:\n", 1)[1].split("  phase-01-portable:\n", 1)[0]

        self.assertIn("skills: ${{ steps.diff.outputs.skills }}", workflow)
        self.assertIn("skills=true", workflow)
        self.assertIn("Skills / router contracts", workflow)
        self.assertIn("python3 skills/ycsopen-sms-task-router/scripts/audit_skill_depth.py", workflow)
        self.assertIn("python3 -m unittest skills/ycsopen-sms-task-router/tests/test_router_contract.py", workflow)
        self.assertIn("python3 skills/ycsopen-sms-task-router/scripts/validate_skill_package.py", workflow)
        self.assertIn("fetch-depth: 0", skills_job)

    def test_repository_native_quick_validator_rejects_incomplete_frontmatter(self) -> None:
        validator = self.repository / "skills" / "ycsopen-sms-task-router" / "scripts" / "validate_skill_package.py"
        with tempfile.TemporaryDirectory() as temp_directory:
            package = Path(temp_directory) / "incomplete-skill"
            package.mkdir()
            (package / "SKILL.md").write_text("---\nname: incomplete-skill\n---\n", encoding="utf-8")

            result = subprocess.run(
                [sys.executable, str(validator), str(package)],
                check=False,
                capture_output=True,
                text=True,
            )

        self.assertEqual(result.returncode, 1)
        self.assertIn("description", result.stdout)


if __name__ == "__main__":
    unittest.main()
