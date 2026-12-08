from pathlib import Path
import unittest


class RouterContractTest(unittest.TestCase):
    def test_router_package_exposes_complete_learning_contract(self) -> None:
        repository = Path(__file__).resolve().parents[3]
        package = repository / "skills" / "ycsopen-sms-task-router"

        for relative_path in (
            "SKILL.md",
            "agents/openai.yaml",
            "references/capability-coverage.json",
            "references/skill-depth.md",
            "references/skill-depth.json",
            "evals/evals.json",
            "scripts/audit_skill_depth.py",
        ):
            self.assertTrue((package / relative_path).is_file(), relative_path)

        entry_skill = (repository / "skills" / "SKILL.md").read_text(encoding="utf-8")
        self.assertIn("ycsopen-sms-task-router", entry_skill)


if __name__ == "__main__":
    unittest.main()
