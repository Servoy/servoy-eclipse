# Spec: SVY-21490 — JSUnit tests in a `tests` folder of the solution

> The Jira case describes a different approach: a separate test solution that is
> co-activated with the main solution. That approach is replaced by this spec, as decided by
> the developer: the tests live inside the solution under test, in a `tests` folder. The
> case text should be updated to match. E2E (Cypress) tests are a follow-up case.

## 1. Goal

A solution can hold its own JSUnit tests in a `tests` folder: test scopes in `tests/*.js`
and test forms in `tests/forms/`. The tests are loaded, built, completed and run with the
solution itself. You do not need a separate `<name>_test` solution that has the main
solution as a module, and you do not have to switch the active solution to run tests. This
removes the root cause of SVY-21414 (the tooling activated the `_test` solution before a
run). Test content is never exported, so it does not ship.

The design goal is the smallest change that works: test scopes and test forms are ordinary
`ScriptMethod`/`ScriptVariable`/`Form` persists of the solution, marked as "test". Only
the places that turn a persist into a file path (or back), and the places that must exclude
tests (export, Solution Explorer grouping), learn about that marker. Everything else
(builder validation, runtime, test discovery) works unchanged because it is persist-based.

## 2. Background

### 2.1 How tests work today

- Tests are found **by method name only**. `SolutionJSUnitSuiteCodeBuilder`
  (`com.servoy.eclipse.model/.../test/SolutionJSUnitSuiteCodeBuilder.java`) treats every
  method whose name starts with `test` in any scope or form of the **active solution** as a
  test, along with `setUp`/`tearDown`. It also recurses into modules, skipping import
  hooks (`appendSolutionTestCode`, l.138–208). File and folder names play no part.
- The test client (`DebugTestClient`, a headless client) always loads the active solution
  (`DebugClientHandler.reloadDebugSolution` → `DebugHeadlessClient.setCurrent`).
  `TestTarget` always refers to the active solution (`TestTarget.java` l.55).
- Nothing in the Java model knows about a "test solution". There is no `SolutionMetaData`
  type for it and no `_test` detection. The `<name>_test` convention, and the rule to call
  `setTarget` on it, exist only in the skill4servoy docs
  (`servoy-unittester/context/unittest-tooling.md`) and in the name check of the Copilot
  MCP tool `createTestFile`.
- `RunJSUnitTests.run` (l.121–132) refuses solutions that must authenticate or have a login
  solution. Its message tells the user to create a wrapper solution that has the real
  solution as a module, which is where the separate test solution comes from.

### 2.2 On-disk layout and (de)serialization

- Scopes are root-level `<scope>.js` files. Forms are `forms/<form>.frm` with
  `forms/<form>.js` and `forms/<form>.less`. Folder constants are in `SolutionSerializer`
  (l.116–126, 208).
- **Persist → path:** `SolutionSerializer.getRelativePath` (l.1441–1497) picks the folder
  from the persist type. `getScriptName`/`getScriptPath` (l.1509–1564) give `<scope>.js` or
  `<form>.js`.
- **Path → persist:** `SolutionDeserializer.readObjectFilesFromSolutionDir` (l.382–652):
  - It only enters subfolders that `isContainerDir` (l.698–717) allows. Today that is
    `forms`, `relations`, `valuelists`, `datasources` and `menus`, so **`tests/` is ignored
    today**.
  - A scope name is taken from the file name only when the file is in the solution root
    (l.438–446).
  - A `.js`/`.less` file is attached to a form when its parent folder is named `forms`
    (l.448, l.476).
- `SolutionSerializer.getFormNameFromFile` (l.1661) only accepts `forms/<x>.js`
  (2 segments).
- `ServoyProject.getGlobalScopenames` (l.664–687) lists root `*.js` files only.
  `ServoyModel.refreshGlobalScopes` (`com.servoy.eclipse.core`, l.2294–2327) puts that list
  into the runtime property `Solution.SCOPE_NAMES`, which `Solution.getScopeNames()` uses.
- `ServoyModel.handleChangedFiles` (l.2631+) treats a child persist as deleted when
  `getFilePath(child)` does not exist (l.2873). A persist whose computed path does not match
  its real file is therefore dropped on the next change.

### 2.3 Other path assumptions (depth or folder checks)

- Builder:
  - `ServoyBuilder.checkDuplicateScopes` (l.1170) checks root files only.
  - `ServoyBuilderUtils.canBuildIncremental`/`checkIncrementalBuild` (l.75–116) know only the
    shapes `[project, *.js]`, `[project, forms, file]`, and so on. Any other path falls back
    to a full build, which is slower but still correct.
- Code completion (`com.servoy.eclipse.debug/.../script/`):
  - `ElementResolver` decides "scope file" from `segmentCount()==1` (l.173, l.458) and
    "form file" from `==2 && forms` (l.194, l.465).
  - `TypeProvider` (l.172) and `ValueCollectionProvider` (l.356, l.372) make the same checks.
  - `TypeCreator` (l.3038) and `ValueCollectionProvider` (l.208) build a scope's resource as
    `<solution>/<scope>.js`.
  - `ServoyScriptValidator.getForm` (l.283) uses `getFormNameFromFile`.
- JSUnit plugin:
  - `JSUnitTestRunnerUI` (l.246, l.277) builds `solution + "/forms/" + name + ".js"`.
  - `JSUnitCoverageWriter` (l.398, l.403, l.437) hardcodes `forms/` and `scopes/`.
- Export: every exporter is persist-based. None of them walk files:
  - `.servoy` export runs `SolutionExporter` → `IXMLExporter` (`server` repo, `XMLExporter`
    l.1386, which serializes repository objects).
  - The WAR export uses `SolutionSerializer.writeRuntimeSolution` (l.1787).
  - `AbstractWarExportModel.searchForComponentsAndServicesBothDefaultAndInSolution`
    (l.377–397) scans `fs.getForms`/`getAllScopes`.
- Solution Explorer: `SolutionExplorerTreeContentProvider.addSolutionNodeChildren`
  (l.2693–2850) builds the fixed child nodes. `addScopesNodeChildren` (l.2851) reads
  `SCOPE_NAMES`. Actions are registered per `UserNodeType` in
  `SolutionExplorerView.createActions` (l.3240+). The JSUnit `AdapterFactory` (l.85–115)
  decides which nodes get "Run JS Unit Test(s)".
- MCP tools (Servoy-Copilot repo, `ServoyTestingServer`/`ServoyDevServer`/`JSUnitRunnerService`):
  `runJsUnitTests`, `runTestMethod`, `createTestFile`, `addTestMethod` and `setTarget`.

### 2.4 Name uniqueness

Scope names and form names are global within a flattened solution.
`FlattenedSolution.getScopesPerSolution` keys scopes by name, and `fs.getForm(name)` is the
form lookup. A test scope or test form must therefore not have the same name as a
production one, in this solution or in its modules. There is no separate test namespace.

### 2.5 Existing JSUnit solutions (`servoy_test` repo)

The `servoy_test` repo (`C:\Users\vosti\git_master\servoy_test`) holds about 60 `testcase_*`,
`test_*` and `mod_testcase_*` solutions. It is the largest real user of JSUnit, and it
differs from the `<name>_test` picture in §2.1:

