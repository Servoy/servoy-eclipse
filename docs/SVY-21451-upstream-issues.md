# SVY-21451 — Ready-to-file issue descriptions for non-Servoy code

Nothing here was filed. Each entry can be copied into the named tracker.

Common facts (all entries):
- Reporter's build: Servoy Developer **2026.3.1** (version given by the case reviewer; the log has `eclipse.buildId=unknown`), Eclipse platform 2025.12 / 4.38 (given by the reviewer), Microsoft JDK `25.0.3`, Windows x86_64, locale `nl_NL`. Servoy's current target is the `2026-09` release train (`com.servoy.eclipse.target.target`), JRE bundles 25.0.5.
- Log: Jira attachment `ATT64182.log` (attachment id 78262, 3296 lines, 3 sessions: 2026-09-10 15:34, 2026-09-10 15:59, 2026-09-14 08:58). Line numbers below are lines of that file.
- Evidence labels: **verified** (I read the source or the tracker page), **inferred**, **unverified**.
- None of the upstream trackers was searched exhaustively; "duplicate check" says exactly what I searched.

Summary

| # | Item | Repo to file in | Status upstream |
|---|---|---|---|
| U1 | JDT markdown code templates fail validation | eclipse-jdt/eclipse.jdt.ui | Already fixed (4.39 M1), not in 4.38 |
| U2 | `WinDefend` process time-out | eclipse-platform/eclipse.platform.ui | Already fixed by PR #3994 (May 2026) |
| U3 | SWT Edge `Widget is disposed` in fallback mouse timer | eclipse-platform/eclipse.platform.swt | Not fixed in `master`; no issue found |
| U4 | `WindowsPasswordProvider` lets `Win32Exception` escape | eclipse-equinox/equinox | New finding, no issue found |
| U5 | `SecurePreferencesRoot.flush()` is not an atomic write | eclipse-equinox/equinox | New finding (enhancement) |
| U6 | `Value.mergeValue` `ConcurrentModificationException` | **no longer upstream**: fixed by us in `com.servoy.eclipse.debug` (this repo), spec 3.7 | Record only |
| U7 | `DbgpOpertionCanceledException` logged as error | **no longer upstream**: fixed by us in the Servoy fork `org.eclipse.dltk.core`, spec 3.8 | Record only |
| U8 | Action set `org.eclipse.debug.ui.launchActionSet` not found | **no longer upstream**: fixed by us in the Servoy fork `org.eclipse.dltk.javascript`, spec 3.9 | Record only; cause now known |

U6 to U8 are kept below as records of the evidence; there is nothing to file for them. The fixes are in `docs/SVY-21451-secure-store-flush-log-noise.spec.md` (sections 3.7 to 3.9, plan in section 4 parts A to C). Changed repos: `servoy-eclipse` (branch `master`), `org.eclipse.dltk.javascript` (branch `servoy`), `org.eclipse.dltk.core` (branch `servoy`); each needs its own commit.

---

## U1. JDT: "Ignoring template 'markdown...comment' since validation failed" at start-up

- **Title:** Markdown comment code templates fail validation when JavaPlugin starts (`CodeTemplateContextType.isValidComment`)
- **Repo/component:** eclipse-jdt/eclipse.jdt.ui, `org.eclipse.jdt.internal.core.manipulation.CodeTemplateContextType`.
- **Versions:** seen in Eclipse 2025.12 / 4.38 (reviewer-supplied) inside Servoy Developer 2026.3.1, JDK 25.0.3.
- **Stack (log lines 29-44, repeated 9 times per session, 27 in total; 9 distinct templates, e.g. `markdowngettercomment`):**
  ```
  !ENTRY org.eclipse.ui.editors 4 10001 2026-09-10 15:34:39.827
  !MESSAGE Ignoring template 'markdowngettercomment' since validation failed.
  org.eclipse.jface.text.templates.TemplateException: Pattern is not a valid Java comment.
  	at org.eclipse.jdt.internal.core.manipulation.CodeTemplateContextType.validate(CodeTemplateContextType.java:416)
  	at org.eclipse.ui.editors.text.templates.ContributionTemplateStore.validateTemplate(ContributionTemplateStore.java:181)
  	...
  	at org.eclipse.jdt.internal.ui.JavaPlugin.getCodeTemplateStore(JavaPlugin.java:916)
  	at org.eclipse.jdt.internal.ui.JavaPlugin.start(JavaPlugin.java:429)
  ```
