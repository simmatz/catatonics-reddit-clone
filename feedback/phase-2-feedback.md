# Phase 2 feedback
## Development

All the development requirements were covered.

Password change didn't require the current password for verification (-0.2p).

## Operations

All the operations requirements were covered.

## Documentation

No points deducted. All four scored documentation tasks are covered: cloud deployment (`docs/cicd/deployment.md`), pipeline steps (`docs/cicd/pipeline.md`), database structure (`docs/architecture/database.md`) and authentication (`docs/architecture/authentication.md`).

Note (no deduction): XSS mitigation is only a passing mention in `phase2-summary.md`; it is a required lab-guide topic, but outside the four scored documentation tasks, so no points are deducted here. Document it properly (escaping, CSP headers, why `innerHTML` is avoided).

- **AI usage (mandatory):** documented in `docs/ai/ai-usage.md`, but very thin ("some of us used it"). Name who used AI for what, as the other teams do.

## Analysis

The phase 2 table is filled in sensibly and the "not yet implemented" explanation for change failure rate and time to restore is valid, but the document is still a plan: it reports no measured values and describes the dashboard panels in the future tense. You have production now, so add at least the deployment-frequency and lead-time numbers you can already read from GitLab (-0.25p).

No points deducted from the stack analysis. The predictions are revisited with status and VM evidence, the two unpredicted problems (VM memory, WebSocket/image timing) are well explained, and the container-readiness table answers every prompt with a realistic effort estimate.

## Individual points

Every team member was present at the checkpoint and all the questions were answered.