- **No `_test` naming and no main/test pair for most solutions.** Most solutions test the
  Servoy platform itself: the solution is both the thing under test and the test (for
  example `testcase_foundset`, `testcase_utils`). They have no module that is "the main
  solution". The wrapper pattern (`cloudSync` / `cloudSync_test`) is the customer case.
- **Tests live in forms, not scopes.** Counting `function test*` in the repo: about 1530 in
  `forms/*.js` and about 36 in root scope files. Form-level `setUp`/`tearDown` and form
  variables are the normal pattern (`testcase_scopes/forms/main.js`). So `tests/forms/` is
  the main case and must be fully supported, including form inheritance.
- **Test solutions carry fixtures, not only tests:** `datasources/` (tables with
  `_calculations.js`/`_entity.js`), `relations/`, `valuelists/`, `medias/`,
  `ng_web_packages/` and `menus/`. Examples: `testcase_foundset`, `testcase_database_manager`,
  `testcase_relations`. Only scopes and forms can move to `tests/` in this case (§3.1).
- **Modules with tests are run through the parent.**
  - `testcase_scopes` has module `mod1`, whose `globals.js` holds `test_global_in_module`.
  - `testcase_system` has ten `mod_testcase_system_*` modules whose forms hold tests, plus
    a shared helper module.
  - `testcase_solution_model` has module `modSM`.
  - This is the module recursion of `SolutionJSUnitSuiteCodeBuilder`, and it must keep
    working with tests in each module's own `tests/` folder.
- **Many solutions share the hook module `hook_createEnvironment`** (`solutionType:64`) and
  helper modules. No solution uses a login solution or `mustAuthenticate:true`.
- **CI does not run tests in the Developer.** `Jenkinsfile.jsunit` runs `mvn clean install
  -Pgenerate_export,run_test`, which runs `config/test_runner.xml`:
  1. `export-solutions-for-repository` starts the command-line exporter
     (`com.servoy.eclipse.exporter.solution.application`, `WorkspaceExporter`) with
     `-s <solutions> -modules ...` and writes one `.servoy` per solution.
  2. `ServoyJSUnitTestRunner` (`test/j2db_test`, package `com.servoy.automation.jsunit.smartclient`)
     imports each `.servoy` into a test client and runs its JSUnit tests. It uses
     `JSUnitCoverageWriter` and `SolutionSerializer` for coverage (lcov per solution).
  3. The same exporter, with a WAR export, deploys the `test_ngSelenium_*` solutions for
     the Cypress E2E tests. Those are UI solutions under test, not JSUnit tests.

  **Consequence:** the `.servoy` export used by this CI will contain no test content once
  tests live in `tests/` folders (§3.7). The CI therefore keeps working only for solutions
  whose tests are still in the root `forms/` and scope files. Making CI run `tests/`
  content is a follow-up (§6).
- The mobile JSUnit solutions (`testcase_mobile_solutionModel*`, `solutionType` 512/1024)
  use the mobile exporter and a separate runner. They are out of scope.

## 3. Design

### 3.1 Folder layout

```
<solution>/
  globals.js, <scope>.js          production scopes (unchanged)
  forms/<form>.frm|.js|.less      production forms (unchanged)
  tests/
    <testscope>.js                test scopes (scope name = file name)
    forms/
      <testform>.frm|.js|.less    test forms
```

- Only scopes and forms are supported under `tests/`. Relations, value lists, media, menus
  and datasources under `tests/` are out of scope. The deserializer keeps ignoring other
  subfolders of `tests/`.
- **No fixtures under `tests/` (decided).** Tests can only use persists that already exist in
  the main solution and its modules (relations, value lists, media, datasources, menus). The
  `servoy_test` solutions use such fixtures (§2.5). They keep their normal place in the
  solution root, are not marked as test content, and are exported with the solution. A
  relation or value list used only by tests therefore ships. This is accepted and listed
  under §6.
- **`tests/forms/` is a normal forms folder (decided).** A test form is created and edited
  like any form: the new form wizard, the form designer, the properties view, `.frm`, `.js`
  and `.less` files, form inheritance, form variables and methods, duplicate, rename and
  delete. The only differences are the folder, the test marker and the visibility rules of
  §3.4, §3.5 and §3.5a.
- **Forms are the main case.** The `servoy_test` suite has about 1500 tests in forms and
  about 36 in scope files. Form-level `setUp`/`tearDown`, form variables and form
  inheritance must work in `tests/forms/` exactly as in `forms/`.
- A test scope is a normal scope: `scopes.<testscope>.testX()`. A test form is a normal
  form: `forms.<testform>`. Names must be unique across production and test content
  (§3.4).
- Nested folders below `tests/` (e.g. `tests/orders/x.js`) are not supported in this case.
  The "structured" layout means the scope/form split above. Deeper grouping is a follow-up
  if needed.

### 3.2 The test marker (model)

There is one marker per persist kind. Both are runtime-only, so the file format has no new
property and no spec/content-spec change:

- **Test scope:** the solution carries a new runtime property
  `Solution.TEST_SCOPE_NAMES : RuntimeProperty<String[]>`, next to the existing
  `Solution.SCOPE_NAMES`. A scope is a test scope when its name is in that list.
  `ScriptMethod` and `ScriptVariable` of that scope need no flag of their own: they belong to
  the scope through `getScopeName()`.
- **Test form:** a new runtime property `Form.TEST_FORM : RuntimeProperty<Boolean>` (or one
  on `AbstractBase`), set on forms read from `tests/forms/`.
- **One helper** decides "is this persist test content", given an `IPersist` (Form, a
  scope's `ISupportScope` child, or a form's child through its parent form). It also
  answers "is this file test content", given an `IResource`/path. All other code calls only
  this helper:
  - `PersistHelper.isTestPersist(IPersist)`: `true` for a form with `TEST_FORM`, for a
    form's descendants, and for an `ISupportScope` whose root solution lists the scope in
    `TEST_SCOPE_NAMES`.
  - `PersistHelper.isTestForm(Form)`.
  - `PersistHelper.isTestScope(Solution, String scopeName)`.

  The helper methods are static methods in the existing class `com.servoy.j2db.util.PersistHelper`
  in `servoy_shared` (servoy-client repo), because `XMLExporter` in the `server` repo also has
  to call them (§3.7). No new class is added only for these methods (decided). The two runtime
  properties are defined on `Solution` and `Form`. Elsewhere in this spec, "`TestContent`"
  means these `PersistHelper` methods.

**Who sets the marker:**

- `SolutionDeserializer` sets `TEST_FORM` on forms read from `tests/forms/`.
- `ServoyModel.refreshGlobalScopes` sets `TEST_SCOPE_NAMES`, from a new
  `ServoyProject.getTestScopeNames()` that lists `tests/*.js`. It is updated in the same
  place and at the same time as `SCOPE_NAMES`, and fires the same `SCOPE_NAMES_CHANGED`
  event. `SCOPE_NAMES` keeps containing **all** scopes, including test scopes, so
  `Solution.getScopeNames()` and the runtime are unchanged.
- New-test-form and new-test-scope actions (§3.8) set the marker on creation. Duplicating
  a test form keeps the marker.
