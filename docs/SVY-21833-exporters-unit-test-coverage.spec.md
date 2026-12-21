# Spec: SVY-21833 — Raise unit test coverage of the exporters to 70%

## 1. Goal
Add unit tests to the exporter bundles so that, with the scope redefined by the owner:
- `com.servoy.eclipse.exporter.solution` reaches 70% line coverage (raw JaCoCo number for the bundle);
- the non-UI logic classes of `com.servoy.eclipse.exporter.war` and `com.servoy.eclipse.exporter.mobile` reach 70% line coverage each;
- `com.servoy.eclipse.exporter.ngdesktop` is dropped from the target, or covered by a thin canary test only.

Part of the coverage catch-up (siblings SVY-21832, SVY-21834). Unit tests only, with mocks: no integration tests, no SWT widget driving. Production changes are limited to minimal testability seams.

## 2. Background

### 2.1 Baseline (Jenkins master/servoy-eclipse build 518, from the ticket and triage)
| Bundle | Lines | Coverage | Needed for 70% |
|---|---|---|---|
| `exporter.war` | 3406 | 0% | 2385 |
| `exporter.mobile` | 2012 | 0% | 1409 |
| `exporter.solution` | 1176 | 5.8% | 756 |
| `exporter.ngdesktop` | 525 | 0% | 368 |

Roughly 84% (war), 88% (mobile) and 100% (ngdesktop) of the file lines are SWT/JFace wizard UI (see `docs/SVY-21833-triage.md`). A literal 70% per bundle is therefore not reachable without driving wizards. The approved approach redefines the target (section 1).

The per-class JaCoCo baseline (`skills/jenkins/scripts/jacoco-baseline.ps1` on the archived `<bundle>/target/site/jacoco/jacoco.xml`) was not measured while writing this spec. Step 0 of the plan measures it and fixes the exact class list. The classes below come from the file-size survey.

### 2.1.1 Result (EclEmma runs of the three test fragments, measured with JaCoCo 0.8.16 against the host `bin/`)
| Target | Before | After |
|---|---|---|
| `exporter.solution` bundle | 5.8% | 1004/1176 = 85.4% |
| `ExportWarModel` | 0% | 483/501 = 96.4% |
| `SetupPipelineProvider` | 0% | 10/10 = 100% |
| `MobileLaunchUtils` | 0% | 3/4 = 75.0% |
| `PhoneGapConnector` | 0% | 165/177 = 93.2% |
| `PhoneGapApplication` | 0% | 41/41 = 100% |
| `MobileLaunchConfigurationDelegate` | 0% | 153/176 = 86.9% |

`exporter.ngdesktop` is excluded: the bundle has only wizard/page code, so no canary fragment was created. `StartMobileClientContribution` is excluded (no pure helper reachable without moving UI code).

### 2.2 Classes in scope (file lines)
**exporter.solution** (everything except the activator; all in scope for the bundle-level 70%):
- `apps.common`: `AbstractArgumentChest` (316), `AbstractWorkspaceExporter` (782), `ExportServoyModel` (151), `ExportNGPackageManager` (42), `ServoyModelProvider` (54)
- `apps.solution`: `ArgumentChest` (379), `WorkspaceExporter` (216)
- `apps.war`: `WarArgumentChest` (738), `WarWorkspaceExporter` (776)
- `apps.mobile`: `MobileArgumentChest` (128), `MobileWorkspaceExporter` (85)

**exporter.war** (non-UI target): `warexporter.export.ExportWarModel` (1199; settings load/save, password encrypt/decrypt, getters/setters, selected servers, plugin locations, under-the-hood components/services), `setuppipeline.SetupPipelineProvider` (52). Wizards, pages, handlers and the activator are excluded.

**exporter.mobile** (non-UI target): `launch.MobileLaunchUtils` (48), `launch.MobileLaunchConfigurationDelegate` (411), `ui.wizard.PhoneGapConnector` (about 13.6 KB), `ui.wizard.PhoneGapApplication` (about 3.8 KB), and the helper logic of `action.StartMobileClientContribution` (269) only if it can be reached through a seam. `MobileLaunchConfigurationTab`, `...TabGroup`, `PhoneGapApplicationPage`, wizards and the activator are excluded.

**exporter.ngdesktop**: wizard/page code only. No target. A canary is justified only if a pure-logic class exists (decided in step 0).

`model.exporter.mobile` is a different bundle with its own tests and is out of scope.

