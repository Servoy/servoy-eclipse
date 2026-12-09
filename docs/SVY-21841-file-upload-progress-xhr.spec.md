# Spec: SVY-21841 — NGClient: upload progress bar of plugins.file.showFileOpenDialog stays at 0 since 2026.9.0

## 1. Goal

Restore the upload progress bar of the file upload dialog (`plugins.file.showFileOpenDialog`) in the NG client (TiNG), so it fills while the file uploads, as it did in 2026.6.0.

Approved approach (triage, approach 1):
- Put the NG client `HttpClient` back on the XHR backend with `withXhr()`, so `HttpEventType.UploadProgress` events are emitted again.
- Make the dialog's upload state signal-based, so the bar repaints under zoneless change detection.
- Cover this with a Vitest spec that feeds `UploadProgress` events through `HttpTestingController`.

## 2. Background

Triage report: `docs/SVY-21841-triage.md`. Summary of the facts the spec relies on:

### 2.1 Cause 1: HTTP backend (confirmed by reading code)
- `FileUploadWindowComponent.doUpload()` (`com.servoy.eclipse.ngclient.ui/node/src/ngclient/services/file-upload-window/file-upload-window.component.ts:176`) posts with `{ reportProgress: true, observe: 'events' }` and updates `progress` on `HttpEventType.UploadProgress`.
- `com.servoy.eclipse.ngclient.ui/node/src/main.ts:19` has `provideHttpClient(withInterceptorsFromDi())` with no backend feature.
- Since Angular 22 `FetchBackend` is the default `HttpBackend`; `fetch()` has no upload progress. `withXhr()` selects the XHR backend again.
- The Angular 22 upgrade (SVY-21274) changed the default; `main.ts` was never adjusted.
- Precedent in this repo: RFB designer `com.servoy.eclipse.designer.rfb/node/src/main.ts:17` uses `provideHttpClient(withXhr(), withInterceptorsFromDi())`; the servoydefault `htmlarea.spec.ts` does the same.

### 2.2 Cause 2: zoneless change detection (confirmed by the manual test)
- Zoneless is active (`provideZonelessChangeDetection()` in `main.ts`, enabled in `c9e85ecef9`).
- In the component, `progress`, `isUploading` and `errorText` are plain fields (lines 51-53) written from async HttpClient callbacks and a `setTimeout`. The class uses `ChangeDetectionStrategy.Eager`. Without zone.js a plain-field write in an async callback does not schedule change detection, so the bar can stay stale or jump at the end even with XHR.
- `signal` and `computed` are already imported and used for `url`, `title`, `multiselect`, `filter`, `parsedFilter`.
- `src/ngclient/` code must follow `com.servoy.eclipse.ngclient.ui/node/AGENTS.md`: signals for reactive state, no signal writes from template-called methods (NG0600), no comments unless asked.
- Manual test result (Chrome, Titanium solution `closePopup`, 656 MB upload), each fix on its own:
  - Original code: the upload request is `fetch`, the bar stays empty.
  - Signals only, no `withXhr()`: the bar does not move (the Fetch backend sends no `UploadProgress` events).
  - `withXhr()` only, plain fields: the bar does not repaint, and the dev-mode console logs `NG0100 ExpressionChangedAfterItHasBeenCheckedError` for `width` (`4%` ... `100%`), so the events arrive but the plain field is not rendered.
  - Both: the request is `xhr`, the bar fills during the upload (48% seen mid-upload, also without throttling) and the console has no errors.
  - Both fixes are therefore needed.