- **Editing copies (resolved at implementation):** runtime properties are not carried by
  `AbstractRepository.createSolutionCopy`/`copyPersistIntoSolution`, so `ServoyProject`
  sets `TEST_SCOPE_NAMES` on the editing solution when it is created and copies `TEST_FORM`
  in `copyNodeToEditingSolution`. `ServoyModel.refreshGlobalScopes` keeps both solutions in
  sync. Covered by `ServoyProjectEditingSolutionTestContentTest` and `ServoyModelTestScopesTest`.
- **Editing copies:** the editing solution and its persists must carry the marker too. The
  implementer must check how the editing copy is made (clone vs second deserialization) and
  make sure `TEST_FORM` survives it. An acceptance test covers this (§5).

### 3.3 Serialization / deserialization

- `SolutionSerializer`:
  - Add `TESTS_DIR = "tests"`.
  - `getRelativePath`: a test form maps to `tests/forms/`. The relative path for a
    test-scope child maps to `tests/`.
  - `getScriptName`/`getScriptPath`: a test scope stays `<scope>.js`, under `tests/`.
  - `getFormNameFromFile`: also accept `tests/forms/<x>.js` (3 segments).
  - New `getScopeNameFromFile(IResource)`: returns the scope for a root `<x>.js` and for
    `tests/<x>.js`, and `null` otherwise. This becomes the single "is scope file" check,
    used by the code-completion and builder call sites listed in §2.3.
- `SolutionDeserializer`:
  - `isContainerDir`: allow `tests` in the root and `forms` inside `tests`.
  - l.438–446: also take the scope name from the file name for `.js` files directly in
    `<solution>/tests/`.
  - The existing parent-folder check `forms` (l.448, l.476) already attaches
    `tests/forms/x.js`/`.less` to `tests/forms/x.frm`. Verify `getJSONFileFromJS` (l.658)
    for this case too.
  - Mark forms read from `tests/forms` with `TEST_FORM`.
- Round trip: reading a solution with `tests/` and writing it back must produce the same
  files, with nothing moved to the root or `forms/`. Delete detection in
  `ServoyModel.handleChangedFiles` (l.2873) then works unchanged, because it uses
  `getFilePath`.
- `ServoyModel` (l.2776) handles `.sec` files only for `forms/` directly under the project.
  Since test forms behave like normal forms (§3.1), extend that check to `tests/forms/`.

### 3.4 Servoy builder

