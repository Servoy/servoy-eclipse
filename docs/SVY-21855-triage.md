# Triage Report — SVY-21855

**Subject:** Typeahead Behavior Not Preserved in Default Combo box Components (TiNG)

**Verdict:** NO_ACTION

## Reported problem
The reporter says that in NG1 the default Combobox supports typeahead: the user types text and the open dropdown shows the matching entries. They say TiNG (2024.3.12 LTS) does not preserve this. The ticket gives no repro steps, screenshots or attachments. It asks for a fix in 2024.3.13 LTS (fix version 2024.3.13 LTS) and proposes no implementation.

The only comment is from Johan Compagner (2026-12-07). He thinks this is a behavior change, not a bug. In his words, typing should still work and filter, but it behaves and looks different because it is a completely different kind of component. He adds that it only filters the list already in the browser and is not a real, server-side typeahead. He asks why the reporter does not use the Typeahead component.

## Root-cause assessment
The code is `com.servoy.eclipse.ngclient.ui/node/projects/servoydefault/src/lib/combobox/combobox.ts` and `combobox.html`.

- The TiNG combobox is a `ngbDropdown` with a `<button>` toggle, not an `<input>`. There is no text field, so the user cannot type free text into a box.
- Typing is handled by `handleKeyDown`. A printable key opens the dropdown if it is closed and appends to `keyboardSelectValue`. Backspace removes the last character. The typed string is shown in a tooltip (`lastSelectValue`).
- The matching part of each item is bolded through `getRemainingValueBefore`, `getStrongValue` and `getRemainingValueAfter`.
- `scrollToFirstMatchingItem` focuses the first item that contains the typed text.
- The list is not filtered. All items stay visible. The component only highlights the matches and jumps to the first one.

So the component is a type-to-select combobox with match highlighting. It does not hide non-matching entries as you type. I did not run it in a browser and did not look at the NG1 implementation. I cannot confirm exactly what NG1 shows, so the NG1 side rests on the ticket text and on the SVY-16720 commit messages.

This is a design decision, not a regression. Commit d57469a0b5 (SVY-16720, 2021-12-22) says "do not allow filtering in combobox. just point to the first value that matches. Also allow backspace". Commit c082b708ad (SVY-16720, 2022-01-28) refined it. Recent history for the folder (SVY-21357 find mode, signal migration, coverage) did not touch this behavior.

## Ticket premise check
The ticket claims TiNG did not "preserve" NG1 behavior. That is partly true, because the two components differ. It is not a defect, because the difference was deliberate and dates from 2021 (SVY-16720). The ticket does not say which part is missing: filtering the visible list, an editable input, or highlighting. That is vague, and without it the fix scope cannot be defined.

The ticket also asks for a fix in an LTS maintenance release. Adding filtering or an editable input would change the component's behavior and visual design. That is a feature, not a maintenance fix.

Johan's pointer to the Typeahead component (`servoydefault-typeahead`) is a valid alternative. It is a real input with filtering, and the reporter can use it for this need.

## Approaches considered
1. Add in-browser filtering of the existing dropdown list while typing, hiding non-matching items.
   - Pros: closer to the NG1 look and feel that the reporter describes.
   - Cons: reverses the explicit SVY-16720 decision and changes behavior for all existing solutions. It is a feature change that does not belong in an LTS release. It also needs a decision on the empty-result state, the selection semantics, and `valuelistID` with real values and find mode.
2. Make the combobox editable (an input with a dropdown).
   - Pros: matches typeahead semantics.
   - Cons: this is effectively the Typeahead component, so it duplicates it. Large change and high regression risk.
3. Make filtering an opt-in client property (for example `Combobox.filterOnType`), default off.
   - Pros: no behavior change for existing solutions, and the reporter gets what they want.
   - Cons: new API surface that needs documenting. It is still a feature, so it is not suitable for an LTS fix. The decision belongs to product.
4. No code change needed.
   - Pros: the current behavior is intentional and documented in git history. It already supports type-to-select, highlighting and a tooltip. Typeahead covers the filtering use case. There is zero regression risk.
   - Cons: the reporter does not get an NG1-like filter, and they may have to change their forms.

## Recommendation
NO_ACTION. This agrees with Johan's comment. The behavior is a deliberate design difference (SVY-16720), and the filtering need is already served by the Typeahead component. I recommend replying to the reporter with that and pointing them to the Typeahead component.

If product still wants filtering on the combobox, treat it as a separate feature request. Approach 3 (an opt-in client property, default off) is the least risky option, and it should target the current release line, not 2024.3 LTS. The human decides.

## Git history findings
- d57469a0b5 (2021-12-22, SVY-16720): "do not allow filtering in combobox. just point to the first value that matches. Also allow backspace". It introduced `keyboardSelectValue`.
- c082b708ad (2022-01-28, SVY-16720): non-printable keys no longer clear the tooltip.
- Later commits (SVY-21357, SVY-19023 signal and standalone migration, coverage specs) did not change the typing behavior.
- No dependency bump explains the difference. The `ngbDropdown`-based design has been in place since the 2021 work.
- I found no existing spec in `docs/` for this behavior.
