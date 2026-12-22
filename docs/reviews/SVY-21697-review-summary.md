# Review Summary — SVY-21697: Deleted component reappears after adding a calendar field

**Risk: LOW (was MODERATE).** The skip guard in `ServoyModel.handleChangedFiles` now covers every item stored in a container file. The first review rated it MODERATE because the guard matched an exact path built from the solution name and no test covered it. Follow-up commit `d63ebe1e2b` resolves the path against the project location and adds the missing tests (see "Re-check").

**Scope reviewed:** `servoy-eclipse`, branch `release`: `def07927ec` (SVY-21697), `11ec0be405` (SVY-21576 follow-up, same code) and, in the re-check, `d63ebe1e2b` (SVY-21697 follow-up). All are also on `origin/master`.

## Re-check of `d63ebe1e2b`
- Path match fixed: `classifyOwnCompositeFileChange` now takes the project location, and the new `resolveInSolutionProject` replaces the solution-name segment of the serialized path with it. A proof test written against the old code (project folder `otherfolder`, solution `mysolution`) failed with `expected: OWN_FILE but was: NONE`. The new tests for a differently named folder pass.
- Tests added: 10, covering `isStoredInContainerFile` (component, nested component, script variable excluded, solution older than file version 38) and item classification. 18 of 18 plain tests in `com.servoy.eclipse.core.tests` pass, with no compile errors in `com.servoy.eclipse.core`.
- Still not covered: the tests check the path logic only, not `handleChangedFiles` end to end.

Release-target check: MATCH. Fix Version 2026.12 is the source version of `origin/release` (2026.12.0 rc). Not included in this summary beyond this line, since it is not a mismatch.

## Manual test plan

**Verifying the fix**
1. Import the solution attached to SVY-21697 (`tstDel.servoy`). Open the form in the form editor and add a button or label.
2. Delete the sidenav component through the context menu. Do not save.
3. Add a calendar and assign it a form variable created with the "Create" button in the data provider dialog. The sidenav must stay deleted, and the new variable must appear in the dataprovider list.
4. Save the form. Open `forms/<form>.frm` and confirm the sidenav is gone.

**Regression checks**
1. External edit still arrives: with the form editor open and no unsaved changes, change a component property in `forms/<form>.frm` with an external editor or a git pull. The editor must show the change.
2. Repeat check 1 on a project whose folder name differs from the solution name (fixed in `d63ebe1e2b`, covered by unit tests; confirm once in the running Developer).
3. Unsaved edits survive a script change: move a component without saving, then add a form method. The component must stay where you moved it, and the method must appear.
4. SVY-21576: edit a form's `.less` file and save. The designer preview must repaint with the new CSS. Unsaved component moves or deletes in the same editor must remain.
5. Relation and table editors: with a relation open and unsaved changes, add a calculation in `_calculations.js`. Unsaved relation items must not revert.
6. Custom type properties (for example a grid column array): delete a custom-type entry without saving, then create a form variable. The entry must stay deleted.

Automated: `eclipse-ide` `runJUnitTests`, `junitVersion: "6"`, project `com.servoy.eclipse.core.tests`, package `com.servoy.eclipse.core.tests.plainjunit` (18 tests). Build: `mvn clean verify -pl com.servoy.eclipse.core.tests -am`.

## Possible improvements / follow-ups
- Done in `d63ebe1e2b`: plain tests for `isStoredInContainerFile` and item path resolution, and the container-file path match for a project folder named differently from the solution. The spec checklist (`docs/SVY-21697-deleted-component-reappears.spec.md:168-174`) still shows those boxes unchecked.
- No test runs `handleChangedFiles` end to end; the visitor wiring is verified only by the manual plan above.
- `com.servoy.eclipse.core.tests` now runs in the default `release` reactor build (SVY-21576 pom change). Run the Maven build once to confirm the classpath.
- Documentation drift: `AGENTS.md` says `core.tests` is in the Jenkinsfile `-Pintegration -pl` list, but `Jenkinsfile:209` does not list it. `docs/SVY-21697-triage.md` (~line 116) and the spec still describe the pre-`FORM_CSS_ONLY` `.less` behaviour. `classifyOwnCompositeFileChange` keeps a "composite" name although it is now also used for leaf items.
- Open question: in the `FORM_CSS_ONLY` branch, `changedEditing` is filled only when the editing form exists. Is a missing editing form expected there?

## Proof status
Path-match finding (project folder named differently from the solution): Proven against the reviewed code. The proof test failed with `expected: <OWN_FILE> but was: <NONE>` and was deleted. The finding is fixed by `d63ebe1e2b`, whose tests pass. The proof tested `classifyOwnCompositeFileChange` directly, so it did not establish that such a layout occurs in practice. No other findings were tested.
