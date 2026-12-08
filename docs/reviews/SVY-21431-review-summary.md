# Review Summary: SVY-21431 improve servoy builder performance

**Risk: LOW (round 4).** All earlier Medium and High findings are fixed, including the copy-plus-inner-rename case (`SolutionDeserializer.java:1928-1951`, `ServoyBuilder.java:1851-1870`). Two Low residuals remain, both traced in code only. The main gap is test coverage: no automated test would catch removal of the guard that decides "previous file still exists". The plain tests pass (912 run, 0 failed), but the IDE was not driven, so every scenario below is a code trace.

**Scope reviewed:** `servoy-eclipse`, `master` (Fix Version 2026.12, release-target check MATCH). No commits in sibling repositories.
- Round 1: `62ae7701ca` (in-memory duplicate check)
- Round 2: `01f2ed8359` (absolute path plus existence check, Site 1 fix, `SubMonitor` progress)
- Round 3: `06bc085d34` (clear on new UUID, own-file guard, `split()` progress, extended tests)
- Round 4: `e0c70ecbb1` (`DUPLICATE_UUID_PREVIOUS_FILE`, form elements skipped in `checkDuplicateUUID`, cancel wrapper, package-private helpers, new `SolutionDeserializerDuplicateUUIDTest`)

## Findings across rounds

| Finding | Status after round 4 |
|---|---|
| Marker can never clear (round 1) | **Fixed.** Clears when the copy or original is deleted, or when the copy gets a new UUID. |
| False marker for same-file / same-name / other-UUID persist (round 1) | **Fixed** in round 2. |
| Copy given a new UUID keeps the marker (round 2, High) | **Fixed** in round 3. |
| False marker after an external rename (round 2, Medium) | **Fixed.** A pure rename records nothing, because the previous file is gone. |
| Copy plus inner rename not flagged (round 3, Medium) | **Fixed.** The marker lands on the persist's own file `copy.frm`, the same file as the old scan. |
| Per-element markers (round 3, Low) | **Fixed.** `checkDuplicateUUID` skips form elements and clears their flags. |
| Progress froze after the first project (round 2, Low) | **Fixed** in round 3. |
| Cancel between modules (round 3, Low) | **Done, but marginal** (see below). |
| Public API wider than needed (round 3, Low) | **Fixed.** No references outside the package in any sibling repo. |

## Open findings (both Low)

- **L1 Stale resource tree on a pure rename** (`SolutionDeserializer.java:1944`).
  - `fileExists` reads the resource tree. If the delete of `orig.frm` and the add of `renamed.frm` arrive in separate refreshes, the old file may still exist and the pair is recorded.
  - The builder re-checks existence at build time, so it should self-heal. This was not driven at runtime, and the single-delta case is the normal one.
- **L2 Stale marker after the other file gets a new UUID** (`ServoyBuilderUtils.java:136-176`).
  - After a copy plus inner rename, giving the uuid in `orig.frm` a new value clears the in-memory records. The incremental build for `orig.frm` only revisits the form named `orig`, so the marker on `copy.frm` stays until a project-level or full build, or a touch of `copy.frm`.
  - The baseline had the same incremental path, so this is not a regression. The comment on `clearDuplicateUUIDOtherFile` says the builder "then clears the duplicate marker on its next run", which only holds for a run that visits the persist.
- **Test gap:** the test workspace mock makes every file "exist" (`WorkspaceMarkers.java:252`, the non-`existsOnlyWithContent` branch). If the `fileExists` guard were removed, a pure rename would record a false duplicate and every test would still pass. This is the whole point of the round 4 deserializer change.

**On the cancel wrapper (your question):** marginal.
- `split()` can only throw on a user cancel.
- Three of the five calls are inside the `try`/`catch (Exception)` that logs and swallows the exception. Without `forgetLastBuiltState()`, Eclipse would treat that build as complete and the delta as consumed. Before this issue that cancel point did not exist, so the wrapper restores parity with `checkCancel()`.
- The only side effect is one extra full build after a cancel. It is cheap and correct, but the window is small and I would not spend more time on it.