- No change is needed for validation itself. Test persists are ordinary persists of the
  solution, so `checkServoyProject` validates them like production persists, against the
  production code they reference. Renaming a production method therefore marks the test that
  calls it, which was the main point of the original case.
  - **When the marker appears (decided, verified by `SolutionTestsFolderJSUnitFlowTest`):**
    on the next full build, or when the test file itself is rebuilt (edited or touched). An
    incremental build of only the changed production file does not revalidate the files
    that call it. This is existing builder behaviour for every caller, also for root scope
    files, and is not changed by this case. Incremental revalidation of dependent script
    files is a follow-up case (§6). The marker is
    `JavaScriptProblems#UNDEFINED_JAVA_METHOD` ("The method prodFn() is undefined for the
    type Scope<sol/globals>"): DLTK treats Servoy scopes as Java-kind types.
- `checkDuplicateScopes` (l.1170): also look at `tests/*.js`. A test scope with the same
  name as a production scope, in this solution or in a module, gets the existing
  duplicate-scope error marker. Test forms are already covered by the existing duplicate
  form-name check, because they are normal forms.
- `ServoyBuilderUtils.canBuildIncremental`/`checkIncrementalBuild`: add the shapes
  `[project, tests, *.js]` and `[project, tests, forms, *.js|*.frm]`, treated the same as
  their production counterparts. This only affects speed. If it adds risk, it may be left
  out, and those changes then do a full build.
- **Production content that references test content gets a builder warning.** This is the
  second line of defence behind the filtering of §3.5 and §3.5a, and it also catches
  references that already exist in the files (for example after a rename or a move).
  - New marker constant in `ServoyBuilder`:
    `TEST_CONTENT_REFERENCED_FROM_PRODUCTION = new Pair<>("testContentReferencedFromProduction", ProblemSeverity.WARNING)`,
    following the `FORM_EXTENDS_CYCLE` pattern (l.453). The severity is configurable: add an
    `ErrorWarningPreferenceItem` in `ServoyErrorWarningPreferencePage` (next to l.510) and the
    message in `messages.properties`/`Messages.java`. Add the marker type to the cleanup
    and type check in `ServoyBuilder` (l.1887–1904, l.3517–3535) and `ServoyFormBuilder`
    (l.2527–2572). Check `plugin.xml` for a marker extension.
  - One helper in `ServoyBuilderUtils`, `checkTestReference(resource, referencedPersist,
    referencingPersist)`, emits the marker when the referenced persist is test content and
    the referencing persist is not. It is called right after each successful lookup in the
    existing reference checks:
    - event-handler methods: `ServoyFormBuilder` l.1471–1521, l.1618, l.801; `ServoyBuilder`
      l.2832–2955, l.3786;
    - form references: `extendsID` (`ServoyFormBuilder` l.627–648), navigator (l.1440), first
      form (`ServoyBuilder` l.1412), tab panel tabs (`ServoyBuilder` l.1491,
      `ServoyFormBuilder` l.1008, both `getForm(tab.getContainsFormID())`), form-valued
      properties of web components (`ServoyFormBuilder` l.249, l.1653) and form components
      (`ServoyFormBuilder` l.307, l.386, l.2426, via `FormComponentPropertyType.getForm`).
      The login form has no live check (`ServoyBuilder` l.1596 is commented out, and the
      other login-form checks only look at the data source), so it needs none here;
    - value lists (`ServoyValuelistBuilder` l.523) and relations, for completeness.
  - **Script references:** in a non-test JS file, a reference to `scopes.<testscope>` or
    `forms.<testform>` gets the same marker from `ServoyScriptValidator`, which already
    resolves references per file.
  - **`extendsID`:** a production form that extends a test form is the same marker, with
    error severity as the default for this one case (the exported production form would
    otherwise be broken).
  - Test files may reference anything.
- **Form inheritance:** a test form may extend a production or a test form. A production
  form that extends a test form gets the marker above with error severity. This matters
  because the `servoy_test` solutions use form inheritance heavily (`testcase_inheritance`).

### 3.5 Code completion (TypeCreator and related)

- Path checks: replace the inline `segmentCount()==1` and `forms` checks in `ElementResolver`
  (l.173, l.194, l.458, l.465), `TypeProvider` (l.172), `ValueCollectionProvider` (l.356,
  l.372) and `ServoyScriptValidator.getForm` with `getScopeNameFromFile`/
  `getFormNameFromFile`. A file in `tests/` then gets exactly the context of its production
  counterpart: the scope variables of its own scope, or the members of its own form.
- Resource paths: `TypeCreator` (l.3038) and `ValueCollectionProvider` (l.208) build the
  scope file through `SolutionSerializer.getScriptPath` (or a small helper), so that
  navigation (F3) to a test scope opens `tests/<scope>.js`.
- The `jsunit` top-level object is offered in every file today (`ElementResolver` l.106).
  This stays unchanged so production code keeps compiling.
- **Visibility rule (decided):** the file or UI element the user works in has a "context":
  - **Test context:** the file is test content (`tests/…`). It sees everything: the whole
    main solution and all its modules, production and test content.
  - **Production context:** every other file. It sees no test content, neither of its own
    solution nor of any module.

  Completion in a production file therefore never offers test scopes, test forms or their
  methods and variables. The same rule applies to the properties view and the pickers
  (§3.5a). The builder warning (§3.4) covers whatever still references test content.
- **How completion applies it (`com.servoy.eclipse.debug/.../script`):**
  - Compute the context once from the file resource, in `ElementResolver` next to
    `getProjectName` (l.862–879): `isTestContext(ITypeInfoContext)`, using
    `SolutionSerializer.getScopeNameFromFile`/`getFormNameFromFile` on the resource plus
    `TestContent`.
  - Filter at the producers, which all see the `ITypeInfoContext`:
    - `TypeCreator` scopes type: the loop over `fs.getScopes()` (l.3035–3043).
    - `FormsScopeCreator` (l.3119–3190): the loop over `fs.getForms(false)` (l.3146–3160),
      next to the existing `PersistEncapsulation.isHideInScriptingModuleScope` check (l.3156).
    - `TypeProvider.listTypes` (JSDoc type-name completion, l.83–86, l.127–197) and
      `ValueCollectionProvider` (l.189), which list scopes, forms and methods.
    - `ElementResolver.listGlobals` for relations and similar, if relations ever carry the
      marker (not in this case, §3.1).
  - Do **not** filter inside `FlattenedSolution`: the properties view, Solution Explorer
    and the builder need the full set.
  - **Cache key (needs investigation first):** `TypeCreator extends TypeCache`, and types are
    looked up by the project name string (`TypeProvider.getType` l.65). Types built for a
    production file and for a test file differ, so the cache context string would have to
    carry the context, for example `<project>` for production and `<project>#tests` for test
    files, or the type names get a context suffix. Both entries must then be invalidated when
    scopes or forms change (`SCOPE_NAMES_CHANGED` and the existing type-refresh paths). The
    `TypeCache` internals have not been read yet.
  - **Implementation result (SDD stage 3):** the fallback was taken. `TypeCache` was read and
    the per-context cache judged too risky: `getAccessibleBuckets` returns only `{null,
    SCOPE_TABLES}`, `clear(bucket)`/`clear(null)` run in several refresh paths, and about 20
    `ElementResolver.getFlattenedSolution(context)` call sites build types from the project name
    alone, while the types serve completion, hover, the validator and the debugger. Completion
    in production files therefore still offers test scopes and forms. Filtering completion is
    the follow-up case SVY-22012. The path-based scope and form context for `tests/…` files, the F3
    resource paths, the script-reference warning in `ServoyScriptValidator`, the builder
    marker and the picker filters are implemented.
  - **Step order and fallback (decided):** the implementer first reads `TypeCache` and
    estimates the change.
    - If the per-context cache is small and low-risk, implement it as described.
    - If it is too much trouble or a regression risk (types are used by completion, hover,
      the validator and the debugger), **leave completion unfiltered in this case** and
      keep the other protections: the picker filtering of §3.5a and the builder marker of
      §3.4. Completion in production files then still offers test scopes and forms, and a
      reference the user types is flagged by the builder. Record the decision in the commit
      message and in this spec, and move the completion filtering to a follow-up case.
    - Do the rest of §3.5 (the path-based scope and form context for `tests/…` files, and
      the resource paths) in either case. Those are needed for tests to work at all.
  - Hover/Javadoc and F3 resolve through the same types, so they follow. Verify that F3
    from a test file into a test scope still works.

### 3.5a Properties view, pickers and designer

The same visibility rule applies wherever the IDE offers a list of forms, methods or scopes
to assign to a property or an event. The context here is the persist being edited (its
form is test content or not). There is no single choke point. The rule lives as static
methods in the existing `com.servoy.j2db.util.PersistHelper` (no new class, decided):
`isTestContext(IPersist)`, `isVisibleFromContext(IPersist context, IPersist candidate)` and
`isScopeVisibleFromContext(IPersist context, Solution, String scopeName)`. The scope file
path helper `getScopeScriptPath(Solution, String)` is in `SolutionSerializer`. Call them
in these providers (found in `com.servoy.eclipse.ui`; solution `FlattenedSolution` calls
are listed with their lines):

- `dialogs/FormContentProvider` (l.181, l.211), `property/RelatedFormsContentProvider`
  (l.135), and the form pickers behind tab panel, portal, form component and
  `extendsID` properties.
- `dialogs/MethodDialog` (scopes l.222, l.281; form methods l.248, l.332, l.368),
  `editors/ScriptProviderCellEditor` (l.194), `editors/AddMethodButtonsComposite` (l.152),
  `wizards/NewMethodWizard` (l.366). These supply the methods assignable to events.
- `dialogs/DataProviderTreeViewer` (scopes l.408), which lists global variables.
- `dialogs/ServoySearchDialog` (l.896) keeps showing everything. Solution Explorer
  (`SolutionExplorerListContentProvider`, `SolutionExplorerTreeContentProvider`) keeps
  showing everything, with test content grouped under "Tests" (§3.8).
- Relations and value lists carry no marker in this case, so `RelationContentProvider`,
  `ValuelistContentProvider` and `NamedFoundsetContentProvider` need no change.
- **Properties view editors (all created from `PersistPropertySource`, in
  `com.servoy.eclipse.ui/.../property`).** The form designer reuses them: the designer's
  property source provider is `UndoablePersistPropertySourceProvider`, which builds
  `PersistPropertySource`. There is therefore no separate Java list in `com.servoy.eclipse.designer`
  or `designer.rfb`. The pickers and where each takes its candidates from:
  - Form pickers, all through `FormContentProvider` (dialogs, l.181/l.211 `getForms`):
    - `PersistPropertyHandler` l.512–529 (navigator form) and l.565–582 (parent/`extends`
      form, `FormListType.HIERARCHY`);
    - `PersistPropertySource` l.1273–1282 (form properties);
    - `NewFormWizard` l.811 and l.1382 (the "extends" form viewer);
    - `MenuEditor` l.1100–1106 and `PainterConfiguration` l.364.
  - Tab panel tab forms: `RelatedTabController` l.122, through `RelatedFormsContentProvider`
    (l.135, l.222, l.255). Form component pickers use the same provider:
    `FormComponentTreeSelectDialog` l.55 and `FormPropertiesSelector` l.81.
  - Named foundset forms: `NamedFoundsetConverter` l.44 and `NamedFoundSetPropertyController`
    l.185.
  - Method pickers (event handlers and method properties): `PersistPropertySource` l.955,
    l.1138 and l.1156 create `MethodPropertyController`, whose editor is `MethodCellEditor`
    (editors, l.76). It opens `MethodDialog` with `MethodTreeContentProvider` (l.222, l.234,
    l.248, l.260, l.281, l.330–368: scopes, modules, form methods). The same dialog is used
    by `ComboboxPropertyAuthenticator` l.303–305, `ValueListEditor` l.347–380,
    `EventsComposite` l.423 and `RelayEditorProvider` l.66. `ScriptProviderPropertyController`
    l.147 uses `ScriptProviderCellEditor`.
  - The method converter in `PersistPropertySource` l.1084–1109 only resolves an existing
    reference. Do not filter it, so that an existing reference to a test method still shows
    (and the builder marks it).
  - **Where the filter goes:** `FormContentProvider`, `RelatedFormsContentProvider` and
    `MethodDialog.MethodTreeContentProvider` receive the edited persist or its context (see
    their constructors and `PersistContext`). Filtering inside these three classes covers
    every picker above with no change to the callers. `NamedFoundsetConverter` and
    `NamedFoundSetPropertyController` need a small filter of their own.
  - **Not filtered on purpose:** the designer's render path resolves forms by name
    (`HeadlessFormTemplateContent` l.117, l.319, l.337 and `DesignerFilter` l.134 call
    `fs.getForm(name)`). It does not list candidates, and a test form has to render in the
    designer.
  - **Not investigated:** whether the Angular designer frontend
    (`com.servoy.eclipse.designer.rfb/node`) offers its own pickers for form or method
    properties (for example from its own property editor components). The Java side offers
    none. The implementer must check the frontend for form and method pickers fed from the
    server, and add the same context rule there if any exist.

### 3.6 Runtime execution: test runs and the debug clients

- **JSUnit run:** unchanged. The test client loads the active solution, which now contains
  its test scopes and forms, so `SolutionJSUnitSuiteCodeBuilder` finds the `test*` methods
  without any change. Module tests are still collected by the existing module recursion.
  This is the same behaviour as today, where the module subtree is included.
- `TestTarget`: no new kind. The "Tests" node (§3.8) runs `new TestTarget(solution)`, the
  test scope node runs `GLOBAL_SCOPE` and the test form node runs `FORM`, as today.
- Path fixes in the jsunit plugin:
  - `JSUnitTestRunnerUI` (l.246, l.277): build the file path of a failing test through
    `SolutionSerializer.getScriptPath`, so double-clicking a failure opens
    `tests/forms/x.js`.
  - `JSUnitCoverageWriter` (l.398, l.403, l.437): use the same helper, so test files get
    correct paths (or are left out of the coverage). Coverage of the **production** files is
    what matters. Test files must not be reported as uncovered production code, so the
    writer skips test scopes and test forms.
- **Debug clients (Titanium/NG, smart):** they load the active solution through
  `FlattenedSolution`, so test scopes and test forms are present in a developer debug client
  too. This is harmless: they are only called by tests. Nothing is filtered at runtime, which
  keeps the change small. Exported or deployed solutions do not contain them (§3.7).
- **Login/authentication solutions (decided: behaviour unchanged):** `RunJSUnitTests.run`
  (l.121–132) checks the **active** solution only (`getMustAuthenticate()` or
  `getLoginSolutionName() != null`) and refuses with a warning. That stays as is, with no
  bypass. Consequence: a solution that requires authentication cannot run the tests of its own
  `tests/` folder directly. As today, the workaround is a solution without authentication that
  has it as a module. The suite builder's module recursion (§3.6) then runs the module's
  tests, including those in the module's `tests/` folder, so the wrapper needs no tests of
  its own. The warning text in `RunJSUnitTests` already describes this workaround and does
  not change. No `servoy_test` solution uses authentication.
- **CI runner (`test/j2db_test`, `ServoyJSUnitTestRunner`) (decided: unchanged for now):**
  it imports an exported `.servoy` and runs the suite through the same suite builder. The
  export ignores test content (§3.7), so a solution whose tests were moved into `tests/`
  runs no tests in that CI. Solutions that keep their tests in root `forms/` and scope files
  are not affected. Running `tests/` content in CI is a follow-up (§6). The runner uses
  `SolutionSerializer` and `JSUnitCoverageWriter` for the lcov output. The path fix in
  `JSUnitCoverageWriter` (above) also applies there. The coverage writer must get "is test
  content" from the live repository only (`TestContent`), and treat everything as
  production when no marker exists.
- **Modules:** the suite builder keeps recursing into modules, and each module's tests are
  in that module's `tests/` folder. A module's test persists are not visible as test
  content to the parent's production code (the builder warning of §3.4 applies to every
  solution of the flattened solution, not only the root).

