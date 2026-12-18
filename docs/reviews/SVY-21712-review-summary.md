# SVY-21712 review summary: Inconsistent behavior with UUID columns in DBI files

**Risk: LOW.** The change is 19 lines in `ColumnComposite.initDataBindings` and only affects primary keys the table editor auto-creates for a UUID PK preference. The one open point is the saved `.dbi` on a real database, which only a manual run can confirm.

Reviewed scope: servoy-eclipse `e56070a17f` (SVY-21712 keep native-UUID PK column consistent in the DBI file [ai]). The commit is on `master` and `origin/release` (2026.12), so it matches Fix Version 2026.12. No other repository has commits for this issue.

## Manual test plan

Verifying the fix:
1. Set the primary-key type preference to "UUID (DB native)". Create a new table on SQL Server and open it in the table editor. Check that the PK shows length 16 before and after save.
2. Add a second UUID column through the column-type dropdown. Compare the two `.dbi` entries: dataType, length, flags and `compatibleColumnTypes` should match. The PK differs only by the PK flag and the UUID-generator auto-enter.
3. Repeat on PostgreSQL. The PK must not be stored as `dataType 2000`.
4. Repeat with the UUID byte-array (MEDIA 16) and string-array (TEXT 36) PK preferences.

Regression checks:
1. With the INTEGER PK preference, create a new table. The `.dbi` must be the same as before (sequence and autoEnter unchanged).
2. Open an existing table that already has a `.dbi`. It must not be modified.
3. Reopen the table after save. The PK must be unchanged and no dirty marker may appear.

This plan is also posted on the issue (comment 236001).

## Possible improvements and follow-ups

- Existing `.dbi` files with a `dataType 1` or `2000` PK are not repaired. The spec puts this out of scope on purpose, because normalizing on the serializer side would corrupt columns that are stored correctly. Decide whether SVY-21701 (DBI-only WAR build) needs a follow-up issue for those files.
- Spec section 5 asks for a serialization test in `com.servoy.eclipse.model.tests`. The delivered test is `com.servoy.eclipse.ui.tests` `com.servoy.eclipse.ui.editors.table.NativeUuidPkDbiConsistencyTest`. Either add the model test or update the spec, whose test-placement question is still marked open.
- The fix depends on server-side code in the `server` repository (`j2db_server/.../server/persistence/Server.java`). Around lines 3297-3303, that code records the realized type as compatible when it differs from the configured type. The unit test mocks this step. Checked on paper, it gives the same `.dbi` as a dropdown column. A run on a real database has not been done.
- If `createNewColumnInfo` throws, or if the data model manager is null, the configured type is skipped without an error. The PK then ends up in its pre-fix state. Neither case is likely in the editor.