**Changes nobody asked about (harmless):**
- A file renamed without changing its inner name no longer gets a marker on the old, non-existent file name.
- For table nodes, the previous file is built in the read file's directory, so a table moved to another server directory with a changed name gets no record.

## Manual test plan

**Verifying the fix**
1. Load a large solution (ideally the one from the ticket) and run a full Servoy build. Compare build time against `62ae7701ca~1`. No baseline numbers exist.
2. Copy `forms/orig.frm` to `forms/copy.frm` (same inner name) and refresh. The "UUID duplicate found" marker should appear on `orig.frm`.
3. Delete `copy.frm`. The marker should disappear on the next auto-build.
4. Watch the progress bar and label during a full build with several modules. The percentage should move across all modules and forms.

**Regression checks**
1. **Copy with new UUID:** repeat step 2, then change the `uuid` inside `copy.frm` to a new GUID and save. The marker should disappear on the next automatic build, without a clean build.
2. **Copy plus inner rename:** copy `forms/a.frm` to `forms/b.frm` and edit only `"name": "a"` to `"b"`. A duplicate marker should appear, on `b.frm`. This was the Medium finding.
3. **Fix that duplicate three ways**, starting each time from step 2: delete `a.frm`; delete `b.frm`; change the uuid inside `a.frm`. The marker should clear each time. With the third way, check whether it clears on the next incremental build or only after a full build (L2).
4. **Pure rename:** `git mv forms/f1.frm forms/f2.frm` and change the inner name to `f2`. There should be no marker. Repeat without changing the inner name, and with native refresh hooks on (L1).
5. **Swap rename:** rename `formA` and `formB` into each other in one commit and pull. Neither form should get a marker (this was traced in code only).
6. **Form elements:** duplicate a form that has several elements. The form itself should get one `UUIDDuplicate` marker and not one per element. The project-level `UUIDDuplicateIn` markers per element are old behaviour.
7. **Cancel:** start a multi-module first build and cancel between modules. The next build should be a full one, and all modules should get their markers.
8. **Script UUID change:** change the UUID of a method in a `.js` file but keep the name. There should be no marker.
9. **Modules and incremental:** two modules sharing one form UUID, and an incremental build after duplicating a file. Check marker counts and that detection still works.
10. **Quick fix:** with a duplicate marker present, open the quick fix (`ServoyQuickFixGenerator`) and check that it still gets the `Uuid` and `SolutionName` attributes.

**Automated checks:** `ServoyBuilderDuplicateUUIDTest` (9 tests) and `SolutionDeserializerDuplicateUUIDTest` (2 tests, a real `updateSolution` round trip on a temp directory), plus the rest of `plainjunit`: 912 run, 0 failed (`com.servoy.eclipse.model.tests`, `junitVersion: "6"`). Spotbugs was not run.
- **They would catch:**
  - the index confirming without a file check
  - the own-file guard
  - the previous-file fallback
  - a copy recording both files
  - a new UUID clearing both
- **They cannot catch:**
  - removal of the `fileExists` guard (see above)
  - the previous-file arm of `clearDuplicateUUIDOtherFile` (new UUID in `orig.frm`)
  - copy plus inner rename end to end through deserializer and builder
  - the swap rename
  - the form-element skip
  - the cancel wrapper
  - progress
  - `workspaceFileExists` on a real workspace

## Possible improvements / follow-ups
- Make the test workspace mock report a file as missing, for example `existsOnlyWithContent`, and add the pure-rename case: the previous file is gone, nothing is recorded, no marker.
- Add tests for the previous-file arm of the clear, and for copy plus inner rename through both halves.
- L2: when the clear runs, also let the builder revisit the flagged persist (for example by touching the marker's resource), or fix the comment on `clearDuplicateUUIDOtherFile`.
- Placement of `SolutionDeserializerDuplicateUUIDTest`: the repo rule says anything needing `ResourcesPlugin` goes in `integrationpde`. It passes in `plainjunit.repository` because the fixture mocks the workspace, as other tests in that package do. This is accepted here, at the cost of the `fileExists` gap above.
- Measure build time before and after on the ticket's solution.
- Minor: `AGENTS.md` says version `2026.6.0-SNAPSHOT` while the newest unreleased Jira version is 2026.12.