### 3.7 Export (solution and WAR)

- **Decided: every export ignores test content, with no switch and no option.** Solution
  (`.servoy`) export, WAR export and the other exporters never contain test scopes, test
  forms or their methods and variables, so tests do not ship.
- **Known consequence for CI:** the `servoy_test` CI exports a `.servoy` and imports it into
  a test client to run the tests (§2.5). Tests in a `tests/` folder are not in that export,
  so that CI does not run them. This is accepted for this case. An opt-in way to include
  tests in the command-line `.servoy` export (for example a `-tests` argument on
  `ArgumentChest`/`WorkspaceExporter`, passed from `test_runner.xml`) is a follow-up if
  needed (§6).
- **`.servoy` export:**
  - `XMLExporter` (server repo) skips persists for which `TestContent.isTestPersist` is
    true. That covers test forms and test-scope methods/variables.
  - Skipping the form is enough for a test form. Its children go with it.
  - A test form can extend a production form (`extendsID`), and a production form must never
    extend a test form. Excluding a test form when nothing production points at it is safe.
    The builder reports a production form whose parent is a test form (§3.4).
- **WAR export:**
  - `SolutionSerializer.writeRuntimeSolution` (l.1787) skips the same persists.
  - `AbstractWarExportModel.searchForComponentsAndServicesBothDefaultAndInSolution` skips
    test forms and test scopes, so components used only by test forms do not get included.
- **Mobile export, NG Desktop export and the command-line `WorkspaceExporter`:** they use
  the same `IXMLExporter`/serializer paths and inherit the exclusion. Verify the mobile
  exporter (`MobileExporter` l.1187). If it serializes persists itself, add the same skip.
- **Import:** an imported `.servoy` has no tests, so nothing changes.

### 3.8 Solution Explorer: nodes and context menu

- New `UserNodeType.TESTS` node "Tests", the last child of a solution node
  (`addSolutionNodeChildren`, both `children` arrays at l.2813/l.2819). It has two
  children:
  - "Scopes": new type `TEST_SCOPES`. Its children are normal `GLOBALS_ITEM` nodes for
    the names in `TEST_SCOPE_NAMES`, built with the existing `addScopesNodeChildren` logic
    and a name filter.
  - "Forms": new type `TEST_FORMS`. Its children are normal `FORM` nodes for the test
    forms.
  - The children reuse the node types `GLOBALS_ITEM` (test scope) and `FORM` (test form), so
    most existing actions apply to them unchanged. The exceptions are listed in the context
    menu table below.
- The existing "Scopes" and "Forms" nodes leave out test scopes and test forms. This is a
  filter through `TestContent` in `addScopesNodeChildren` and `addFormsNodeChildren`. The
  same filter applies to the working-set children of "Forms". Test forms are not put in
  working sets in this case. How working sets store forms has not been checked and must be
  verified at implementation.
- The "Tests" node is built in `addSolutionNodeChildren`, which serves `SOLUTION`,
  `SOLUTION_ITEM` and `DEVELOPER_SOLUTION` nodes. A module node therefore also gets its own
  "Tests" node. "Run JS Unit Test(s)" on a module's "Tests" node runs what the module's
  solution node runs today (same `TestTarget` mapping in `NodeSolutionUnitTestTarget`).

