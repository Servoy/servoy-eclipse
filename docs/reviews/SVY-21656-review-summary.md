# SVY-21656 peer-review summary

**Risk: MODERATE.** The replacement zone is a best guess that can follow different DST dates than the user's real zone (e.g. Africa/Cairo rules for an Israeli client), and the last-resort fixed-offset fallback returns GMT instead of the intended offset (verified in jshell).

Reviewed scope: servoy-client `7fc62768f6` "SVY-21656 fix ZoneRulesException for WebClient time-zone from browser offsets [ai]" (1 file, +47/-0, `servoy_headless_client/src/com/servoy/j2db/server/headlessclient/WebClient.java`). Only lts_2024 changes behaviour; the file does not exist on lts_2025 and later.

## Manual test plan

Scope: legacy WebClient on lts_2024 only. NGClient, Smart Client and headless clients are not affected.

**Verifying the fix**
1. Run the lts_2024 WebClient with a solution that calls `i18n.getCurrentTimeZone()` and passes the result to `java.time.ZoneId.of(...)` (or prints the id).
2. Set the browser machine's time zone to one that reports UTC+2 with DST (e.g. Asia/Jerusalem or Europe/Athens), with the server JVM zone set to something else (e.g. UTC). Before the fix the id is `ART` and `ZoneId.of` throws; after the fix `ZoneId.of` succeeds.
3. Note the returned id (expected: an IANA id such as `Africa/Cairo`) and compare its DST start/end dates with the real zone.

**Regression checks**
1. Browser in a zone without DST (e.g. Asia/Dubai): the id is the same as before.
2. Browser in the same zone as the server JVM: the server-default zone is still used (no id change).
3. `utils.dateFormat` and `utils.parseDate` with a date in a DST transition week: compare the result with the real zone.
4. `i18n.setTimeZone(...)` from a script: the explicitly set zone is kept as is.
5. Fallback check (jshell): `TimeZone.getTimeZone("+02:00").getRawOffset()` returns 0 today, i.e. the fixed-offset fallback yields GMT.

## Possible improvements / follow-ups

- Fix the fallback in `toJavaTimeSafeZone`: use `TimeZone.getTimeZone(ZoneOffset.ofTotalSeconds(...))` (gives `GMT+hh:mm`) or prefix the id with `GMT`, instead of `TimeZone.getTimeZone(ZoneOffset...getId())`, which silently gives GMT.
- Consider sending the real zone id from the WebClient browser info page (`Intl.DateTimeFormat().resolvedOptions().timeZone`), as NGClient does, to avoid the DST-calendar guess.
- The issue asks for a warning log when the browser id is not recognised; the commit adds none.
- The issue title and description target NGClient on lts_2026; the commit only fixes the lts_2024 WebClient. Decide whether a separate NGClient hardening case is needed, and whether the 2026.12 / 2026.3.3 LTS / 2025.3.8 LTS Fix Versions are intended.
- No automated test (the helper is private; the code is gone upstream).