### 2.3 Where the built client's `main.ts` comes from (triage open point, checked)
- `NodeFolderCreatorJob` (`com.servoy.eclipse.ngclient.ui/src/com/servoy/eclipse/ngclient/ui/NodeFolderCreatorJob.java`) copies the bundle's `/node` tree (including `src/`) to the solution's `target/<solution>/` folder. It uses `nodeFolder/src` and `nodeFolder/projects`.
- A grep for `main.ts` / `provideHttpClient` in `*.java` and in `build.properties` / `pom.xml` / `MANIFEST.MF` of the ngclient bundles found no generator or template. A grep of `node/src` found `provideHttpClient` only in `src/main.ts`.
- Conclusion: `node/src/main.ts` is the only place the built NG client configures `provideHttpClient`. `projects/dummy/src/main.ts` (angular.json line 345) is a dev dummy and has no `provideHttpClient` match; leave it alone.
- Other `HttpClient` users in `src/`: only `session-view.ts` (plain `post`, no `reportProgress`). Returning to XHR cannot break it; it was XHR before Angular 22.

### 2.4 Existing spec
`file-upload-window.component.spec.ts` exists (Vitest, TestBed). It covers `parsedFilter`, `getAcceptFilter`, `fileChange`, `getDisplayName` and `isFileValidForUpload`. It provides `HttpClient` / `HttpHandler` with empty providers (`{ provide: HttpClient }`) and a mocked `I18NProvider`. It has no upload tests and does not touch `progress` / `isUploading`.

## 3. Design

### 3.1 `withXhr()` in the built client
`src/main.ts`: change `provideHttpClient(withInterceptorsFromDi())` to `provideHttpClient(withXhr(), withInterceptorsFromDi())` and add `withXhr` to the import from `@angular/common/http`. This restores the pre-Angular-22 behaviour for all `HttpClient` calls. Same shape as the RFB designer.

Rejected: raw `XMLHttpRequest` in the component (bypasses interceptors, more code); a per-request backend switch (HttpClient has none).

### 3.2 Signal state in `FileUploadWindowComponent`
Convert to signals:
- `progress`: `readonly progress = signal(0)`.
- `isUploading`: `readonly isUploading = signal(false)`.
- `errorText`: `readonly errorText = signal('')` (written from the HTTP error callback, same zoneless problem).

Behaviour changes:
- `doUpload()` sets `isUploading` to true, `progress` to 0, `errorText` to `''`.
- In the `UploadProgress` branch, keep the existing logic (only move forward) but use the signal: `if (current >= this.progress()) this.progress.set(current)`. Guard against `r.total` being undefined or 0 to avoid `NaN`/`Infinity` (`HttpProgressEvent.total` is optional): only update when `r.total` is a positive number.
- Error callback: `this.errorText.set(err.message ? err.message : this.genericError)`. Also set `isUploading` to false on error, so the dialog buttons are enabled again and the user can cancel or retry. Before this change a failed upload left `isUploading` true forever and `dismiss()` was a no-op (`!this.isUploading` check). This is a small related fix in the same code; call it out in the review.
- Completion (`HttpResponse`): keep the 2000 ms `setTimeout`; inside it `this.isUploading.set(false)` then `this.dismiss()`. Signal writes do not need `markForCheck()`.
- `dismiss()` reads `!this.isUploading()`.
- `getProgress(postFix)` reads `this.progress()` and is called from the template. It only reads, so no NG0600.

Template (`file-upload-window.component.html`): replace `isUploading` with `isUploading()` (lines 10, 19, 22, 24) and `errorText` with `errorText()` (line 31). Keep `getProgress(...)` calls.

Not changed: `uploadFiles`, `oversizedFiles` and the `i18n_*` fields remain plain fields. `uploadFiles` / `oversizedFiles` are mutated only in DOM event handlers (`fileChange`, `doRemove`), which schedule change detection in zoneless mode. The i18n callback is out of scope (section 6).

### 3.3 Git history
- `2cebe283f0`, `b88f9db197` (2026-07-28, SVY-21274): Angular 22 upgrade, `FetchBackend` becomes the default.
- `a693ac80b7` (2026-08-12, SVY-19023): `AppModule` replaced by `bootstrapApplication`; no backend choice in `provideHttpClient`.
- `c9e85ecef9` (2026-08-13): zoneless enabled. `git blame` confirms line 19 of `src/main.ts` (`provideHttpClient(withInterceptorsFromDi())`) comes from this commit.
- `82b7d03fb9` (2026-08-06): RFB designer migration added `withXhr()` there.
- The upload component's upload logic was not changed since 2026.6.0, only refactored (inject(), standalone, prettier).

