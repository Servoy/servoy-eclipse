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

---

# Round 2 — remaining non-widget logic

## 1. Goal
Raise the raw JaCoCo line coverage of the three low exporter bundles further, with unit tests on the logic that does not need a live widget: wizard model wiring, validation, request and command-line building, file copying, launch-configuration helpers, providers and handlers. Targets (bundle line coverage, approved by the owner as estimates): `exporter.war` about 20%, `exporter.mobile` about 30%, `exporter.ngdesktop` about 25%. `exporter.solution` (85.4%) is done and out of scope. Same rules as round 1: unit tests with mocks only, no SWT Display or Shell, no widget driving, no integration tests, no logic moved out of wizards.

## 2. Background

### 2.1 Baseline (Jenkins master/servoy-eclipse build 739, JaCoCo line coverage)
| Bundle | Covered / lines | Coverage | Lines needed for the target |
|---|---|---|---|
| `exporter.war` | 492 / 3409 | 14.4% | 20% = 682, so +190 |
| `exporter.mobile` | 362 / 1718 | 21.1% | 30% = 516, so +154 |
| `exporter.ngdesktop` | 0 / 525 | 0% | 25% = 132, so +132 |

Missed lines per class (build 739):
- war: `ExportWarWizard` 440, `FileSelectionPage` 381, `SetupPipelineWizard` 324, `ServerConfigurationPage` 254, `DeployConfigurationPage` 204, `ServoyPropertiesSelectionPage` 200, `SetupPipelineDetailsPage` 156, `LicensePage` 154, `AbstractWebObjectSelectionPage` 128, `DatabaseImportPropertiesPage` 126, `DirectorySelectionPage` 113, `SetupPipelineJenkinsCustomPage` 101, `ServersSelectionPage` 91, `DefaultAdminConfigurationPage` 83, plus smaller ones (`ComponentsSelectionPage`, `ServicesSelectionPage`, `ListSelectionPage`, `WarExportProvider`, `Activator`).
- mobile: `WarExportPage` 281, `MobileLaunchConfigurationTab` 280, `PhoneGapApplicationPage` 261, `ExportMobileWizard` 159, `StartMobileClientContribution` 112, `ExportOptionsPage` 91, `LicensePage` 60, `MediaOrderPage` 54, `StartMobileClientHandler` 35, `MobileLaunchConfigurationDelegate` 23, `PhoneGapConnector` 12, `Activator` 9, `MobileExportProvider` 6.
- ngdesktop: `ExportPage` 308, `ExportNGDesktopWizard` 199, `Activator` 9, `ElectronClientHandler` 9, `NGDesktopExporterProvider` 8.

Refresh the per-class figures, if needed, from `https://build.servoy.com/jenkins/job/master/job/servoy-eclipse/739/artifact/<bundle>/target/site/jacoco/jacoco.xml` (header `Authorization: Basic $env:JENKINS_MCP`, strip the DOCTYPE before parsing; skill `jenkins`).

### 2.2 State after round 1
- Commits `abdd0acd53` (tests and seams) and `bdb6b1797b` (SWT profiles in `exporter.mobile.tests/pom.xml`).
- `com.servoy.eclipse.exporter.war.tests` holds `ExportWarModelTest`, `SetupPipelineProviderTest`. Its `pom.xml` has **no** `swt-<os>-<arch>` profiles yet.
- `com.servoy.eclipse.exporter.mobile.tests` holds `MobileLaunchConfigurationDelegateTest`, `MobileLaunchUtilsTest`, `PhoneGapApplicationTest`, `PhoneGapConnectorTest`. Its `pom.xml` has the five `swt-*` profiles (build 736 crashed the surefire fork without them: the flat classpath holds every SWT fragment, win32 first, and loading SWT on Linux picked the win32 `Platform` class, which calls `System.exit`).
- Seams already in production from round 1: `protected` wrappers of static calls in `AbstractWorkspaceExporter`, `ExportWarModel` and `MobileLaunchConfigurationDelegate`. Reuse them; do not add a second seam for the same call.
- Root `pom.xml` `plugins` modules: exporter test fragments at lines 914-916 (`exporter.solution.tests`, `exporter.war.tests`, `exporter.mobile.tests`). No `exporter.ngdesktop.tests` exists.

