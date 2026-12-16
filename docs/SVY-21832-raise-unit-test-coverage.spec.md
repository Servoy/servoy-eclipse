# Spec: SVY-21832 — Raise unit test coverage of debug, jsunit and profiler to 70%

## 1. Goal
Raise the JaCoCo line coverage of `com.servoy.eclipse.debug`, `com.servoy.eclipse.jsunit` and `com.servoy.eclipse.profiler` to at least 70% each, using unit tests in the plugin `.tests` fragments. Every assertion must fail if the code under test is broken; no coverage-only tests. The work is delivered as three independent slices (one per plugin), implemented in this order: **Slice 1 profiler, Slice 2 jsunit, Slice 3 debug**.

## 2. Background

### 2.1 Baseline (Jenkins master/servoy-eclipse build 518, unit + integration)
| Plugin | Lines | Line cov. | Extra covered lines needed for 70% |
|---|---|---|---|
| com.servoy.eclipse.profiler | 807 | 0% | 565 |
| com.servoy.eclipse.jsunit | 1830 | 12.4% | 1054 |
| com.servoy.eclipse.debug | 6363 | 0.8% | 4407 |

Figures come from the ticket and the triage (`docs/SVY-21832-triage.md`); they were not re-measured by this spec.

### 2.2 Current test projects
- `com.servoy.eclipse.debug.tests`: exists (fragment of debug, pom, MANIFEST with JUnit 6 and `org.mockito`/`org.mockito.stubbing` imports, listed in the root pom). One test: `script.ValueCollectionCacheTest`. The ticket's "create" is stale for debug.
- `com.servoy.eclipse.jsunit.tests`: exists, two tests (`runner.JSUnitCoverageWriterGlobalModuleTest`, `runner.JSUnitDebuggerNestedFunctionCoverageTest`).
- `com.servoy.eclipse.profiler.tests`: does not exist. The profiler plugin has `Activator` (81 lines) and `views/ProfilerView` (1,987 lines, one SWT view). Its MANIFEST requires `servoy_debug`, `servoy_shared`, DLTK, JFace, workbench.

### 2.3 Rules that replace the ticket wording
The ticket mentions `plainjunit` / `integrationpde` packages. These no longer exist (SVY-21819). The rules in AGENTS.md apply:
- Unit tests live in `<plugin>.tests` (a fragment, `Fragment-Host:` the plugin), in the **package of the class under test**, JUnit 6 Jupiter, run with `eclipse-ide_runJUnitTests` (`junitVersion: "6"`).
- Integration tests (only where mocks cannot reach) live in `<plugin>.integration.tests`, package `<package>.integration`.
- No `@Suite`/`AllXxxTests` classes. No reflection on private members and no `Assume.*`. No assertion that accepts several outcomes.
- Unit test with mocks first (Mockito 5, inline mock maker, `mockStatic`/`mockConstruction` available). Persist objects come from the fragment's in-memory solution helper, never `new`.
- Shared helpers go in `<plugin>.tests.utils`; a helper needing package-private members of another host package is a `XxxTestAccess` class in that package.

### 2.4 Largest uncovered classes
- profiler: `views/ProfilerView` (about 246 uncovered lines per ticket; SWT heavy).
- jsunit: `scriptunit/JSUnitTestRunnerUI` (526 file lines), `runner/JSUnitToJavaRunner` (517), `runner/JSUnitCoverageWriter` (499, partly covered), `scriptunit/RunJSUnitTests` (369), `runner/JSUnitRhinoTestListenerHandler` (352), `runner/JSUnitSuite` (306), `runner/JSUnitTestListenerHandler` (266), `smart/RunClientTests` (254), `scriptunit/ScriptUnitTestRunNotifier` (214), `runner/ApplicationJSTestSuite` (202), `smart/DebugTestClient` (195), `runner/JSUnitDebugger` (177), `launch/JSUnitLaunchConfigurationDelegate` (161), `runner/JSUnitDebugFrame` (140).
- debug: `script/TypeCreator` (6,362 file lines, about 1,559 missed, about 25% of the plugin), `script/ElementResolver` (920), `handlers/StartNGDesktopClientHandler` (779), `script/ValueCollectionProvider` (560), `scriptingconsole/*` (about 2,100 lines), `script/CustomTypeMetaType`, `ReturnTypeParser`, `TypeProvider`, `ServoyScriptValidator` (315 to 376 each), `DebugStarter` (about 290), `StartNGClientHandler` (about 265).

### 2.5 Git history
From the triage: the `debug.tests` and `jsunit.tests` layouts come from SVY-21819 (`24ff43d795`, `fb52b0c5c6`, `977d698e5a`) and `70397c6290` (SVY-21451). No prior spec for SVY-21832. This is a test-only task; production changes are limited to the behaviour-preserving seams of 3.2, so no further blame was run.

## 3. Design

### 3.1 Approach
Approved approach: unit tests plus small behaviour-preserving seams in the `.tests` fragments. Pure-logic extraction is used selectively for `ProfilerView`. A thin integration canary is used only where mocks cannot reach, and never as the main source of the 70%. Because the Jenkins figure is unit + integration, the unit tests must carry the 70% on their own so the result also holds where integration tests do not run (macOS Maven).