- **Expected:** no error log entry; the markdown comment templates are accepted.
- **Duplicate / already fixed (verified from the GitHub API):** `eclipse-jdt/eclipse.jdt.ui#2679` "Markdown comment errors on start-up with JLS 25", created 2025-12-01, closed 2025-12-04, milestone **4.39 M1**, label `regression`. Same stack, same message. A comment on it (iloveeclipse, 2025-12-02): "Regression from 9b722ef96672469663b62ecd632106f9ec0b6449 / PR #2615. Unfortunately too late for 4.38." Fix commit referenced on the issue: `b5ecb7400c` "Fix comment validation errors when Eclipse starts up" (2025-12-04). Related: `eclipse-jdt/eclipse.jdt.core#4674` "Scanner should stop parsing a markdown comment when the end is reached" (closed 2025-12-03).
- **Conclusion:** 4.38 has the regression, 4.39 M1 and later have the fix. So Servoy 2026.3.1 (4.38) still shows it, and a build on the `2026-09` train should not. I did not check whether a 4.38 maintenance build exists (unverified). **No new issue to file.**
- **Suggested action:** none, except confirm that a Servoy 2026.9+ log has none of these entries.

## U2. Windows Defender check: "Failed to obtain 'WinDefend' service state"

- **Title / repo:** already filed, see below. eclipse-platform/eclipse.platform.ui, `org.eclipse.ui.internal.WindowsDefenderConfigurator`.
- **Stack (log lines 18-26; also 1396 and 2278; 3 occurrences, once per session):**
  ```
  !ENTRY org.eclipse.ui.workbench 4 0 2026-09-10 15:34:39.730
  !MESSAGE Failed to obtain 'WinDefend' service state
  java.io.IOException: Process timed-out and it was attempted to forcefully terminate it
  	at org.eclipse.ui.internal.WindowsDefenderConfigurator.runProcess(WindowsDefenderConfigurator.java:395)
  	at org.eclipse.ui.internal.WindowsDefenderConfigurator.runPowershell(WindowsDefenderConfigurator.java:369)
  	at org.eclipse.ui.internal.WindowsDefenderConfigurator.isWindowsDefenderServiceRunning(WindowsDefenderConfigurator.java:302)
  	at org.eclipse.ui.internal.WindowsDefenderConfigurator.runExclusionCheck(WindowsDefenderConfigurator.java:159)
  	at org.eclipse.ui.internal.WindowsDefenderConfigurator.lambda$0(WindowsDefenderConfigurator.java:106)
  ```
- **Duplicate / already fixed (verified, GitHub API):**
  - `eclipse-platform/eclipse.platform.ui` PR **#3994** "Fix Windows Defender status retrieval under Java-25 or later", merged 2026-05-10. Its description: with recent Java, `Process.isAlive()` reports termination slightly later than the output reader closes, which gives false time-out errors. The stack in its description is identical to ours, line numbers included. Our JDK is 25.0.3.
  - Open issue `#3591` "Error while running the Windows Defender exclusion check" (2025-12-16, 19 comments), same area.
  - Closed `#1884` "Failed to obtain 'WinDefend' service state" (2024-08-18).
- **Conclusion:** the log entry is this Java 25 bug; it is cosmetic (the exclusion check is skipped). It is fixed in `master` since 2026-05-10. Platform build that contains it: the issue has no milestone, so I infer 4.40 (2026-06) from the date; **unverified**. Servoy 2026.3.1 (4.38) is affected. **No new issue to file.**
- **Workaround for 2026.3.1 users (from the triage, key string seen in the `org.eclipse.ui.workbench_3.140.0` jar):** preference `org.eclipse.ui/windows.defender.startup.check.skip=true`. It also disables the Defender-exclusion prompt, so it is a product decision, not applied.
- **Link to SVY-21451:** I found no path from this check to the secure store. A stalled PowerShell start does not corrupt the store.

