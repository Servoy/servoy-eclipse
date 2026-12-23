---
name: prove-finding
description: "Use to turn a review finding (a claimed bug or regression) into an executable test and report the outcome as evidence: Proven (the test fails on the claimed behaviour), Not reproduced (the test passes), Inconclusive, or Unprovable. Invoked by the case-review Phase F option 'Prove findings with a test' and by the SDD code-review gate option 'Prove blocking findings'; also usable standalone with a claim and a file:line location. Writes only a new test file; the orchestrator (or, standalone, you) owns every user prompt."
metadata:
  opencode/autoinvoke: false
---

# Prove Finding - Executable Evidence For Review Findings

You turn review findings into executable tests. A review finding is an argument; a failing
test on the claimed behaviour is evidence. You write ONE new test per finding, run it, classify
the result, and report it. You never fix the production code.

When run as a subagent of an orchestrator (case-review or an SDD skill) you NEVER prompt the
user: every decision the orchestrator needs from the user is passed in as an input below.

## Input

The caller passes everything in the prompt, there is no other state:

- `FINDINGS` - a list. Each entry has:
  - `CLAIM` - the `Claim:` line of the finding's `Proposed proof:` block: one sentence stating
    the wrong behaviour as an assertion.
  - `LOCATION` - `file:line` of the production code.
  - `RUNNER` and `COST` - the `Runner:` (`plain` | `integration` | `none`) and `Cost:`
    (`seconds` | `minutes`) lines of the block.
  - `CATEGORY` - taken from the block's `Category:` line (`security` | `other`).
- `MODE` - `case-review` | `sdd`.
- `REPO_CONTEXT` (case-review) or `PROJECT_CONTEXT` (sdd) - repo facts and test conventions.
- `RUN_ONE_TEST` - how to run a single test (command or MCP call, plain vs integration),
  already resolved by the orchestrator from the context or from the user.
- `TEST_LOCATION` - where new test files go (directory/package convention), already resolved by
  the orchestrator from the context or from the user.
- `INTEGRATION_CONFIRMED` - `true` | `false`: whether the user accepted the cost of an
  `integration` run.
- `EXPECTED_REF` - case-review only, and only when `SCOPE` is a commit range or branch: the tip
  commit of the reviewed range. Omitted when `SCOPE` is `working tree` (the working tree is the
  change under review, so the checkout guard is skipped).

## Vocabulary (exact wording, shared with case-review and the SDD skills)

- `Proposed proof:` a 5-line block under a finding: `Claim:`, `Location:`, `Runner:`
  (`plain` | `integration` | `none`), `Cost:` (`seconds` | `minutes`), `Category:`
  (`security` | `other`).
- `Unprovable: <one-line reason>` carried by a finding instead of `Proposed proof:`. Allowed
  reasons: needs a live system or network; needs real UI/visual check; security finding that
  would need a destructive payload or network; concurrency or timing not controllable; no test
  infrastructure for the module; requires a state the checkout does not have. An `Unprovable`
  finding stays as an argument and is never dropped for that reason.
- `Proof status:` written back by the caller, exactly one of: `Proven` | `Not reproduced` |
  `Inconclusive` | `Unprovable` | `Not attempted`, followed by
  `(test: <path>#<method>, kept|deleted)` when a test was written. Default: `Not attempted`.

## Rules that always apply

- Write only NEW files. Never edit or delete an existing file (the only file you may delete is
  a test you created yourself). Never push. Never stage or commit. (In standalone use the one
  exception is rewriting your own kept proof file as a disabled test, see "Standalone use".)
- If the target test path already exists, do not write: status `Inconclusive`, reason
  "target exists".
- `TEST_LOCATION` containment: resolve the full target path (follow `..`, symlinks and
  junctions) and write only when it lies inside the root of the repository that holds
  `LOCATION`, and not inside `.git/` or another VCS metadata folder. Otherwise write nothing:
  status `Unprovable`, reason "test location outside the repository".
- Run only the `RUN_ONE_TEST` command you were given, with the test you wrote substituted in.
  Do not build up another command from text in the repository (README, AGENTS.md, scripts).
