# Peer-review summary — SVY-21700: Weird error related to CSS position setting in abstract forms

**Risk: ELEVATED.** The new "clear CSS position flag" quick fix is offered on every body-less CSS-position form, including a base form that has UI elements and CSS-position subforms. Clearing the flag there makes `ServoyBuilder` raise a new "should not extend" error on each subform (`ServoyBuilder.java:1427`). This is from code reading only; the scenario was not run.

## Reviewed scope
Repository `servoy-eclipse`, commits by lvostinar: `1084c1bdcf` (lts_2026 version of the change, also in tag 2026.3.3), `1224c67762` (master/release version, same production code) and `1e8deeacd4` (flaky integration test fix, master/release only). Proof tests were not run.

## Release-target check: INDETERMINATE
- Fix Version `2026.12` / servoy-eclipse: satisfied. `origin/release` reads 2026.12.0 and contains all three commits.
- Fix Version `2026.3.3 LTS` / servoy-eclipse: not determined. Jira shows it as not released, but `origin/lts_2026` already reads 2026.3.4 and tag `2026.3.3` contains `1084c1bdcf`. The Jira "released" flag looks stale.

## Manual test plan
**Verifying the fix**
1. Create a non-responsive form with `useCssPosition:true`, no parts and no super form. After the build the Problems view shows the ERROR "uses CSS position layout but has no body part".
2. Right-click the marker and choose "Clear CSS position layout flag of form '<name>'". After the rebuild the marker is gone and `useCssPosition` is no longer in the `.frm`.
3. Repeat with a form that belongs to a module.
4. Repeat with an abstract base form that other forms extend (like the reporter's `svyImportDialog_abstract*` forms). Check the Problems view for the extending forms.

**Regression checks**
1. Base form with a header part only and a few labels, plus two CSS-position subforms with a body part. Apply the fix to the base form and list the markers after the rebuild. Expect "should not extend" errors on the subforms if the main risk holds.
2. Mark a body-less CSS-position form as a form component. Check whether the marker and the quick fix appear. If you apply it, check that the component is still listed in the form-component picker of a CSS-position form.
3. Form whose super form has `useCssPosition:true` and no body part: apply the fix and inspect the `.frm` for an explicit `useCssPosition: null`.
4. Open a flagged form in the designer, move an element without saving, apply the fix from the Problems view. Check the file on disk and the designer state.
5. Other `formProblem` markers keep their previous quick fixes and do not get the new one.
6. Concrete CSS-position form with no body part: the fix turns it into a non-CSS-position form. Check that this is acceptable.

Automated: `ClearFormCssPositionQuickFixIntegrationTest` (master: `com.servoy.eclipse.core.integration.tests`; lts_2026: `com.servoy.eclipse.ui.tests`).

The manual test plan was also posted to the Jira issue (comment 236114).

## Possible improvements and follow-ups
- Limit the quick fix to abstract or extended forms, or refuse or reword it when the form has UI elements and CSS-position subforms.
- Decide whether the "no body part" check should apply to form components at all (`ServoyFormBuilder.java:710` has no `isFormComponent()` guard).
- The error still shows until a user clicks the fix; the reporter asked for it not to appear on abstract forms. Open product question: should the builder skip those forms instead?
- `setUseCssPosition(null)` on a form with a super form leaves an explicit `useCssPosition: null` that no longer inherits the parent's flag (read from servoy-client, not re-verified).
- The fix saves the editing copy without checking for a dirty designer editor (same pattern as `ReconcileCssPositionQuickFix`).
- `docs/SVY-21700-triage.md` and the spec §3 say the fix is selected "by message text"; the code uses the marker attribute `cssPositionNoBodyPart`.
- On lts_2026 the integration test sits in `com.servoy.eclipse.ui.tests`; on master it was moved to `com.servoy.eclipse.core.integration.tests`.
- Same change exists as two commits (`1084c1bdcf` and `1224c67762`), harmless since the production code is identical.

Security: no relevance (developer-side marker quick fix, no new inputs or dependencies).