#### Context menu

How the menu works today (`SolutionExplorerView`): `fillTreeContextMenu` (l.2708) and
`fillListContextMenu` (l.3046) add `ContextAction` dispatchers. Each dispatcher
(`newActionInTreePrimary`/`Secondary`, `deleteActionInTree`, `renameActionInTree`,
`moveActionInTree`, `openAction`, `newActionInListPrimary`, `deleteActionInList`, and so on)
has one action per `UserNodeType`, set with `registerAction(type, action)` in
`createActions` (l.3363–3629). **Each action also checks the node type itself** (for example
`NewScopeAction` l.83, `OpenNewFormWizardAction` l.61, `RenameScopeAction` l.65,
`DeleteScopeAction` l.77, `MoveScopeAction` l.46, `RenamePersistAction` l.55,
`DuplicatePersistAction` l.338, `AbstractMovePersistAction` l.70, `PasteAction` l.158 and
l.194, `CopyAction` l.96–97). Registering a new node type with a dispatcher is not enough:
the action's own check has to accept it, or the action has to be a new class.

| Node | Menu entries | How |
|------|--------------|-----|
| `TESTS` | "Create test scope" (New, primary), "Create test form" (New, secondary), "Run JS Unit Test(s)" | Same two-slot pattern as the `SOLUTION` node (`newSolution` primary l.3386, `newForm` secondary l.3423). |
| `TEST_SCOPES` | "Create test scope", "Run JS Unit Test(s)" | Mirrors `SCOPES_ITEM` (`newScope`, l.3364). Also register it in `newActionInListPrimary` (mirrors l.3466). |
| `TEST_FORMS` | "Create test form", "Run JS Unit Test(s)" | Mirrors `FORMS` (`newForm`, l.3383). Also register it in `newActionInListPrimary` (mirrors l.3465). |
| test scope (`GLOBALS_ITEM`) | New method/variable, rename, delete, open, "Run JS Unit Test(s)" | Unchanged: registrations at l.3366, l.3621, l.3596 and the JSUnit adapter. |
| test form (`FORM`) | New method/variable, rename, delete, duplicate, open in designer, "Run JS Unit Test(s)" | Unchanged: registrations at l.3363, l.3620, l.3590, plus `duplicateFormAction` and the JSUnit adapter. |
| test method/variable items (list pane) | Open, delete | Unchanged (l.3480–3537). |

New and changed behaviour:
- **Create test scope:** `NewScopeAction` gets a "test" mode (new constructor flag). Its
  enablement accepts `TESTS` and `TEST_SCOPES`, and it creates the scope under `tests/` with
  the test marker. The same applies to `OpenNewFormWizardAction` and `NewFormWizard`
  ("Create test form": accepts `TESTS` and `TEST_FORMS`, saves to `tests/forms/`, sets
  `TEST_FORM`).
- **Create new sub form** (`openNewSubFormWizardAction`, l.3421) on a test form creates a
  test form, because a production form must not extend a test form (§3.4). On a production
  form it is unchanged.
- **Move** (`MoveScopeAction` for scopes, `moveFormAction`/`movePersistAction` for forms):
  disabled for test content in this case. Add a `TestContent` check to
  `MoveScopeAction` (l.46) and `AbstractMovePersistAction` (l.70).
- **Copy and paste** (`CopyAction` l.96–97, `PasteAction` l.158/l.194): paste is enabled only
  when source and target are the same kind (test form onto `TEST_FORMS`, production form onto
  `FORMS`). A pasted test form keeps the test marker. This avoids moving content between test
  and production by copy and paste.
- **Run JS Unit Test(s):** add `TESTS`, `TEST_SCOPES` and `TEST_FORMS` to the JSUnit
  `AdapterFactory` (l.85–115) and `NodeSolutionUnitTestTarget`, all mapping to
  `TestTarget(solution)`. The menu entry itself needs no `plugin.xml` change, because it is
  shown for any node that adapts to `SolutionUnitTestTarget`
  (`selectionIsTestTargetButNotMobile`).
- **Not checked, verify at implementation:**
  - the file-name logic of create, rename and delete scope. `NewScopeAction`,
    `RenameScopeAction`, `DeleteScopeAction` and `MoveScopeAction` contain no file path
    code, so the place where a scope's `.js` file is created, renamed or deleted still has
    to be found. It must use `tests/` for test scopes;
  - the form-only actions in the tree menu (`convertToCSSPositionForm`,
    `addFormsToWorkingSet`, `referenceToRegularFormAction`) on test forms;
  - the list-pane content provider branches (`SolutionExplorerListContentProvider`) for
    `TESTS`, `TEST_SCOPES` and `TEST_FORMS`, mirroring the `SCOPES_ITEM` and `FORMS` ones.
- New icon for the Tests node, under `com.servoy.eclipse.ui/icons`. The label strings go
  in `Messages`.
- `LinkWithEditorAction`/`ActiveEditorTracker` (path-based selection sync): selecting a
  `tests/…` file in an editor selects its node under "Tests". Use `getScopeNameFromFile`/
  `getFormNameFromFile` there.

### 3.9 MCP tools (Servoy-Copilot repo, follow-up change in that repo)

This repo needs no change for the tools themselves. The Copilot repo needs the following,
as a separate change or follow-up case, **with the compatibility rules of §3.11**: the same
Copilot code must keep working on 2026.03 and the release branch, which do not have this
feature.

- `createTestFile`: when the running Developer supports the `tests/` folder (§3.11), create
  test scopes in `<solution>/tests/` and test forms in `tests/forms/`. Otherwise keep today's
  behaviour (`test_*`/`*_test` file names, tests in the active `*_test` solution). Do not
  drop the `test_`/`_test` rule unconditionally.
- `runJsUnitTests`/`runTestMethod`: no change in behaviour. They run against the active
  solution, which now contains the tests. Remove the stale `excludeModules` comment in
  `JSUnitRunnerService` (l.130–136).
- skill4servoy `servoy-unittester` docs: describe both layouts. On a Developer with
  `tests/` support, tests are in `tests/` of the solution under test and there is no
  `setTarget` to a `*_test` solution. On older versions the `*_test` solution rule stays.
  The skill can learn which case applies from a tool that reports the capability (§3.11).
- Persist-creating tools (`createForm`, `duplicatePersist`, `movePersist`) need no change.
  Creating test forms goes through `createTestFile`.

### 3.11 Compatibility with older versions (2026.03 and the release branch)

**Decided:** the feature is master only and is not backported. Changes in this repo or in
Servoy-Copilot must not break Copilot on 2026.03 and on the release branch (the
`release` and `2026.03` branches of this repo). Copilot has only a `master` branch, so the
same Copilot build runs on all of them.

The Servoy-Copilot repo is built once and runs on several Developer versions. Its manifests
(`com.servoy.eclipse.developer.mcp`) require the Eclipse and shared bundles in the range
`[2026.3.3, 2027.6.0)`, and `com.servoy.eclipse.servoypilot` imports the packages
`com.servoy.eclipse.jsunit`, `com.servoy.eclipse.model.test` and
`com.servoy.eclipse.model.repository` without a version. Master is `2027.3.0-SNAPSHOT`.
Copilot code that uses `TestTarget`, `RunJSUnitHandler.findSmartClientTestLaunchConfiguration`
and `SolutionSerializer` therefore has to compile and run against 2026.03, the release
branch and master. The rules that follow from this:

