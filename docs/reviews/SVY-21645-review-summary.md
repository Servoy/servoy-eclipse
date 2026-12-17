# Review Summary — SVY-21645: Mobile client: i18n:xxx on component properties (tagstring) not translated

**Risk: MODERATE at review time, no confirmed defect afterwards.** The new primitive branch in `ServiceScriptScope.convertForWire` (`ServiceScriptScope.java:137`) sends every typed primitive service value through its converter. `ValuelistConvertor` returns `null` for an unknown string, so such a value would be dropped, and `CssPositionConvertor` treats its input as an object and may throw on a primitive. The follow-up check found no service spec with such a property (see Verification after the review). The issue was resolved as Fixed with 1h 30m logged.

## Scope reviewed
- servoy-mobile (`release`): `5bdec85`, `b8dab1d`, `081cb84`
- servoy-eclipse (`release`): `aac592be0f` (mobile launcher Edge browser null fix), `1de0b24739` (SDD skill docs)

Fix Version `2026.12`: release-target check MATCH. All commits are in `origin/release` in both repos.

## Verification after the review
- `mvn -B -Pgwttest test -pl servoy_mobile`: `TagStringConvertorTest`, 12 run, 0 failures, 0 errors, 0 skipped.
- `mvn -B -Pgwtcompile compile -pl servoy_mobile`: BUILD SUCCESS, both permutations compiled and linked.
- Jenkins `release/servoy-mobile` build 27 (revision `34a76d2`, which contains all three mobile commits): SUCCESS. The default `not_dev` profile ran the same 12 tests with 0 failures, and Jenkins collected them in its test report.
- Service specs in the local repos (`window`, `dialogs`, `ngutils`): none has a `valuelist` or `cssPosition` model property. `form` and `runtimecomponent` values pass through unchanged when they are strings.

## Manual test plan
**Verifying the fix**
1. Add the i18n messages `test.button.text`, `test.button.tooltip` and `test.other` to a mobile solution.
2. Put a `servoydefault/button` on a form with text `i18n:test.button.text` and tooltip `i18n:test.button.tooltip`. Export it and open it in the mobile client. Both show the translated text.
3. Use a key that does not exist. The button shows `!key!`.
4. Set the text from a script (`elements.btn.text = 'i18n:test.other'`). The translated text is shown.
5. Set text such as `Hello i18n:test.other` and `%%i18n:test.other%%`. Both stay untranslated.
6. Change the locale before the form is first shown. The translation uses the new locale.

**Regression checks**
1. Run a solution that uses `plugins.window` (popup, shortcuts) and `plugins.dialogs`. They behave as before.
2. Check a button or label with plain text, and text typed in by the user. Both are unchanged.
3. Open the mobile launch configuration tab with Edge installed. The browser list shows no empty entry.

Automated check: from the servoy-mobile root, `mvn -B -Pgwttest test -pl servoy_mobile`. On a machine whose `~/.m2/toolchains.xml` points at a missing JDK, pass a toolchains file with `-t`.

## Possible improvements / follow-ups
- Limit the primitive pass in `ServiceScriptScope.convertForWire` to `tagstring`, or make converters return their input when `component == null` and the value is not the shape they handle. Not needed for the specs in these repos, but it would protect third-party service packages, which were not checked.
- Open question for the author: the ticket says "and any plain embedded i18n: keys", but only a leading `i18n:` is translated and `%%i18n:key%%` is left alone. Confirm that the narrower scope is accepted.
- Open question for the author: why is `build-helper-maven-plugin` pinned to 3.6.2 in the root pom? The commit message gives no reason.
- Not checked: a running mobile client with an `i18n:` button, and the JSNI service path has no automated test.
- Locale changes after the first show do not re-translate values already sent. This is an accepted limitation in the spec.
- Decided not to pursue: noting the launcher fix `aac592be0f` on this case or giving it its own case.

## Security
No security relevance of substance. No new endpoint, sink or deserialiser.
