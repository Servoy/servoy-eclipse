# Peer review summary - SVY-21902

NG2 client: masked time field (`HH:mm|mask`) stops pushing values after an invalid entry. TypeError in `FormattingService.unformat`.

**Risk: MODERATE** at the time of review. The first fix made `unformat` return an Invalid Date instead of throwing (or returning `undefined`) for an unparseable DATETIME entry. This also reached ordinary full-date fields, and the behaviour was verified by reading the code only, nothing was run in a browser. The follow-up `c166253ca1` removes that behaviour change (see the update below).

**Update 2026-12-17:** the two Medium findings below (Invalid Date left in `realValue`, and the changed behaviour of full-date fields) were addressed by the follow-up `c166253ca1` ("SVY-21902 return undefined instead of Invalid Date when no heuristic format matches [ai]"). It is on `lts_2024`, `lts_2025`, `lts_2026`, `release` and `master` (identical patch-id on all five). It restores `findClosestDate` to return `undefined` for an empty map and guards `unformat` with `d && !isNaN(d.getTime())`. The spec now expects `undefined` for `HH:08` and adds `abc` in `dd/MM/yyyy`. Checked in git only; not re-run and not tried in a browser. The residual items are listed under "Possible improvements / follow-ups".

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

- **Resolved by `c166253ca1`:** after an invalid masked entry `FormatDirective` kept an Invalid Date in `realValue` (`formatcontrolvalueaccessor.directive.ts:130,158`), and the push threw in `DateType.fromClientToServer` (`date_converter.ts:19`). Now `unformat` returns `undefined`, `realValue` holds `undefined`, and `date_converter.ts:15` turns it into `null` without throwing.
- **Resolved by `c166253ca1`:** full-date fields. An unparseable entry such as `abc` in `dd/MM/yyyy` returns `undefined` again, as before the first fix, and a spec case now pins it.
- **Still open:** a typo in the masked time field now clears the server value (`null`) instead of keeping the old one. That matches how full-date fields have always behaved, but the reporter's concern ("a single typo silently saves a wrong time") becomes "silently saves nothing". Reverting like the calendar does needs a product decision and a directive change (spec sections 6 and 7, no linked follow-up case).
- **Still open:** a valid time entered after an invalid one has no model date left to merge (`currentValue` is `undefined`), so it takes today's date. Verify the server value in a running client.
- **Still open:** the directive no longer logs an unparseable entry, since `unformat` no longer throws.
- **Still open, docs:** `docs/SVY-21902-triage.md` and `docs/SVY-21902-unformat-invalid-date-guard.spec.md` on master still describe the Invalid Date approach (`new Date(NaN)`, `!isNaN(d.getTime())`); `c166253ca1` did not touch them. The spec's section 2 also describes `6a95cafbc1` as the `findClosestDate` rewrite, but it is an end-of-line normalisation commit (the empty-map case dates from `63520f019b` / `8776a20c63`, SVY-19340). The first commit's body says "Vitest/Jasmine"; the file uses Vitest.
- Test note: in the original four cases only tests 1 and 2 pinned the regression. In the follow-up the two `HH:08` cases and the new `abc` case do; the heuristics-off and valid-time cases are no-regression pins.

## Open questions for the author

1. After the issue's repro, what does the dataprovider hold on the server (time and date part)? Was this checked in a running client?
2. Is the changed behaviour for unparseable entries in full-date fields (`abc` in `dd/MM/yyyy`) intended, and was it checked?
3. Is a follow-up case planned for the spec's open questions? If so, can it be linked here?
4. Should the directive keep logging when an entry is not parseable?
