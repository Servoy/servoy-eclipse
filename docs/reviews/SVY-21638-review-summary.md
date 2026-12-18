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