### 2.3 Existing tests and wiring
- `com.servoy.eclipse.exporter.solution.tests` exists (fragment of `exporter.solution`, JUnit 6) with one test, `PrematureEndOfFileFilterStreamTest` (SVY-21579). Its MANIFEST imports only `org.junit.jupiter.api` and `org.junit.jupiter.api.function`; it has no Mockito, `@TempDir` or parameterized-test imports. It is already listed in the root `pom.xml` `plugins` modules (line 914).
- `exporter.war.tests`, `exporter.mobile.tests`, `exporter.ngdesktop.tests` do not exist.
- Template: `com.servoy.eclipse.designer.rfb.tests` (pom.xml, MANIFEST.MF with `Fragment-Host`, Jupiter and Mockito imports, build.properties `source.. = src/test/java/`). Version in poms is `2027.3.0-SNAPSHOT`.
- The exporter modules sit in the root `pom.xml` `plugins` profile at lines 896-899.

### 2.4 Git history
- `exporter.solution.tests`: commits `399c8dc63f`, `6d9a82d4a5`, both SVY-21579 (premature-EOF filter stream).
- No exporter specs in `docs/`. Sibling specs `SVY-21832-raise-unit-test-coverage.spec.md` and `SVY-21834-ngclient-unit-test-coverage.spec.md` set the format and the seam style (package-private or `public static` extraction, `protected` overridable getters).
- Before changing any production line, run `git log`/`git blame` on it (project rule). No production line was found to be intentionally fragile in the triage; re-check for each seam.

## 3. Design

### 3.1 General test rules
- Each test class is in the package of the class under test, in `src/test/java` of the matching `.tests` fragment, named `<Class>Test`.
- JUnit 6 Jupiter, Mockito 5, `@TempDir` for files. No reflection on private members, no `Assume`, no assertions that accept several outcomes.
- Where code reaches OSGi, the workspace or the model (`Activator.getInstance()`, `ServoyModelFinder`, `ApplicationServerRegistry`), mock it (`mockStatic` where needed) or use a seam. Persist objects are never created with `new`; use the in-memory solution helpers.
- Shared helpers go in `<plugin>.tests.utils`; package-private access to the host is free because the tests are fragments.

### 3.2 exporter.solution (target: bundle at 70%)
| Class | What to test | Seam |
|---|---|---|
| `AbstractArgumentChest`, `ArgumentChest`, `WarArgumentChest`, `MobileArgumentChest` | Parsing of the command-line argument array: required vs optional args, defaults, boolean flags, lists (plugins, beans, lafs, drivers, servers, NG packages), invalid/missing values produce the documented message and `isNoUI`/exit behaviour, `printHelp` text lists each option. Parameterized tests for flag tables. | None expected (pure parsing). |
| `AbstractWorkspaceExporter` | Template flow: `run` with a fake argument chest, workspace-path handling, solution-name resolution, error mapping to exit codes, `exportAdditionalFiles`/`exportSolution` hooks called in order, progress monitor handling. | Extract the calls to `ServoyModelProvider`, `ExportServoyModel`, `ResourcesPlugin.getWorkspace()` and `ApplicationServerRegistry` behind package-private/`protected` getters, overridden in a test subclass. |
| `WorkspaceExporter`, `MobileWorkspaceExporter` | Subclass-specific export step against the fake base (output file name, flags passed to the exporter). | Same as above. |
| `WarWorkspaceExporter` | Mapping from `WarArgumentChest` to `ExportWarModel` (every option copied), plugin/bean/laf/driver location resolution against `@TempDir` app-server folders, properties-file generation, license/driver checks, failure paths. | Seam on the app-server directory and model lookups; keep the export call itself mocked. |
| `ExportServoyModel`, `ExportNGPackageManager`, `ServoyModelProvider` | Constructor wiring, delegation, the no-op/override methods; behaviour against a mocked workspace and `IBundleStopListener`. | None, or `protected` factory for the workspace root. |
| `PrematureEndOfFileFilterStreamTest` | Unchanged. | n/a |

Order of work inside the bundle: argument chests first (pure, biggest per effort), then `AbstractWorkspaceExporter`, then `WarWorkspaceExporter`, then the small classes. Re-measure after each group.

### 3.3 exporter.war (target: logic classes at 70%)
New fragment `com.servoy.eclipse.exporter.war.tests`, host `com.servoy.eclipse.exporter.war`.
- `ExportWarModel`: construct with a mocked `IDialogSettings` (map-backed fake), assert defaults, the load of each persisted key, `saveSettings` round-trip (write into the fake, read into a second model), password `encryptPassword`/`decryptPassword` round-trip and a wrong/empty value, getters/setters that carry logic (`isExportActiveSolution` vs `isExportNonActiveSolutions`, `getStartRMIPort`, `allowOverwriteSocketFactoryProperties`, `getServerConfiguration`, `addPluginLocations`/`getPluginLocations`, `setComponentsToExportWithoutUnderTheHoodOnes`, `getComponentsNeededUnderTheHood`, `getServicesNeededUnderTheHoodWithoutSabloServices`).
  Seams (minimal): the constructor reaches `ServoyModelFinder`/`ApplicationServerRegistry`, the background search job (`waitForSearchJobToFinish`) and the static `getDialogSettings()` (plugin `Activator`). Add `protected`/package-private overridable factory methods (or constructor-injected suppliers) for these, keeping the public constructor behaviour unchanged. Static singletons go through `mockStatic`.