## 4. Implementation plan

All paths relative to `com.servoy.eclipse.ngclient.ui/node/`. The project is not a JDT-managed Java source; use the repo's normal file-edit tools for TypeScript (`eclipse-coder` through Code Mode for files in the workspace project, per root `AGENTS.md`).

1. `src/main.ts`
   - Import `withXhr` and use `provideHttpClient(withXhr(), withInterceptorsFromDi())`.
2. `src/ngclient/services/file-upload-window/file-upload-window.component.ts`
   - Make `progress`, `isUploading`, `errorText` signals (3.2).
   - Update `doUpload()`, the progress, error and response handlers, `getProgress()`, `dismiss()`.
   - Guard `r.total`.
   - Set `isUploading` to false in the error callback.
3. `src/ngclient/services/file-upload-window/file-upload-window.component.html`
   - Call `isUploading()` and `errorText()` (lines 10, 19, 22, 24, 31).
4. `src/ngclient/services/file-upload-window/file-upload-window.component.spec.ts`
   - Replace the `{ provide: HttpClient }, { provide: HttpHandler }` providers with `provideHttpClient(withXhr())` and `provideHttpClientTesting()` (from `@angular/common/http/testing`). Note: `HttpTestingController` replaces the backend, so these specs do not test that XHR is selected; that is covered by the manual test (step 7).
   - Add a `describe('doUpload progress')` block (Vitest style, `vi.useFakeTimers()` where the 2 s timeout is tested, no `fakeAsync`):
     - Set `url` signal, add a `File` to `uploadFiles`, call `doUpload()`, get the request with `httpMock.expectOne(url)`.
     - Assert `request.request.reportProgress === true` and method `POST`, body is `FormData` with `uploads[]`.
     - `req.event({ type: HttpEventType.UploadProgress, loaded: 25, total: 100 })` then assert `progress()` is 25, `getProgress('%')` is `'25%'`, and after `fixture.detectChanges()` (or `await fixture.whenStable()`) the DOM `.svy-progress-bar` has `style.width` `25%` and `aria-valuenow` `25`. This is the zoneless repaint guard.
     - A second event at 80 gives 80. A later event with a smaller `loaded` does not move the bar back.
     - An event without `total` (or `total` 0) leaves `progress()` unchanged and not `NaN`.
     - `isUploading()` is true during the upload; buttons with `svy-upload-btn-cancel` and `svy-upload-btn-upload` have the `disabled` attribute after change detection.
     - `req.flush({})` (response): with fake timers, advance 2000 ms, then `isUploading()` is false and `onCloseCallback` was called once (set via `setOnCloseCallback(vi.fn())`).
     - `req.flush('boom', { status: 500, statusText: 'Server Error' })`: `errorText()` is not empty, `isUploading()` is false, and the dialog is dismissable (`dismiss()` calls the callback).
     - Oversized-only selection: `doUpload()` does not issue a request (`httpMock.expectNone(url)`).
   - Call `httpMock.verify()` in `afterEach`.
5. `src/main.ts` regression guard (optional, small): `main.ts` is excluded from coverage and bootstraps on import, so do not import it from a spec. Instead add one spec in the same file that builds `TestBed` with `provideHttpClient(withXhr(), withInterceptorsFromDi())` only to document the provider shape is valid. If this adds no value, skip it and rely on the manual test (step 7); decision left to the implementer, note it in the PR.
   - Decision: skipped. A spec that rebuilds the provider list would still pass if `main.ts` lost `withXhr()`. The manual test covers it (the request must show as `xhr`).
