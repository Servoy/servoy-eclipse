# SVY-21638 peer review summary

**Risk: MODERATE.** Two Medium findings drive the rating. Coverage totals change for existing solutions. An anonymous global function declared by a module is reported under the active solution, which a test proves.

Reviewed scope: servoy-eclipse `c4397c0747` ("SVY-21638 count coverage of anonymous callbacks and object literal methods [ai]", 4 files, +338/-4). The commit is on `master` and `release` (Fix Version 2026.12).

## Findings

1. **[Medium] Coverage totals change for existing solutions** (`JSUnitDebugFrame.java:55`).
   - Hits used to be counted only when `this` was a GlobalScope or FormScope. They now count whenever the lexical scope chain reaches one, so functions called with another `this` (test-case objects, object literals) count too.
   - The change is intended, but `summary.coveredLines` and `uncoveredLines` move, and so does any quality gate (SonarQube, Jenkins) built on them.
2. **[Medium, Proven] `(anon:N)` globals of a module are attributed to the active solution** (`JSUnitCoverageWriter.java:275`).
   - `splitGlobalsBySolution` finds the declaring solution with `FlattenedSolution.getScriptMethod("globals", name)`.
   - That call can never resolve an `(anon:<line>)` name, because no ScriptMethod exists for `var cb = function(){}`. The entry falls back to the active solution, and a warning is logged for every such function.
   - Proof: `com.servoy.eclipse.jsunit.tests/src/test/java/com/servoy/eclipse/jsunit/runner/JSUnitCoverageWriterAnonGlobalAttributionProofTest.java#anonymousGlobalOfModuleIsAttributedToTheModule` (kept). It uses a real FlattenedSolution over real Solution persists, with no Mockito.
   - The JSON shows `{ActiveSol=[(anon:5)], ModB=[foo]}`.
   - The assertion for the expected behaviour is commented out with a FIXME, so the build stays green. The test pins the current attribution instead, so it fails once this is fixed, as a reminder to enable the real assertion.
3. **[Low] `findReachableForFunction` matches the source with `endsWith` and ignores the solution prefix** (`JSUnitCoverageWriter.java:427-448`). When a main solution and a module have the same scope and function name, the wrong reachable lines can be used.
4. **[Low] The fallback key for exceptions changed** (`JSUnitDebugFrame.java:116`). An exception in a callback outside a running test is now stored under the name of the outermost function.

## What needs to be fixed (finding 2)

Resolve the declaring solution of an `(anon:N)` entry from the source it was recorded in. `JSUnitDebugger` knows the source name of the script, for example `<solution>/globals.js`. Alternatively, record the solution next to the function name in the debugger. Then enable the commented-out assertion in the proof test and remove the pinning assertion below it.

## Test environment note

The author's 5 tests in `JSUnitDebuggerNestedFunctionCoverageTest`, and 6 of the 7 existing tests in `JSUnitCoverageWriterGlobalModuleTest`, cannot run on a Java 25 JRE. Mockito's Byte Buddy (1.15.11, which the `sablo` project puts first on the classpath) fails in setUp with "Java 25 (69) is not supported". Their assertions could not be checked in this review. Making these tests Mockito free, as the proof test is, would make them independent of the JRE.

## Manual test plan

**Verifying the fix**

1. In a scope, write a function that returns `[1,2,3].map(function(x){ return x*2; })`, and a test that asserts `[2,4,6]`. Run with coverage. The callback line should show 3 hits, and the callback should get no entry of its own.
2. Write an object literal method (`var handler = { m: function(){...} }`) in a scope and call it from two tests that take both branches. All its executable lines should be covered.
3. Write a callback that never runs. Its lines should show as uncovered, not be dropped.
4. Write `var onDone = function(){}` in a scope. A function named `(anon:<line>)` should appear.

**Regression checks**

5. Compare the coverage JSON of an existing solution before and after (the totals and the per-function counts).
6. Run a main solution with a module that has `var cb = function(){}` in its globals. Check the `solution` field of the globals entries. Today it shows the active solution (finding 2).
7. Check that the lcov used for SonarQube has sane `FNF` and `FNH` values (the issue reported `FNH > FNF`).
8. Do a coverage run on a large solution and watch for a slowdown. The scope chain is now walked on every function call.

## Questions for the author

1. The issue expects an `FN`/`FNDA` entry for the anonymous callback. Is folding callbacks into the enclosing function the intended outcome, and has the reporter agreed?
2. Which component generates the lcov from the JSON, and was an lcov checked for `FNF`/`FNH`?
3. Were the new tests run, and on which JRE? On Java 25 they fail in setUp because Mockito cannot mock `FlattenedSolution`.
4. How should `(anon:N)` functions in `globals` that are declared by a module be attributed (see finding 2 and the proof test)?

