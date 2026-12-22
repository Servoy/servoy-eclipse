# Peer-review summary — SVY-21606: Client doesn't refresh after build is done

**Risk: MODERATE.** The commit swaps a `<meta http-equiv="refresh">` for a `setTimeout(location.reload, 3500)` script on the static building page. The old tag already reloaded that page every few seconds, so the change probably alters nothing and may not fix the reported "already-open client" case. This is from code reading only; nothing was run in a browser.

## Reviewed scope
Repository `servoy-eclipse`, commit `4b090c4fea` (lvostinar, on `master` and `origin/release`). One code file, `com.servoy.eclipse.ngclient.ui/resources/loadingclient.html` (+6/-1), plus the author's triage and spec docs. Proof tests were not run.

## Manual test plan
**Verifying the fix**
1. Start Developer, activate a solution, open its client in a browser at `/solution/<name>/index.html`, and keep the tab open and connected.
2. In SPM/WPM, install or change a web package so a TiNG build runs. Note what the open tab shows: the overlay on the live client, or the static building page.
3. When the build finishes, wait 10 s without touching the tab. Pass: the tab shows the freshly built client. Note which kind of tab it was.
4. Repeat steps 1-3 on a Developer built without this commit. If the result is the same, the commit changes nothing for this scenario.
5. Open a fresh tab while the build is running (it gets the static building page). It should reload into the built client within about 4 s of the build ending.
6. Repeat for the form designer tab (`rfb/angular2/.../index.html`). The same filter serves the building page there.

**Regression checks**
1. Make the build fail, for example with an unresolvable package. The tab must move from the building page to the build-failed page and stop reloading, as before.
2. With the building page open, check the network tab: one GET to the same URL every 3-4 s, no other requests, no console errors.
3. Open the solution's login page, start a rebuild, and submit the form during the build. Watch for a resubmission prompt or repeated POSTs, and check whether the tab reaches the built client afterwards.
4. Confirm the building page is served in full, meaning the script at the bottom of the page runs.

Surfaces: a browser pointed at the Developer (solution client and form designer tab), including the Eclipse embedded browser if the designer uses it.

The manual test plan was also posted to the Jira issue (comment 236119).

## Possible improvements / follow-ups
- Decide which client is stuck in the Jira recording (attachment 78515): the static building page, or a running client with a building overlay. The triage doc and the spec disagree.
- The triage recommended pushing a reload to running clients when a build succeeds (Approach 1, hooked into `WebPackagesListener`). The spec puts it out of scope. Decide whether it belongs in this case or a new one.
- `location.reload()` repeats a POST, where the meta refresh always did a GET. This matters only if a login form is submitted to a URL ending in `/index.html` while a build runs (Low, not confirmed).
- `IndexPageFilter` sets `Content-Length` from the string length, so adding a non-ASCII character to `loadingclient.html` would cut the page off.
- No automated test covers the page content.
