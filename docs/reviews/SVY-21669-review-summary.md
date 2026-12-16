# Review summary — SVY-21669

**Risk: LOW.** No concrete problem found. The new check flags any component whose `json.cssPosition` lacks one of the six keys, and the default severity is WARNING, so an existing solution with such json would get new warnings (`ServoyFormBuilder.fieldDisagrees`). A scan of 400 `.frm` files (74 components with both representations) found no partial json and no mismatch. That sample is small and has no customer solutions.

**Scope:** servoy-eclipse, commit `452db22638` on `release` (also on `master`).
**Also reviewed (sibling repo):** skill4servoy, commit `75db9a8` on `master` (docs only: `frm.spec.md` new section "Compact string and json.cssPosition must agree", `correctness.md` reviewer rule rated MAJOR). The order and the left/right-anchored examples are correct.
**Release target:** Fix Version 2026.12, MATCH (`release` is the 2026.12.0 rc line; tag `2026.12_RC1` contains the commit).

## Manual test plan

**Verifying the fix**
1. Make a form with a label whose compact cssPosition string is `8,-1,12,-1,100,20` and whose `json.cssPosition` has right=12, bottom=-1. Build. Expect one WARNING in the Problems view naming the element, the compact string and the json.
2. Run the quick fix "Fix json cssPosition to match the stored cssPosition string". The json takes the string's values, the form saves, and the marker clears after the rebuild.
3. Check that the compact string in the file is unchanged and the label still renders where the string places it.

**Regression checks**
4. Forms with the legacy size/location model: no marker.
5. A component with no `json.cssPosition`, and one where `cssPosition` is not an object: no marker.
6. A `json.cssPosition` with fewer than six keys: a marker is raised. Decide whether this is acceptable.
7. Values `8`, `"8"`, `8.0`, and extra json keys: no marker.
8. Inherited forms and form components: no marker or quick fix targets the wrong form (in code, inherited elements are not visited).
9. Severity preference Ignore: no marker. Error: shown as an error.
10. Select several mismatch markers and use "fix all": every one is fixed and saved.
11. Other form-problem markers (for example `cssPositionNoBodyPart`) keep their own quick fix, with no extra fix.
12. Open an older, large solution and compare build time and Problems count before and after.

Automated: `CssPositionMismatchTest` (`com.servoy.eclipse.model.tests`, plainjunit) passed 20 of 20. It covers only the comparison logic, not the builder wiring or the quick fix.

## Possible improvements / follow-ups
- Partial `json.cssPosition` (fewer than six keys) is flagged by design. The designer's resize/move path sets `cssPosition` as a whole object, and the scan found no partial json. Not checked against customer solutions.
- Default WARNING applies to existing solutions on upgrade. Whether an export or CI flow fails on warnings was not checked.
- The marker message embeds the whole `json.cssPosition` text. Optional: print only the six compared fields.
- Optional: guard `(JSONObject)wc.getOwnProperty("json")` with `instanceof`, as in SVY-21667. The same cast already exists in `ServoyBuilder`, and I could not trigger it.
- Checked in code, no problem: the core `ServoyQuickFixGenerator` returns no fix for the new marker (its `PROJECT_FORM_MARKER_TYPE` branch needs the `cssPositionNoBodyPart` attribute), and `form.acceptVisitor` does not visit inherited elements, so the quick fix targets the form's own persists.
- skill4servoy `frm.spec.md`: the "bottom-anchored (20px from bottom)" example `"-1,20,20,-1,100,30"` sets both right=20 and bottom=20, so it is bottom-right anchored. String and json agree, so nothing breaks, but the label is misleading in a section about getting the field order right. Relabel it or use `"-1,-1,20,-1,100,30"`.

## Jira
The manual test plan was posted to SVY-21669 as comment 235802.