## Possible improvements / follow-ups

- Fix finding 2 and enable the commented-out assertion in the proof test.
- Make the jsunit coverage tests Mockito free, so they run on Java 25.
- Tell consumers with coverage thresholds that the totals will move (finding 1).

## Follow-up fix (2026-12-18)

Commits on `release`: servoy-eclipse `9fd826c75a` (after the proof test `635ed7fde5`) and test `9d7abac`.

**Root cause of findings 2 and 3:** the debugger recorded the hits per scope and function name only, so the source a function was compiled from (and with it its solution) was lost. `JSUnitDebugger` now also records the hits per source (`getLineNumbersBySource`). The solution of a source is taken from its name (`JSUnitCoverageWriter.resolveSourceSolution`): `<solution>/scopes/<scope>/<method>` for a method, the path of the `.js` file for a variable initializer, or the variable name for a solution that was not read from files (the solutions the test runner imports).

- **Finding 1 (totals change):** intended, not changed. Measured: TestSol (100 tests) gives exactly the same coverage before and after; the totals only move where there are callbacks or object literal methods. Consumers with thresholds still need to be told.
- **Finding 2 (module `(anon:N)` attributed to the active solution):** fixed. The proof test now asserts the module, without FIXME. Also fixed: two unnamed functions on the same line in the globals of two solutions are no longer merged.
- **Finding 3 (`endsWith` lookup of reachable lines):** fixed. The reachable lines of a function are taken from its own source (`collectBySource`). The old name-based path was removed: `findReachableForScope` (for `globals` it took the first `*/globals.js` found), `findReachableForFunction`, `splitGlobalsBySolution`, `resolveAnonGlobalSolution` and `resolveScopeSolution` are gone, and so are the old overloads `write(5 params)` and `buildJson(4 params)`. `write` and `buildJson` now take only the hits per source (`getLineNumbersBySource`). `buildJson` requires a `FlattenedSolution`; `write` writes no report (and logs a warning) without one, as the functions can not be attributed to a solution. The only production caller, `RunClientTests`, was adapted. The 3 test classes that used the old overloads were rewritten on the hits per source (`JSUnitCoverageWriterGlobalModuleTest`, `JSUnitCoverageWriterAnonGlobalAttributionProofTest`, `JSUnitDebuggerNestedFunctionCoverageTest`).
- **Finding 4 (exception key):** fixed. An exception in a callback outside a running test is stored under the name of the function itself again.
- **LCOV (`test/j2db_test/.../ServoyJSUnitTestRunner.java`):** same attribution rule, so the lines of a module's unnamed global go to `SF:<module>/globals.js`. Four tests of `ServoyJSUnitTestRunnerGlobalCoverageTest` failed since `5de09de` (FNF counts only declared script methods); their fixtures now declare named methods.

**Answers to the questions**

1. Callback lines are counted for the enclosing method (`DA` records). In the LCOV, every anonymous or nested function also gets its own `FN`/`FNDA` record, as the reporter asked (variant A, `944d2aa919` / test `9f8e008`): `FN:<first line>,<label>` and `FNDA:<calls>,<label>`, for example `FNDA:3,doubleAll/(anon:25)`. They count in `FNF`, and in `FNH` when called. The JSON report of the Developer is unchanged.
2. The LCOV is written by `test/j2db_test/.../ServoyJSUnitTestRunner.java`, from the same debugger data. `FNH` can no longer exceed `FNF`.
3. The tests run on Java 21 (as Jenkins) and on Java 25: `com.servoy.eclipse.jsunit.tests` 26/26, `j2db_test` coverage package 38/38 on both. With Byte Buddy 1.18.17 in the target, the Mockito tests run on Java 25. The new tests are Mockito free.
4. By the source the function was compiled from (see above).

**Manual test plan, run on a release Developer (old code vs new code)**

- 1 (map callback): the callback lines are now covered under the enclosing method.
- 2 (object literal method): reported, both branches covered.
- 3 (callback that never runs): its lines are reported as uncovered.
- 4 and 6: `(anon:13)` of the active solution and of a module, on the same line, are reported under their own solution; no "could not resolve" warnings.
- 5: TestSol identical before/after (500 covered / 0 uncovered, all 100 functions equal).
- 7: checked by the LCOV unit tests (no exported-solution Jenkins run was done locally).
- 8: no large solution with JSUnit tests is available locally. Stress test with 200,000 calls, each with a callback, under coverage: 162-175 ms before, 201-265 ms after (about +30%, around 0.2 µs per call), only during coverage runs.