## U3. SWT Edge: `SWTException: Widget is disposed` in `scheduleFallbackMouseMovementHandlingIfNeeded`

- **Title:** `Edge`: fallback mouse-movement timer throws "Widget is disposed" when a mouse listener disposes the browser
- **Repo/component:** eclipse-platform/eclipse.platform.swt, `Eclipse SWT Browser/win32/org/eclipse/swt/browser/Edge.java`.
- **Versions:** SWT of Eclipse 4.38 (the stack's line numbers `Edge.java:922` and `:929` match tag `R4_38` exactly; verified by fetching the file); Windows, JDK 25.0.3.
- **Stack (log lines 1449-1485, 4 occurrences: 2026-09-10 16:10:01, 16:56:09, 16:57:58 and 2026-09-14 09:18:30):**
  ```
  !ENTRY org.eclipse.ui 4 0 2026-09-10 16:10:01.840
  !MESSAGE Unhandled event loop exception
  org.eclipse.swt.SWTException: Widget is disposed
  	at org.eclipse.swt.widgets.Widget.getDisplay(Widget.java:631)
  	at org.eclipse.swt.browser.Edge.scheduleFallbackMouseMovementHandlingIfNeeded(Edge.java:922)
  	at org.eclipse.swt.browser.Edge.lambda$38(Edge.java:929)
  	at org.eclipse.swt.widgets.Display.runTimer(Display.java:4260)
  ```
- **Cause (verified by reading `Edge.java` at `R4_38` and `master`):**
  ```java
  private void scheduleFallbackMouseMovementHandlingIfNeeded() {
  	if (atLeastOneTopNavigationCompleted && jsEnabled) return;
  	browser.getDisplay().timerExec(100, () -> {
  		if (browser.isDisposed()) return;
  		if (browser.isVisible() && hasDisplayFocus()) {
  			handleFallbackMouseMovement();   // -> browser.notifyListeners(MouseEnter/MouseExit/MouseMove)
  		}
  		scheduleFallbackMouseMovementHandlingIfNeeded();   // line 929 (R4_38): browser.getDisplay() throws if disposed
  	});
  }
  ```
  `isDisposed()` is checked before `handleFallbackMouseMovement()`, not after. A listener that disposes the browser while handling the synthetic mouse event (typical: a tooltip or popup that closes itself on `MouseExit`/`MouseMove`) leaves the next line to throw. The fallback is active whenever JavaScript is disabled (`browser.setJavascriptEnabled(false)`) and until the first page has loaded.
- **Trigger in Servoy (inferred, not reproduced):** the Solution Explorer / property-sheet tooltips (`HTMLToolTipSupport`) use a plain SWT `Browser` with JavaScript off, and the JFace `ToolTip` disposes its shell from `SWT.MouseExit` / `SWT.MouseMove` listeners on that browser. The error is only log noise; the timer chain stops with the exception.
- **Expected:** no exception; the fallback stops when the browser is disposed by a listener.
- **Suggested fix:** in `Edge.java`, after `handleFallbackMouseMovement()` add `if (browser.isDisposed()) return;` (or check at the top of `scheduleFallbackMouseMovementHandlingIfNeeded()`).
- **Duplicate / already fixed:** the same code is still in `master` (method at line 956, no extra check; verified). I searched the SWT tracker for the method name and for "Edge Widget is disposed": only PR #2097 "Edge: Implement mouse-related event listener support" (merged 2025-09-24, milestone 4.38 M1) came up; it says the timer fallback stays when JavaScript is off (introduced by #1551). No issue for this exact failure found; **not exhaustive**.

## U4. Equinox security win32: `Win32Exception` from DPAPI escapes as a `RuntimeException`

- **Title:** `WindowsPasswordProvider.getPassword`: undecryptable master password throws `Win32Exception` instead of a `StorageException`
- **Repo/component:** eclipse-equinox/equinox, `bundles/org.eclipse.equinox.security.win32`, `WindowsPasswordProvider`.
- **Versions:** `R4_38` and `master` (the file is identical in both; verified).
- **Evidence (verified, source reading):**
  - `windecrypt(byte[])` returns `Crypt32Util.cryptUnprotectData(encryptedText)` (JNA). `Crypt32Util.cryptUnprotectData` throws `Win32Exception` (extends `LastErrorException`, a `RuntimeException`) when `CryptUnprotectData` fails; it never returns `null` for a failure.
  - `getPassword` only handles `decryptedPassword == null` (a `StorageException(ENCRYPTION_ERROR, decryptPasswordFailed)` that is logged, then `return null`). That branch looks like it was written for the old native implementation and is now unreachable.
  - The caller, `SecurePreferencesRoot.getModulePassword`, catches only `IllegalBlockSizeException | BadPaddingException` around decryption and has a `finally`, so the `Win32Exception` propagates out of `ISecurePreferences.get(...)` as a `RuntimeException`, though the public API documents `StorageException`.
  - The migration to JNA is `eclipse-equinox/equinox#564` (2024-03).
- **Scenario (inferred):** the secure storage file was written by another Windows user or machine (copied profile, shared home) or by the same user before Windows lost the DPAPI master key (administrative password reset). On the next read `get(...)` throws `Win32Exception: The data is invalid / Key not valid for use in specified state` (message not captured; **unverified**).
- **Expected:** `StorageException` (`ENCRYPTION_ERROR` or `NO_PASSWORD`), so that clients such as EGit and Servoy, which handle `StorageException` and fall back to prompting, keep working.
- **Suggested fix:** wrap `windecrypt` in `try/catch (Win32Exception | RuntimeException e)`, log it and return `null` (matching the existing "decrypt failed" branch).
- **Servoy side (not waiting for this issue):** the spec (section 3.10) makes `ServoyLoginDialog` catch `RuntimeException` (this includes `Win32Exception`) next to `StorageException` at its secure-store read/write call sites and fall back to the login dialog, so Servoy survives this even if Equinox never fixes it. Its own `put` calls are also affected: `put(..., encrypt=true)` needs the same module password (inferred from the `getModulePassword` call path).
- **Duplicate check:** I searched the equinox tracker for `WindowsPasswordProvider`, `Win32Exception` and `cryptUnprotectData`: only #564 came up. **No issue found; not exhaustive.**
- **Not shown in the SVY-21451 log:** the log contains no `Win32Exception` and no `StorageException`, so this did not happen in the attached sessions.

## U5. Equinox security: secure storage file is rewritten in place (not atomic)

- **Title:** `SecurePreferencesRoot.flush()` truncates and rewrites the storage file in place; a crash during the write loses all entries
- **Repo/component:** eclipse-equinox/equinox, `org.eclipse.equinox.security`, `SecurePreferencesRoot.flush()` and `StorageUtils.getOutputStream` (verified identical in `R4_38` and `master`).
- **Evidence (verified):** `flush()` builds a `Properties` and calls `properties.store(StorageUtils.getOutputStream(location), ...)`; `getOutputStream` returns `new FileOutputStream(file)`, which truncates the file first. `modified` is only reset after the write. There is no temp file and no atomic move. A second effect: with several running Eclipse processes the last `flush()` wins, and Equinox only asks "file modified, overwrite?" when a UI callback exists (otherwise it logs a warning and overwrites).
- **Consequence (inferred, not reproduced):** a process kill, power loss or a full disk in the middle of `flush()` leaves a truncated or empty file. After that, every secret in it is gone, and the Windows provider generates a new random master password on the next use; secrets encrypted with the old one cannot be read any more.
- **Expected:** write to a temporary file in the same directory and `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)`.
- **Type:** enhancement / robustness. **Duplicate check:** not searched; do that before filing.

## U6. DLTK (Servoy fork): `ConcurrentModificationException` in `Value.mergeValue` — FIXED IN THIS REPO (spec 3.7), nothing to file

> Status after review: the human asked to apply the optional fix. After reading `Value`, `ValueCollectionFactory` (project `org.eclipse.dltk.javascript.core`, repo `org.eclipse.dltk.javascript`, branch `servoy`, both open in the workspace) and `ValueCollectionProvider` (this repo), the cause is the publication of a half-built collection to the static `scriptCache` by our own callback. The fix is in `com.servoy.eclipse.debug` (new `ValueCollectionCache`, thread-local pending entries, publish after the outermost call); **the fork is not changed**. Details, rejected alternatives and tests: spec 3.7. The text below is the original evidence.

- **Title:** `Value.mergeValue` throws `ConcurrentModificationException` when merging a module-globals value that is still being built
- **Repo/component:** **`Servoy/org.eclipse.dltk.javascript`** (a Servoy-owned fork), `org.eclipse.dltk.internal.javascript.ti.Value`, and the caller in this repo, `com.servoy.eclipse.debug.script.ValueCollectionProvider.getGlobalModulesValueCollection`.
- **Verified about ownership:** `com.servoy.eclipse.target.target:44-48` takes `org.eclipse.dltk.core.servoy.feature.group` and `org.eclipse.dltk.javascript.servoy.feature.group` from `https://developer.servoy.com/p2_repository/dltk_repository/2026.12/`. The source repo `Servoy/org.eclipse.dltk.javascript` has branches `lts_2026`, `master`, `servoy` and others. `Value.mergeValue(IValue)` is at line 247 in `lts_2026` and `servoy`, with `this.children.putAll(val.children)` at **line 272**, the frame in the log. The fork's `master` branch has no `mergeValue`. The local clone (`E:\GitHome\git\org.eclipse.dltk.javascript`, branch `servoy`, clean) is now in the workspace.
- **Stack (log lines 2735-2830; 2026-09-14 09:41:15; logged twice, first as "Error processing PropertyExpression globals.subscription_filter in subscriptions_list.js", then bare):**
  ```
  java.util.ConcurrentModificationException
  	at java.base/java.util.HashMap.putAll(Unknown Source)
  	at org.eclipse.dltk.internal.javascript.ti.Value.mergeValue(Value.java:272)
  	at org.eclipse.dltk.javascript.typeinference.ValueCollectionFactory.copyInto(ValueCollectionFactory.java:196)
  	at com.servoy.eclipse.debug.script.ValueCollectionProvider.getGlobalModulesValueCollection(ValueCollectionProvider.java:430)
  	...
  	at org.eclipse.dltk.ui.search.ModelElementOccurrencesFinder.initialize(ModelElementOccurrencesFinder.java:42)
  	at org.eclipse.dltk.internal.ui.editor.OccurrencesFinder$2.run(OccurrencesFinder.java:547)
  ```
  The `ModelElementOccurrencesFinder` job is the "mark occurrences" background job.
- **Cause (code path now verified by reading, the race itself still inferred and not reproduced; one event in four days):** `putAll` iterates `val.children`, a plain `HashMap` (`ImmutableValue.children`, line 32/49), while another thread adds to it. `ValueCollectionFactory.createValueCollection` sets `reference.collection` to the live `TopValueCollection` before calling the `IPreStart` callback (line 152-158), and only swaps in the immutable copy in `fileDone` when the outermost file of the thread is done (line 214-228). Our callback in `ValueCollectionProvider.getValueCollection(IFile)` (line 493-497) puts the item into the shared `scriptCache` (`ConcurrentHashMap`) at that moment, so another thread can fetch the live collection through `ValueCollectionCacheItem.get()` and merge it.
- **Expected:** no exception; merge works on a stable (immutable or fully built) source.
- **Fix chosen (spec 3.7):** option (a), in this repo: keep in-progress items in a thread-local map (same-thread recursion keeps working), publish to the shared cache only after the outermost call returned. Option (b) (synchronise `mergeValue`, or copy `children` first) is rejected: writers do not share a lock, and copying iterates the same `HashMap`.
- **Duplicate check:** not applicable any more (our code, no upstream issue to file).

## U7. DLTK debugger (Servoy fork): `DbgpOpertionCanceledException` logged as an error — FIXED IN THE FORK (spec 3.8), nothing to file

> Status after review: applied as a concrete item. The fork `org.eclipse.dltk.core` (local clone `E:\GitHome\git\org.eclipse.dltk.core`, branch `servoy`, clean; project `org.eclipse.dltk.debug` is closed in the workspace and must be opened) contains `ScriptStack` and `ScriptThread`. `DbgpOperation.java:65-66` in the same project already ignores this exception ("debugger is shutting down"); the fix does the same in `ScriptStack.update`. A test project exists (`core/tests/org.eclipse.dltk.debug.tests`, JUnit 4, not imported). Details: spec 3.8. The text below is the original evidence.

- **Title:** Suspend request racing with the end of the debug session logs `DbgpOpertionCanceledException` ("ResponsePacketWaiter already terminated") as an error
- **Repo/component:** **`Servoy/org.eclipse.dltk.core`** (Servoy fork; upstream project: Eclipse DLTK), `org.eclipse.dltk.debug`: `ScriptThread.handleSuspend` -> `ScriptStack.update(true)`.
- **Stack (log lines 1763-1790, 1 occurrence, 2026-09-10 17:04:53):**
  ```
  !ENTRY org.eclipse.dltk.debug 4 120 2026-09-10 17:04:53.299
  !MESSAGE Internal error logged from DLTKDebugPlugin: java.lang.InterruptedException: ResponsePacketWaiter already terminated
  org.eclipse.dltk.dbgp.exceptions.DbgpOpertionCanceledException: java.lang.InterruptedException: ResponsePacketWaiter already terminated
  	at org.eclipse.dltk.dbgp.internal.commands.DbgpDebuggingEngineCommunicator.communicate(DbgpDebuggingEngineCommunicator.java:100)
  	at org.eclipse.dltk.dbgp.internal.commands.DbgpStackCommands.getStackLevels(DbgpStackCommands.java:79)
  	at org.eclipse.dltk.internal.debug.core.model.ScriptStack.readFrames(ScriptStack.java:37)
  	at org.eclipse.dltk.internal.debug.core.model.ScriptStack.update(ScriptStack.java:24)
  	at org.eclipse.dltk.internal.debug.core.model.ScriptThread.handleSuspend(ScriptThread.java:70)
  	at org.eclipse.dltk.internal.debug.core.model.ScriptThread.suspend(ScriptThread.java:279)
  	at org.eclipse.debug.internal.core.commands.SuspendCommand.execute(SuspendCommand.java:35)
  ```
- **Cause:** the user pressed Suspend while the debug session was ending. `ScriptStack.update(logErrors)` (verified in the fork's `master`) catches `DbgpException` and logs it with `DLTKDebugPlugin.log(e)` when `logErrors` is true; `handleSuspend` passes `true` (line 70).
- **Expected:** no error entry for a cancelled operation of a terminated session (at most debug-level).
- **Suggested fix (applied, spec 3.8):** in `ScriptStack.update`, catch `DbgpOpertionCanceledException` before `DbgpException` and ignore it (the `ScriptStack.java:22-30` read in the clean `servoy` checkout confirms the structure; `DbgpOpertionCanceledException extends DbgpException`). Callers `ScriptThread:70` and `:436` pass `true`, `:123` passes `false`.
- **Duplicate check:** not applicable for the fork. If this should also go to Eclipse DLTK upstream, search that tracker first (not done).

## U8. "Unable to associate action set with part: ...JavascriptEditor. Action set org.eclipse.debug.ui.launchActionSet not found" — CAUSE FOUND, FIXED IN THE FORK (spec 3.9), nothing to file

> Status after review: this is **not** Eclipse platform behaviour and not a missing bundle. Servoy itself removes the action set (`com.servoy.eclipse.core/.../Activator.java:329-343`, "Remove the run/debug actions", via `ActionSetRegistry.removeExtension`). `ActionSetRegistry.removeActionSets` cleans the part associations with `ArrayList.remove(Object)`, which removes only the first occurrence (`ActionSetRegistry.java:306-312`, read in the local `eclipse.platform.ui` checkout `I20250923`). The fork declares the `launchActionSet` -> `JavascriptEditor` association **twice** (`org.eclipse.dltk.javascript.debug.ui/plugin.xml:199-204` and `:205-210`), so one entry survives and is reported at the first JS editor of the session (`getActionSetsFor`, line 178-186). Fix: delete the first extension (lines 199-204), nothing else changes. The same mechanism explains why the Customize Perspective dialog lists a group called `launchActionSet` with children "External Tools" and "Profile": the real descriptor is gone, so `CustomizePerspectiveDialog.getToolbarLabel` (line 1368-1386) guesses the label from the last id segment; children are the other contributions with `toolbarPath="org.eclipse.debug.ui.launchActionSet/debug"` (`ExternalToolsSet`, `profileActionSet`). That is cosmetic and a consequence of Servoy's own removal, not fixed. Behaviour at runtime is inferred, not run; manual check in spec section 5. The text below is the original investigation, whose "cause unknown" is superseded.

- **Title:** `actionSetPartAssociation` for `org.eclipse.debug.ui.launchActionSet` in the JavaScript debug UI cannot be resolved at start-up
- **Repo/component:** **`Servoy/org.eclipse.dltk.javascript`**, `plugins/org.eclipse.dltk.javascript.debug.ui/plugin.xml`. The message itself comes from `org.eclipse.ui` (workbench).
- **Log:** lines 890-891 (2026-09-10 15:59:27) and 2550-2551 (2026-09-14 09:13:20), `!ENTRY org.eclipse.ui 4 4`, once in sessions 2 and 3:
  ```
  !MESSAGE Unable to associate action set with part: org.eclipse.dltk.javascript.ui.editor.JavascriptEditor. Action set org.eclipse.debug.ui.launchActionSet not found.
  ```
- **Verified:**
  - The association is declared at lines 198-210 of `plugins/org.eclipse.dltk.javascript.debug.ui/plugin.xml` on branch `lts_2026` of the fork (two `actionSetPartAssociation` entries with `targetID="org.eclipse.debug.ui.launchActionSet"`, for `JavascriptEditor` and `org.eclipse.dltk.ui.ScriptExplorer`). No `launchActionSet` mention in this repo's `plugin.xml` files, in `org.eclipse.dltk.ui/plugin.xml` of `Servoy/org.eclipse.dltk.core` or elsewhere I looked.
  - The platform does define the action set: `org.eclipse.debug.ui/plugin.xml` has `id="org.eclipse.debug.ui.launchActionSet"` (`visible="false"`) at line 437 in both `R4_38` and `master` of `eclipse-platform/eclipse.platform`.
- **Cause (superseded, see the status note above):** originally "unknown"; the bundle, activities and product were not the reason. **Verified** now: Servoy removes the set at `windowOpened` and the duplicate association leaves one dangling id.
- **Impact:** a logged error at the first JavaScript editor of a session; the effect on the toolbar (Run menu/launch toolbar items missing in the JS editor) was not checked.
- **Suggested next step:** in a running Developer, open *Window > Perspective > Customize* and look for the "Launch" action set; check the bundle state of `org.eclipse.debug.ui` (`ss` in the OSGi console). If the association is obsolete (since the 4.x e4 workbench), remove it from the fork.
- **Duplicate check:** not searched.

---

## Not an issue to file
- EGit "The environment variable HOME is not set ... 'C:\Users\HarjoK'" (log lines 893-898, 1811): environment warning with its own "switch off" option on *Team > Git > Confirmations and Warnings*. It confirms that EGit uses `C:\Users\HarjoK` as the user home.
