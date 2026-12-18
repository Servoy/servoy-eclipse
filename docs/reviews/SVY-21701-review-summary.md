# Peer review summary - SVY-21701

Relation errors with calculations returning a UUID in 2026.3.2.

**Risk: LOW.** The worst finding is that the new rule also accepts *stored* TEXT calcs against a native UUID column, so the Developer no longer flags a varchar-to-uuid join that the database can reject. That case is narrow and only concerns a missing build-time marker.

Reviewed scope: `servoy-client` `lts_2026`, `b3d595654` ("SVY-21701 accept a TEXT calc against a native-UUID relation column [ai]"), one file, `servoy_shared/src/com/servoy/j2db/persistence/Relation.java` (+9/-4). No servoy-eclipse commits. The commit is in tag `2026.3.3` and on `release` (2026.12, tag `2026.12_RC1`) and `master`, so the release-target check matched both Fix Versions (2026.12, 2026.3.3 LTS). No security relevance: `checkKeyTypes` only runs in the Developer (`ServoyRelationBuilder`, `RelationEditor`), and relation keys reach SQL as bound parameters.

The follow-up SVY-21710 (servoy-client `4098f461b` on release/master) keeps this TEXT-calc rule unchanged and adds a separate MEDIA + `@type {UUID}` route.

## Manual test plan

Also posted on SVY-21701 (comment 236002).

**Verifying the fix**
1. In a 2026.3.3 Developer, create table B with a native UUID column `id` (PostgreSQL `uuid`, or MEDIA + UUID flag in the `.dbi`).
2. On table A, add an unstored calculation `b_id` with return type TEXT that returns a B id as a string.
3. Create relation `a_to_b` with `b_id = id`. Build the solution: no `RELATION_ITEM_TYPE_PROBLEM` marker, and the relation editor shows no key-type error.
4. Run a DBI-only WAR export (or Cloud build) with the 2026.3.3 jars. It must succeed. On 2026.3.2 the same setup fails with "Key type from b_id (TEXT) does not match with type from id (MEDIA)".
5. In an NG client, show a record of A and check that `a_to_b` loads the matching B record.

**Regression checks**
1. Change the primary key of `a_to_b` to a plain TEXT column of A. The builder must still report the key-type ERROR.
2. Use a TEXT scope variable as the primary key against `id`. It must still be flagged.
3. Use a UUID-typed scope variable against `id`. It must still pass.
4. Use a `null` literal / `is null` relation item against `id`. It must still pass.
5. Use TEXT-to-INTEGER and INTEGER-to-NUMBER relation items on non-UUID columns. They must still be accepted, and a TEXT-to-DATETIME item must still be flagged.

## Possible improvements / follow-ups

- **Stored TEXT calcs** (`Relation.java:843` on lts_2026): `FlattenedSolution.getDataProviderForTable` returns the calculation before the column, and a stored calc reports its backing column's type, so the new rule also accepts a stored varchar calc. `SQLGenerator.createJoin` joins on that column, so a related sort, find or QB join can fail on PostgreSQL with `uuid = character varying`. This was inferred from the code, not observed. If only unstored calcs are meant, add a check that the table has no column with the calc's name. The same rule is on the 2026.12 line.
- A TEXT calc that sometimes returns a string that is not a UUID now passes the check. At runtime `Utils.getAsUUID` returns `null` for it (trace-level log only), so the related foundset is empty for those records. This is the intended conversion behaviour.
- No test covers this branch on `lts_2026`. On mainline, `RelationUuidArrayKeyTypeTest` covers the calc cases after SVY-21710.
- Jira lists 2026.3.3 LTS as unreleased, but tag `2026.3.3` exists and `lts_2026` is at 2026.3.4-SNAPSHOT. The Jira version may only need to be marked released.

## Open questions for the author

1. Is the TEXT-calc rule meant to include stored calculations, or only unstored ones like the one in the report?
2. Should a test for this branch be backported to `lts_2026`?
3. Has 2026.3.3 shipped?
