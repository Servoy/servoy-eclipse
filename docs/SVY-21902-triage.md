# Triage Report — SVY-21902

**Subject:** NG2 client: masked time field (HH:mm|mask) stops pushing values after an invalid entry. TypeError in FormattingService.unformat

**Verdict:** PROCEED

## Reported problem
A text field or calendar on a DATETIME dataprovider with format `HH:mm|mask` throws `TypeError: Cannot read properties of undefined (reading 'setFullYear')` in `FormattingService.unformat`. This happens after the user has entered an unparseable value such as `HH:08`. After that, later pushes fail with `Invalid date/time value: 08:00` (`date_converter.ts`). The user sees no error and the old value stays on the server.

## Root-cause assessment
The fix belongs in this repo (servoy-eclipse). The file is `com.servoy.eclipse.ngclient.ui/node/projects/servoy-public/src/lib/format/formatting.service.ts`. I read this file and confirmed the following. I did not run the reproduction.

- In `unformat`, the DATETIME branch (lines 130-160) parses with `DateTime.fromFormat(...).toJSDate()`. If the result is invalid and `useHeuristics` is true, it fills a `Map<string, Date>` `possibleDates` from `getHeuristicFormats`.
- It then sets `d = this.findClosestDate(possibleDates, servoyFormat)`.
- With input like `HH:08`, no heuristic format matches. The map is empty, so `findClosestDate` falls through to the "closest date" fallback (lines 175-180). There, `Math.min(...[])` is `Infinity`, `indexOf` returns `-1`, and `dateArray[-1]` is `undefined`.
- `d` is now `undefined`. If `currentValue` is valid and the format has no `y`, line 149 calls `d.setFullYear(...)` and throws. The `M` and `d` branches (lines 153 and 156) would throw the same way.
- The ticket's code snippet is slightly outdated. `findClosestDate` now takes a `Map<string, Date>`. The defect is the same: an empty map returns `undefined`.
- Without heuristics, `d` stays an Invalid Date and nothing throws. The date_converter then rejects it with "Invalid date/time value".
- A secondary issue: `setFullYear`, `setMonth` and `setDate` on an Invalid Date still leave it invalid. That part is harmless.

## Ticket premise check
- The proposed fix is correct and minimal. `findClosestDate` should not return `undefined` for an empty map, and `unformat` should guard on a valid `d`.
- The ticket describes only the crash. It does not explain why the second entry `08:00` also fails to parse, or why the field shows `HH:08` in step 2. Most likely the raw masked string, including the `HH` placeholder, is passed to `unformat` or kept as the stored value. This is unverified. I did not trace the mask or text-field input path.
- Fixing the TypeError alone will not make the dataprovider receive 08:00 in step 4. The user would still get an Invalid Date push, or a null or rejected value, instead of a crash. The expected behaviour needs to be defined: reject or revert the invalid input, or clear the value. The follow-up step is to check how the mask component and `date_converter.ts` handle an Invalid Date.

## Approaches considered
1. Minimal guard as suggested in the ticket.
   - Pros: tiny change that fixes the TypeError.
   - Cons: invalid input still produces an Invalid Date. Whether the user sees an error depends on the callers.
   - Details: `findClosestDate` returns `new Date(NaN)` when the map is empty (or when `dateArray` is empty). `unformat` applies the year, month and day adjustments only when `!isNaN(d.getTime())`.
2. Guard plus handling of an invalid result in the callers (the mask and text-field blur path and `date_converter`).
   - Pros: this fixes the user-visible symptom, because the invalid entry no longer silently sticks.
   - Cons: it touches more components and needs the expected behaviour defined. It may also need changes in the bootstrapcomponents or servoy-extra-components repos.
3. No code change needed.
   - Pros: none that apply.
   - Cons: the bug is real and reproducible from the code. The TypeError makes the field unusable until reload, so this is not an option.

## Recommendation
PROCEED with approach 1 as the baseline.
- Apply it in `formatting.service.ts` in servoy-eclipse, in the `servoy-public` package.
- Add a Vitest spec for `unformat` with `HH:mm`, `HH:08` and a valid `currentValue`, with `useHeuristics` true. It should not throw and should return an Invalid Date.
- While implementing, check how the mask component calls `parse` and consider approach 2.
- Commit message: `SVY-21902 ... [ai]`.

## Git history findings
- Recent commits on this file are `f13367d895` (SVY-21678, harden against non-string format), `8a6e46dd90` (inject() fallback), and the tsconfig strictness commits `a6e8005ce1` and `05fd3a1f00`.
- None of them touches the heuristic or `findClosestDate` logic.
- There is no sign of a regression in this area. The empty-map case has been unguarded since the Map-based `findClosestDate` was introduced.
- I did not run `git blame` on lines 130-181 specifically.
