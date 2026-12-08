# Spec: SVY-21902 — NG2 client: TypeError in FormattingService.unformat after invalid masked time entry

## 1. Goal
`FormattingService.unformat` must never throw a `TypeError` when the heuristic parse finds no candidate date. For input such as `HH:08` with format `HH:mm`, a valid `currentValue` and `useHeuristics` true, it returns an Invalid Date.

All code changes are in this repo (servoy-eclipse).

- Source: `com.servoy.eclipse.ngclient.ui/node/projects/servoy-public/src/lib/format/formatting.service.ts`
- Spec: `com.servoy.eclipse.ngclient.ui/node/projects/servoy-public/src/lib/format/formatting.service.spec.ts`

## 2. Background
Jira SVY-21902 reports that a text field or calendar on a DATETIME dataprovider with format `HH:mm|mask` stops pushing values after an invalid entry (`HH:08`). The console shows `TypeError: Cannot read properties of undefined (reading 'setFullYear')`. The root cause comes from the triage report `docs/SVY-21902-triage.md`.

- In the DATETIME branch of `unformat` (lines 130-160), the regular parse fails and `useHeuristics` is true. The code collects valid candidates in `possibleDates: Map<string, Date>`.
- For `HH:08` no heuristic format matches, so the map is empty and `findClosestDate` (lines 165-181) reaches its fallback. `Math.min(...[])` is `Infinity`, `indexOf` returns `-1`, and `dateArray[-1]` is `undefined`.
- `d` is then `undefined`. If `currentValue` is valid and the format has no `y`, `d.setFullYear(...)` (line 149) throws. The `setMonth` (line 153) and `setDate` (line 156) branches would throw the same way.
- Git blame confirms that the relevant lines (143, 149, 165, 180) all come from commit `6a95cafbc1` (Johan Compagner, 2026-06-06), the Map-based `findClosestDate` rewrite. The empty-map case has never been guarded. This is not a regression of an intentional design decision.
- The ticket snippet is outdated (it uses an array and `new Date()`). Today the signature is `findClosestDate(dateMap: Map<string, Date>, servoyFormat: string)`.

## 3. Design
Approach 1 from the triage is approved: a minimal guard. Approach 2 (handling invalid results in the callers) is NOT approved and is out of scope.

### 3.1 `findClosestDate` never returns undefined
At the start of `findClosestDate`, return `new Date(NaN)` when `dateMap.size === 0`. This also covers the fallback block, because it is only reached with a non-empty map. The single-entry shortcut and the prefix-match loop are unchanged.

### 3.2 `unformat` guards the currentValue adjustments
Wrap the `currentValue` adjustment block (year, month, day) so it runs only when `d` is a valid date:

```ts
if (currentValue && !isNaN(currentValue.getTime()) && !isNaN(d.getTime())) {
```

Valid dates behave exactly as before. An Invalid Date is returned unchanged, as it already is today when `useHeuristics` is false. This is consistent with existing behaviour, where `setFullYear` and similar calls on an Invalid Date leave it invalid.

### 3.3 Conventions
- No code comments.
- Match the surrounding indentation. The file mixes tabs and spaces, so edit only the touched lines.
- Do not change the public signatures.

## 4. Implementation plan
1. In `formatting.service.ts`, add the empty-map guard at the top of `findClosestDate` (3.1).
2. In `formatting.service.ts`, extend the `currentValue` condition in `unformat` with `!isNaN(d.getTime())` (3.2).
3. In `formatting.service.spec.ts`, add a `describe('SVY-21902 unformat with no heuristic match', ...)` block after the SVY-21678 block. It reuses the existing `service` from the top-level `beforeEach`. Add these tests:
   - `service.unformat('HH:08', 'HH:mm', 'DATETIME', new Date(2024, 4, 10, 0, 0), true)` does not throw, and the result is a `Date` with `isNaN(getTime())` true.
   - The same call with `currentValue` null does not throw and returns an Invalid Date.
   - The same call with `useHeuristics` false does not throw and returns an Invalid Date (no regression).
   - A valid input with `currentValue` still takes year, month and day from `currentValue`. For example `unformat('08:00', 'HH:mm', 'DATETIME', new Date(2024, 4, 10), true)` gives 08:00 on 2024-05-10.
   - The existing 'should corectly unformat dates' test stays green.
4. Verify from `com.servoy.eclipse.ngclient.ui/node`: `ng test servoy-public --no-watch --include "**/formatting.service.spec.ts"`, then `ng lint` for `servoy-public`, then a build.
5. Commit in servoy-eclipse with the message `SVY-21902 guard FormattingService.unformat against empty heuristic result [ai]`.

## 5. Acceptance criteria
- [ ] `unformat('HH:08', 'HH:mm', 'DATETIME', validDate, true)` does not throw and returns an Invalid Date.
- [ ] `findClosestDate` never returns `undefined`. It returns `new Date(NaN)` for an empty map.
- [ ] The year, month and day of `currentValue` are applied only when `d` is valid. Existing valid-date behaviour is unchanged.
- [ ] The new Vitest tests pass, the existing `formatting.service.spec.ts` tests pass, and lint and build are clean.
- [ ] No comments are added to the code.

## 6. Out of scope
- Changes in the callers (the directive, `calendar.ts`, `date_converter.ts`) and in the bootstrapcomponents or servoy-extra-components repos (approach 2).
- Defining or implementing error UI, reverting, or clearing the value on invalid input.
- Changes to the heuristic format generation (`getHeuristicFormats`).
- Any change in servoy-client (Java) code.

## 7. Open questions
Findings from the brief check of the callers (not fully traced, and approach 2 is not approved):

- The text-field path is `FormatDirective.input` in `formatcontrolvalueaccessor.directive.ts` (line 114). It calls `unformat(data, format, type, this.realValue, true)` inside a try/catch. The catch only does `this.log.error(e)` with a `//TODO set error state` marker. Before the fix, a throw leaves `data` as the raw string (`HH:08`). That string is then pushed to the server model, which explains the "stops pushing" symptom. After the fix, `data` becomes an Invalid Date instead.
- `calendar.ts` (`servoydefault`, line 192) calls `formattingService.parse(..., this.dataProviderID(), true)` with the same heuristics flag, so the same crash and the same new result apply.
- `date_converter.ts` (`node/src/sablo/converters`, line 19) throws `Invalid date/time value: ...` for an Invalid Date. It has the comment "what should happen in this scenario, should we return null". The spec test `date_converter.spec.ts` line 105 asserts that this throw is the expected behaviour. So after the fix, an invalid entry will still not reach the server, but the error now comes from the converter, not from `unformat`. The user still sees no message.
- The reproduction's step 4 (08:00 typed after `HH:08` shows 08:00 but is not pushed) is not explained by the ticket. It is unverified whether the mask keeps the `HH` placeholder in the stored value. I did not run it.

| Question | Owner | Status |
|---|---|---|
| What should happen on invalid masked input: revert to the last valid value, clear it, or show an error state? | Product / Johan Compagner | Open, needs a follow-up case (approach 2) |
| Should `date_converter.fromClientToServer` return null instead of throwing for an Invalid Date, and how does the sending code handle the throw? | Johan Compagner | Open |
| Does the mask component leave the `HH:08` placeholder state in a way that makes the second entry `08:00` fail even after this fix? | Developer | Open, needs a manual repro after the fix |
