# Review Summary — SVYX-1150: MultiFileUpload Upload 405 Error

**Risk: LOW.** The root cause (what empties sessionStorage) is unknown, so the fix treats the symptom and could return a stale in-memory clientnr in an unproven edge case.

**Reviewed scope:** repo `servoy-eclipse`, branch `master`, commits `5240707b29` (fix in `sablo.service.ts`), `8eced7a10c` (tests), `964168c684` (docs). The fix is also cherry-picked to `release`, `lts_2026`, `lts_2025` and `lts_2024`. The release-target check is MATCH for Fix Versions 2026.12, 2024.3.13 LTS, 2026.3.3 LTS and 2025.3.8 LTS.

## Manual test plan

**Verifying the fix**
1. Open an NG client solution with a MultiFileUpload and log in.
2. In the browser console run `sessionStorage.removeItem('clientnr')`.
3. Upload a file. The TUS URL must contain the real client number and not `null`, and the upload must succeed.
4. Check that `sessionStorage['clientnr']` is restored.

**Regression checks**
1. Duplicate the tab (SVY-15950). The new tab must get its own client and not reuse the old number.
2. Reload the page and check that the client number and the websocket reconnect still work.
3. Drop the connection (offline/online). The reconnect URL must not contain `null`.
4. Open a new window from the solution, and check that the URL has the right `clientnr`.

Automated: `cd com.servoy.eclipse.ngclient.ui/node && npx ng test --include="**/sablo.service.spec.ts" --no-watch` and `npm run lint` (not run during the review).

## Possible improvements / follow-ups
- Find what clears `sessionStorage['clientnr']`. The fix is unconfirmed by the customer.
- Decide what should happen if the in-memory clientnr refers to a client the server has already removed (the upload would fail with a different error).
- `getClientnr()` now writes to sessionStorage (a getter side effect). This is a product judgement call.
- The LTS cherry-picks were not diffed or built, and they ship without the new specs. Check them with `tsc`/build.
