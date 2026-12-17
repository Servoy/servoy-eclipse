# Review Summary — SVY-21841: NGClient upload progress bar of plugins.file.showFileOpenDialog stays at 0 since 2026.9.0

**Risk: MODERATE.** The fix depends on one global line, `withXhr()` in `com.servoy.eclipse.ngclient.ui/node/src/main.ts`, which no automated test exercises. Decided in review: acceptable for now.

**Reviewed scope:** servoy-eclipse, `0ebdf8f90e` (code) and `b397e59eab` (docs only), both on `master` and `origin/release`. Range `909210f1ff..b397e59eab`. No commits in the sibling repos.

**Release target:** Fix Version 2026.12, check MATCH (release line is 2026.12.0 rc and contains both commits).

## What the case does

Angular 22 made the fetch backend the default for `HttpClient`, and fetch emits no upload progress events. Two changes were needed together:
- `main.ts`: `provideHttpClient(withXhr(), withInterceptorsFromDi())`, a global switch back to XHR (same as the RFB designer).
- `file-upload-window.component`: `progress`, `errorText` and `isUploading` became signals (zoneless app), progress events without a positive `total` are ignored, and a failed upload now resets `isUploading` so the dialog can be cancelled or retried.

## Decisions taken in review

- A global `withXhr()` is accepted for now. A scoped XHR `HttpClient` can follow when another package needs the new default `HttpClient` behaviour.
- No guard against removal; instead an e2e test is to be added (see below) and `main.ts` carries an explanatory comment (added during the review, left uncommitted in the working tree).
- Customised `main.ts`: no supported route found. `NodeFolderCreatorJob` regenerates the solution's `src/` and `projects/` from the bundle's `/node` tree, and `WebPackagesListener` does not touch `main.ts`. WAR export and NGDesktop paths were not traced.

## Manual test plan

**Verifying the fix**
1. Build the NG client (development build), start a solution and call `plugins.file.showFileOpenDialog(callback)`.
2. DevTools, Network tab: select a large file (50+ MB; the author used 656 MB) and press Upload.
3. The `/resources/upload/<n>/` request has type `xhr`, not `fetch`.
4. `.svy-progress-bar` width and `aria-valuenow` rise during the upload and reach 100%.
5. The callback runs and the dialog closes about 2 s after the response.
6. Repeat in a production build and once in the Developer's embedded browser.
7. Multiselect: upload two files in one dialog; the bar moves once for the combined upload.

**Regression checks**
1. Failed upload: fail `/resources/upload` in DevTools. The error text shows, Upload, Remove, the file chooser and Cancel are enabled again, Cancel closes the dialog, and Upload retries from 0%.
2. Oversized-only selection (with a `maxUploadFileSize` filter): Upload sends no request and the dialog stays usable.
3. While uploading, Upload, Remove, the file chooser and Cancel are disabled.
4. Session-problem view (`servoycore/session-view`): expire the session and check that the page renders and the GET is XHR.
5. In a development build, no NG0100 / NG0600 in the console during the upload.

**Automated checks:** from `com.servoy.eclipse.ngclient.ui/node`: `npx tsc --noEmit -p src/tsconfig.app.json`, `npm run lint`, `npx ng test --include="**/file-upload-window.component.spec.ts" --no-watch`, `npx ng test --include="**/session-view.spec.ts" --no-watch`, `npx ng build ngclient2 --configuration development`.

## Tests still to be added (not blocking the case)

1. **e2e test for the XHR backend.** No unit test can notice `withXhr()` being dropped (`main.ts` bootstraps on import, and the upload spec replaces the backend). The e2e test opens `plugins.file.showFileOpenDialog`, uploads a file with a throttled network, and asserts that the upload request is `xhr` and that `.svy-progress-bar` / `aria-valuenow` rise above 0 before the response arrives.
2. **Failed-upload scenario in the same e2e test.** Make `/resources/upload/**` answer 500 (or abort it). Assert that the error text is shown, Upload, Remove, the file chooser and Cancel are enabled again, Cancel closes the dialog, and a second Upload starts at 0% and succeeds once the route answers normally.

## Possible improvements / follow-ups

- Scoped XHR `HttpClient` for the upload only (for example a child injector with `HttpXhrBackend`), if another package needs the Angular 22 default.
- After a failed upload the bar keeps its last partial percentage until the next Upload.
- The spec's acceptance list left `tsc`, the development build and the manual failed-upload check unchecked (author's `build_libs` failed locally; its `node_modules` had Angular 22.1.0 against 22.3.2 in `package.json`).
- `com.servoy.eclipse.ngclient.ui/node/AGENTS.md` says Vitest 5.x in one place and 4.x in another.
- The `i18n_*` labels of the upload dialog are still plain fields written from an async callback (same zoneless risk class, out of scope here).