### 2.3 Allowed production changes (closed list, `skills/sdd-java-eclipse/phases/test-gen.md`)
1. A new package-private constructor or factory that takes the collaborators.
2. A new `protected` or package-private method that wraps a static call; the existing code calls it instead.
3. A `private` member made package-private.

Nothing else: no new `public`, no signature changes, no logic changes. Every change is named in the test-gen output. Round 1 already showed that wizard classes are allowed to receive these seams in round 2 (the human-approved approach lifts round 1's "no wizard, page or handler is modified" criterion, within the closed list).

## 3. Design

### 3.1 Hazards and general rules
- **No Display.** A test must never reach `Display.getDefault()`, `Display.getCurrent()`, `new Shell`, `MessageDialog.open*`, `FileDialog`, `DirectoryDialog`, `PlatformUI.getWorkbench()`, `getShell()` of a wizard without a container, or the constructor of any widget. `Display.getDefault()` creates a display; `MessageDialog` with a null shell still opens one. A branch that only leads to such a call is left uncovered, or is routed through a point-2 wrapper that the test overrides.
- **Loading SWT classes is allowed, creating a Display is not.** Mocking a `WizardPage` subclass or a `Text` loads SWT classes, which is fine on the classpath of the build OS only. Therefore every fragment whose tests load SWT classes gets the `swt-<os>-<arch>` profiles: `exporter.war.tests` (new in round 2) and `exporter.ngdesktop.tests` (new fragment), copied from `com.servoy.eclipse.exporter.mobile.tests/pom.xml` lines 27-106 unchanged.
- **Widget fields stay null.** A method that reads a widget field (`xxxText.getText()`, `checkboxTableViewer`, `List.getItems()`) is out of reach. Only methods that compute from the model, dialog settings, collaborators or files are tested.
- **Pages and collaborators are Mockito mocks.** A wizard's page fields are set to mocks (after making them package-private, point 3). `getContainer()` is satisfied with `wizard.setContainer(mock(IWizardContainer.class))` (public JFace API); `IWizardContainer.run(...)` on the mock does nothing, so the runnable of an export job is not executed.
- **`mockStatic` is thread-local.** `ServoyModelManager`, `ServoyModelFinder`, `ApplicationServerRegistry`, `Activator.getDefault()`, `DebugPlugin.getDefault()`, `BuilderUtils`, `WebComponentSpecProvider`/`WebServiceSpecProvider`, `ServoyModel.getWorkspace()`, `SecurePreferencesFactory`, `BrowserManager` are mocked with `mockStatic` only when the code under test calls them on the test thread. Code inside a `Job` runs on a worker thread and is not tested.
- **`mockConstruction`** for `OpenWizardAction` (providers) and, where a wizard does `new ExportWarModel(...)` directly, for `ExportWarModel`.
- **Clipboard and AWT.** `Toolkit.getDefaultToolkit().getSystemClipboard()` throws `HeadlessException` on Jenkins; route it through a point-2 wrapper.
- Persist objects are never created with `new`; `ServoyProject`, `Solution`, `SolutionMetaData` are Mockito mocks.
- Files go in `@TempDir`. Test images for the ngdesktop icon check are written with `javax.imageio.ImageIO` (headless AWT is fine for image IO).
- Assertions pin one outcome each (exact JSON fields, exact command line substring, exact error message, exact files on disk). No `Assume`, no reflection, no multi-outcome assertions.
- Do not write a test that asserts a behaviour listed as a suspected defect in section 7; test the correct inputs around it and report the defect.

### 3.2 exporter.war

#### `ExportWarWizard` (440 missed; estimate +200 to +230)
| Method | What to test | Seam |
|---|---|---|
| `appendToBuilder` (3 overloads) | null/non-null string, true/false flag, empty collection with ` -b`/` -pi`/` -l`/` -d` gives `<none>`, empty collection with other args gives nothing, size equal to `totalItems` gives nothing, otherwise the space-separated list. | none (public) |
| `copyWarToCommandLine` (about 110 lines) | Build the full command line from a mocked `ExportWarModel` with the page mocks: `.bat`/`.sh` by `os.name`, `-data` from the mocked workspace root, `-s` solution name, `-o` parent dir, `-warFileName` only when it differs from `<solution>.war`, `-pfw` from `getServoyPropertiesFileName()` (non-null only; the null branch opens a `FileDialog`), each boolean flag, `-sdcount` only with sample data, `-importUserPolicy` only when not 1, `-contextFileName` vs the `-antiResourceLocking...` group, `-license.N.*`, `-userHomeDirectory` only when it differs from `user.home`, `-ng2` only for other values than null/""/"true", and the three `-crefs`/`-srefs` cases (defaults only, all, user-picked list). Assert the string passed to the clipboard wrapper and the returned `null`. | Point 2: `void copyToClipboard(String)` wrapping the `Toolkit` clipboard call. Point 3: page fields (`nonActiveSolutionPage`, `driverSelectionPage`, `pluginSelectionPage`, `serversSelectionPage`, `componentsSelectionPage`, `servicesSelectionPage`) and `exportModel`. `mockStatic(ServoyModel.class)` for `getWorkspace()`, `mockStatic(ServoyModelManager.class)` for the flattened solution name. |
| `performFinish` (non-dialog paths) | Current page is a `FileSelectionPage` mock with `getNextPage() == null` returns false; page `storeInput` calls; non-active-solutions branch with `exportNonActiveSolutionsDialog` false; properties file set and `checkAndAutoUpgradeLicenses()` of the model returning `{false, code, msg}` shows the properties page and sets the exact error; no properties file and an invalid license shows the license page; converters question already asked (dialog setting true) skips the dialog; jasperreports required plugins added; `saveSettings` called and `getContainer().run` invoked; `run` throwing returns false. | Point 3 on page fields, `exportNonActiveSolutionsDialog`, `exportModel`. Branches with `Display.getDefault()` (license auto-upgrade warning, missing properties file, converters question, non-active components question) stay uncovered. |
| `checkAndAutoUpgradeLicenses` (private) | valid license returns null; upgrade returns null pair returns the code; upgrade succeeds with a new code calls `replaceLicenseCode`; upgrade succeeds with the same code does not. The `code != null && !left` branch calls `Display.getDefault()` and stays uncovered. | Point 3; `mockStatic(ApplicationServerRegistry.class)`. |
| `getNextPage(IWizardPage)` | routing: file page with non-active export and with/without non-active solutions; database page without non-active solutions; next page equal to the components page triggers the initialization once; `disableFinishButton` reset after the components page. | Point 3 on page fields and `disableFinishButton`; pages added through `addPage` of mocks so `super.getNextPage` works. |
| `ensureComponentAndServicePagesAreInitialized`, `setupComponentAndServicePages`, `storeInputForComponentAndServicePages` | ready model initializes both pages once; not-ready model calls `getContainer().run` and `waitForSearchJobToFinish`; search error sets the two warnings. | Point 3. |
| `canFinish`, `restoreDefaults`, `init`, `createErrorPage`, constructor | `disableFinishButton` true/false; current page implementing `IRestoreDefaultPage` restored; `init` with no active project, no resources project, error markers with and without ignorable db-down markers (error page vs `ExportConfirmationPage`); constructor sets the dialog settings from `ExportWarModel.getDialogSettings()`. | `mockStatic` of `ExportWarModel.getDialogSettings`, `ServoyModelManager`, `BuilderUtils`, `TableDefinitionUtils`; `mockConstruction(ExportWarModel.class)` in `init`. Point 3 on `errorPage`, `exportConfirmationPage` to assert them. |
| `addPages` | Optional: only if every page constructor is widget-free (check `FileSelectionPage`, `DatabaseImportPropertiesPage`, `DeployConfigurationPage`, `ServoyPropertiesSelectionPage`, `LicensePage`, `ServerConfigurationPage`, `DefaultAdminConfigurationPage` constructors first). Assert the page order, the non-active solution list (same resources project, not an active module, sorted) and one `ServerConfigurationPage` per server plus `repository_server`. If a constructor touches the workbench, skip `addPages`. | `mockStatic` for `ApplicationServerRegistry`, `ServoyModelManager`, `WebComponentSpecProvider`, `WebServiceSpecProvider`. |

#### `SetupPipelineWizard` and `PipelineJsonBuilder` (324 missed; estimate +170 to +200)
| Method | What to test | Seam |
|---|---|---|
| `PipelineJsonBuilder.build` (package-private class) | every top-level field, `exporterSettings` with and without `non_activeSolutions`. | none |
| `canFinish` | props path set and existing returns true; set and missing returns false; empty path and all three pages complete returns true; one incomplete returns false. | Point 3 on `jenkinsPage`, `detailsPage`, `solutionsPage`. |
| `createJenkinsCustomDir` | `@TempDir` solution parent: creates `jenkins-custom/custom-jars` and `server/webapps/ROOT`; with props path calls the properties rewrite; without it calls `exportModel.generatePropertiesFileContent` on `servoy.properties.template`; `IOException` from it becomes `ExportException("Couldn't generate the properties file")`. | Point 3 on the method and `exportModel`. |
| `copyPlugins`, `copyDrivers`, `copyBeans`, `copyConfigFiles`, `copyFaviconFiles` | against a fake app-server dir in `@TempDir`: default plugins/drivers skipped (nothing created when all are default), non-default file and folder plugins copied, missing driver skipped, beans tree copied, each config file copied only when set, only the existing favicons copied. | Point 3 on each method. |
| `changeAndWritePropertiesFile`, `shouldEncrypt` | password/passphrase keys get `enc_prefix` (already-prefixed ones untouched), `user.home` written when set, socket factory properties when allowed (and `useTwoWaySocket` removed), license merge: existing licenses from the file, valid model licenses added, duplicates skipped, invalid ones logged and skipped, upgraded codes replaced; unreadable source gives `ExportException("Failed to overwrite properties file")`. | Point 3; `mockStatic(SecuritySupport.class)` for `encrypt`/`getCryptKey`, `mockStatic(ApplicationServerRegistry.class)` for `checkClientLicense`. |
| `init`, constructor, `pipelineExists`, `getExportAction` | `init` builds the model (`mockConstruction`); `getExportAction` returns an action for SOLUTION and NG_CLIENT_ONLY, null otherwise and without an active project. | `mockStatic(ServoyModelFinder.class)`, `mockConstruction(OpenWizardAction.class)`. |
| `performFinish` | Out of reach: every exit opens a `MessageDialog` and the request goes to a fixed `SETUP_PIPELINE_URL`. Not tested. | n/a |

#### Pages (estimate +80 to +120 over all)
| Class | Methods | Seam |
|---|---|---|
| `ServerConfigurationPage` | `getNextPage` (next selected server's page, null after the last); constructor if widget-free. | none expected |
| `ServoyPropertiesSelectionPage` | `getNextPage` with and without a properties file (wizard mock for `super.getNextPage`). | none |
| `ComponentsSelectionPage`, `ServicesSelectionPage` | `getWebObjectsExplicitlyUsedBySolution`, `joinWithLastUsed` (null, all contained, removed spec skipped), `getAvailableItems` (excluded packages, under-the-hood, already picked, with and without `alreadyPickedAtListCreationShouldBeInThere`). | Mocked `SpecProviderState`; protected fields set from the same package. |
| `AbstractWebObjectSelectionPage` | constructor, `checkThatAllPickableArePresentIn`. | none |
| `DirectorySelectionPage` | constructors, `appendRequiredLabelAndFolderBrackets`, `removeRequiredLabelAndFolderBrackets`, `hasElements` and the content provider over a `@TempDir` directory. | Point 3 on the two label helpers. |
| `ServersSelectionPage` | constructor, `appendRequiredLabel`, `removeRequiredLabel`, the content provider's `getElements` with a mocked `IServerManagerInternal`. | Point 3. |
| `WarExportProvider` | `getExportAction` branches. | `mockStatic`, `mockConstruction(OpenWizardAction.class)` |

`FileSelectionPage`, `DeployConfigurationPage`, `LicensePage`, `DatabaseImportPropertiesPage`, `DefaultAdminConfigurationPage`, `ListSelectionPage`, `SetupPipelineDetailsPage`, `SetupPipelineJenkinsCustomPage` read widgets in all their logic (`canFlipToNextPage`, `isPageComplete`, `validatePage`, `restoreDefaults`, `storeInput`) and are not targeted. `SetupPipelineDetailsPage.extractRepoName` (point 3) may be added if cheap.

**war estimate:** +450 to +550 lines on top of 492 gives 942-1042 / 3409 = **27.6%-30.6%** if all rows land; a conservative +300 (only `ExportWarWizard` command line/finish/routing and `SetupPipelineWizard` file logic) gives 792 / 3409 = **23.2%**. The 20% target (+190) is reachable.

### 3.3 exporter.mobile

| Class | Methods | Seam | Estimate |
|---|---|---|---|
| `ExportMobileWizard` (159) | constructor (dialog section created when missing, reused when present, window title), `init` (no active project, error markers, sets the solution name), `createErrorPage`, `addPages` (error page only; media order page only when the media order is non-empty), `performFinish` and `saveDialogProperties` (a page whose `saveProperties` returns false stops; WAR path with current page = finish page skips the export; WAR export error sets the message and returns false; `CAN_FINISH_<solution>` stored), `exportWar` preference write, `canFinish` (setting, current page, page with error), `CustomizedFinishPage.canFlipToNextPage/getOpenUrl/isOpenUrl/setApplicationURL`. | Point 1: a package-private constructor taking `MobileExporter` and the six pages (and the finish page); the public constructor builds them and delegates, behaviour unchanged. Point 2: `IEclipsePreferences getPreferences()` wrapping `InstanceScope.INSTANCE.getNode(PLUGIN_ID)` (used by `exportWar` and `CustomizedFinishPage.setApplicationURL`). `mockStatic` for the UI `Activator`, `ServoyModelManager`, `BuilderUtils`. `exportToPhoneGap` schedules a `Job` (worker thread): only the exception branch is tested, if at all. Browser opening (`PlatformUI`) is avoided by `getOpenUrl() == null`. | +90 to +110 |
| `StartMobileClientContribution` (112) | `getLaunchConfigsForProject` (null project, non-mobile, default configs found, missing defaults created, custom configs filtered, `CoreException` logged), `isDefaultConfigName` (exact, `_N` suffix, other suffix), `getDefaultConfigName`, `createDefaultLaunchConfig` (unique name loop, every attribute set, chrome vs default browser), `getAllLaunchConfigurations`, `getLaunchConfigByName`, `getIcon`, `addContributions` label logic (Run→Debug, 40-char cut, separator only when non-empty) if `CommandContributionItem` can be built with a mocked `IServiceLocator`. | `mockStatic(DebugPlugin.class)` returning a mocked `ILaunchManager`; `mockStatic` for `ApplicationServerRegistry`, `MobileExporter.getDefaultServerURL`, `MobileLaunchConfigurationDelegate.getBrowser`, `ServoyModelManager`. Point 3 on `isDefaultConfigName`, `addContributions`, `getIcon`. Round 1 excluded this class because no pure helper existed; with `mockStatic(DebugPlugin)` the static helpers are reachable without moving code. | +60 to +80 |
| `MobileLaunchConfigurationTab` (280) | static map init, `getName`, `setDefaults` (every attribute on a mocked working copy), `getAvailableBrowsers` (system browser → default, known external browser by id, unknown browser logged and skipped, exception logged) through a test subclass overriding `getDefaultApplicationURL()` (already `protected`). | `mockStatic(BrowserManager.class)`, `mockStatic(WebBrowserUIPlugin.class)` for `findBrowsers`, `mockStatic(ServoyModelManager.class)`, `mockStatic(MobileExporter.class)`. No production change. `createControl`, `initializeFrom`, `performApply`, `isValid` use widgets. | +35 to +45 |
| `PhoneGapApplicationPage` (261) | `getConfigApplicationName` against `@TempDir` `config.xml` files: name present, empty name, missing name, unparsable XML (exact exception messages); constructor. | Point 3 on `getConfigApplicationName`. | +12 to +18 |
| `StartMobileClientHandler` (35) | static init and `getDefaultApplicationURL`. `execute` schedules a `Job` whose body runs on a worker thread: not tested. | `mockStatic` of the UI `Activator` before the class is loaded (static field), `ServoyModelManager`, `ApplicationServerRegistry`. | +5 to +8 |
| `MobileExportProvider` (6) | both branches. | `mockStatic(ServoyModelFinder.class)`, `mockConstruction(OpenWizardAction.class)` | +6 |
| `ExportOptionsPage`, `LicensePage`, `MediaOrderPage`, `WarExportPage` | constructors only (their logic reads widgets or calls `ApplicationServerRegistry` plus `getShell()`). Constructors are covered as a side effect of the `ExportMobileWizard` public-constructor test. | none | +15 to +25 |
| `MobileLaunchConfigurationDelegate` (23), `PhoneGapConnector` (12) | top up the remaining branches from round 1 if a missed line is reachable with the existing seams. | existing | +5 to +15 |

**mobile estimate:** +230 to +300 on top of 362 gives 592-662 / 1718 = **34.5%-38.5%**; conservative +160 (contribution, tab, provider, handler, config parsing, no wizard) gives 522 / 1718 = **30.4%**. The 30% target (+154) is reachable but needs either `ExportMobileWizard` or the full `StartMobileClientContribution` row; without both it stays near 27%.

### 3.4 exporter.ngdesktop (new fragment `com.servoy.eclipse.exporter.ngdesktop.tests`)

| Class | Methods | Seam | Estimate |
|---|---|---|---|
| `ExportNGDesktopWizard` (199) | constructor (section `NGDesktopExportWizard:<solution>` with an active project, `NGDesktopExportWizard` without); `validate` every branch: no platform, icon missing / directory / too large / smaller than 512x512 / valid, image missing / too large, copyright too long, width/height non-positive and non-numeric, include-update without URL, invalid URL rejected and accepted (through the wrapper), missing/too long application name, missing/invalid/valid email; `formatRequest` (each optional field present and absent, base64 icon/image from `@TempDir`, `storageTimeout` 168 vs 0, `devVersion`); `getReasonPhrase` (statusMessage, default, invalid JSON); `getEncodedData` (null path, file); `isValidUrl` (valid, malformed, bad URI); `addPages`; `init`. | Point 2: `boolean confirmUnvalidatedUrl(String url)` wrapping the `MessageDialog.open(QUESTION, UIUtils.getActiveShell(), ...)` call in `validate`; the test subclass overrides it. Point 3 on `validate`, `formatRequest`, `getReasonPhrase`, `getEncodedData`, `getNgDesktopVersion`. `mockStatic` of the bundle `Activator.getDefault()` (returns a mock with a real `DialogSettings`) and `ServoyModelManager`; `mockStatic(StartNGDesktopClientHandler.class)` for `getNgDesktopVersion` if loading that class pulls in UI state. `performFinish` and `createPageControls` are not tested (`exportPage.saveState()` reads widgets; the method spins an SWT event loop on `getShell()`). | +110 to +130 |
| `ExportPage` (308) | constructor; `getAppName` (null/blank → "ngdesktop"), `getVersionIndex` (found, missing), `getApplicationUrl` (from settings, default `http://localhost:<port>/solution/<name>/index.html`), `getDlgInitPath` (existing path, fallback `user.home`), `getInitialImportPath`, `getLoginUsername` (value, `StorageException` → null), `getSelectedPlatforms`. | Point 3 on these private helpers and on `remoteVersions`. `mockStatic` for `ApplicationServerRegistry`, `ServoyModelManager`, `SecurePreferencesFactory`. `createControl`, the listeners, `setIncludeUpdateState`, `isUpdatableVersion`, `isDeprecatedVersion`, `getUpdateUrl`, `saveState` read widgets: not tested. | +25 to +30 |
| `NGDesktopExporterProvider` (8) | SOLUTION, NG_CLIENT_ONLY, other type, no project. | `mockStatic(ServoyModelFinder.class)`, `mockConstruction(OpenWizardAction.class)` | +6 to +8 |
| `ElectronClientHandler` (9) | `aboutToStartDebugClient`, `run` (empty bodies), `execute` returns null and schedules a job whose body returns `OK_STATUS`. Test `execute` only if `Job.schedule()` works without OSGi in the runner; otherwise only the two empty methods. | none | +2 to +9 |
| `Activator` (9) | constructor and `getDefault`; `start`/`stop` need a real bundle (`AbstractUIPlugin`) and are not tested. | none | +2 |

**ngdesktop estimate:** +145 to +180 of 525 gives **27.6%-34.3%**; conservative +132 gives exactly **25.1%**. The 25% target is reachable only if `validate` and `formatRequest` are fully covered; without the `ExportPage` helpers or the provider it falls to about 22-23%.

### 3.5 Maven/Tycho wiring
- `com.servoy.eclipse.exporter.war.tests/pom.xml`: add the `<profiles>` block of `com.servoy.eclipse.exporter.mobile.tests/pom.xml` (lines 27-106), with the comment adjusted to name the war tests.
- New `com.servoy.eclipse.exporter.ngdesktop.tests`, copied from `com.servoy.eclipse.exporter.mobile.tests`: `pom.xml` (artifactId, `<test.host>com.servoy.eclipse.exporter.ngdesktop</test.host>`, comment, profiles kept), `META-INF/MANIFEST.MF` (`Bundle-Name: Tests for com.servoy.eclipse.exporter.ngdesktop`, `Bundle-SymbolicName`/`Automatic-Module-Name: com.servoy.eclipse.exporter.ngdesktop.tests`, `Fragment-Host: com.servoy.eclipse.exporter.ngdesktop`, same Jupiter and Mockito imports; edit with eclipse-coder, 72-byte lines), `build.properties`, `.project`, `.classpath`, `.settings/*`, `.gitignore`, `src/test/java/`. Import the project into the Eclipse workspace (`eclipse-ide_openProject`).
- Root `pom.xml`: add `<module>com.servoy.eclipse.exporter.ngdesktop.tests</module>` after line 916 (`exporter.mobile.tests`). Not in `integration.test.projects`.
- If a test needs a package the fragment's host does not import (for example `javax.imageio` is JDK, fine; `org.eclipse.equinox.security.storage` comes through the host), add it to the test MANIFEST's `Import-Package` only when compilation fails.

### 3.6 Git history
- `git log`/`git blame` before every production seam (project rule). Relevant known history: round 1 commits above; `ExportWarWizard.copyWarToCommandLine` quoting is from SVY-15773 (comment at line 705) and must keep its output byte for byte; `ExportWarWizard.performFinish` jasperreports block mirrors `WarExporter.JASPERREPORTS_REQUIRED_PLUGINS`. Record any other ticket found in blame in the test-gen output.

## 4. Implementation plan
1. War SWT profiles: add the `swt-*` profiles to `com.servoy.eclipse.exporter.war.tests/pom.xml` (3.5).
2. War seams (closed list, named in the output): point 3 on the `ExportWarWizard` page fields, `exportModel`, `exportNonActiveSolutionsDialog`, `disableFinishButton`, `errorPage`, `exportConfirmationPage`, `checkAndAutoUpgradeLicenses`, `ensureComponentAndServicePagesAreInitialized`, `setupComponentAndServicePages`; point 2 `copyToClipboard(String)`; point 3 on `SetupPipelineWizard` fields and private file/properties methods; point 3 on the label helpers of `DirectorySelectionPage` and `ServersSelectionPage`.
3. War tests: `ExportWarWizardTest`, `SetupPipelineWizardTest` (incl. `PipelineJsonBuilder`), `ServerConfigurationPageTest`, `ServoyPropertiesSelectionPageTest`, `ComponentsSelectionPageTest`, `ServicesSelectionPageTest`, `DirectorySelectionPageTest`, `ServersSelectionPageTest`, `WarExportProviderTest`, each in the package of its class. Run with `eclipse-ide_runJUnitTests` (`projectName=com.servoy.eclipse.exporter.war.tests`, `junitVersion: "6"`, `withCoverage: "true"`); re-measure.
4. Mobile seams: point 1 package-private constructor of `ExportMobileWizard`; point 2 `getPreferences()`; point 3 on `StartMobileClientContribution.isDefaultConfigName/addContributions/getIcon` and `PhoneGapApplicationPage.getConfigApplicationName`.
5. Mobile tests: `ExportMobileWizardTest`, `StartMobileClientContributionTest`, `MobileLaunchConfigurationTabTest`, `PhoneGapApplicationPageTest`, `StartMobileClientHandlerTest`, `MobileExportProviderTest`, plus top-ups in the round 1 tests. Run and re-measure.
6. Create `com.servoy.eclipse.exporter.ngdesktop.tests` (3.5) and register it in the root pom.
7. Ngdesktop seams: point 2 `confirmUnvalidatedUrl(String)`; point 3 on the `ExportNGDesktopWizard` helpers and the `ExportPage` helpers and `remoteVersions`.
8. Ngdesktop tests: `ExportNGDesktopWizardTest`, `ExportPageTest`, `NGDesktopExporterProviderTest`, `ElectronClientHandlerTest`, `ActivatorTest` (only if it asserts something meaningful: `getDefault()` returns the started instance is not reachable; skip if only a constructor call remains). Run and re-measure.
9. After each production edit: `getCompilationErrors`, `organizeImports`, `formatFile`; no high-severity Spotbugs findings in new or modified code.
10. Local Maven cannot run Tycho 5.0.3: the Maven/surefire check is the Jenkins build after push. Read the three bundles' `jacoco.xml` from that build and record the numbers in 2.1.1 of round 2 (add a "Result" table under 2.1).

## 5. Acceptance criteria
- [ ] `exporter.war` bundle line coverage at least **20%** (at least 682 / 3409) in the Jenkins JaCoCo report of the first master build with these tests.
- [ ] `exporter.mobile` bundle line coverage at least **30%** (at least 516 / 1718).
- [ ] `exporter.ngdesktop` bundle line coverage at least **25%** (at least 132 / 525).
- [ ] If a target is missed, the spec records the reached number, the classes/rows that could not be covered and why (which call needed a Display or a worker thread); no target is met by tests without assertions.
- [ ] New fragment `com.servoy.eclipse.exporter.ngdesktop.tests` exists as in 3.5, is registered in the root pom `plugins` modules, and has the `swt-*` profiles; `exporter.war.tests/pom.xml` has the `swt-*` profiles.
- [ ] No test creates a Display, a Shell or a widget, opens a dialog, or drives a widget; no test relies on code running in a `Job`.
- [ ] Every production change is one of the three closed-list kinds, is named in the test-gen output, and keeps behaviour unchanged (the existing callers' results are identical; `copyWarToCommandLine` output unchanged).
- [ ] All tests are JUnit 6, in the package of the class under test, use mocks/`@TempDir`, and contain no `Assume`, no reflection on private members, no multi-outcome assertions.
- [ ] No compilation errors or high-severity Spotbugs findings in new or modified code.
- [ ] The tests pass in the Eclipse runner and in the Jenkins build (unit-test stage, all three exporter test fragments, Linux).

## 6. Out of scope
- `exporter.solution` (done in round 1).
- Widget-reading page logic (`createControl`, listeners, `canFlipToNextPage`/`isPageComplete`/`getErrorMessage`/`saveProperties`/`restoreDefaults`/`storeInput` of pages that read widgets), `performFinish` of `SetupPipelineWizard` and `ExportNGDesktopWizard`, every branch that calls `Display`, `MessageDialog`, `FileDialog`, `DirectoryDialog` or `PlatformUI`.
- Code inside `Job`s and `IRunnableWithProgress` bodies run by the container (export jobs, PhoneGap upload, mobile client start).
- Activators' `start`/`stop`.
- Integration tests, SWT mocking of widgets, moving logic out of wizards, other refactors.
- Fixing defects found while testing (reported separately, see 7).
- Changing the JaCoCo or Jenkins configuration.

## 7. Open questions
| Question | Owner | Status |
|---|---|---|
| The Jira "Done when" (each bundle at least 70%) is still not updated to the scoped definition of round 1 and the round 2 per-bundle targets (war 20%, mobile 30%, ngdesktop 25%). | Reporter / product owner | Open (to update in Jira) |
| Does `Job.schedule()` work in the plain JUnit runner and in surefire without OSGi (needed only for `ElectronClientHandler.execute`)? If not, that method stays uncovered (7 lines). | Developer | Open |
| Are the page constructors used by `ExportWarWizard.addPages` and `ExportMobileWizard()` free of workbench/Display calls? If one is not, `addPages`/the public constructor test is dropped, which costs about 50 lines (war) or 30 lines (mobile). | Developer | Open |
| Suspected defect: `ExportNGDesktopWizard.validate` checks the image path with `!exists() && !isFile()`, so a directory passes (the icon check uses `||`). | Developer → new case | Open (do not assert the current behaviour) |
| Suspected defect: `SetupPipelineWizard.createJenkinsCustomDir` builds the `FileNotFoundException` message without a separator (`...jenkins-customservoy.properties.template`). | Developer → new case | Open |
| Suspected defect: `mobile.WarExportPage.exportWar` tests `outputFolder.endsWith(File.pathSeparator)` instead of `File.separator`, so a folder ending in a separator gets a second one. Not tested in round 2 (widget-bound method). | Developer → new case | Open |
| Round 1 defect: `WarArgumentChest.getAllowDataModelChanges()` returns `""` instead of `"true"` when `-allowDataModelChanges` has no server list (`getArgsAsMap` stores `""`, never `null`). | Developer → new case | Open |
| Round 1 defect: `WorkspaceExporter.markExportAsFailedDueToInaccessibleServer` overwrites `"sample data or "` with `"metadata"`, so with `-sd` and `-md db` the message names only metadata. | Developer → new case | Open |
| Round 1 defect: `ArgumentChest.getTableMetaData` tests `(metadataSource \| META_DATA_WS) != 0`, always true, so the workspace metadata file is always read. | Developer → new case | Open |
| Round 1 defect: the argument parser splits on `" -"`, so a negative number cannot be passed as a value. | Developer → new case | Open |