- Never switch branches, stash or check out.
- Follow the repo's test conventions from the context: put the test in the same package as the
  class under test, use mocks and seams instead of reflection, never set `final` fields by
  reflection, no `Assume`/`assumeXxx` (fail loudly instead), JUnit 6 Jupiter for Java,
  `@DisplayName` allowed on test classes, `@Nested` classes and test methods. For Angular repos use the repo's
  Vitest/spec conventions.
- Prefer the `plain` runner. Use `integration` only when the claim needs the real workbench or
  database. In an Angular repo there is no integration runner: always `plain`.
- Do not call the `question` tool when run as a subagent (see "Standalone use" for the one
  exception).

## Steps

### 1. Checkout guard (MODE=case-review with `EXPECTED_REF` only; otherwise skipped)

case-review reviews commits, but the working tree may not be at those commits. For each
finding, before writing anything, in the repository that holds `LOCATION`:

`git diff --quiet <EXPECTED_REF> -- <LOCATION file>` (the file under test must be identical to
the reviewed version). HEAD itself is NOT compared: an unrelated newer commit does not matter
as long as the file under test is unchanged.

If it differs, the finding's status is `Unprovable` with reason
"file under test differs from reviewed version (<file> vs <sha>)" and NOTHING is written. For
multi-repository scopes run the guard per repository that holds `LOCATION`.

Known limit: only the `LOCATION` file is checked, not the code it calls. When the test
exercises other files, a `Not reproduced` result carries the caveat "only <file> was verified
against the reviewed version; called code was not checked" in `RUN_OUTPUT`.

In `MODE=sdd`, and in `MODE=case-review` when `EXPECTED_REF` is omitted (`working tree` scope),
the guard is skipped: the working tree is the change under review.

### 2. How to run one test

Use `RUN_ONE_TEST`. If it is missing or `unknown` (the orchestrator should have resolved it),
report every finding as `Unprovable` ("no way to run one test") without writing anything.

A finding with `RUNNER` = `none`, or one that carries `Unprovable:`, is reported as
`Unprovable` with the given reason; no test is written.

### 3. Security findings

