# YCSOpen SMS routing depth guide

This guide constrains the router at fixed revision
`04e5f987056257aa9953c832c6dea6bf428de7de`. It is a current-state routing
model, not a claim that every product lifecycle has isolated replay proof.

`implementation_anchor_paths` is the frozen-source boundary: the audit resolves
each path with `git cat-file` at that fixed revision. The delivered router
package and its evidence are current-tree delivery artifacts, so they remain
checked as current repository paths and must never substitute for a historical
implementation anchor.

## Implementation anchors and boundaries

| Capability family | Current authority and first entry | Transition and failure boundary | Strong proof |
| --- | --- | --- | --- |
| GSD delivery | `.planning/ROADMAP.md`, `.planning/EXECUTION-STANDARD.md`, `skills/SKILL.md` | phase entry → owned artifacts → scoped TODO closure → branch/PR | phase validators and the declared test matrix |
| Build and release | `README.md`, `.github/workflows/ci.yml`, `core/pom.xml`, `web/package.json` | source → Maven/Vitest/build/Chrome or Docker lane; a skipped environment lane remains a boundary | the exact command result, not a copied README claim |
| Schema and compatibility | `core/src/main/resources/db/migration/`, `.planning/SCHEMA-OWNERSHIP.md`, `skills/flyway-migration/` | new immutable migration → fresh/existing schema verification → compensation evidence | migration test and declared compatibility proof |
| Protected data | `core/src/main/java/com/ycsopen/sms/core/common/security/`, `core/src/main/resources/security/protected-data-inventory.json` | input → admission → encryption/reference/index → authorized readback or fail-closed | phase-specific integration evidence; no L1 router claim about key/object state |
| Tenant and identity | `core/src/main/java/com/ycsopen/sms/core/service/tenant/`, `core/src/main/java/com/ycsopen/sms/core/service/account/`, `core/src/main/java/com/ycsopen/sms/core/web/controller/` | qualification/access/credential decision → audited state and tenant-scoped readback | owner tests plus API/UI evidence |
| Message delivery and protocol | `core/src/main/java/com/ycsopen/sms/core/service/message/`, `core/src/main/java/com/ycsopen/sms/core/service/routing/`, `core/src/main/java/com/ycsopen/sms/core/service/delivery/`, `core/src/main/java/com/ycsopen/sms/core/cmpp/` | accepted submission → routing/policy → durable task → provider/receipt/final state | owner service/protocol tests and downstream evidence; provider invocation alone is insufficient |
| Operations and compliance | `core/src/main/java/com/ycsopen/sms/core/service/complaint/`, `core/src/main/java/com/ycsopen/sms/core/service/alert/`, `core/src/main/java/com/ycsopen/sms/core/service/statistics/`, `core/src/main/java/com/ycsopen/sms/core/service/uplink/`, `core/src/main/java/com/ycsopen/sms/core/service/unsubscribe/`, `core/src/main/java/com/ycsopen/sms/core/service/webhook/`, `core/src/main/java/com/ycsopen/sms/core/service/billing/` | durable source event → controlled decision/derived view → role-limited readback | owner test plus state-specific API/browser proof |
| UI and automation | `web/src/`, `.planning/UI-TEST-CONTRACT.md`, `web/test/` | obligation → UI inventory/selector → action → independent oracle → cleanup | phase UI validator and required Chrome Playwright lane |

## Risk promotion and cross-repository closure

The router is L1: it only selects existing primary homes verified to exist at
the fixed revision. Its high-risk categories are deliberately `reference` or
`candidate` entries in the capability ledger. Security, persisted state,
migration, retry/recovery, CMPP, and external-provider behavior require the
relevant owner’s stronger evidence before a task may claim correctness.

This repository’s last local authority is its service/model/controller or
protocol adapter. For MySQL, Redis, object storage, HSM/PKCS#11, HTTP providers,
or CMPP peers, the handoff payload is the verified request/state contract and
the final proof owner is the owning integration/acceptance lane. Local compile,
mock, or provider invocation cannot claim downstream execution.

## Mechanical controls and drift

The router contract is structurally checked by
[`../scripts/audit_skill_depth.py`](../scripts/audit_skill_depth.py). A current
route probe is recorded in [`../evals/evals.json`](../evals/evals.json) as a
public fixture; its status is not a substitute for runtime execution. No
hidden forward evaluator was provisioned, so the prepared forward case remains
an explicit execution boundary. Re-run the audit when these change: `skills/`, `AGENTS.md`, `.planning/EXECUTION-STANDARD.md`,
`.planning/ROADMAP.md`, `core/pom.xml`, `web/package.json`,
`.github/workflows/ci.yml`, migration files, or the named service/protocol
roots. Use `self-skills-improve` to compare a route correction before changing
this primary home.
