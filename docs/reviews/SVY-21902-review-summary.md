# Peer review summary - SVY-21902

NG2 client: masked time field (`HH:mm|mask`) stops pushing values after an invalid entry. TypeError in `FormattingService.unformat`.

**Risk: MODERATE.** `unformat` now returns an Invalid Date instead of throwing (or returning `undefined`) for an unparseable DATETIME entry. This also reaches ordinary full-date fields, and the behaviour was verified by reading the code only, nothing was run in a browser.

Reviewed scope: `servoy-eclipse` `master`, `2391ec5877` (fix in `formatting.service.ts` plus 4 Vitest cases) and `4ef8bfc65c` (triage and spec docs only). The fix is already on `release`, `lts_2026`, `lts_2025` and `lts_2024`, so the release-target check matched. No security relevance.

## Manual test plan

**Verifying the fix** (running Developer, NG client)
1. Text field on a DATETIME dataprovider, format `HH:mm|mask`. Click right of the ":", type `08:00`, tab out. The field shows `HH:08`. Expect no `TypeError ... setFullYear` in the browser console.
2. Click in, select all, delete, type `0800`, tab out. The field shows `08:00`. Save and check the dataprovider on the server. Record what it holds, in particular the date part, against the value before step 1.
3. Repeat on a new record (empty dataprovider).
4. Expect an `Invalid date/time value` error from the push in the console after step 1, with no user-visible message. That is today's behaviour, not a regression.

**Regression checks**
1. Text field with format `dd/MM/yyyy` and an existing value. Type `abc`, tab out. Note what the field shows and what the server holds. Before the fix the value was cleared on the server; after it the push throws and the server keeps the old value.
2. The same with `dd/MM/yyyy HH:mm` and with a format without year (e.g. `MM-dd`).
3. Valid entries in `HH:mm|mask`, `dd/MM/yyyy` and `HH:mm`: time-only fields must keep the model's date part on the server.
4. servoydefault calendar on a DATETIME dataprovider: an unparseable value is ignored as before.
5. A short valid value that relies on heuristics (single-digit hour, the SVY-19340 case) still parses.

**Automated checks** (in `com.servoy.eclipse.ngclient.ui/node`): `npx ng test --include="**/formatting.service.spec.ts" --no-watch`, `npm run lint`, `npx tsc --noEmit -p projects/servoy-public/tsconfig.lib.json`.

## Possible improvements / follow-ups

- After an invalid masked entry `FormatDirective` keeps an Invalid Date in `realValue` (`formatcontrolvalueaccessor.directive.ts:130,158`). The push throws in `DateType.fromClientToServer` (`date_converter.ts:19`) with no `try/catch` in `form.service.ts`. The next valid time entry then skips the year/month/day merge and probably takes today's date instead of the model's date.
- Full-date fields: an unparseable entry used to return `undefined` (clearing the value) and now returns an Invalid Date. The new tests only cover `HH:mm`; a spec for `unformat('abc', 'dd/MM/yyyy', 'DATETIME', validDate, true)` is missing.
- The spec (`docs/SVY-21902-unformat-invalid-date-guard.spec.md`, sections 6 and 7) leaves caller-side handling (revert, clear, error state; whether `date_converter` should throw) out of scope with open questions and no linked follow-up case. The reporter's concern ("a single typo silently saves a wrong time") is not addressed by this change.
- The directive no longer logs an unparseable entry, since `unformat` no longer throws.
- Tests 3 and 4 of the 4 new cases pass with or without the fix; only tests 1 and 2 pin the regression.
- Doc drift: the spec's section 2 describes `6a95cafbc1` as the `findClosestDate` rewrite, but it is an end-of-line normalisation commit (the empty-map case dates from `63520f019b` / `8776a20c63`, SVY-19340). The commit body says "Vitest/Jasmine"; the file uses Vitest.

## Open questions for the author

1. After the issue's repro, what does the dataprovider hold on the server (time and date part)? Was this checked in a running client?
2. Is the changed behaviour for unparseable entries in full-date fields (`abc` in `dd/MM/yyyy`) intended, and was it checked?
3. Is a follow-up case planned for the spec's open questions? If so, can it be linked here?
4. Should the directive keep logging when an entry is not parseable?
