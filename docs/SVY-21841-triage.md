# Triage Report — SVY-21841

**Subject:** NGClient: upload progress bar of plugins.file.showFileOpenDialog stays at 0 since 2026.9.0

**Verdict:** PROCEED

## Reported problem
The upload dialog (`FileUploadWindowComponent`) shows no progress since 2026.9.0. The progress bar stays at 0 while the upload itself succeeds. In 2026.6.0 the bar moved. The reporter observed that the POST goes out via `fetch()`, with no `XMLHttpRequest`. They suggest going back to XHR for this request.

## Root-cause assessment
Two causes were found. Both come from the Angular 22 / zoneless migration. I read the code and git history. At triage time I did not run the client, so the second cause was not reproduced. Both causes were confirmed later in a manual test (see the update at the end of this report).

1. **Primary: the HTTP backend changed (confirmed by reading code).**
   - `file-upload-window.component.ts:176` posts with `this.http.post(url, formData, { reportProgress: true, observe: 'events' })` and updates `progress` on `HttpEventType.UploadProgress`.
   - `src/main.ts:19` uses `provideHttpClient(withInterceptorsFromDi())` with no backend feature.
   - In Angular 22, `FetchBackend` is the default HttpBackend. The installed typings say: "`withFetch` is not required anymore. `FetchBackend` is the default" and "To use the XMLHttpRequest API instead, add `withXhr()`" (`@angular/common/types/http.d.ts` around lines 2119 and 2214).
   - Before Angular 22 the default was `HttpXhrBackend`, which emits `UploadProgress`. The fetch API has no upload progress events, so none are emitted.
   - The Angular 22 upgrade (SVY-21274, 2026-07-28, commits 2cebe283f0 and b88f9db197) changed the default. `main.ts` was never adjusted.
   - The RFB designer already hit this and sets `provideHttpClient(withXhr(), withInterceptorsFromDi())` (`com.servoy.eclipse.designer.rfb/node/src/main.ts:17`). The htmlarea spec does the same.

2. **Secondary: zoneless change detection (suspected at triage time; confirmed by the manual test, see the update at the end).**
   - Zoneless was enabled in `c9e85ecef9` (2026-08-13).
   - In `file-upload-window.component.ts`, `progress` and `isUploading` are plain fields (line 51 and the subscribe callback at lines 176-195). The component uses `ChangeDetectionStrategy.Eager`.
   - The template reads them through `getProgress()` (html lines 27-28).
   - Without zone.js, a plain-field write in an async callback does not schedule change detection. Even after switching to XHR, the bar may only repaint when something else triggers a render.
   - Upload progress events arrive as macrotasks. Nothing in this component calls `markForCheck()` or sets a signal.
   - `computed` and `signal` are imported in the file, so the author was already moving some state to signals.

## Ticket premise check
- The problem is in this repo, in the NG client. It is not user-side, expected behaviour or third-party. It is a real regression from the Angular 22 upgrade.
- The ticket's cause (fetch backend, no progress) is correct. The ticket says "Angular 22 / zoneless" and "probably". The dependency bump is confirmed. The zoneless part was only treated as a secondary risk at triage time; the manual test showed it is a second cause that needs its own fix.
- The suggested fix is right in direction, but "send with XMLHttpRequest again" can be done more simply.
  - Option A: add `withXhr()` globally in `src/main.ts`. This restores the pre-22 behaviour for all HttpClient calls and is one line.
  - Option B: use `withXhr()` only for this request. `HttpClient` has no per-request backend switch, so this would need a separate HttpClient or a raw XHR. That is more code.
- The ticket does not mention the zoneless repaint risk. A fix that only adds `withXhr()` could still leave the bar at 0 or make it jump at the end.

## Approaches considered
1. **Add `withXhr()` to `provideHttpClient` in `src/main.ts`, and make `progress` and `isUploading` signals (or call `markForCheck`) in the upload component.**
   - Pros: tiny change. It matches the RFB designer. It restores the 2026.6 behaviour and fixes both causes.
   - Cons: all HttpClient calls in the NG client go back to XHR. That is the old default, so low risk. It does not use the new Angular default.
2. **Use raw `XMLHttpRequest` in `FileUploadWindowComponent` only, with signals for progress.**
   - Pros: no global change. Gives full control (abort, progress).
   - Cons: bypasses HttpClient and interceptors. More code. It is a deviation from the existing HttpClient pattern.
3. **Only `withXhr()`, without touching the component state.**
   - Pros: smallest change.
   - Cons: may still show a stale bar under zoneless. Only acceptable if testing shows the bar repaints.
4. **No code change.**
   - Pros: none for users.
   - Cons: the regression stays. Large uploads give no feedback and look hung. A fetch-based upload cannot report progress, so this is not a docs or config issue.

## Recommendation
PROCEED with approach 1.
- Add `withXhr()` in `com.servoy.eclipse.ngclient.ui/node/src/main.ts`.
- Convert `progress` (and `isUploading`) in `file-upload-window.component.ts` to signals. Update the `getProgress()` template calls and the existing spec if there is one.
- Check where the generated solution `main.ts` comes from and whether the `src/main.ts` change is enough. I only checked this repo's `src/main.ts`.
- Test manually with a 50+ MB file in Chrome. Add a Vitest spec for the component that feeds `HttpEventType.UploadProgress` events through `HttpTestingController` and asserts the progress value.
- Look for other `reportProgress` users. The grep found only this component in the NG client.

## Git history findings
- `2cebe283f0` and `b88f9db197` (2026-07-28, SVY-21274 "upgrade core to angular 22") bumped Angular. `FetchBackend` became the default there. `package.json` now lists `@angular/common` 22.3.2. The installed `node_modules` has 22.1.0, so the local install is out of date.
- `a693ac80b7` (2026-08-12, SVY-19023) replaced `AppModule` with `bootstrapApplication`. `provideHttpClient(withInterceptorsFromDi())` has no backend choice, so the default applies.
- `c9e85ecef9` (2026-08-13) enabled zoneless change detection.
- `82b7d03fb9` (2026-08-06) migrated the RFB designer. It uses `withXhr()` there, so someone already knew about this default.
- `file-upload-window.component.ts` was only touched by refactoring commits (inject() migration, standalone, prettier). The upload logic itself did not change.

## Update after the manual test
Tested in Chrome with a Titanium solution (closePopup), uploading a 656 MB file through plugins.file.showFileOpenDialog:

| Setup | Upload request | Progress bar |
|-------|----------------|--------------|
| Original code | fetch | stays empty |
| Signals only, no withXhr() | fetch | does not move |
| withXhr() only, plain fields | xhr | does not repaint; dev-mode console logs NG0100 ExpressionChangedAfterItHasBeenCheckedError for width (4% to 100%) |
| withXhr() and signals | xhr | fills during the upload (48% seen mid-upload), also without throttling; no console errors |

Both causes are real, so approach 1 (withXhr() in main.ts plus signals in the component) is needed as a whole.
