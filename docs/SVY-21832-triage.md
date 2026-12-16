# Triage Report — SVY-21832

**Subject:** Raise unit test coverage of debug, jsunit and profiler to 70%

**Verdict:** PROCEED

## Reported problem
Jenkins master/servoy-eclipse build 518 (JaCoCo, unit + integration) reports these baselines:

| Plugin | Lines | Line cov. | Branch cov. | Extra covered lines needed for 70% |
|---|---|---|---|---|
| com.servoy.eclipse.debug | 6363 | 0.8% | 0.3% | 4407 |
| com.servoy.eclipse.jsunit | 1830 | 12.4% | 15.7% | 1054 |
| com.servoy.eclipse.profiler | 807 | 0% | 0% | 565 |

Biggest uncovered classes, all in debug except the profiler view: `TypeCreator` (1559), `ElementResolver` (405), `ProfilerView` (246), `ValueCollectionProvider` (223), `StartNGDesktopClientHandler` (202), `TypeCreator$ElementsScopeCreator` (156).

The ticket is a coverage task, not a bug. It has no comments. It is linked to the umbrella SVY-21836 and is In Progress. The "done when" criteria are at least 70% line coverage for each of the three plugins in the Jenkins result, tests green, and no coverage-only tests.

## Root-cause assessment
There is no defect. Coverage is low because there are almost no unit tests, and what exists is not enough for these sizes. I checked the repo state:

- **debug**: `com.servoy.eclipse.debug.tests` already exists. It is a fragment of `com.servoy.eclipse.debug`, with a pom, MANIFEST (JUnit 6 and Mockito imports) and a module entry in the root pom. It holds one test, `com.servoy.eclipse.debug.script.ValueCollectionCacheTest`. The ticket says "create them", which is stale for debug. 62 production `.java` files, about 6,363 measured lines.
  - `script/TypeCreator.java`: 6,362 file lines, about 1,559 missed lines, so about 25% of the plugin on its own.
  - `script/ElementResolver.java`: 920 file lines.
  - `handlers/StartNGDesktopClientHandler.java`: 779 file lines.
  - `script/ValueCollectionProvider.java`: 560 file lines.
  - `scriptingconsole/*` (`ScriptConsoleViewer`, `ScriptConsole`, `ScriptingConsole`, `ContentAssistProcessor`): about 2,100 file lines of mostly SWT/console code.
  - `script/CustomTypeMetaType`, `ReturnTypeParser`, `TypeProvider` and `ServoyScriptValidator`: 315 to 376 file lines each, mostly pure logic.
  - `DebugStarter` and `StartNGClientHandler`: about 290 and 265 file lines.
- **jsunit**: `com.servoy.eclipse.jsunit.tests` exists as a fragment with two test classes, `runner.JSUnitCoverageWriterGlobalModuleTest` and `runner.JSUnitDebuggerNestedFunctionCoverageTest`. 36 production files. The largest are `scriptunit/JSUnitTestRunnerUI` (526), `runner/JSUnitToJavaRunner` (517), `runner/JSUnitCoverageWriter` (499, partly covered), `scriptunit/RunJSUnitTests` (369), `runner/JSUnitRhinoTestListenerHandler` (352), `runner/JSUnitSuite` (306), `runner/JSUnitTestListenerHandler` (266), `smart/RunClientTests` (254), `scriptunit/ScriptUnitTestRunNotifier` (214), `runner/ApplicationJSTestSuite` (202), `smart/DebugTestClient` (195), `runner/JSUnitDebugger` (177), `launch/JSUnitLaunchConfigurationDelegate` (161) and `runner/JSUnitDebugFrame` (140).
- **profiler**: no `.tests` project, and it is not in the root pom as a test module. The root pom lists `com.servoy.eclipse.profiler` as a module (line 901) but no `profiler.tests`. The plugin has two files: `Activator` (81 lines) and `views/ProfilerView` (1,987 lines, a single SWT view). Its MANIFEST requires `servoy_debug`, `servoy_shared`, DLTK, JFace and the workbench. 70% here means almost entirely covering `ProfilerView`. That class is UI-heavy, so it will need refactoring seams.

I did not run Jenkins or JaCoCo. The baseline figures come from the ticket (build 518), and the test inventory comes from the repo. I did not read the production classes in depth, so how mockable each one is remains unverified.

