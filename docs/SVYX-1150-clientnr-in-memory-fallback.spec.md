# Spec: SVYX-1150 — in-memory client number fallback in SabloService

## 1. Goal
Stop `SabloService.getClientnr()` from returning null while the websocket is still connected. The service keeps the last known client number in memory and falls back to it when session storage and the URL parameter are empty. Upload URLs, `clientfunctions.js` URLs, new window URLs and the websocket reconnect path then keep a valid number. The cause of the storage wipe is not removed here.

## 2. Background

### 2.1 Reported behaviour
Intermittently, uploads fail with a 405 because the TUS URL is `tus/upload/null/...`. Only a logout and login recovers it. See `docs/SVYX-1150-triage.md`.

### 2.2 Root cause
`getClientnr()` has two sources (session storage, URL parameter) and no fallback. The websocket reconnects with its own copy of the number, and the server does not resend `clientnr` on a reconnect, so a wiped value is never restored. Details and the list of affected callers are in the triage.

### 2.3 Relevant code
- `com.servoy.eclipse.ngclient.ui/node/src/sablo/sablo.service.ts`: `connect()`, the `onMessageObject` handler, `getClientnr()`, `getWindowUrl()`, `clearSabloInfo()`, the constructor lock logic.
- `src/ngclient/services/application.service.ts` `generateUploadUrl()`, `src/sablo/clientfunction.service.ts`, `servoy_public_impl.service.ts`, `servoy_public_designer_impl.service.ts`: callers of `getClientnr()`. They need no change.

## 3. Design

### 3.1 In-memory copy
Add a private field `clientnr: string | null = null` to `SabloService`.
- `connect()`: take `initialClientnr = this.getClientnr()`. When it is non-null, store it in the field. Pass `initialClientnr` to `websocketService.connect(...)`.
- `onMessageObject` handler: when `msg.clientnr` is set, store it in the field next to the existing `sessionStorage.set('clientnr', ...)`.

### 3.2 Lookup order
`getClientnr()` returns, in order:
1. `sessionStorage['clientnr']`
2. the `clientnr` URL parameter
3. the in-memory field. On this fallback, write the value back to session storage.

If all three are empty it returns the URL parameter result (null), as before.

### 3.3 No null in the reconnect path
In the `onMessageObject` branch that handles `msg.clientnr || msg.windownr`, call `setConnectionPathArguments(...)` only when `getClientnr()` is non-null.

### 3.4 What does not change
- `clearSabloInfo()` and the constructor lock logic (SVY-15950). The field is an instance field. A new `SabloService` (duplicated tab, new page load) starts empty and does not reuse an old value.
- The server protocol. The server still sends `clientnr` only on a fresh connection.
- The callers of `getClientnr()`.

## 4. Implementation plan
Order: `lts_2024` first, then merge up `lts_2025` → `lts_2026` → `release` → `master`.

1. **`lts_2024`**: apply 3.1 to 3.3 in `sablo.service.ts` in the file's own style (4 spaces, constructor DI). The handler type there is `{[k: string]: unknown}`, so cast `msg.clientnr as string`. No spec file exists on this branch (Karma), so add no test there.
2. **`lts_2025`**: merge. Expect a one-hunk conflict in `connect()` (blank line before `this.wsSession = ...`). Keep the fix.
3. **`lts_2026`**: merge. The whole file conflicts because it is stored with CRLF while `.gitattributes` says `eol=lf`. Take the branch's own version of the file and re-apply the four hunks by hand. Check that `git diff origin/lts_2026 --stat` for the file shows about 20 added and 3 removed lines, not a rewrite.
4. **`release`**: merge. Four conflict hunks from the `inject()` and prettier migration. Take the `master` version of the file (identical to `release` plus the fix), 2-space style, with `string | null` and the `!` assertions at the `connect()` call.
5. **Tests on `release`/`master`**: add to `sablo.service.spec.ts` under `client/window identifiers` (section 5). Commit them as a separate commit after the merge so the merge commit stays a pure conflict resolution.
6. **`master`**: merge `release`. Fast-forward-like. Revert any local edits to the two files first.

Commit subject: `SVYX-1150 fall back to in-memory clientnr when session storage is empty [ai]`, and `SVYX-1150 add sablo.service clientnr fallback tests [ai]` for the tests.

Verification per branch: `npx tsc --noEmit -p src/tsconfig.app.json` (on the LTS branches it also reports missing-module errors for `@servoy/public` and ag-grid when the local install is incomplete; only new errors in `sablo.service.ts` count), and on `release`/`master`: `npx ng test ngclient2 --include="**/sablo.service.spec.ts" --no-watch`.

## 5. Acceptance criteria
- [ ] After a `{clientnr}` message, with storage and URL empty, `getClientnr()` returns the in-memory value.
- [ ] The fallback value is written back to session storage.
- [ ] A value captured at `connect()` time survives a storage wipe.
- [ ] `getWindowUrl()` uses the fallback value.
- [ ] A windownr-only message after a wipe does not call `setConnectionPathArguments` with a null client number.
- [ ] A fresh `SabloService` instance with a stale lock still clears storage and does not reuse an old value.
- [ ] `tsc --noEmit` reports no new error in `sablo.service.ts` on every branch.
- [ ] The Vitest spec passes on `release` and `master` (36 tests: 30 existing plus 6 new, on `master`).
- [ ] The fix is on `lts_2024`, `lts_2025`, `lts_2026`, `release` and `master`.

## 6. Out of scope
- Finding and removing the cause of the storage wipe.
- A server change to resend `clientnr` on reconnect, or a clearer 410 response from `TusServlet` for an unknown client (the response is committed before the client number is parsed, so it would need a pre-check before `process()`).
- Specs for `websocket.service` and `application.service`: the null guard lives in `SabloService`, so a websocket-level test would not exercise it, and a `generateUploadUrl` test would only restate that `getClientnr()` returns a value.
- Karma specs on the LTS branches. They have no `sablo.service.spec.ts`, and a new file would conflict with the Vitest one on `release`.
- A component-side endpoint refresh and null guard in the MultiFileUpload component of `servoy-extra-components`. It was considered and dropped: the core fix gives every caller a valid number.

## 7. Open questions
| Question | Owner | Status |
|----------|-------|--------|
| Which Servoy version is affected? | Reporter | open |
| What empties `sessionStorage['clientnr']` in the customer's case? Needs a console log with the `Found a lock in session storage` warning, the values of `clientnr` and `svy_session_lock` at failure time, the failing upload URL, and optionally a `console.trace` on `sessionStorage.removeItem`/`clear`. | Reporter | open |
| Should the cause be pursued further (pagehide lock removal on bfcache pages, third-party storage calls) once the diagnostics are in? | Developer | open |
