# SVY-21655 peer-review summary (review after reopen)

**Risk: LOW.** The worst surviving finding is a small visible default change: absolute forms with no body part now get explicit overflow styles in form containers (`formcontainer.ts:224`). It is intended by the fix and is client-only.

Reviewed scope: servoy-eclipse, branch `lts_2024`, `com.servoy.eclipse.ngclient.ui/node/src`. Commits `84e988fcfd` (read the `body` part instead of the first part) and `09d5bb8183` (after the reopen: for absolute forms without a body part, derive overflow from the form's own `scrollbars`). The first fix was reviewed earlier (`6c7aa94b49`), which asked whether a fallback for body-less forms was wanted. The reopen fix is that fallback.

Release-target check: MATCH. The 2024.3.13, 2025.3.8 and 2026.3.3 tags contain the fix. The `release` branch (2026.12.0) contains it.

## Manual test plan

### Verifying the fix
1. Absolute form with only a Footer part, scrollbars never/never, min width larger than its container, shown in a legacy tabpanel: no scrollbars should appear.
2. Repeat step 1 in a tabless panel and in a form container.
3. Absolute form with Title Header, Header, Body and Footer, never/never, larger than its container: no scrollbars should appear (original report).
4. Repeat steps 1 and 3 in a bootstrap tabpanel and accordion.

### Regression checks
1. Footer-only absolute form with default scrollbars in a legacy tabpanel: looks as before (overflow auto).
2. Footer-only form with "always" scrollbars: scrollbars show.
3. Form with a Body part and scrollbars set: the body setting wins.
4. Header-only absolute form with never/never: no spec covers it, check by hand.
5. Responsive form with no body part: behaviour unchanged.

Automated: `npm run test_headless` in `com.servoy.eclipse.ngclient.ui/node`, covering `types.spec.ts`, `formcontainer.spec.ts` and `tabpanel.spec.ts`. Not run during the review.

## Possible improvements / follow-ups
- No spec runs a real `FormCache` through the tabpanel (`tabpanel.spec.ts` mocks `getBodyPartLayout`), so the exact reopen scenario is covered only at `FormCache` level.
- No spec for Header-only or Title-header-only forms.
- If the server sends the form `scrollbars` value as a non-number, the fallback silently does nothing. Confirm the wire type in a running client.
- Forms with no body part and default scrollbars now get `overflow: auto` in form containers (they got the browser default `visible` before). Confirm this is acceptable on the LTS lines.
- The fix was silently dropped once in a forward merge (restored by `ea197ffe9d`). Re-check `getBodyPartLayout()` after the next forward merge.
- The bootstrap tabpanel and accordion use the same accessor from a separate repository (`bootstrapcomponents`). It needs no matching change (read on its `2025.3` branch; not checked on the 2024 LTS branch).
