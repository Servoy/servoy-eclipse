# Review Summary — SVY-21476: Extended form allows apparent deletion

**Risk: ELEVATED.** The new "read-only inherited" guard (`DesignerUtil.java:189-193`, `KeyPressedHandler.java:~71`) only checks that a persist has its own `extendsID`, not that it belongs to the current form. In a 3+ level inheritance chain it can re-enable the phantom delete the ticket is about. `FormElementDeleteCommand.redo()` deletes the selected persist directly, so it may even remove the element from the intermediate parent form. This was not confirmed at runtime. Raise to HIGH if the 3-level test deletes from the parent form.

**Scope reviewed:** servoy-eclipse, branch `release`: `852f51ded3` (keyboard delete of override persists) and `676ca73404` (outline Delete guard, `DesignerUtil.containsReadOnlyInheritedElement`).

**Release-target check: MISMATCH (partial).** Fix Version `2026.9.0`. `852f51ded3` is in tags `2026.9.0` and `2026.9_RC2` (satisfied). `676ca73404` (2026-10-28) is on `release` at 2026.9.1, after 2026.9.0 shipped, so it is not satisfied for that version.

## Manual test plan

**Verifying the fix**
1. Open a responsive child form whose override persist sits at the form root with a deep `extendsID` (e.g. `projViewEpic`). Select it and press Delete. Save, close and reopen the form, and restart Developer. The element must stay gone.
2. Repeat through the outline context menu and the editor context menu.
3. Select a purely inherited element (a tab of an inherited tabpanel). Keyboard Delete must do nothing, and the outline Delete must be greyed out.
4. Undo and redo after deleting an override persist.

**Regression checks**
1. Chain A <- B <- C, where B overrides an A element. In C, select that B-owned element and try keyboard, outline and context-menu Delete. Save and reload. Check C's `.frm`, and also B's `.frm` and any other form extending B, for a wrong-form delete.
2. Mixed selection of own and inherited elements: Delete must be blocked as a whole on all three paths.
3. Absolute-layout child form and the classic GEF editor: Delete on override and inherited elements.
4. Cut and tab sequence on an override persist (still blocked, as before).

**Automated:** `eclipse-ide_runJUnitTests`, project `com.servoy.eclipse.designer.tests`, class `DesignerUtilInheritedElementTest`. It was not run during the review, and it has no case for an override owned by an ancestor form.

## Possible improvements / follow-ups
- Tighten the guard: `isOverrideElement(e)` and the persist's ancestor form equals the context form.
- Add a unit test for an override persist owned by an intermediate form.
- Symptoms 1, 2 and 4 of the ticket (outline label, empty extended tabs, copy/paste result) have no change. The spec's `FormOutlineContentProvider` and `FormElementDeleteCommand` items are not implemented. Decide whether to split them into other cases.
- Commit 1 claims `FormElementDeleteCommand` already resolves the real root-level override persist, but its own spec lists this as an open question and no test covers it.
- Outline Delete is silently greyed out and `DeleteCommand.execute()` silently does nothing. A message would help.
- Cut and tab sequence still use the strict check, so Cut is blocked on override persists while Delete works.
- Confirm what SVY-9080 (`5f9ae08544`) intended with outline delete of inherited components.
- Fix Version: confirm whether `676ca73404` is meant for 2026.9.1 and adjust the version label.
