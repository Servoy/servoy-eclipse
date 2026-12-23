# Review Summary — SVY-21607

Code coverage books all global functions under the active solution's globals.js instead of the module that defines them.

**Risk: LOW** (downgraded from MODERATE after proof tests). The ticket's symptom is fixed on the code path that runs. The one confirmed defect is in `appendGlobalScopeCoverage`, which a normal run does not reach.

**Reviewed scope:**
- `test` repo, branch `release`: `fca25be` (`ServoyJSUnitTestRunner.java` plus a new mock-based unit test).
- `servoy-eclipse`, branch `release`: `737b262156` (docs only).

**Release target:** MATCH. Fix Version 2026.12 is unreleased, and both commits are in `origin/release`.

## Proof results

The proof tests are in `test/j2db_test/src/com/servoy/automation/jsunit/smartclient/ServoyJSUnitTestRunnerGlobalCoverageProofTest.java`. They use real Rhino, the real `JSUnitDebugger` and a real `FlattenedSolution` with an active solution and two modules. They were run with the plain JUnit runner on project `j2db_test`.

| Test | Result | Meaning |
|---|---|---|
| `realDebuggerFillsBySourceHitsForEveryScopeHit_soTheGlobalFallbackIsNotTaken` | pass | The debugger always records scope hits by source as well. `tearDown()` therefore always takes the SVY-21638 by-source path, and the SVY-21607 code `appendGlobalScopeCoverage` is not reached. |
| `bySourcePath_globalsOfActiveAndModule_getTheirOwnRecords` | pass | The ticket scenario: a global function declared in module B is written under `SF:ModB/globals.js`, not under the active solution. |
| `bySourcePath_sameNamedGlobalInTwoModules_getsOneRecordPerModule` | pass | On the path that runs, a global function with the same name in two modules gets one record per module. |
| `fallbackPath_sameNamedGlobalInTwoModules_getsOneRecordPerModule` | **fail** (Proven) | `appendGlobalScopeCoverage` merges `dup()` from ModA and ModB into one `SF:ModA/globals.js` record (`FNDA:2,dup`), and ModB gets no record. This is fallback-only and has no effect on current runs. |

The existing tests pass: `ServoyJSUnitTestRunnerGlobalCoverageTest` (7, mock-based) and `ServoyJSUnitTestRunnerSourceCoverageTest` (6).

The proof test file is kept in the working tree but not committed. It fails on purpose until the fallback is fixed or removed.

## Manual test plan

**Verifying the fix**
1. Create solution A with module B. Declare `foo()` in B's `globals.js`, and write a unit test in A that calls `globals.foo()`.
2. Run A's tests with `-Dservoy.test.coverage-files-path=<dir>` through `ServoyJSUnitTestRunner`.
3. Open `<dir>/A.lcov`. Expect an `SF:B/globals.js` record with `foo`'s lines hit, plus uncovered reachable lines as `DA:<line>,0`, and no `SF:A/globals.js` record holding B's functions.

**Regression checks**
1. Declare `globals.dup()` in two modules. Each module should get its own `SF:` record with its own hits.
2. Use a module whose globals contain callbacks and object-literal methods. Their lines should land in that module's record.
3. Compare named-scope and form records with a pre-change run. They should be identical.
4. Feed the `.lcov` files of two solutions that share a module into the CI merge step (Sonar/genhtml) and check the shared module's totals.

The manual test plan was posted to SVY-21607 as a comment on 2026-12-23.

## Possible improvements / follow-ups
- Remove `appendGlobalScopeCoverage` and its 7 mock tests as unreachable code, or keep it as a fallback and fix the merge of same-named functions (proven above). If it is removed, delete the fallback proof test with it.
- A shared module's `SF:` record appears in every `<activeSolution>.lcov` that uses it. Check how the Jenkins/Sonar merge step treats duplicates. Named scopes already behave this way.
- Not verified: the Jenkins/Sonar consumers of the `.lcov` files, and a full end-to-end run through `ServoyJSUnitTestRunner` on a real solution.
