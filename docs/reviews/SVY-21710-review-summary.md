# Peer review summary - SVY-21710

Allow an unstored calculation to be a real UUID type in Servoy.

**Risk: MODERATE.** The form builder still flags a text field bound to a MEDIA calc whose runtime `TYPE` property is null, and calcs never get `TYPE` from `@type`. So a UUID calc made with the new combo entry (MEDIA + `@type {UUID}`) gets "incompatible dataprovider type (MEDIA)" when it is bound to a text field (`com.servoy.eclipse.model/.../builder/ServoyFormBuilder.java:2145-2147`). This was found by reading the code; no builder was run. The issue was resolved by the reviewer with this as a follow-up.

Reviewed scope: `servoy-eclipse` `dc12d0d9ef` (calc type combo UUID entry, `CalculationUuidMarker`, label provider, unit tests, triage and spec docs) and `servoy-client` `4098f461b` (`Relation.isUUID` reads the UUID flag for calcs, `ScriptCalculation.getFlags` also accepts `@return {UUID}`, `ScriptVariable.getFlags` no longer throws when `@type` has no trailing newline). Both commits are on `release` (2026.12) and `master`, so the release-target check matched Fix Version 2026.12. No security relevance: the tag is developer-authored JSDoc metadata that only sets a flag.

Related: SVY-21701 (`b3d595654`, reviewed in `SVY-21701-review-summary.md`). This change keeps its TEXT-calc rule unchanged, so the SVY-21701 question about stored TEXT calcs also applies to the 2026.12 line.

## Manual test plan

**Verifying the fix**
1. In the developer, open a table's calculations editor and create an unstored calc.
2. Choose "UUID" in the Returned type combo. Check that the `.js` declaration gets `@type {UUID}`, the type stays MEDIA, and the type column shows "UUID".
3. Create a relation from that calc to a native-UUID column. It should save with no type error.
4. Switch the calc back to TEXT. The tag should disappear, and the relation should still validate through the SVY-21701 TEXT rule.

**Regression checks**
1. An existing TEXT calc returning a UUID, used as a relation key, still validates.
2. Bind the UUID calc from step 2 to a text field on a form, build, and check the Problems view for "incompatible dataprovider type (MEDIA)". Compare with a global variable tagged `@type {UUID}`, which is expected to show no marker.
3. Bind a calc that has only `@return {UUID}` to a valuelist with a TEXT real value, and check that the mismatch marker behaves as it does for a UUID column.
4. Stored calcs (a column with the same name) do not get a tag written.
5. A one-line declaration `/** @type {UUID}*/` on a global variable does not throw.

**Automated checks:** `RelationUuidArrayKeyTypeTest` in servoy-client `servoy_shared.tests`; `CalculationUuidMarkerTest` in `com.servoy.eclipse.ui.tests` (eclipse-ide `runJUnitTests`, `junitVersion: "6"`).

## Possible improvements / follow-ups

- **Builder marker:** exempt UUID calcs from the MEDIA element-type check in `ServoyFormBuilder` (for example with `hasFlag(IBaseColumn.UUID_COLUMN)`, as `Relation.isUUID` now does).
- The `@return {UUID}` fallback in `ScriptCalculation.getFlags` reaches every `getFlags` consumer (SQL key conversion, valuelist check, solution model), not only relations. Choosing another type in the combo also removes a user's own `@return {UUID}` line. Intent not confirmed.
- `ScriptCalculation.hasUUIDReturnTag` does not check that the comment is a leading `/** */` block; `CalculationUuidMarker` does.
- The calculations editor UI was not run in a live developer by the author, and no full Tycho build was reported.
- Dropped during review: the claim that a non-MEDIA, non-TEXT calc tagged `@type {UUID}` used to validate. `SolutionDeserializer` only sets `jsType`/`TYPE` for script variables, so the old `isUUID(calc)` was always false and nothing regressed.

## Open questions for the author

1. Should a calc that only has `@return {UUID}` be treated as a UUID outside relations too (SQL key conversion, valuelist check)?
2. Is removing a user's `@return {UUID}` line when another type is chosen intended?
3. Should a UUID calc made with the new combo entry be exempt from the builder's MEDIA element-type check?
4. Was the UI run in a live developer, and was a full Tycho build run?
