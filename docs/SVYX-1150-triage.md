# Triage Report — SVYX-1150

**Subject:** MultiFileUpload Upload 405 Error (null client number in the TUS upload URL)

**Verdict:** PROCEED

## Reported problem
Intermittently, uploads through the MultiFileUpload component fail. The TUS POST goes to `tus/upload/null/<form>/<component>/onFileUploaded/`. The server answers 405 because `TusServlet` only accepts `/tus/upload/[0-9]+/.+/.+/.+/` (`TusServlet.java:79`). The websocket of the same page keeps working, and only a logout and login recovers the upload. The reporter cannot reproduce it. A manual reproduction by deleting `sessionStorage['clientnr']` gives the same symptom.

## Root-cause assessment
`SabloService.getClientnr()` (`com.servoy.eclipse.ngclient.ui/node/src/sablo/sablo.service.ts`) reads only `sessionStorage['clientnr']` and then the `clientnr` URL parameter. It has no other source. When both are empty it returns null. The live websocket knows the number, but `getClientnr()` never consults it.

Why the websocket keeps working while the lookup is empty:
- `clearSabloInfo()` removes `clientnr` and `windownr` from session storage. Its only caller is the `SabloService` constructor, when a `svy_session_lock` is found. It runs once per page load.
- The server sends `clientnr` only on a fresh connection. `BaseWindow.onOpen` calls `sendWindowNr()` only when the URL has no `lastServerMessageNumber`. A reconnect carries that parameter and returns early, so nothing repairs a wiped value.
- The websocket reads `connectionArguments['args']` on every reconnect. It holds the number captured earlier, so reconnects succeed.

Callers that break the same way when `getClientnr()` returns null:

| Caller | Effect |
|---|---|
| `application.service.ts` `generateUploadUrl()` | `tus/upload/null/...`, 405 (the report) |
| `clientfunction.service.ts` | `clientfunctions.js?clientnr=null` |
| `sablo.service.ts` `getWindowUrl()` | a new window opens with `clientnr=null` and cannot join the session |
| `sablo.service.ts` `connect()` | null goes into the connection args |
| `servoy_public_impl.service.ts`, `servoy_public_designer_impl.service.ts` | the public API returns null cast to string |

A second weakness in the same area: on a message that carries only `windownr`, `setConnectionPathArguments([getClientnr(), ...])` wrote null into the websocket args after a wipe. The next reconnect would go to `/websocket/null/...`. It does not match this report, but it is the same weakness.

Not verified:
- What empties the session storage in real use. I found no code path that does it while leaving a usable websocket. A construction-time clear is followed by a fresh connect, which re-sends `clientnr` and writes it back.
- Candidates, all hypotheses: the lock removal on `pagehide` (SVY-17915, iOS) with bfcache or frozen pages; solution or third-party JS calling `sessionStorage.clear()`/`removeItem`; a duplicated tab or `window.open` context.
- Where the 405 is raised. It most likely comes from the tus library URI matching.
- The affected Servoy version (asked on the ticket, not answered).

## Ticket premise check
The report points at the upload component or the TUS library. The URL is wrong before it reaches Uppy or Tus, so the library is not the cause. The MultiFileUpload component builds the URL once at init, so a null at that moment stays for the life of the component. The null itself comes from `getClientnr()` in the platform, so the fix belongs here and no component change is needed: with the fallback, the number is valid when the component builds its URL. This was not checked against a real reproduction.

## Approaches considered
1. **Keep an in-memory copy of the client number in `SabloService` and fall back to it (recommended).**
   - How: a private `clientnr` field, set on `connect()` and on every `msg.clientnr`. `getClientnr()` returns storage, then the URL parameter, then the field, and writes the field back to storage on a fallback. Path args are only refreshed when the number is non-null.
   - Pros: small, local, fixes every caller at once, does not touch the duplicated-tab behaviour (SVY-15950), because `clearSabloInfo()` still runs at construction and a new instance starts empty.
   - Cons: does not explain or remove the cause of the wipe.
2. **Read the number back from the websocket's `connectionArguments['args']`.**
   - Cons: the field is private, can be stale, and is overwritten from `getClientnr()` itself, so it can turn null in the case above. Rejected.
3. **Make the server resend `clientnr` on reconnect.**
   - Pros: repairs the value at the source of truth.
   - Cons: a protocol change on every branch, with client and server versions to keep compatible. Not needed for the fix.
4. **A clearer server response for an unknown client (410 or a log line).**
   - Cons: `TusServlet.service()` calls `tusFileUploadService.process()` before the client number is parsed (line 114 vs 139), so the response is already committed. It needs a pre-check. Only an add-on, not the fix.
5. **No code change, wait for a reproduction.**
   - Cons: users are hitting it and only logout and login recovers it.

## Recommendation
PROCEED with approach 1 on `lts_2024` and merge up (`lts_2025`, `lts_2026`, `release`, `master`). Add Vitest tests on `release`/`master`, where a `sablo.service.spec.ts` exists. Ask the reporter for the Servoy version and for the diagnostics listed in the spec (section 7), because the cause of the wipe is still open. A component-side guard in `servoy-extra-components` (refresh the TUS endpoint before each upload and refuse a null number) was considered and dropped, because the core fix covers every caller.

## Git history findings
- The lock logic comes from `2b49c9997e` (SVY-15950, duplicated-tab handling, 2021-03-22), extended by `a854a94750` (SVY-17915, 2023-02-08, remove the lock on `pagehide` for iOS). I found no earlier ticket about an empty client number.
- The `master`/`release` file was converted to `inject()` and prettier in 2026 (`74eff863f7`, `c2c2f0a4a0`, `d1794cf2fd`), so a patch from the LTS branches does not apply cleanly there.
- `lts_2026` and `lts_2025` store the file with CRLF while `.gitattributes` says `text=auto eol=lf`, which makes a text merge conflict across the whole file.
- The fix commits are `5240707b29` (code, `lts_2024`) and `8eced7a10c` (tests, `release`).