6. Validation (from `node/`): `npx tsc --noEmit -p src/tsconfig.app.json`, `npm run lint` (zero new warnings), `npx ng test --include="**/file-upload-window.component.spec.ts" --no-watch`, then `run_tests.bat` for the whole project, then `npx ng build ngclient2 --configuration development`.
7. Manual test in Chrome with a Titanium solution: `plugins.file.showFileOpenDialog(...)` with a 50+ MB file; bar must fill gradually during the upload. In DevTools Network the upload request must show as XHR (initiator `XMLHttpRequest`), not fetch. Also test a failed upload (stop the server or block the request) and confirm the error text is shown and Cancel works. Check the dialog with a small file still closes after about 2 s.

Commit message (when approved by the user): `SVY-21841 restore NGClient file upload progress bar (withXhr + signals) [ai]`.

## 5. Acceptance criteria

- [x] `src/main.ts` uses `provideHttpClient(withXhr(), withInterceptorsFromDi())`.
- [x] In Chrome, uploading a large file through `plugins.file.showFileOpenDialog` shows the progress bar filling during the upload (not only at the end), and the request is an XHR. (656 MB file, with and without throttling.)
- [x] `progress`, `isUploading`, `errorText` in `FileUploadWindowComponent` are signals; the template reads them via `()` / `getProgress()`; no signal is written during rendering (no NG0600).
- [x] Vitest spec feeds `HttpEventType.UploadProgress` events through `HttpTestingController` and asserts `progress()`, the formatted value and the rendered bar width / `aria-valuenow`.
- [x] Spec asserts: bar never moves backwards, missing/zero `total` does not produce `NaN`, response closes the dialog after 2 s, error shows text and re-enables dismissal, oversized-only selection sends no request.
- [x] Existing specs in `file-upload-window.component.spec.ts` still pass.
- [ ] `npx tsc --noEmit -p src/tsconfig.app.json`, `npm run lint` (no new warnings), full `run_tests.bat` and the development build pass. (Done: lint on the changed files and the full `npm run test`, 1068 passed. Not done: `tsc` and the development build; `build_libs` fails in this checkout with `Cannot find builder "@angular/build:library"`, and the unbuilt libs make `tsc` report errors in two unrelated files.)
- [x] Other `HttpClient` users (`session-view`) still work (spec green).
- [x] No change to the Java bundles (`NodeFolderCreatorJob` already copies `node/src` as is).
- [ ] Manual check of the failed-upload path (error text shown, Cancel works again) and of the dialog closing after a completed upload. Not done yet.

## 6. Out of scope

- Moving the rest of the component (`uploadFiles`, `oversizedFiles`, `i18n_*`) to signals, and any zoneless audit of other components (tracked by `docs/zoneless-migration.spec.md`). The `i18n_*` labels are set from an async callback and may be stale until the next render; check this in the manual test but do not fix here unless it is seen.
- Replacing HttpClient with raw `XMLHttpRequest`, or per-request backend selection.
- Abort/cancel of an in-progress upload (the existing `//$scope.upload.abort()` stub stays).
- Changes to the RFB designer, WPM, or component packages (`servoy-extra-components` etc.); they were not reported and own their `provideHttpClient` setup.
- Server side `/resources/upload` handling.
- Upgrading `node_modules` (triage: installed 22.1.0 vs `package.json` 22.3.2); run `npm ci` locally if the build misbehaves.

## 7. Open questions

| Question | Owner | Status |
|----------|-------|--------|
| Does the bar repaint smoothly under zoneless once XHR is back (cause 2 was never reproduced)? | Implementer | Resolved: with `withXhr()` and plain fields the bar did not repaint (NG0100 in dev mode); with signals it repaints. Both fixes are needed |
| Is it acceptable that `isUploading` is reset on upload error (small behaviour fix beyond the ticket)? | Reviewer / Johan | Open: assumed yes, since otherwise Cancel stays disabled after a failure |
| Should all NG client HttpClient calls stay on XHR long term, or move back to fetch once a progress alternative exists? | Johan Compagner | Open: assumed global `withXhr()` now, as in the RFB designer |
| Do solutions with their own customised `main.ts` exist? | Johan Compagner | Open: none found in the repo; the bundle's `node/src/main.ts` is copied as is |