1. **Additive changes only to anything Copilot uses.** Do not rename, remove or change the
   signature, return type or behaviour of the public API of `SolutionSerializer`
   (`getRelativePath`, `getScriptName`, `getScriptPath`, `getFormNameFromFile`, ...),
   `TestTarget`, `SolutionJSUnitSuiteCodeBuilder`, `RunJSUnitHandler` and the exported
   `com.servoy.eclipse.model.*` and `com.servoy.eclipse.jsunit.*` packages. New behaviour
   goes into new methods (for example `getScopeNameFromFile`) or new overloads. Existing
   methods keep their results for existing (non-test) persists. The same applies to
   `servoy_shared` (`Solution`, `Form`): new classes and constants only.
2. **No new persisted data.** The test marker is runtime-only (§3.2), and the files use the
   existing formats. `fileVersion` does not change. A solution with a `tests/` folder
   therefore still loads on an older Developer. The older Developer ignores the folder (§2.2),
   so the tests are not loaded there and nothing else breaks. The feature is not backported
   by this spec, so this is the expected behaviour on older versions.
3. **Copilot detects the capability at run time, never by assuming master.** The Copilot
   code must not reference `PersistHelper.isTestPersist`/`isTestForm`/`isTestScope`,
   `Solution.TEST_SCOPE_NAMES`, `Form.TEST_FORM`, `SolutionSerializer.TESTS_DIR` or
   `getScopeNameFromFile` directly in code that is loaded on older versions, because that
   would fail with `NoSuchFieldError` or `NoSuchMethodError` there. Use one small helper in
   Copilot, for example `TestsFolderSupport.isSupported()`, that checks once whether the
   method `com.servoy.j2db.util.PersistHelper.isTestPersist(IPersist)` exists (capability
   presence, not a version number, so a later backport is detected correctly). Calls
   that need the new API go through reflection or through a separate class that is only loaded
   when `isSupported()` is true. Without support, every tool behaves exactly as today.
4. **MCP tool results stay compatible.** Tool names, parameters and result formats of the
   existing MCP tools do not change. Anything new (for example a "supports tests folder"
   flag in the target info of `getTarget`) is an additional optional field, so older clients
   and skills that ignore it still work.
5. **This repo's own build must not need a newer servoy-client or server than its
   branch.** The changes in `servoy_shared` (§3.2) and `XMLExporter` (§3.7) go into the
   servoy-client and server repos on the same branch line as this change (master). They are
   not required on 2026.03 or the release branch unless the feature is backported.
6. **Verification:** compile `com.servoy.eclipse.developer.mcp` and
   `com.servoy.eclipse.servoypilot` against the 2026.03 target (without the feature), and run
   their existing unit tests there and on master. This is part of the acceptance criteria.

### 3.10 Migration of existing `_test` solutions — follow-up case

This is not part of this case. Recommended shape for the follow-up:
- A Solution Explorer action on a solution node (pattern: `WebPackageUpgradeAction`).
- It moves the scopes and forms of `<name>_test` into `<name>/tests/`, reusing the move
  logic of `PersistMoveService`/`movePersist`.
- It reports name clashes instead of renaming.
- It leaves the old solution in place for the user to delete.

## 4. Implementation plan

servoy-client (`servoy_shared`):
1. Add `Solution.TEST_SCOPE_NAMES` and `Form.TEST_FORM` runtime properties. Add the static
   methods `isTestPersist(IPersist)`, `isTestForm(Form)` and `isTestScope(Solution, String)`
   to the existing `com.servoy.j2db.util.PersistHelper` (no new class), with unit tests in
   `servoy_shared.tests`.

server (`j2db_server`):
2. `XMLExporter`: skip persists for which `TestContent.isTestPersist` is true. No switch,
   no change to `IExportSolutionModel` or the command-line arguments.

servoy-eclipse, `com.servoy.eclipse.model`:
3. `SolutionSerializer`: add `TESTS_DIR` and test paths in `getRelativePath`/
   `getScriptName`/`getScriptPath`. Make `getFormNameFromFile` accept `tests/forms`. Add
   `getScopeNameFromFile`.
4. `SolutionDeserializer`: change `isContainerDir`, the scope name for `tests/*.js`, and set
   `TEST_FORM` on forms read from `tests/forms`.
5. `ServoyProject.getTestScopeNames()`, and `getGlobalScopenames()` also listing
   `tests/*.js`.
6. `ServoyBuilder.checkDuplicateScopes`, and the `ServoyBuilderUtils` incremental shapes.
7. `SolutionSerializer.writeRuntimeSolution` and `AbstractWarExportModel` component scan:
   skip test content.
8. Make sure the editing copy keeps `TEST_FORM` (§3.2).

`com.servoy.eclipse.core`:
9. `ServoyModel.refreshGlobalScopes`: also set `TEST_SCOPE_NAMES`.

`com.servoy.eclipse.debug`:
10. Replace the path checks in `ElementResolver`, `TypeProvider`, `ValueCollectionProvider`
    and `ServoyScriptValidator` with the serializer helpers. Build scope resource paths in
    `TypeCreator`/`ValueCollectionProvider` through `getScriptPath`.
11. First read `TypeCache` and estimate the per-context cache (§3.5). If it is small and
    low-risk: add `ElementResolver.isTestContext(ITypeInfoContext)`, filter test content out
    of the scopes type, the forms type, `TypeProvider.listTypes` and `ValueCollectionProvider`
    for production files, and make the type cache context carry the test/production context.
    If not, skip this step, keep completion unfiltered, and note it in the commit message and
    the spec as a follow-up.
12. Add the marker `TEST_CONTENT_REFERENCED_FROM_PRODUCTION`, its preference item and
    message, `ServoyBuilderUtils.checkTestReference`, and call it from the reference
    checks listed in §3.4. `ServoyScriptValidator`: the same warning for script references
    from non-test files.

`com.servoy.eclipse.jsunit`:
12. Use `getScriptPath` in `JSUnitTestRunnerUI`. In `JSUnitCoverageWriter`, use
    `getScriptPath` and skip test content.
13. `AdapterFactory`/`NodeSolutionUnitTestTarget`: handle the `TESTS`, `TEST_SCOPES` and
    `TEST_FORMS` nodes.

`com.servoy.eclipse.ui`:
14. Add `UserNodeType.TESTS`, `TEST_SCOPES` and `TEST_FORMS`, the tree content provider
    nodes and filters, the list content provider branches, the icon and the messages.
15. Solution Explorer context menu (§3.8): give `NewScopeAction`, `OpenNewFormWizardAction`
    and `NewFormWizard` a "test" mode, register "Create test scope"/"Create test form" for
    `TESTS`, `TEST_SCOPES` and `TEST_FORMS` in `SolutionExplorerView.createActions` (tree
    and list dispatchers), make "Create new sub form" on a test form create a test form,
    disable move for test content (`MoveScopeAction`, `AbstractMovePersistAction`), restrict
    paste to the same kind (`PasteAction`), and add the three node types to the JSUnit
    `AdapterFactory`. Find the file-name logic of create/rename/delete scope and make it use
    `tests/`. Update the path checks in `LinkWithEditorAction`/`ActiveEditorTracker`.