### 3.2 Allowed production changes (seams)
Only changes that preserve behaviour and let a test reach the code without OSGi, the workspace or SWT:
- A static lookup (`Activator.getDefault()`, `ServoyModelFinder`, `ServoyModelManager`, DLTK model access) goes behind a package-private or protected method that a test overrides (subclass) or a `mockStatic` replaces.
- Pure logic in `ProfilerView` (data model rows, sorting, filtering, number/time formatting, export formatting, saved-state parsing, aggregation of profile data) is moved into package-private or small new classes in `com.servoy.eclipse.profiler.views` (or a sub-package), called from the view unchanged. The view keeps only widget construction and wiring.
- No change of public API, extension points, plugin.xml, threading or UI behaviour. Each seam is listed in the PR description.

### 3.3 Slice order and scope

**Slice 1 — profiler (implemented first).**
- Create `com.servoy.eclipse.profiler.tests` as a fragment of `com.servoy.eclipse.profiler`.
- Extract pure logic from `ProfilerView` (3.2) and cover it; cover `Activator` with mocks where it has logic.
- Cover whatever widget-level code can run without a display via mocked JFace/SWT-free collaborators. SWT widget construction that cannot run headless is the hard part of the 70%; it is reduced by the extraction. If after extraction the plugin is still below 70%, add one thin canary in `com.servoy.eclipse.profiler.integration.tests` (see 4, step 1d) and record the residual in the PR.
- Target: at least 70% line coverage of `com.servoy.eclipse.profiler` (about 565 new covered lines).

**Slice 2 — jsunit.**
- Extend `com.servoy.eclipse.jsunit.tests` in the packages of the classes under test: `runner` (`JSUnitToJavaRunner`, `JSUnitTestListenerHandler`, `JSUnitRhinoTestListenerHandler`, `JSUnitSuite`, `ApplicationJSTestSuite`, `JSUnitDebugFrame`, `JSUnitDebugger`, more branches of `JSUnitCoverageWriter`), `scriptunit` (`ScriptUnitTestRunNotifier`, `RunJSUnitTests`, `JSUnitTestRunnerUI` logic), `smart` (`RunClientTests`, `DebugTestClient`) and `launch` (`JSUnitLaunchConfigurationDelegate`).
- Launch delegate, `RunClientTests` and UI classes get a seam, or a canary only if a seam cannot reach the logic.
- Target: at least 70% line coverage of `com.servoy.eclipse.jsunit` (about 1,054 new covered lines).
- Existing guidance stays: mock persist types with `doReturn(...).when(mock).call()`; JUnit 6.

**Slice 3 — debug (implemented last).**
- Extend `com.servoy.eclipse.debug.tests`. Order inside the slice: pure-logic classes first (`ReturnTypeParser`, `CustomTypeMetaType`, `TypeProvider`, `ServoyScriptValidator`, `ValueCollectionProvider`), then `TypeCreator` (with `ElementsScopeCreator`) and `ElementResolver` driven with mocked model/documentation inputs and seams, then `DebugStarter`, `StartNGClientHandler`, `StartNGDesktopClientHandler` and `scriptingconsole/*` via seams or a thin canary in `com.servoy.eclipse.debug.integration.tests`.
- Target: at least 70% line coverage of `com.servoy.eclipse.debug` (about 4,407 new covered lines). This slice needs several implementation rounds; each round is a sub-PR over the same slice, listed by class group in the order above, and the slice is done only when the plugin reaches 70%.
- Feasibility risk: reaching 70% of `TypeCreator` by unit tests relies on its type-building methods being drivable with mocks. This is plausible per the ticket but not verified; the first debug round must measure `TypeCreator` coverage and decide on extra seams before continuing.

### 3.4 Quality rules for every test
- Each test asserts the one specific expected outcome; mutate-check mentally: the test must fail if the production line is broken.
- No test exists only to execute lines (no assertion-free tests, no `assertDoesNotThrow` as the only check on logic).
- Parameterized tests (`org.junit.jupiter.params`) are allowed and preferred for table-like logic (parsers, formatters).

### 3.5 Measuring
Use `withCoverage: "true"` on `eclipse-ide_runJUnitTests` while writing, to find uncovered branches. Module coverage is confirmed by the Maven JaCoCo run (`mvn clean verify -pl <project> -am`) and, at the end, by the Jenkins report. The EclEmma "Overall" figure covers only the run classes and is not the plugin figure.

## 4. Implementation plan