## Ticket premise check
The ticket proposes an approach, and part of it is outdated:
- It says to use "plain JUnit 6 + Mockito tests (package `<base>.plainjunit`)" and "integrationpde". AGENTS.md (SVY-21819) removed those packages. Unit tests now go in the `<plugin>.tests` fragment, in the package of the class under test. Integration tests go in a `<plugin>.integration.tests` project, in `<package>.integration`. There are no suites. The new tests must follow AGENTS.md, not the ticket wording.
- "debug and profiler have no .tests project yet" is only true for profiler. Debug already has one.
- The seam strategy is sound and matches the repo rules: small protected seam methods for static lookups, with no reflection on private members. The ticket says "the servoy-eclipse version of these rules is written as part of the umbrella case". That is already in AGENTS.md.
- Target size: roughly 4.4k, 1.05k and 0.57k newly covered lines, so about 6k lines in total. The ticket does not say where the ratio of effort lies. In practice about 60% of the work is `TypeCreator`, `ElementResolver`, `ValueCollectionProvider` and `ProfilerView`.
- Feasibility risk: the JaCoCo figure is "unit + integration" in Jenkins. Integration tests need the workbench, which does not run on macOS via Maven. Counting on unit tests alone for 70% of `TypeCreator` is realistic only if its type-building methods can be driven with mocked `IDocumentationManager`/`IServoyModel`-style inputs, as the ticket claims. The ticket's claim that this is "reachable with mocks" is plausible but unverified. `TypeCreator` and `StartNGDesktopClientHandler` also mix in static lookups that need seams.

## Approaches considered
1. **Unit tests in `.tests` fragments plus small behaviour-preserving seams (recommended)**
   - Pros: follows AGENTS.md. Runs in every build. Fast.
   - Cons: much seam work in `TypeCreator`, `ElementResolver` and `ProfilerView`. A very large amount of test code. SWT-bound code in `ProfilerView`, the console and the launch handlers is hard to unit test.
2. **Unit tests plus a thin integration canary per concern (`debug.integration.tests`, `profiler.integration.tests`)**
   - Pros: covers real DLTK resolution and the launch flow. Adds JaCoCo lines from the integration run.
   - Cons: needs new projects registered in the `plugins` modules and in `integration.test.projects`. Slow. Does not run under Maven on macOS. Cannot be the main source of 70%.
3. **Refactor `ProfilerView` and `TypeCreator` first (extract pure logic into testable helpers), then test**
   - Pros: the best way to reach 70% on `ProfilerView` without SWT.
   - Cons: a larger production change than the ticket's "small seam" scope. Higher regression risk.
4. **No code change**
   - Pros: no risk.
   - Cons: the ticket exists to close the coverage gap. It does not fit the umbrella SVY-21836 goal.

## Recommendation
PROCEED with approach 1, using approach 3 selectively for `ProfilerView` and approach 2 only for a thin canary where mocks cannot reach. Suggested order, by lines gained per effort:
1. **profiler**: create `com.servoy.eclipse.profiler.tests`. Copy `com.servoy.eclipse.designer.rfb.tests/pom.xml` and the debug.tests MANIFEST layout, with `Fragment-Host: com.servoy.eclipse.profiler` and `<test.host>` set. Add it to the root pom modules next to the other `.tests` entries. Extract pure logic from `ProfilerView` (data model, sorting, formatting, filtering) and cover that. The SWT widget construction is the hard part of the 70%.
2. **jsunit**: extend `com.servoy.eclipse.jsunit.tests` over the runner and listener classes (`JSUnitToJavaRunner`, `JSUnitTestListenerHandler`, `JSUnitRhinoTestListenerHandler`, `JSUnitSuite`, `ScriptUnitTestRunNotifier`, `JSUnitDebugFrame`, `JSUnitDebugger`). This is the cheapest jump from 12.4% toward 70%. Add `JSUnitCoverageWriter` branches. The launch delegate and `RunClientTests` get a seam or a canary.
3. **debug**: extend `com.servoy.eclipse.debug.tests` starting with pure-logic classes (`ReturnTypeParser`, `CustomTypeMetaType`, `TypeProvider`, `ServoyScriptValidator`, `ValueCollectionProvider`). Then the large `TypeCreator` and `ElementResolver`, driven with mocks and seams. Treat the console and launch handlers (`StartNGDesktopClientHandler`, `ScriptConsole*`) with seams or a canary.

Because 70% of debug is 4,407 lines and `TypeCreator` alone is 1,559, the work will need several implementation rounds per plugin. The three plugins should be separate spec/PR slices.

Open issue for the spec: the ticket's wording on `plainjunit`/`integrationpde` has to be replaced by the AGENTS.md layout. Also check whether `debug.tests` needs the Mockito and DLTK imports added to its MANIFEST as tests grow. Dependencies such as `org.eclipse.dltk.*` and `servoy_shared` must be reachable from the fragment's host classpath.

## Git history findings
- `com.servoy.eclipse.debug.tests` and `com.servoy.eclipse.jsunit.tests` were last changed by SVY-21819 commits (`24ff43d795`, `fb52b0c5c6`, `977d698e5a`, "Align the Java tests with the SDD test rules...") and `70397c6290` (SVY-21451). SVY-21819 is what moved tests into the fragment layout and removed `plainjunit`/`integrationpde`.
- No prior triage or spec for SVY-21832 was found in `docs/`; I did not search for it exhaustively.
- I did not run `git blame` on production files because no production behaviour is being changed.
