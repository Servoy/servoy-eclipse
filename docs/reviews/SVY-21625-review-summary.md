# Review Summary — SVY-21625: Cannot reorder rows in responsive form editor

**Risk: LOW.** The worst surviving finding is the new "skip elements without `svy-layoutname`/`svy-types`" rule in `getParent`, which could skip an unusual container type (designer-only, visual effect).

Scope: `servoy-eclipse` commit `85f5e36992` (on `master` and `origin/release`). Fix Version 2026.12: release-target check MATCH.

## Manual test plan
**Verifying the fix**
1. Open `row_reorder.servoy`, form `resp` (`container-fluid > row1, row2, row3`), in the form designer.
2. Drag `row3` between `row1` and `row2` and drop. It must land between them.
3. Repeat by moving `row1` down below `row3`, and by moving a row up.
4. Drag a row with tall content (for example a grid). The preview must keep its height instead of collapsing to about 40px.

**Regression checks**
1. Drop a new row from the palette between rows, and into an empty container.
2. Drag a component between rows and into a row's column.
3. Drag a row into a nested structure, and onto a form-component or custom container if available.
4. Abort a row drag (Esc or leaving the window). Check the row's height and that the next drag works.
5. Check that an invisible element still shows its indicator (SVY-21248). Also run a copy-drag of a row.
6. On an absolute-layout form, drag a component and a part. Behaviour must be unchanged.

Automated: `npm test` and `npm run lint` in `com.servoy.eclipse.designer.rfb/node` and `com.servoy.eclipse.ngclient.ui/node`.

## Possible improvements / follow-ups
- `designerutils.service.ts:262` skips every element without `svy-layoutname`, `svy-types` or `.svy-form` for layout drags. This is broader than the spec (wrapper only). Confirm that custom or form-component containers still work. `svy-types` was not found in the current TS sources.
- `svy-dragged-layout` is cleared only on `destroyElement` or the next drag. Check whether any abort path skips `destroyElement`.
- The earlier `getParent` changes (SVY-20282, SVY-19767) were not checked against the new skip rule.
- The wrapper from SVY-21248 has now caused regressions in several places (SVY-21578, SVY-21625). Consider removing it, as the triage notes.
- The issue is linked as a duplicate of SVY-21589, so close that case alongside this one.