### Slice 1 — profiler
1. Create the fragment `com.servoy.eclipse.profiler.tests`:
   a. `pom.xml`: copy `com.servoy.eclipse.designer.rfb.tests/pom.xml` (version `2027.3.0-SNAPSHOT`, `packaging` `eclipse-test-plugin`, `<test.host>com.servoy.eclipse.profiler</test.host>`, `testOutputDirectory` `target/classes`, `maven-surefire-plugin`).
   b. `META-INF/MANIFEST.MF`: copy the `debug.tests` layout with `Fragment-Host: com.servoy.eclipse.profiler`, `Bundle-SymbolicName: com.servoy.eclipse.profiler.tests`, JUnit 6 and Mockito imports. Edit through `eclipse-coder` (72-byte line limit).
   c. `build.properties` (`source.. = src/`, `output.. = bin/`, `bin.includes`), `.project`, `.classpath` as in the sibling fragments; sources in `src/com/servoy/eclipse/profiler/...` matching the sibling layout (check `rfb.tests` for the exact source folder).
   d. Add `<module>com.servoy.eclipse.profiler.tests</module>` to the `plugins` profile of the root `pom.xml` next to the other `.tests` modules. Only if a canary is needed: create `com.servoy.eclipse.profiler.integration.tests` (copy `core.integration.tests`), add it to the modules **and** to `integration.test.projects`.
   e. Do not add the fragment to `com.servoy.eclipse.feature` (test projects are excluded from the feature).
2. Add the seams of 3.2 to `ProfilerView`/`Activator`; run `getCompilationErrors`, format, organize imports.
3. Write tests in `com.servoy.eclipse.profiler.views` (and `com.servoy.eclipse.profiler`) for the extracted logic and mockable parts.
4. Measure; iterate until the plugin is at 70%.

### Slice 2 — jsunit
1. Add the seams of 3.2 where needed in `launch`, `smart`, `scriptunit`.
2. Add test classes per class group (runner, scriptunit, smart, launch) in `com.servoy.eclipse.jsunit.tests`, in the production packages. Add MANIFEST imports (for example `org.mockito`) if missing.
3. Measure; iterate until the plugin is at 70%.

### Slice 3 — debug
1. Round 1: pure-logic classes (`ReturnTypeParser`, `CustomTypeMetaType`, `TypeProvider`, `ServoyScriptValidator`, `ValueCollectionProvider`); measure `TypeCreator` feasibility and decide seams.
2. Round 2 and following: `TypeCreator`, `ElementsScopeCreator`, `ElementResolver`.
3. Last rounds: `DebugStarter`, launch handlers, `scriptingconsole/*`; canary in `debug.integration.tests` only for what mocks cannot reach (then register it in the modules and `integration.test.projects`).
4. Add MANIFEST imports (Mockito, DLTK dependencies reachable through the host) as tests grow; share helpers via `com.servoy.eclipse.debug.tests.utils`.
5. Measure; iterate until the plugin is at 70%.

### For every slice
- Run `getCompilationErrors`; fix blocking Spotbugs findings in new or changed production code.
- Run the whole fragment: `eclipse-ide_runJUnitTests` (`junitVersion: "6"`) and `mvn clean verify -pl <project> -am`.
- Commit messages contain `SVY-21832` and end with `[ai]`; commit and push only after the user approves each.

## 5. Acceptance criteria
- [ ] Slice 1: `com.servoy.eclipse.profiler.tests` exists, is a fragment of `com.servoy.eclipse.profiler`, is in the root pom modules, builds in `mvn clean verify -pl com.servoy.eclipse.profiler.tests -am`, and the profiler plugin reaches at least 70% line coverage.
- [ ] Slice 2: `com.servoy.eclipse.jsunit` reaches at least 70% line coverage.
- [ ] Slice 3: `com.servoy.eclipse.debug` reaches at least 70% line coverage.
- [ ] All new tests are green and run in every build (no skip, no `Assume.*`).
- [ ] Tests are in the package of the class under test; no `plainjunit`, no `integrationpde`, no suite classes.
- [ ] No test is coverage-only: each asserts specific behaviour and fails if the covered code is broken.
- [ ] Production changes are limited to behaviour-preserving seams, listed in the PR description; no public API or UI behaviour change.
- [ ] Any new integration project is in the `plugins` modules and in `integration.test.projects`, and extends the shared base from `com.servoy.eclipse.integration.support`.
- [ ] The Jenkins JaCoCo result confirms the three percentages once the slices are merged.

## 6. Out of scope
- Coverage of other plugins and the umbrella SVY-21836 work beyond these three plugins.
- Functional changes, refactoring beyond the seams and the `ProfilerView` extraction, bug fixes found on the way (file separate tickets).
- Changing the Jenkins/JaCoCo configuration.
- Migrating existing tests or the AGENTS.md rules (already done by SVY-21819).

## 7. Open questions
| Question | Owner | Status |
|----------|-------|--------|
| Can `TypeCreator` and `ElementResolver` be driven with mocks enough to reach 70% of debug without a large integration part? Measure in the first debug round. | implementer | open |
| Is the 70% per plugin measured with unit + integration or unit only in the Jenkins check? Assumed: unit tests must reach it alone. | reporter | open |
| How much of `ProfilerView` can be extracted without a change larger than a seam? If it is more than small helper extraction, confirm with the reviewer before going on. | implementer | open |
| Does the profiler fragment need extra MANIFEST imports (for example DLTK/`servoy_debug` types) to compile mocks? Verify when creating it. | implementer | open |