- `SetupPipelineProvider`: the provider's returned pipeline/steps against mocks.
- Wizards, pages, handlers and the activator are not touched.

### 3.4 exporter.mobile (target: logic classes at 70%)
New fragment `com.servoy.eclipse.exporter.mobile.tests`, host `com.servoy.eclipse.exporter.mobile`.
- `MobileLaunchUtils`: `getWarFileName`, `getDefaultApplicationURL`, `getApplicationURL` (plain asserts).
- `PhoneGapConnector`: HTTP calls against a local test server (`com.sun.net.httpserver.HttpServer` on an ephemeral port) or a seam on the connection factory (`protected HttpURLConnection openConnection(URL)`), covering login, application create/update/build status, error responses, JSON parsing, and zip upload from `@TempDir`.
- `PhoneGapApplication`: bean/data class getters and (de)serialization.
- `MobileLaunchConfigurationDelegate`: launch with a mocked `ILaunchConfiguration` (attributes from `IMobileLaunchConstants`) and mocked workspace/model; assert the export arguments and the browser URL passed on. Seams: `protected` getters for the app-server directory, the exporter call and the browser opener.
- `StartMobileClientContribution`: only if a pure helper can be extracted without moving UI code; otherwise excluded.

### 3.5 exporter.ngdesktop
Step 0 inspects the bundle for a non-UI class. If there is one, a canary test in a new `com.servoy.eclipse.exporter.ngdesktop.tests` fragment covers it. If not, no fragment is created and the bundle is reported at its raw number with the exclusion stated.

### 3.6 Maven/Tycho wiring
Per new fragment (`war`, `mobile`, and `ngdesktop` if used):
- `pom.xml` copied from `com.servoy.eclipse.designer.rfb.tests/pom.xml`: change only `artifactId` and `<test.host>`.
- `META-INF/MANIFEST.MF` copied from the rfb tests, with `Fragment-Host`, `Bundle-SymbolicName`, `Bundle-Name`, `Automatic-Module-Name` changed. Keep the Jupiter (api, extension, function, io, params, params.provider) and `org.mockito`, `org.mockito.invocation`, `org.mockito.stubbing` imports. Add `org.mockito.junit.jupiter` only if used. Edit the MANIFEST with eclipse-coder (72-byte line limit).
- `build.properties`: `source.. = src/test/java/`, `output.. = bin/`, `bin.includes = META-INF/,.`
- `.project`/`.classpath` for Eclipse, same as the rfb tests project.
- Register the module in the root `pom.xml` `plugins` profile next to `com.servoy.eclipse.exporter.solution.tests` (line 914). These are unit-test projects, so they do not go into `integration.test.projects`.
- Not shipped in the feature (`.tests` projects are excluded from the p2 update site).
- `exporter.solution.tests`: extend its MANIFEST with `org.junit.jupiter.api.io`, `org.junit.jupiter.params`, `org.junit.jupiter.params.provider`, `org.mockito`, `org.mockito.invocation`, `org.mockito.stubbing` (and `org.mockito.junit.jupiter` if used).

### 3.7 Coverage definition for reporting
Raw bundle number for `exporter.solution`. For `war` and `mobile`, the per-class JaCoCo figures of the classes listed in 2.2, read from the bundle's `jacoco.xml` and summed over those classes. The result is recorded in the final report; the Jenkins bundle total for `war`, `mobile` and `ngdesktop` will stay low by design.