Jira (the case text still describes the co-activation approach, which this spec replaces;
the description is not rewritten, comments carry the change):
- **Before implementation starts:** post a comment on SVY-21490 explaining the new approach
  (tests in a `tests` folder of the solution instead of a co-activated test solution).
  Show the text and get confirmation before posting.
- **When the case is done:** post a closing comment (what was built, what is deferred to the
  follow-up cases for migration, E2E and the Copilot/skill changes). Do this before moving
  the case to review.

Tests:
16. Unit tests:
    - model.tests: serializer/deserializer round trip of a solution with `tests/`, through
      `RepositoryFixture`; path helpers; export skip in `writeRuntimeSolution`.
    - debug.tests: scope and form context of `tests/…` files, through `ScriptContextFixture`.
    - jsunit.tests: suite builder finding a test-scope method; coverage writer skipping
      test content.
    - ui.tests: tree provider grouping, if feasible with mocks.
17. One integration test, in core or model `.integration.tests`: a solution with
    `tests/x.js` is activated, a JSUnit run finds and runs its `testX`, and renaming the
    production method it calls creates a builder marker in the test file.

## 5. Acceptance criteria

- [ ] A solution with `tests/<scope>.js` and `tests/forms/<form>.frm|.js` loads. The test
      scopes and forms exist as persists and carry the test marker, in the real solution and
      in the editing solution.
- [ ] Saving a test scope or test form (an edit in the script editor, the form designer or
      the properties view) writes it back to `tests/…`. Nothing is moved to the root or
      `forms/`, and nothing is deleted.
- [ ] Creating, renaming, duplicating and deleting a test scope or test form from Solution
      Explorer works and keeps the files under `tests/`. "Create test scope" and "Create test
      form" are offered on the "Tests", "Scopes" and "Forms" nodes under it ("Tests" offers
      both), and not on the normal "Scopes" and "Forms" nodes. "Create new sub form" on a test
      form creates a test form. Move is not offered for test scopes and test forms. Paste only
      works between the same kind (test onto test, production onto production).
- [ ] Solution Explorer shows a "Tests" node with "Scopes" and "Forms" children. Test
      content is not shown under the normal "Scopes"/"Forms" nodes.
- [ ] Code completion in `tests/<scope>.js` offers that scope's variables, production
      scopes, forms and `jsunit`. In `tests/forms/<form>.js` it offers the form's members. F3
      from a test file into production code works. F3 to a test scope opens
      `tests/<scope>.js`.
- [ ] Renaming or deleting a production method that a test calls produces a builder
      marker in the test file on the next full build (or when the test file is rebuilt),
      without switching the active solution (§3.4).
- [ ] A test scope or test form with the same name as a production one (in the solution or a
      module) gets a builder error.
- [ ] Test scopes, test forms and their methods and variables do not appear in code
      completion of a production file, in the solution itself or in any of its modules. In a
      test file the completion shows everything of the solution and its modules.
      **Conditional:** this criterion applies only if the `TypeCache` change is judged small
      and safe (§3.5). Otherwise it moves to a follow-up case, and the test file context
      (a test file sees everything, `tests/…` files get scope and form completion) still
      has to work.
- [ ] The properties view and the pickers (event-handler method pickers, tab panel, portal,
      form component and `extendsID` form pickers, global variable pickers) of a production
      form, or of a production element, do not offer test content. For a test form they
      offer everything. This includes the form designer, which uses the same property
      editors.
- [ ] A reference to test content from production content gets the builder marker
      `testContentReferencedFromProduction` (warning, severity configurable in the
      preferences): from a production file (script), an event handler, a tab panel, portal,
      `containedForm`, login form or form component property, or a first form setting. A
      production form that extends a test form gets the same marker as an error.
- [ ] "Run JS Unit Test(s)" on the solution, the Tests node, a test scope, a test form or a
      single test method runs the tests of the active solution without changing the active
      solution. Clicking a failure opens the correct `tests/…` file.
- [ ] The JSUnit coverage report does not list test files as uncovered production code.
- [ ] A `.servoy` export and a WAR export of a solution with tests contain no test scopes,
      test-scope methods/variables or test forms. Components used only by test forms are not
      added to the WAR.
- [ ] The command-line exporter (`WorkspaceExporter`) also produces a `.servoy` without test
      content, for a solution with a `tests/` folder.
- [ ] A test form that extends a production form works. A production form that extends a
      test form gets a builder error.
- [ ] Solutions without a `tests` folder behave exactly as before. The existing unit and
      integration tests pass.
- [ ] No public API of `SolutionSerializer`, `TestTarget`, `SolutionJSUnitSuiteCodeBuilder`,
      `RunJSUnitHandler` or the exported model and jsunit packages was removed or changed
      incompatibly (checked by comparing the exported API against the 2026.03 branch).
      The Copilot bundles `com.servoy.eclipse.developer.mcp` and
      `com.servoy.eclipse.servoypilot` still compile against the 2026.03 target and their
      unit tests pass there and on master (§3.11).
- [ ] A solution with a `tests/` folder, saved by this Developer, loads on a 2026.03
      Developer without errors, and its files in `tests/` are left untouched (§3.11).

## 6. Out of scope

- Revalidating, on an incremental build, the script files that call a renamed or deleted
  method (production and test files alike). Today the marker appears on the next full
  build. Follow-up case (§3.4).

- E2E (Cypress) tests in the solution. That is a follow-up case.
- Migration of existing `<name>_test` solutions (§3.10). That is a follow-up case.
- MCP tool and skill doc changes in Servoy-Copilot/skill4servoy (§3.9). They are a separate
  change in that repo.
- Relations, value lists, media, menus and datasources under `tests/`. Fixtures of this kind
  stay in the solution root and are exported with it (§3.1). Folders nested deeper than
  `tests/forms/`.
- Converting the `servoy_test` solutions to the new layout (part of the migration
  follow-up), and the mobile JSUnit solutions (`testcase_mobile_solutionModel*`).
- Filtering test content out of developer debug clients (§3.6).
- Running tests of solutions that must authenticate without a wrapper solution (behaviour
  unchanged, §3.6).
- Moving persists between production and test content.
- An "export with tests" option, in the export wizard or on the command line (`-tests`). It is
  a follow-up if the `servoy_test` CI has to run tests from `tests/` folders (§3.7).

## 7. Open questions

| Question | Owner | Status |
|----------|-------|--------|
| Can completion be filtered per production/test context without too much trouble (a per-context `TypeCache` key, project name suffix or type name suffix)? If not, completion filtering moves to a follow-up case (§3.5). | implementer | open, to be decided at implementation after reading `TypeCache` |
| Does the Angular designer frontend (`designer.rfb/node`) offer its own form or method pickers fed from the server? The Java side has none (§3.5a). | implementer | open |
| Should tests of modules keep running when the parent solution runs "all" (current suite-builder behaviour), or only the active solution's own `tests/`? | developer | open (recommendation: keep current behaviour) |
