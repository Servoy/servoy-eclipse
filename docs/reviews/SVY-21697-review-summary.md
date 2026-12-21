# Review Summary — SVY-21697: Deleted component reappears after adding a calendar field

**Risk: MODERATE.** The skip guard in `ServoyModel.handleChangedFiles` now covers every item stored in a container file. It decides by an exact path-string match, and no test covers that extension (`ServoyModel.java:2597`, `:2738`).

**Scope reviewed:** `servoy-eclipse`, branch `release`: `def07927ec` (SVY-21697) and `11ec0be405` (SVY-21576 follow-up, same code). Both commits are also on `origin/master` via merge `e7f4a08e0a`.

Release-target check: MATCH. Fix Version 2026.12 is the source version of `origin/release` (2026.12.0 rc). Not included in this summary beyond this line, since it is not a mismatch.

## Manual test plan

**Verifying the fix**
1. Import the solution attached to SVY-21697 (`tstDel.servoy`). Open the form in the form editor and add a button or label.
2. Delete the sidenav component through the context menu. Do not save.
3. Add a calendar and assign it a form variable created with the "Create" button in the data provider dialog. The sidenav must stay deleted, and the new variable must appear in the dataprovider list.
4. Save the form. Open `forms/<form>.frm` and confirm the sidenav is gone.

**Regression checks**
1. External edit still arrives: with the form editor open and no unsaved changes, change a component property in `forms/<form>.frm` with an external editor or a git pull. The editor must show the change.
2. Repeat check 1 on a project whose folder name differs from the solution name, if such a layout is possible.
3. Unsaved edits survive a script change: move a component without saving, then add a form method. The component must stay where you moved it, and the method must appear.
4. SVY-21576: edit a form's `.less` file and save. The designer preview must repaint with the new CSS. Unsaved component moves or deletes in the same editor must remain.
5. Relation and table editors: with a relation open and unsaved changes, add a calculation in `_calculations.js`. Unsaved relation items must not revert.
6. Custom type properties (for example a grid column array): delete a custom-type entry without saving, then create a form variable. The entry must stay deleted.

Automated: `eclipse-ide` `runJUnitTests`, `junitVersion: "6"`, project `com.servoy.eclipse.core.tests`, package `com.servoy.eclipse.core.tests.plainjunit` (8 tests). Build: `mvn clean verify -pl com.servoy.eclipse.core.tests -am`.

## Possible improvements / follow-ups
- Add plain tests for `isStoredInContainerFile` and item path resolution. The spec (`docs/SVY-21697-deleted-component-reappears.spec.md:168-174`) lists them, all unchecked.
- Settle whether a project folder can differ from its solution name; if so, the container-file path match in `handleChangedFiles` (`ServoyModel.java:2738-2740`) would drop external item edits.
- `com.servoy.eclipse.core.tests` now runs in the default `release` reactor build (SVY-21576 pom change). Run the Maven build once to confirm the classpath.
- Documentation drift: `AGENTS.md` says `core.tests` is in the Jenkinsfile `-Pintegration -pl` list, but `Jenkinsfile:209` does not list it. `docs/SVY-21697-triage.md` (~line 116) and the spec still describe the pre-`FORM_CSS_ONLY` `.less` behaviour. `classifyOwnCompositeFileChange` keeps a "composite" name although it is now also used for leaf items.
- Open question: in the `FORM_CSS_ONLY` branch, `changedEditing` is filled only when the editing form exists. Is a missing editing form expected there?

## Proof status
No findings were proven with a test (step not run).
