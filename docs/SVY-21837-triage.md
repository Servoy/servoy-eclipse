# Triage Report — SVY-21837

**Verdict:** PROCEED

## Reported problem
case-review and the SDD `code-review` phases report bugs and regressions as arguments, not evidence.
- `regression.md` ends each finding with "How to verify", and `synthesis.md` step 4 "verifies" findings by reading code.
- The SDD `code-review` phases list Blocking bugs as prose scenarios.
- The reviewer proves findings by hand. A plausible finding looks the same as a real one, false positives cost time and trust, and a reviewed fix leaves no regression test behind.

## Root-cause assessment
This is a missing capability, not a defect. The review pipelines have no step that turns a finding into an executable proof.

Where the work lives (checked on disk):
- The affected files are in `skills/` of this repo (servoy-eclipse, branch `master`), next to this triage and the spec. The run was started from the Servoy-Copilot working tree, which holds none of them:
  - `case-review/SKILL.md` (Phase F "Dig deeper on one finding", around line 448 and 477)
  - `case-review/phases/{regression,synthesis,context}.md`
  - `sdd-java-eclipse`, `sdd-java-plain` and `sdd-angular`: each has `SKILL.md` (Phase 3 gate with "Auto-fix", around line 263 to 293 in sdd-java-eclipse) and `phases/code-review.md`
  - a new skill directory (for example `skills/prove-finding/`)
- The run was started from the Servoy-Copilot branch `SVY-21839-reject-unknown-tool-arguments`, which is unrelated to this change. Its `git log` shows nothing related to SVY-21837.
- Rules already in the skills that the change has to respect:
  - case-review `SKILL.md` (line ~623 before the change): "never pushes and never edits source files". The proposal keeps reviewed code read-only and has the proof skill create only a new test, behind the orchestrator's consent gates.
  - `context.md` does not record how to run a single test. Neither do the SDD project-context files. This repo's `project-context.md` does document the runners (`eclipse-ide_runJUnitTests`, `eclipse-pde_runJUnitPluginTests`, the `plainjunit`/`integrationpde` split), which supports the ticket's "lean towards `context.md`" answer.

## Ticket premise check
- The premise holds. A failing test that encodes the claim is stronger evidence than reading code. The test-writing conventions already exist in the project contexts: same package, mocks, no reflection on `final` fields, JUnit 6, no `Assume`.
- The ticket asks for a lot at once: a new skill, changes to case-review (synthesis and Phase F), and changes to three SDD skills. The pieces are separable. The proof skill and the case-review wiring can land first, and the SDD wiring second, to keep the review diff manageable.
- Risks the spec needs to settle:
  - **"Proven" semantics.** The test must fail on the assertion that encodes the claim. A compile error, setup error or missing mock is not a proof. The skill has to classify failures (assertion failure vs error) from the runner output.
  - **Cost of integration runs.** Each run starts the integration runner (in Servoy repos, a Developer) and takes minutes, so the skill must batch integration proofs into one run.
  - **Checkout guard.** In case-review the working tree may not match the reviewed commits (the ticket puts the existing source-reader gap out of scope). The guard needs a concrete check, for example comparing HEAD or the diff with the reviewed range.
  - **Consent and write safety.** The skill must write only new files, refuse when the target exists, ask before delete/keep/attach/commit, and default to delete. It must not post to Jira or commit without showing the exact text and getting a separate yes.
  - **Security proofs.** Mocks only, no network, no destructive payloads. Anything else is `Unprovable`.
  - **SDD pipeline isolation.** A kept proof lands in the working tree. The open question is whether it counts as `TEST_FILES` and goes through test review. Test generation must stay isolated from review findings. Phase 6 owns the commit, so the proof skill must not offer "commit" inside SDD.

## Approaches considered
1. **Full scope as written.** One new skill, with case-review and all three SDD skills wired to it.
   - Pros: matches the acceptance criteria and gives consistent behaviour everywhere.
   - Cons: a large change across about 10 skill files, and the three SDD variants must stay in sync.
2. **Phased delivery.** Do the proof skill plus case-review (synthesis, Phase F, context) first, then the SDD wiring (3 × `code-review.md` and `SKILL.md`) as a follow-up under the same case or a sub-task.
   - Pros: the case-review path is read-only and low-risk to validate. The SDD gate and Auto-fix contract changes are the riskiest part and can be reviewed separately.
   - Cons: temporarily inconsistent between the two pipelines.
3. **Only add "Proposed proof" text lines, with no skill.** Reviewers get a test idea, runner and cost, but nothing runs the proof.
   - Pros: tiny change, no write-safety questions.
   - Cons: does not remove the manual proving, so it misses the point of the ticket.
4. **No code change.**
   - Pros: nothing to maintain.
   - Cons: the false-positive and trust problem stays, and fixes still leave no regression test. The need is real, so this is not recommended.

## Recommendation
PROCEED with approach 1, delivered as approach 2 if the diff is too large for one review.

Open questions from the ticket, with a suggested direction (the human decides):
- **How to run a single test.** Add a "how to run one test" entry to `context.md` / `REPO_CONTEXT`. This follows the ticket's own lean, because that is where the repo's AGENTS.md guidance is already harvested. The proof skill should fall back to asking the user if the entry is missing.
- **Kept proof in SDD.** Keep it outside `TEST_FILES` and test review until Phase 6. This follows "Test generation stays isolated" in the ticket. Once the fix makes it pass, Phase 6 can stage it as a regression test.

Spec items to pin down:
- the exact field names and wording of Proposed proof, Proof status and Unprovable, so synthesis and the SDD review phases agree;
- the proof-skill input/output contract (claim, `file:line`, repo context → status, test source, run output);
- the rating and verdict recomputation when a finding is `Not reproduced` (case-review "Dropped findings"; SDD verdict becomes `APPROVED` if no Blocking findings remain);
- the failure-classification rule for `Proven`;
- the checkout-guard mechanism;
- the user prompts for delete, keep, attach and commit;
- the skill name.

Verification can only be manual: run case-review and an SDD review on a known-buggy change and confirm each acceptance criterion. These are skill (markdown) files, so there is no compile or unit-test loop.

## Git history findings
- Recent history in `servoy-eclipse/skills` (`76cc8ba916`, `acef0ffad5`, ...) touches skill structure and conventions. `acef0ffad5` (SVY-21640) removed Java reflection from the SDD code and test generation, so the proof skill's conventions must stay consistent with it.
- No earlier commit or doc for SVY-21837 in either repo. The Servoy-Copilot branch the run was started from has no related work; its HEAD `58ec50cc` is SVY-21839 (rejecting unknown MCP tool arguments), which is unrelated.
- The Jira ticket has no comments and no linked issues.
