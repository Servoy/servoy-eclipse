# Review Summary — SVY-21892: Utils.equalObjects ignores the ignoreCase flag when comparing a UUID with a String

**Risk: LOW.** A two-branch `equals` to `equalsIgnoreCase` swap that only widens equality for UUID-object vs 36-char-String pairs differing in letter case. The one Medium regression candidate (Row dirty detection, `Row.java:421`) was dropped: `convertedValue` is already normalised to the canonical string or bytes before the comparison.

**Scope reviewed:** servoy-client `d2ce5a722` on `release` (also on master). Fix Version 2026.12, release-target check MATCH.

## Manual test plan

**Verifying the fix**
1. Run `com.servoy.j2db.util.UtilsTest` in `servoy_shared.tests`.
2. In a scratch test, check `Utils.equalObjects(uuid, uuid.toString().toLowerCase(), true)` is true, also with `toUpperCase()` and with `ignoreCase=false`.

**Regression checks**
1. String vs String still honours `ignoreCase`.
2. UUID vs a 36-char non-UUID string returns false without throwing.
3. UUID column set to the upper-case form of its value: no spurious change, saving still works.
4. Related foundsets with UUID foreign keys still resolve (`RelatedFoundSet.checkForeignKeyValue`, `EditRecordList.isSame`).

Automated: `UtilsTest` and `RowEqualsTest` in `servoy_shared.tests`. This plan was also posted on the issue (comment 235877).

## Follow-ups / open questions
- The ticket text says the case-sensitive default must not change, but the maintainer comment (2026-12-07) chose always-ignore-case. Confirm the reporter agrees.
- Tests were not run by the reviewer (`servoy_shared.tests` not imported in Eclipse), and the author's run is not recorded.
- Caller survey was textual grep, truncated at 300 hits, not a JDT reference search. Check for callers that compare with `equalObjects` and then use the same string as a key in a case-sensitive map or set.
- External plugin and extension callers of the default overloads could not be surveyed.
