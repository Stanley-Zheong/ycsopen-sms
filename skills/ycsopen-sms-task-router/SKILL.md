---
name: ycsopen-sms-task-router
description: Use when a ycsopen-sms engineering request, issue, CI failure, or code signal could span GSD delivery, Java services, Flyway, React UI, protected data, SMS routing/protocols, or test evidence and the first owning workflow is unclear.
---

# YCSOpen SMS task router

Use this after `skills/SKILL.md` when the request does not already name a
narrower owner. It is a routing skill, not a replacement for a phase contract,
service owner, migration, or runtime proof.

## Route by the next authoritative artifact

| Request signal | Primary home | First proof |
| --- | --- | --- |
| A report, trace, HTTP exchange, or screenshot does not yet establish the failing owner | [`../issue-evidence/SKILL.md`](../issue-evidence/SKILL.md) | Falsifiable trigger-to-owner statement in the active phase or issue evidence |
| A scoped change crosses API, async delivery, persistence, billing, permissions, or UI | [`../feature-delivery-guardrails/SKILL.md`](../feature-delivery-guardrails/SKILL.md) | Active phase ownership/state/regression matrices and its entry gate |
| A Flyway SQL file, migration version, migration failure, backport, or schema compatibility is involved | [`../flyway-migration/SKILL.md`](../flyway-migration/SKILL.md) | `SCHEMA-CLAIMS.md`, fresh-schema result, and migration test |
| The request is limited to a Java/JUnit behavior proof | [`../java-unit-testing/SKILL.md`](../java-unit-testing/SKILL.md) | Nearest owning JUnit test and `mvn -f core/pom.xml test` |
| A React page, shared console component, selector, browser state, or UI contract changes | [`../ui-design/SKILL.md`](../ui-design/SKILL.md) | Active UI contract, `data-testid` inventory, and required browser evidence |
| The next artifact is a testcase, fixture, Playwright spec, run report, failure classification, or QA verdict | [`../v2/test-lifecycle/SKILL.md`](../v2/test-lifecycle/SKILL.md) | Its `target`, `baseline`, `oracle`, `deliverable`, and `owner_skill` result |
| A commit or pull request needs read-only correctness/security/contract review | [`../code-review/SKILL.md`](../code-review/SKILL.md) | Severity-ordered findings from the complete scoped diff |
| A completed task exposes a repeatable skill gap | [`../self-skills-improve/SKILL.md`](../self-skills-improve/SKILL.md) | Bounded pre-outcome artifact and one durable update/no-update disposition |

Protected-data, key lifecycle, object capability, tenant/message state-machine,
CMPP, retry/recovery, and cross-provider delivery work remain code-owned
high-risk loops. Start with the active phase plus the authority anchors in the
depth guide; do not infer a shortcut from this router. A missing L2/L3 replay
is a boundary on the claim, not permission to improvise the lifecycle.

## Coverage and drift controls

Read [`references/skill-depth.md`](references/skill-depth.md) when selecting a
route whose authority, risk, cross-repository boundary, or proof is uncertain.
The machine-readable [capability ledger](references/capability-coverage.json)
records the fixed-revision coverage. [`evals/evals.json`](evals/evals.json)
contains public contract fixtures. No hidden forward evaluator was available
for this delivery; the prepared forward case is labelled as a public fixture
and is not an execution claim.

Run the structural gate from the repository root before changing this router:

```bash
python3 skills/ycsopen-sms-task-router/scripts/audit_skill_depth.py --repo . --router ycsopen-sms-task-router
```

On route failure, path drift, review correction, or eval regression, preserve
the evidence first and invoke `self-skills-improve`; write only the primary
home selected there.