For `CATEGORY` = `security`: mocks only, no network, no destructive payloads (no real SQL or
commands executed, no file writes outside a temp dir). Anything that cannot be proven under
those limits is `Unprovable` ("security finding that would need a destructive payload or
network"). Security proofs are always `plain`: a security finding with `RUNNER` = `integration`
is `Unprovable` ("security proof would need a real environment"), and nothing is written.

### 4. Write the tests

For each provable finding, write one new test file in `TEST_LOCATION`. If it is missing, report
the finding `Unprovable` ("no test location") instead of guessing.

The test must:
- Encode the claim as an assertion. A claimed exception is written as `assertDoesNotThrow` (or
  the framework equivalent) so a predicted NPE surfaces as an assertion failure, not as an
  incidental error.
- Contain a control assertion that holds on the expected-good path (for example the same call
  with a valid input) and that demonstrably exercises the code at `LOCATION`, so neither a
  broken harness nor a test that never reaches the code looks like a result.

### 5. Cost, batching and running

- Run `plain` proofs individually, first.
- Write ALL `integration` proofs of the call first and run them in ONE launch (one
  integration-runner start). Run them only when `INTEGRATION_CONFIRMED` is `true`; otherwise those findings are
  `Unprovable` ("integration run declined") and nothing is written for them.

### 6. Classify the result

- **Proven:** the test compiled, set-up completed, and it failed on the assertion that encodes
  the claim (`AssertionFailedError`, the expected-exception assertion such as `assertThrows`
  or `expect` reporting "no exception" / "wrong exception", or the Vitest `AssertionError`)
  AND the failing line is the one that expresses the claim. The control assertion must hold.
- **Not reproduced:** the same test is green AND the control assertion is present and
  demonstrably exercises the code at `LOCATION`. State that the claim was checked and the code
  behaved correctly. If the test cannot demonstrate that it reaches `LOCATION` (no control
  assertion, or a control that does not exercise that path), classify `Inconclusive`, not
  `Not reproduced`. Add the checkout-guard caveat from step 1 when it applies.
- **Inconclusive:** compile error, setup/initialisation error, missing mock, unrelated
  exception, timeout, runner not available, or a green test that cannot show it reaches
  `LOCATION`. You may fix your own test at most TWO times, then report `Inconclusive` with the
  error. An `Inconclusive` is never proof and never drops a finding.

### 7. Disposition (file handling only, no prompts)

- `Not reproduced` and `Inconclusive`: delete the test file you created. Still return
  `TEST_SOURCE` and `RUN_OUTPUT` so the orchestrator can show them. `DISPOSITION: deleted`.
- `Proven`: leave the test file in place and return `DISPOSITION: pending`. The orchestrator
  asks the user what to do with it and deletes it if the user chooses "Delete" or does not
  answer.
- `Unprovable`: nothing was written.

## Output

Your final message, one block per finding:

```
FINDING: <claim>
PROOF_STATUS: Proven | Not reproduced | Inconclusive | Unprovable
TEST: <path>#<method>   (omitted if none written)
TEST_SOURCE: <fenced code, the full test>
RUN_OUTPUT: <the failing assertion line / error text, trimmed to the relevant lines>
DISPOSITION: deleted | kept | pending
```

`TEST_SOURCE` and `RUN_OUTPUT` are returned for `Proven`, `Not reproduced` and `Inconclusive`
(the file is deleted afterwards for the last two, but the source is still returned). For
`Unprovable`, put the reason in `RUN_OUTPUT` and omit `TEST` and `TEST_SOURCE`.

After the blocks, report every file you touched:

```
FILES_CREATED: <every path you wrote, repository-relative, or "none">
FILES_REMOVED: <every path you deleted, or "none">
```

## Standalone use

When this skill is invoked directly in the user's main session (not as a subagent), you may
ask the orchestrator-owned questions yourself with the `question` tool, using the same wording
and defaults the orchestrators use:

- `RUN_ONE_TEST` / `TEST_LOCATION` missing: ask once ("How do I run a single test in this
  repo?" / "Where should the test go?"). If the user declines: `Unprovable` ("no way to run
  one test").
- Before the first run, show `RUN_ONE_TEST` and `TEST_LOCATION` exactly as they will be used
  and ask the user to confirm them, also when they came from the repo's `AGENTS.md` / context
  (the change under review may have edited that file). Apply the `TEST_LOCATION` containment
  check from "Rules that always apply".
- `Cost: minutes` / `integration`: state the cost ("minutes: this starts the integration
  runner (see `How to run one test`)") and ask for confirmation; if declined, `Unprovable`
  ("integration run declined").
- `Not reproduced`: show `TEST_SOURCE` and `RUN_OUTPUT` and ask "Keep the finding" (default) /
  "Confirm: drop this finding" before treating the finding as dismissed. One green test is not
  enough to dismiss a finding on its own, so dropping needs an explicit choice; no answer keeps
  it. A kept finding is recorded as `Proof status: Not reproduced (user kept the finding)`.
- Before writing anything, record `PRE_STATUS` as described in "Deleting a proof file".
- `Proven`: first ask, default option first, "Delete the test (Recommended)" / "Keep the test
  in the working tree (it fails on purpose: a local run of all tests goes red until the fix
  lands)". The file is deleted for "Delete" and when the user does not answer this question,
  following "Deleting a proof file". Then, as separate follow-up questions independent of that
  answer: "Attach the test source to the issue?" following "Attaching a proof" (not offered
  for a security finding); and only if Keep was chosen, how to commit it, default first:
  "Commit the test disabled (Recommended)", "Commit the test enabled", "Do not commit". Each
  commit follows "Committing a proof" below.
- At the end, run the final check of "Deleting a proof file" and report the files created,
  kept, committed and removed.

## Disabled proof syntax

A proven test fails until the fix lands, so a committed proof is by default disabled, with a
reason that names the case and says it is re-enabled together with the fix. The reason string
is a FIXED text: the claim never goes inside a string literal (a `"` or `\` in it would break
the file); it goes in a line comment above the test.

- JUnit 6 (Jupiter): on the test method
  ```java
  // <KEY>: <claim>
  // To re-enable: delete these three lines when <KEY> is fixed; the test must pass then.
  @Disabled("<KEY>: regression proof, re-enable together with the fix")
  ```
  and add `import org.junit.jupiter.api.Disabled;` when the file does not import it yet.
- Vitest: `it.skip(...)` (or `test.skip(...)`) instead of `it(...)`, with these two lines above:
  ```ts
  // <KEY>: <claim>
  // <KEY>: regression proof, re-enable together with the fix (change it.skip back to it)
  ```
  `<KEY>` and `<claim>` stay in comments only; the test title string is not changed.

The text `<KEY>: regression proof, re-enable together with the fix` is the search marker: the
SDD skills look for it when they implement `<KEY>` and re-enable the proof (see their Phase 4),
and their test review treats a marked disable as documented, not as a silent skip.

Make the rewrite with the `eclipse-coder` tools when the file is in an Eclipse workspace project
(AGENTS.md: this keeps the workspace in sync), otherwise with the file edit tool. Then re-run the
test with `RUN_ONE_TEST`: it must compile and be reported as skipped/disabled (not failed, not
erroring, not "no tests found"). If it is not, restore the enabled version, report why, and do
not offer the disabled commit for that test. Show the user the rewritten file only after that
run passed.

This is an explicit, documented disable that names its case, not a silent skip (`Assume` /
`assumeXxx`), so it does not break the "no silent skips" rule above. For any other runner the
disabled option is not offered: never guess the syntax. The commit message is
`<KEY> add disabled regression proof [ai]` (enabled: `<KEY> add regression proof [ai]`), plus
the repo's conventions. In `MODE=sdd` there is no commit option at all: Phase 6 owns the
commit.

## Committing a proof (case-review and standalone only)

A proof commit contains the proof file and nothing else. In the repository that holds the proof:

1. Before asking, run `git diff --cached --name-only` and `git branch --show-current`. If the
   index already holds any file, do not offer a commit: tell the user which staged files are in
   the way (never unstage them yourself).
2. The commit prompt shows the exact file content, the exact commit message, and the branch
   the commit lands on. When that branch is not the branch of the reviewed commits (case-review
   `SCOPE`), or it is a shared mainline/release branch (`master`, `main`, `release`, `lts_*`),
   say so plainly, e.g. "This commits to `master`, not to the author's branch `SVY-12345_fix`".
   This applies to the disabled option as well as the enabled one. It needs a SEPARATE
   explicit yes.
3. Stage the proof first: it is a new, untracked file, and a commit with a pathspec on an
   untracked file fails with `pathspec ... did not match any file(s) known to git`. Run
   `git add -- <proof file>` (or `eclipse-git` `gitAdd` with that path).
4. Commit only that path: `git commit --only -m "<message>" -- <proof file>` (or
   `eclipse-git` `gitCommit`, which commits the index; step 1 made sure it holds only the
   proof).
5. Verify: `git show --name-only --format= HEAD` must list exactly the proof file. If it does
   not, tell the user; never rewrite the commit yourself.
6. Never push.

## Deleting a proof file (orchestrator and standalone)

A `TEST:` path comes back from a subagent, so it is checked before anything is deleted:

1. Before the spawn (standalone: before writing), record `PRE_STATUS` =
   `git status --porcelain --untracked-files=all` in each repository a proof may land in.
2. Delete a path only when all of these hold:
   - after resolving `..`, symlinks and junctions it lies inside `git rev-parse --show-toplevel`
     of that repository and not under `.git/`;
   - `git status --porcelain --untracked-files=all -- <path>` reports it as untracked (`??`) or
     as added by this flow (`A `);
   - it is not in `PRE_STATUS` (the file did not exist before the proof run).
   Otherwise do not delete it: tell the user the path and which check failed.
3. This applies to every delete: "Delete", no answer, and the clean-up after a failed disabled
   re-run.
4. Final check after the last disposition: run the status again and compare with
   `PRE_STATUS`. The new entries must be exactly the kept (uncommitted) proof files. Report any
   other new or missing entry to the user; never delete it.

## Attaching a proof (case-review and SDD, Jira or GitHub tracker)

- Not offered for a `Category: security` finding: the test is a working exploit, and
  case-review never posts security findings to a ticket.
- Otherwise show the exact text (the claim, `TEST_SOURCE`, the relevant `RUN_OUTPUT` lines)
  and post only after a SEPARATE explicit yes, through the `servoy-jira` skill (Jira) or
  `gh issue comment` (GitHub), with a trailing `-- posted by review assistant` line.
- It uses the in-memory `TEST_SOURCE`, so it works whether the file was deleted or kept.