## 4. Implementation plan
0. Measure: run `skills/jenkins/scripts/jacoco-baseline.ps1` on the build-518 `jacoco.xml` of the four bundles. Record per-class lines/covered in this spec (section 2.2). Check `exporter.ngdesktop` for a non-UI class. Confirm the final class lists.
1. `exporter.solution.tests`: extend MANIFEST imports (3.6). Add argument chest tests (`AbstractArgumentChest`, `ArgumentChest`, `WarArgumentChest`, `MobileArgumentChest`). Run with `eclipse-ide_runJUnitTests` (`projectName=com.servoy.eclipse.exporter.solution.tests`, `junitVersion: "6"`, `withCoverage: "true"`).
2. Add the seams to `AbstractWorkspaceExporter` and the exporters (3.2), then tests for `AbstractWorkspaceExporter`, `WorkspaceExporter`, `MobileWorkspaceExporter`, `WarWorkspaceExporter`, `ExportServoyModel`, `ExportNGPackageManager`, `ServoyModelProvider`. Re-measure; continue until the bundle is at 70%.
3. Create `com.servoy.eclipse.exporter.war.tests` (3.6), register it in the root pom. Add the `ExportWarModel` seams and tests, then `SetupPipelineProvider`.
4. Create `com.servoy.eclipse.exporter.mobile.tests` (3.6), register it. Add tests for `MobileLaunchUtils`, `PhoneGapApplication`, `PhoneGapConnector`, `MobileLaunchConfigurationDelegate` with the seams of 3.4.
5. If step 0 justified it: create `com.servoy.eclipse.exporter.ngdesktop.tests` with one canary test.
6. After each production edit: `getCompilationErrors`, `organizeImports`, `formatFile`; fix Spotbugs high-severity findings in new/modified code.
7. Run every new fragment through Maven: `mvn clean verify -pl com.servoy.eclipse.exporter.solution.tests,com.servoy.eclipse.exporter.war.tests,com.servoy.eclipse.exporter.mobile.tests -am` (plus ngdesktop if added) to confirm the surefire wiring and the signed-jar classpath behaviour.
8. Report the final per-class and bundle numbers (3.7).

## 5. Acceptance criteria
- [ ] Step-0 per-class baseline is recorded in this spec and the in-scope class lists are final.
- [ ] `exporter.solution` reaches at least 70% line coverage (raw JaCoCo bundle number).
- [ ] `ExportWarModel` and `SetupPipelineProvider` (war) reach at least 70% line coverage each.
- [ ] `MobileLaunchUtils`, `PhoneGapConnector`, `PhoneGapApplication` and `MobileLaunchConfigurationDelegate` (mobile) reach at least 70% line coverage each.
- [ ] `exporter.ngdesktop` is either excluded with the reason recorded, or has a canary test that passes.
- [ ] New fragments `exporter.war.tests` and `exporter.mobile.tests` exist, with pom/MANIFEST/build.properties as in 3.6, and are registered in the root pom `plugins` modules.
- [ ] All tests are JUnit 6, in the package of the class under test, use mocks, `@TempDir` or a local ephemeral-port server, and contain no `Assume`, no reflection on private members, no multi-outcome assertions.
- [ ] No wizard, page, handler or activator class is modified; production edits are limited to the seams in section 3 and keep behaviour unchanged.
- [ ] No compilation errors or high-severity Spotbugs findings in new or modified code.
- [ ] The tests pass in the Eclipse runner and in `mvn clean verify -pl <fragments> -am`.

## 6. Out of scope
- Wizard, wizard page, tab, handler, contribution and activator classes (UI), and any SWT widget driving or SWT mocking.
- Integration tests and `<plugin>.integration.tests` projects.
- Refactoring logic out of wizards.
- `com.servoy.eclipse.model.exporter.mobile` (already has tests).
- Changing the JaCoCo or Jenkins configuration to exclude UI packages.
- Fixing defects found by the tests; they are reported as separate cases.

## 7. Open questions
| Question | Owner | Status |
|---|---|---|
| The Jira "Done when" (each of the four bundles at least 70%) should be updated to the scoped definition: solution 70% raw, war/mobile 70% on non-UI logic classes, ngdesktop excluded or canary. | Reporter / product owner | Open (to update in Jira) |
| The ticket's `plainjunit`/`integrationpde` package wording is superseded by the current layout (`<plugin>.tests` fragments, tests in the package of the class under test). Update the ticket text. | Reporter | Open |
| Confirm "exporter.mobile" means `com.servoy.eclipse.exporter.mobile`, not `model.exporter.mobile`. The approved approach assumes the former. | Reporter | Assumed: exporter.mobile |
| Does `exporter.ngdesktop` contain any non-UI class worth a canary? | Developer (step 0) | Open |
| Per-class JaCoCo baseline not yet measured; class lists in 2.2 are from file sizes. | Developer (step 0) | Open |
| Is 70% on `exporter.solution` reachable without testing `WarWorkspaceExporter` deep paths that need a real app-server layout? If not, which seam depth is acceptable? | Developer / reviewer | Open |
| `PhoneGapConnector`: prefer a local `HttpServer` or a `protected` connection seam? Default: the local server if the class takes a base URL, else the seam. | Developer | Open |
