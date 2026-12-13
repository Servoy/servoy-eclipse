# Spec: SVY-21451 — Secure store kept forgetting credentials (flush fix, NPE fix, log noise)

Companion documents (same folder):
- `docs/SVY-21451-triage.md` : triage report (approved approach 1).
- `docs/SVY-21451-jira-comment-draft.md` : research on the secure store (default path, Windows DPAPI, password change), the Jira comment draft for the case, and the questions for the reporter. Not posted.
- `docs/SVY-21451-upstream-issues.md` : ready-to-file descriptions for everything that is not fixable in code we own (U1-U5), plus the records of U6-U8, which are now fixed by us (sections 3.7 to 3.9).

Evidence labels used in all three documents: **verified** (I read the source, or ran something), **inferred** (follows from verified facts, not run), **unverified** (a guess or a search-result snippet).

Revision note: the reviewer approved the spec with three comments. They are folded in as: 3.7 (DLTK `ConcurrentModificationException`, now a concrete fix), 3.8 (debugger log), 3.9 (`launchActionSet`), 3.10 (`RuntimeException`/`Win32Exception` hardening). Section 4 has ordered steps for all of them.

## 1. Goal

Make Servoy's own secure-store writes durable, remove one real NPE, harden the login flow against a broken secure store, and cut the avoidable error-level noise in the Developer log of the reporter (Servoy Developer 2026.3.1, Windows, JDK 25.0.3). The case itself ("git credentials are forgotten") is Eclipse/EGit behaviour in most variants; the one defect in this repo is that `ServoyLoginDialog` never flushes its secure-store writes, so Servoy's login info is lost if the Developer hangs, crashes or is killed before a clean shutdown.

## 2. Background

### 2.1 What the Equinox source says (verified)
Read from `eclipse-equinox/equinox` tags `R4_38` and `master`. `SecurePreferences`, `SecurePreferencesRoot`, `SecurePreferencesMapper`, `StorageUtils` and `WindowsPasswordProvider` are byte-identical in both, so what follows holds for Eclipse 2025.12 (4.38) and for the current target.

- `SecurePreferences.put(...)` encrypts and calls `markModified()` only. Nothing is written to disk. `SecurePreferencesWrapper.put` just delegates, so there is no auto-flush (this confirms the triage inference, which was open).
- The file is written by `SecurePreferencesRoot.flush()`, called by `ISecurePreferences.flush()` or by `SecurePreferencesMapper.stop()` when the Equinox security bundle stops. A hang, crash or kill never reaches `stop()`.
- `flush()` rewrites the whole file from the in-memory copy, with `new FileOutputStream(file)` (truncate then write, not atomic). If the file timestamp changed since it was last read, it asks the UI callback ("file modified, overwrite?") when one exists, else logs a warning and overwrites.
- `flush()` returns immediately when nothing is modified, so extra calls are cheap.
- EGit calls `flush()` after its puts; Servoy does not (grep of this repo: no secure-store `flush()` anywhere).
- `put(..., encrypt=true)` and `get` of an encrypted value both need the module password, which on Windows comes from `WindowsPasswordProvider` (DPAPI, JNA). A `Win32Exception` (a `RuntimeException`) from there therefore surfaces from `put` as well as from `get` (inferred from the `getModulePassword` call path; see upstream issue U4).

### 2.2 Servoy call sites that write without flushing (`ServoyLoginDialog`, verified)
| Line | Code | Context |
|---|---|---|
| 150-152 | `node.put` username, password, token | `handleLoginTokenResponse`, status OK |
| 163 | `node.clear()` | `handleLoginTokenResponse`, status LOGIN_ERROR |
| 177-178 | `node.put` username, password | `handleLoginTokenResponse`, status ERROR on first login |
| 279 | `node.put(SVY_AI_KEY, ...)` | `getLoginToken(username, password)` async handler (`StorageException` caught) |
| 512 | `node.clear()` | `clearSavedInfo()` (used by the Logout menu in `ServoyLoginStatus:182`) |
| 603, 607 | `node.put` token, AI key | `scheduleCloudRetry` (inside `catch (Exception)`) |

### 2.3 NPE (verified)
`DocumentationUtils.extractWebObjectLevelDoc` (core, line 61-63): `firstScriptChild` is `null` when the script has no statements; `isWebObjectComment` is then `true`; if the first comment is a doc comment (`/** ... */`), `firstScriptChild.traverse(...)` throws. Log: 3 occurrences, via `SolutionExplorerListContentProvider.extractDocsFromJsFile` (line 2056). The same method is used by `j2db_documentation/.../SpecMarkdownGenerator:520`. A spec `.js` file that contains only a doc comment triggers it. Which file did it in the reporter's solution cannot be told from the log.

### 2.4 RSS (verified)
`RSSNotificationJob.getRSSNotifications` (line 162-174) logs `UnknownHostException` and `FileNotFoundException` at info, every other exception at error. `ConnectException` ("Connection refused", "Connection timed out", 2 in the log) and `SocketTimeoutException` fall in the error branch.

### 2.5 `aiprovider` warning (verified)
`Activator.createExtensionPoint` (core, line 1137-1147) logs a warning when an extension point has no extension. `getChatModel` (line 1125-1132) calls it for `AIModelProvider.EXTENSION_ID` (`com.servoy.eclipse.core.aiprovider`), and, because `aiModelProvider` stays `null`, on every call. The only caller in the checked-out repos is `I18nComposite:946`. Nothing contributes the extension point in the reporter's install, which is a valid configuration.

### 2.6 Git history (from triage, with my confirmation of the lines)
- `DocumentationUtils` lines 61-63: commit `376b7126e6` (SVY-18841, 2025-10-17), the only commit touching it.
- `ServoyLoginDialog`: never flushed since the Crowd login (`5111ad4c5b`, 2020); reworked in `3e77f2e269` (SVY-21312), `fa0e23d38f` (SVY-21750), `ab336ced53` (SVY-21819, tests).

### 2.7 Repositories and projects touched (verified with `git rev-parse --show-toplevel`, `git branch --show-current`, `git status --short`)
The DLTK sources are separate git repos from `servoy-eclipse`. Each needs its own commit (and its own approval, per `AGENTS.md`).

| Repo (local path) | Branch (current) | State | Projects used by this spec | Workspace state |
|---|---|---|---|---|
| `servoy-eclipse` (`E:\GitHome_master\git\servoy-eclipse`) | `master` | n/a | `com.servoy.eclipse.ui`, `.ui.tests`, `.core`, `.core.tests`, `.notification`, `.debug` (+ new `.debug.tests`) | open |
| `org.eclipse.dltk.javascript` (`E:\GitHome\git\org.eclipse.dltk.javascript`) | `servoy` (HEAD `9d42be5e`) | clean | `org.eclipse.dltk.javascript.core` (`Value`, `ValueCollectionFactory`; read only), `org.eclipse.dltk.javascript.debug.ui` (`plugin.xml`, changed in 3.9) | both open |
| `org.eclipse.dltk.core` (`E:\GitHome\git\org.eclipse.dltk.core`) | `servoy` (HEAD `285eca79a`) | clean | `org.eclipse.dltk.debug` (`ScriptStack`, changed in 3.8) | **closed**; must be opened. Tests live in `core/tests/org.eclipse.dltk.debug.tests`, not imported |

Branch facts:
- `org.eclipse.dltk.javascript` has remote branches `servoy`, `lts_2026`, `master` and others; HEAD (`servoy`) is not contained in `origin/lts_2026`. `git diff --stat origin/lts_2026 servoy` for `Value.java`, `ValueCollectionFactory.java` and `org.eclipse.dltk.javascript.debug.ui/plugin.xml` is empty, so those three files are identical on both branches (verified). A fix to `plugin.xml` can be cherry-picked to `lts_2026`. Which branch builds the p2 site `dltk_repository/2026.12` used by `com.servoy.eclipse.target.target:44-48` is **unverified**.
- `org.eclipse.dltk.core` has only `origin/master` and `origin/servoy` (from `git ls-remote origin`); no `lts` branch. The remote URL of `origin` for both forks was not printed; the earlier research names it `Servoy/org.eclipse.dltk.javascript` and `Servoy/org.eclipse.dltk.core` (unverified here).
- A change in a fork reaches a Developer build only after the fork's p2 repository is rebuilt and published. In a workspace with the project open it applies immediately.

## 3. Design

### 3.1 Flush Servoy's secure-store writes
Add to `ServoyLoginDialog` a package-private static helper:

```java
static void flushSecureStore(ISecurePreferences node)
{
	try
	{
		node.flush();
	}
	catch (IOException | RuntimeException ex)
	{
		ServoyLog.logError("Could not save the Servoy login info to the secure storage", ex);
	}
}
```

`RuntimeException` is included because a flush must never break the login flow (see 3.10); the try block holds one statement, so nothing unrelated is swallowed.

Call it directly after the last put or clear of each write group in section 2.2, so the file is on disk before the method returns:

- OK branch: after the three puts (line 150-152).
- LOGIN_ERROR branch: after the clear (line 163), through `clearSecureStore` (3.10).
- ERROR first-login branch: after the two puts (line 177-178).
- AI key put (line 279): after the put, through `saveSvyAiKey` (3.10).
- `clearSavedInfo()`: after `clear()`. Add a package-private overload `clearSavedInfo(ISecurePreferences node)` that the public method calls with the default store, so a test can pass a stub.
- `scheduleCloudRetry`: after the token and AI-key puts (line 603-607).

A failed flush is logged and never changes the login flow (`onLogin` still receives the token). No flush in the branch "ERROR, not first login": nothing was written there.

Risks to check while implementing (unverified):
- `flush()` can ask the UI callback "file modified, overwrite?" when another process changed the file since Equinox last read it. `handleLoginTokenResponse` runs on a `CompletableFuture` thread, not the UI thread. I did not read `CallbacksProvider`/`IUICallbacks.ask`, so I do not know if a prompt from a non-UI thread is safe. EGit flushes from its own threads, which suggests it is, but verify with a manual test with two Developers (section 5).
- A flush failure on a read-only home directory is logged on every login. Acceptable.

### 3.2 NPE guard in `DocumentationUtils`
Change the condition at line 61 to `isWebObjectComment.value.booleanValue() && firstComment.isDocumentation() && firstScriptChild != null`. With no statements the doc comment cannot belong to any statement, so it is a stand-alone web-object comment and the existing line 75-76 hands it to the consumer. No other behaviour changes.

### 3.3 RSS network errors at info
In `RSSNotificationJob.getRSSNotifications` add `catch (IOException e)` after the `FileNotFoundException` catch, with the same info message ("It's likely that either the developer or the remote site is offline"). `ConnectException`, `SocketTimeoutException`, HTTP 5xx (`IOException: Server returned HTTP response code`) and `SSLException` become info. Parse errors (`FeedException`) and everything else stay at error. Side effect to accept: a TLS interception problem is logged at info, not error.

### 3.4 `aiprovider` at info
Add a private overload `createExtensionPoint(String extensionId, boolean warnIfNoExtension)`. The public `createExtensionPoint(String)` keeps its behaviour (warning) and delegates with `true`; `getChatModel` calls the overload with `false`, which logs the "no extension" case at info. The debugger starter keeps the warning. No other caller of `createExtensionPoint` exists in the repos under `E:\GitHome_master\git` (grep).

### 3.5 Decisions on every other exception in the log
Counts and line numbers are from ATT64182.log (Jira attachment id 78262, 3296 lines, 3 sessions).

| # | Exception | Decision | Detail |
|---|---|---|---|
| 1 | NPE `firstScriptChild` | Fix (3.2) | Servoy code |
| 2 | RSS `ConnectException` | Fix (3.3) | Servoy code, log level |
| 3 | JDT markdown `TemplateException` (27 = 9 templates x 3 sessions) | No change | Upstream, already fixed in 4.39 M1, see upstream file |
| 4 | `WinDefend` timeout (3) | No change | Upstream, already fixed by eclipse.platform.ui PR #3994 (merged 2026-05-10), see upstream file |
| 5 | SWT `Edge` `Widget is disposed` (4) | **No code change here; Servoy-triggered, upstream fix**, see 3.6 | |
| 6 | DLTK `ConcurrentModificationException` (1 event) | **Fix (3.7)**, in `ValueCollectionProvider` of this repo; the fork's `Value` is not changed | Root cause is our cache publication |
| 7 | `DbgpOpertionCanceledException` (1) | **Fix (3.8)**, in the DLTK core fork (`ScriptStack`) | Trivial, same pattern as `DbgpOperation` |
| 8 | `aiprovider` warning (1) | Fix (3.4) | Servoy code |
| 9 | `launchActionSet` not found (2) | **Fix (3.9)**, in the DLTK javascript fork (`plugin.xml`) | Cause found: duplicate association vs. Servoy's own removal of the action set |
| 10 | EGit "HOME is not set" (2) | No change | Environment; the warning can be switched off in the EGit preferences |
| 11 | (not in the log) `Win32Exception` from DPAPI | **Harden (3.10)** | Servoy login flow must survive a runtime exception from the secure store |

### 3.6 Item 5: why an Edge widget, and who disposes it
Question from the review: Servoy normally uses Chromium (Equo), so why Edge?

Verified in this repo:
- Chromium is used only where the code asks for it. `DesignerPreferences.useChromiumBrowser()` is `Platform.getBundle("com.equo.chromium") != null` (line 648-651). `VisualFormEditor.createGraphicaleditor` (line 243-247) and `BrowserFactory.createBrowser` (line 30-37) pick Chromium when it is installed, else the plain SWT `Browser`. `DocumentationView` and `ChromiumVisualFormEditorDesignPage` use `com.equo.chromium.swt.Browser` directly.
- Several widgets always use the plain `org.eclipse.swt.browser.Browser`, with no Chromium choice: `HTMLToolTipSupport.createBrowserTooltipContentArea` (line 87; also used by `ModifiedPropertySheetPage:216`), `TagsAndI18NTextDialog:219`, `MainConceptsPageBrowserEditor:109`, `firststeps/DialogManager:75`. The product sets `-Dchromium.integration.eclipse.disable=true` (`servoy.product:24`); I infer from the property name that this keeps the platform default (Edge on Windows) for plain SWT `Browser`. Unverified.
- `feature.xml` ships `com.equo.chromium` 150.0.5 and the win32 x86_64 CEF bundle; the designer and ui MANIFESTs import `com.equo.chromium` as `resolution:=optional`. If the bundle is not installed, the designer silently falls back to Edge. The log has no `equo`, `chromium` or `cef` line at all, so it cannot say which browser the designer used.

The stack in the log has no Servoy frame, but the line numbers identify the cause (verified by reading `Edge.java`):
- `Edge.java:922` and `:929` match tag `R4_38` exactly (`scheduleFallbackMouseMovementHandlingIfNeeded` starts at line 918 there). They do not match `R4_37` (method absent) or `master` (the same code sits at line 956). So the reporter's SWT is 4.38.
- Line 929 is the re-arm at the end of the timer callback, after `handleFallbackMouseMovement()` (line 927) has called `browser.notifyListeners(...)`. Line 922 is `browser.getDisplay()`. So a mouse listener disposed the browser **during** `notifyListeners`, and the callback then touched it. `Edge` checks `browser.isDisposed()` before the call, never after.
- The fallback timer runs forever when JavaScript is disabled (`jsEnabled` false), and `HTMLToolTipSupport` calls `browser.setJavascriptEnabled(false)` (line 108).
- A JFace `ToolTip` disposes its shell in `toolTipHide` (`ToolTip.java:433-446`, `tip.dispose()`), and it hooks `SWT.MouseExit` on every child control of the tip, the browser included (`toolTipHookByTypeRecursively`, line 349, and `TooltipHideListener`, line 629-652). `HTMLToolTipSupport` itself adds a `SWT.MouseMove` listener on the browser that calls `toolTip.hide()` (line 109-132). The in-repo `org.eclipse.jface` `ToolTip.java` is identical to `R4_38` after whitespace normalisation (diff of 0 lines).
- So when the mouse leaves a Solution Explorer or property-sheet tooltip, the Edge fallback timer sends a synthetic `MouseExit` or `MouseMove` to the browser, our hide listener disposes the tooltip shell inside that call, and Edge then throws at its own re-arm. Inferred from these facts; I did not reproduce it.

Consequence: the error is only log noise (the timer chain ends, so nothing leaks), and it is an SWT bug (Edge must check disposal after notifying listeners). It is triggered by Servoy tooltips, not by the form designer, which corrects the triage guess.

Decision: **no code change in this repo.** The only Servoy-side mitigation I can see is to make `HTMLToolTipSupport` hide the tooltip with `asyncExec`. That covers the `MouseMove` listener (line 109-132) but not the `MouseExit` path through the vendored JFace `TooltipHideListener`, which I would rather not patch. A half fix is not worth the risk. The upstream issue is drafted with the one-line fix (`if (browser.isDisposed()) return;` after the fallback call) in `docs/SVY-21451-upstream-issues.md`.

### 3.7 Item 6: DLTK `ConcurrentModificationException` in `Value.mergeValue` (concrete fix)

**Where each piece lives (verified by reading the sources):**
| Piece | Project / repo |
|---|---|
| `Value.mergeValue` (`Value.java:247-286`, `this.children.putAll(val.children)` at line 272) | `org.eclipse.dltk.javascript.core`, repo `org.eclipse.dltk.javascript`, branch `servoy` (line numbers identical on `lts_2026`) |
| `ValueCollectionFactory.copyInto` (`ValueCollectionFactory.java:191-198`), `createValueCollection(IFile, ...)` (line 133-170), `ValueCollectionReferenceStack.fileDone` (line 214-228) | same project and repo |
| `ValueCollectionProvider.getValueCollection(IFile)` (line 464-513), `getFromScriptCache` (line 519-530), `getGlobalModulesValueCollection` (line 418-435), `scriptCache` (line 74) | `com.servoy.eclipse.debug` in `servoy-eclipse` |

**Mechanism (code path verified, the race itself inferred and not reproduced):**
1. `ImmutableValue.children` is a plain `HashMap` (`ImmutableValue.java:32, 49`); `Value` mutates it (`createChild`, `deleteChild`, `putDirectChild`, `clear`, `mergeValue`).
2. `ValueCollectionFactory.createValueCollection(file, ...)` calls `preStart.aboutToStart(file, reference)` from `initializeCollection`, with `reference.collection` already set to the **live, still-being-filled** `TopValueCollection` (line 152-158). The reference is only switched to the immutable copy in `fileDone` (line 221-226), when the **outermost** file of that thread is done (`executingFiles.isEmpty()`, thread-local `stack`).
3. The callback in `ValueCollectionProvider.getValueCollection` (line 493-497) puts a `ValueCollectionCacheItem(depedencies, col)` into the **static, shared** `scriptCache` at that moment, "for recursion". `ValueCollectionCacheItem.get()` hands out `collection.getValueCollection()`, i.e. the live mutable collection, to **any** thread that asks for the file.
4. A second thread (the mark-occurrences job in the log) runs `getGlobalModulesValueCollection` -> `getValueCollection(file)` -> `getFromScriptCache` -> a hit on that half-built item -> `copyInto` -> `Value.mergeValue` -> `HashMap.putAll(val.children)` while the first thread still inserts into that map -> `ConcurrentModificationException` (stack in the upstream file, entry U6).
5. The same window also exists for nested files: their items are put into `scriptCache` at line 500 as soon as the nested call returns, but their reference still points to a mutable collection until the outermost file finishes.

**The recursion handling that must keep working** (the code comment "put in cache for recursion", line 494): inside one thread, while file A is being inferred, a nested lookup of A (circular reference through a form's super form or a module's globals) must find the in-progress item and get the partial collection instead of looping or returning `null`. `ValueCollectionFactory` itself is already thread-confined for this (thread-local `stack`/`executingFiles`, line 115-119, 139-143), and `depedencyStack` is a `ThreadLocal`. Only the `scriptCache` publication is not thread-confined.

**Options considered:**
| Option | Verdict |
|---|---|
| (a) Make the early, in-progress entries thread-local; publish to the shared cache only when the outermost call finishes (immutable by then) | **Chosen.** Fixes the cause; keeps same-thread recursion unchanged; only `ValueCollectionProvider` changes |
| (b) Synchronise `Value.mergeValue` on the source, or copy `val.children` first in the fork | Rejected. Needs every writer (`createChild`, `deleteChild`, ...) to synchronise on the same lock, otherwise it hides nothing; a defensive copy iterates the same `HashMap` and fails the same way; a retry on CME is a hack and not recommended |
| (c) Change `ValueCollectionFactory`/`IValueCollectionReference` in the fork so a reference returns `null` until done | Rejected. The preStart callback exists to hand out the partial collection; changing that breaks the recursion |

So **the fork's `Value` and `ValueCollectionFactory` are not changed**; the fix is in this repo. The earlier statement that this was a "Servoy-owned fork" defect (upstream file, U6) is corrected there.

**Design (option a):** extract the cache into a package-private class `ValueCollectionCache` in `com.servoy.eclipse.debug.script`, so the logic is testable without DLTK inference.

```java
final class ValueCollectionCache
{
	private final Map<IFile, ValueCollectionCacheItem> shared = new ConcurrentHashMap<>();
	// in-progress / not yet published items of the current outermost getValueCollection call, visible only to this thread
	private final ThreadLocal<Map<IFile, ValueCollectionCacheItem>> pending = ThreadLocal.withInitial(HashMap::new);

	ValueCollectionCacheItem get(Object resource)          // pending first (recursion), then shared
	void putPending(IFile file, ValueCollectionCacheItem item)
	void publishPending()                                  // shared.putAll(pending); pending.clear()
	void discardPending()                                  // pending.clear()
	void invalidate(IResource resource)                    // removes from shared and pending, plus dependants (the removeIf of line 525)
	void clear()                                           // shared.clear()
}
```

`ValueCollectionProvider.getValueCollection(IFile)` changes as follows (the logic of the existing method is otherwise kept):
- `scriptCache` is replaced by one `ValueCollectionCache`. All reads go through `cache.get(...)`: `getFromScriptCache` (line 519-530), and the two direct reads in `getDependencies` (line 329 and 334). `getSuperFormContext` (line 272-277) calls `getFromScriptCache` again after the nested `getValueCollection`, so it must see the pending item; this is why `get` looks at `pending` first.
- `boolean outermost = stack.isEmpty()` before `stack.push(depedencies)`.
- The preStart callback calls `cache.putPending(fl, new ValueCollectionCacheItem(depedencies, col))` instead of `scriptCache.put`.
- After `createValueCollection` returns: `cache.putPending(file, new ValueCollectionCacheItem(depedencies, collection))` (the second put of line 500, so the timestamp is recomputed with the final dependencies), then `if (outermost) cache.publishPending()`.
- `stack.pop()` and `if (outermost) cache.discardPending()` move into a `finally`. Today the pop is skipped when `createValueCollection` throws, which leaves a stale set on the thread-local `depedencyStack` (verified by reading; not seen in the log). With `finally`, a failed outermost call publishes nothing (no half-built entry stays cached), and the stack stays consistent. This changes behaviour on failure only: the failing file is re-inferred on the next request instead of being served from a partial cache entry.
- `outermost` coincides with `ValueCollectionFactory`'s own outermost, because `ValueCollectionProvider.getValueCollection` is the only caller of `createValueCollection(IFile, ...)` in `servoy-eclipse` (grep; the fork's only other caller is a test, `ExampleMemberEvaluator:79`). When it returns, `fileDone` has already replaced every reference of that call by its immutable copy (`makeImmutable` copies into new `HashMap`s, `Value.getImmutableValue` line 414-), so what is published is immutable and safe to merge concurrently.
- `clear()` (line 85-88) clears `shared` only; the `pending` map of another thread cannot be reached and does not need to be (it is emptied at the end of every outermost call).

What this does not change: the merge targets in `getGlobalModulesValueCollection` and `getTableNodeModulesValueCollection` are freshly created per call (line 364, 405), so they stay thread-confined. A reader on another thread that arrives while a file is being built simply misses the cache and builds its own copy (two threads may do duplicate work; this already happens today for a cold cache, and the last `publishPending` wins).

Residual risk and limits (inferred): this removes the one shared-mutable path I could find. I cannot prove it is the only source of the event in the log (one event in four days, no reproduction), and there is no way to reproduce it on demand. See acceptance criteria for what is and is not covered.

### 3.8 Item 7: DLTK debugger `DbgpOpertionCanceledException` (concrete fix, in the core fork)
- Verified: `ScriptStack.update(boolean logErrors)` (`org.eclipse.dltk.debug`, `ScriptStack.java:22-30`) catches `DbgpException` and logs it when `logErrors` is true. `DbgpDebuggingEngineCommunicator.communicate` wraps an `InterruptedException` ("ResponsePacketWaiter already terminated") into `DbgpOpertionCanceledException` (line 99-100). Callers: `ScriptThread.handleSuspend` (line 70, `true`), `ScriptThread.updateStack` (line 436, `true`), `ScriptThread:123` (`false`).
- Precedent in the same project (verified): `DbgpOperation.java:65-66` catches `DbgpOpertionCanceledException` first and ignores it, with the comment "Operation was canceled cause debugger is shutting down".
- Decision: **apply**. In `ScriptStack.update`, add before the `DbgpException` catch (the subclass must come first, `DbgpOpertionCanceledException extends DbgpException`):

```java
} catch (DbgpOpertionCanceledException e) {
	// the debugger session is shutting down, nothing to update
} catch (DbgpException e) {
```
  plus the import `org.eclipse.dltk.dbgp.exceptions.DbgpOpertionCanceledException`. Other `DbgpException`s are still logged. The control flow is the same as today (the exception was already swallowed after logging), so `handleSuspend` carries on as before. Safe and trivial.
- Test: the project `core/tests/org.eclipse.dltk.debug.tests` exists in the repo (JUnit 4 `org.junit`, plug-in test bundle with an activator; many `Dbgp*Tests`, none for `ScriptStack`) but is **not imported** in the workspace. A new `ScriptStackTest` is possible: `ScriptStack` takes a `ScriptThread` that it never dereferences in `update`, so a test can create `new ScriptStack(null)` and override the protected `requrestStackLevels()` to throw. It needs a plug-in runtime for `DLTKDebugPlugin.log` (it uses `getDefault().getLog()`), so it is a PDE plug-in test, and I did not check whether this project builds and runs in the current workspace (unverified). If it does not, the fallback is manual: a debug session that is terminated while pressing Suspend is a race and cannot be triggered on demand, so the review of the three-line change is the verification.

### 3.9 Item 9: `launchActionSet` "not found" (cause found, fix in the javascript fork)

What the log says (U8): `Unable to associate action set with part: ...JavascriptEditor. Action set org.eclipse.debug.ui.launchActionSet not found.`, 2 times (sessions 2 and 3), emitted by `ActionSetRegistry.getActionSetsFor` (verified: `ActionSetRegistry.java:178-186` in the local `eclipse.platform.ui` checkout, `I20250923`; I could not fetch `R4_38` of that file, so "same in 4.38" is inferred; the code is old and stable).

**Where `org.eclipse.debug.ui.launchActionSet` is referenced (grep over `servoy-eclipse`, the two DLTK forks, `eclipse.pde`, `eclipse.platform.ui`):**
| Place | What |
|---|---|
| `org.eclipse.debug.ui/plugin.xml` (R4_38, fetched) | **Defines** the action set (`visible="false"`, label `%LaunchActionSet.label`). Its Run/Debug drop-downs have `toolbarPath="org.eclipse.debug.ui.launchActionSet/debug"` |
| `org.eclipse.ui.externaltools/plugin.xml` (R4_38, fetched) | `ExternalToolsSet` action `ExternalToolMenuDelegateToolbar` with `toolbarPath="org.eclipse.debug.ui.launchActionSet/debug"` |
| `org.eclipse.debug.ui/plugin.xml` `profileActionSet` | `ProfileDropDownAction` with the same `toolbarPath` |
| `org.eclipse.dltk.javascript.debug.ui/plugin.xml:199-204` | `actionSetPartAssociation` `launchActionSet` -> part `JavascriptEditor` |
| `org.eclipse.dltk.javascript.debug.ui/plugin.xml:205-210` | **a second, separate** extension: same target -> parts `ScriptExplorer` and **`JavascriptEditor` again** |
| `org.eclipse.dltk.debug.ui/plugin.xml:89-93` (core fork) | association `launchActionSet` -> `ScriptExplorer` |
| `com.servoy.eclipse.core/.../Activator.java:329-343` (this repo) | **removes** the action set from the registry at `windowOpened` ("Remove the run/debug actions") |
| `eclipse.pde/ui/org.eclipse.pde.ui/plugin.xml:1437-1439` | perspective extension only, not relevant |
| `perspectiveExtensions` / `plugin_customization.ini` / product in `servoy-eclipse` | no `launchActionSet` reference (grep; `com.servoy.eclipse.ui/plugin.xml` only adds `breakpointActionSet` and `servoySearchActionSet` to perspectives) |

**Cause (verified by reading, behaviour inferred, not run):**
1. Servoy deliberately removes the launch action set: `Activator.windowOpened` loops `reg.getActionSets()` and calls `reg.removeExtension(ext, new Object[] { element })` for `org.eclipse.debug.ui.launchActionSet`.
2. `ActionSetRegistry.removeActionSets` (line 296-317) removes the descriptor and cleans the part associations with `list.remove(desc.getId())` (line 306-312). `ArrayList.remove(Object)` removes **only the first** occurrence.
3. The fork declares the association for `JavascriptEditor` **twice** (the two extensions above), so `mapPartToActionSetIds["...JavascriptEditor"]` is `[launchActionSet, launchActionSet]`. One entry survives the cleanup.
4. When the first JavaScript editor opens, `getActionSetsFor(partId)` resolves the leftover id, `findActionSet` returns `null`, and it logs the error (once per part, then caches the empty result in `mapPartToActionSets`, line 189). That matches "once per session at the first JS editor". Why sessions 2 and 3 only: session 1 probably did not open a JS editor before the log ends (inferred).
5. `ScriptExplorer` has the same duplication (core fork line 91-92 plus the second javascript extension line 208), so it would log the same way when that view is used; it is not in the log (inferred: Servoy does not use that view).

**Why the Customize Perspective dialog shows `launchActionSet`, with children "External Tools" and "Profile" (and the same in the Git and Debug perspectives):**
- `CustomizePerspectiveDialog.getToolbarLabel` (line 1368-1386, verified) takes the label from `registry.findActionSet(elementId)` and, **if the action set is not found, "smartly guesses" the name from the last segment of the element id**: `org.eclipse.debug.ui.launchActionSet` -> `launchActionSet`. Since step 1 removed the descriptor from the registry, the toolbar group loses its real label ("Launch").
- The children are the other contributions whose `toolbarPath` points to that group: External Tools (`ExternalToolsSet`) and Profile (`profileActionSet`); the Run/Debug drop-downs belong to the removed set itself. Toolbar contributions are workbench-wide, hence the same entries in every perspective (inferred; I did not open the dialog).
- So this is a **side effect of Servoy's own removal**, not a bug in the platform; it is cosmetic and not fixed here. (Hiding the set instead of removing it would keep the label, but that is a behaviour change of the Servoy UI and out of scope.)

**Fix (in a project the reviewer controls): remove the duplicate association in the javascript fork.**
- File: `org.eclipse.dltk.javascript.debug.ui/plugin.xml` (project open in the workspace). Delete the first extension, lines 199-204 (it is fully contained in the second one):
```xml
  <extension point="org.eclipse.ui.actionSetPartAssociations">
    <actionSetPartAssociation
      targetID="org.eclipse.debug.ui.launchActionSet">
      <part id="org.eclipse.dltk.javascript.ui.editor.JavascriptEditor"></part>
    </actionSetPartAssociation>
  </extension>
```
  After that, `JavascriptEditor` has exactly one association, Servoy's single `removeExtension` cleans it completely, and the message is gone.
- Optional, same file, line 208: drop `<part id="org.eclipse.dltk.ui.ScriptExplorer"></part>` because `org.eclipse.dltk.debug.ui/plugin.xml:91-92` already associates it. Only do it after checking that `org.eclipse.dltk.javascript.debug.ui` requires `org.eclipse.dltk.debug.ui` in its `MANIFEST.MF` (**not checked**); otherwise leave it.
- Risk: none for behaviour. A duplicate association only produced the same action-set descriptor twice for the part (inferred); products that do not remove the set are unaffected in what they show.
- Why not fix it in this repo: a loop in `Activator` that calls `removeExtension` repeatedly would work around it but relies on the number of duplicates; the duplicate is the defect.
- Unverified: the platform behaviour at runtime. Verified manually after the change (section 5).

### 3.10 `RuntimeException` (incl. JNA `Win32Exception`) from the secure store in `ServoyLoginDialog`

The reviewer agreed to catch it. Background: on Windows an undecryptable store makes `Crypt32Util.cryptUnprotectData` throw `Win32Exception`, a `RuntimeException`, which escapes `ISecurePreferences.get/put` (upstream issue U4, verified by source reading; not seen in the reporter's log).

**Call sites in `ServoyLoginDialog` (verified by reading) and what each does today:**
| Lines | Statement(s) in the try | Catch today | Consequence of a `RuntimeException` today | Change |
|---|---|---|---|---|
| 104-112 (`doLogin`) | `node.get` username, `node.get` password (only these two) | `StorageException` | Escapes `doLogin`; the login never completes | catch `StorageException \| RuntimeException`, log, treat as "no stored credentials" -> existing code opens the login dialog |
| 148-157 | 3 puts (+ flush, 3.1) | `Exception` | already caught and logged; `onLogin` still gets the token | none (flush added inside) |
| 163 | `node.clear()` (no try) | none | Escapes `handleLoginTokenResponse`; the re-prompt `doLogin` is never scheduled | new `clearSecureStore(node)`: try `clear()` catch `RuntimeException` -> log; then `flushSecureStore`; flow continues to the re-prompt. Whether `clear()` can throw at all is **unverified** (I believe it does not decrypt); the guard is one statement and cheap |
| 175-183 | 2 puts (+ flush) | `Exception` | already caught | none |
| 276-284 (`getLoginToken(username, password)` async handler) | `node(...)` + `put(SVY_AI_KEY)` | `StorageException` | The `handleAsync` function throws, so the returned `CompletableFuture` completes exceptionally and `thenAccept(... handleLoginTokenResponse ...)` at line 132 never runs: **`onLogin` is never called** (inferred from `CompletableFuture` semantics) | new `saveSvyAiKey(node, key)`: catch `StorageException \| RuntimeException`, log, then flush |
| 512 (`clearSavedInfo`) | `node.clear()` (no try) | none | Logout throws | use `clearSecureStore(node)` |
| 580-617 (`scheduleCloudRetry`) | get, HTTP, JSON, puts | `Exception` | logged at info, retried in 5 minutes | none |
| 644-651 (`getLoginToken(Consumer)`) | `node.get(token)` only | `StorageException` | Escapes; startup login flow aborted | catch `StorageException \| RuntimeException`, log; `loginToken` stays `null`, so the existing branch opens the login dialog |

**No unrelated exceptions are swallowed:** every `try` that gets the new `RuntimeException` catch holds only secure-store calls (`get`, `put`, `clear`, `flush`, `node(...)`); the broad `catch (Exception)` sites (148, 175, 580) already existed and are not widened.

**Helpers (package-private static, testable with a stub, like 3.1):**
```java
record StoredCredentials(String username, String password) { }

static StoredCredentials readStoredCredentials(ISecurePreferences node)   // both null on any failure
static String readStoredToken(ISecurePreferences node)                    // null on any failure
static void saveSvyAiKey(ISecurePreferences node, String svyAiKey)
static void clearSecureStore(ISecurePreferences node)                     // clear + flush, never throws
```
Reads return both values `null` on a failure (also if the username was read and the password failed). That is equivalent to today's flow: `doLogin` opens the dialog when either value is `null`; if the user cancels, the old partial state also ended in the `else` branch that notifies `null`. `doLogin` and `getLoginToken(Consumer)` call the helpers with the default store. The error message in the log adds a hint: "The secure storage could not be read or written. If this repeats, clear it in Window > Preferences > General > Security > Secure Storage". After a failed read the user logs in again; the puts then fail and are logged as well, so the token stays in memory only and the dialog returns at the next start until the store is cleared. That is the same outcome as for a `StorageException`.

**Other sites with the same gap (proposed extension; the approval comment named `ServoyLoginDialog` only, so this part can be cut):** `com.servoy.eclipse.ui/.../Activator.java:495-504` (username read before `doLogin` is called, catch `StorageException` only, so a `Win32Exception` aborts the login before `ServoyLoginDialog` is reached) and `:510-520` (`node.get` username/password for `checkoutFromCloud`, `StorageException` only). I propose the same `catch (StorageException | RuntimeException e)` there. `ServoyLoginStatus:58-70` already catches `Exception`. `ExportPage` (ngdesktop, `:393`) and `WarExportPage` (mobile, `:297`, `:564`) also read the store; I did not read their try blocks, so I leave them out (unverified).

## 4. Implementation plan

Follow `AGENTS.md`: Eclipse MCP tools for edits, `getCompilationErrors` after each change. Commits: one per repo, each only after approval, subject line with `SVY-21451 ... [ai]`.

### Part A: `servoy-eclipse` (branch `master`)

1. `com.servoy.eclipse.ui/.../dialogs/ServoyLoginDialog.java`
   1. Add `import java.io.IOException;`.
   2. Add `flushSecureStore(ISecurePreferences)` (3.1, catches `IOException | RuntimeException`).
   3. Add `StoredCredentials`, `readStoredCredentials`, `readStoredToken`, `saveSvyAiKey`, `clearSecureStore` (3.10) and use them in `doLogin` (line 101-112), `getLoginToken(Consumer)` (line 641-651), the async handler (line 276-284), the LOGIN_ERROR branch (line 163) and `clearSavedInfo`.
   4. Call `flushSecureStore` at the places of 2.2: line 150-152 (inside the existing `try`), line 177-178 (inside the existing `try`), line 603-607 (inside the existing `try`); the other three go through the helpers of step 3.
   5. Add `static void clearSavedInfo(ISecurePreferences node)`; make `clearSavedInfo()` call it with the default store.
2. `com.servoy.eclipse.ui/.../Activator.java` line 495-504 and 510-520: `catch (StorageException | RuntimeException e)` (3.10, proposed extension).
3. `com.servoy.eclipse.ui.tests/.../dialogs/ServoyLoginDialogDoLoginBehaviorTest.java`: make `StubSecurePreferences.flush()` count calls and snapshot `storedUsername/Password/Token`, and `clear()` record that it was called. Add `flushFailure` (an `IOException` or `RuntimeException` thrown from `flush()`), and `runtimeFailure` (a `RuntimeException` thrown from `get`, `put` and `clear`). Add the tests of section 5.
4. `com.servoy.eclipse.core/.../util/DocumentationUtils.java`: add the null guard (3.2).
5. New `com.servoy.eclipse.core.tests/src/test/java/com/servoy/eclipse/core/util/DocumentationUtilsTest.java` (unit test in the `.tests` fragment, in the package of the class under test; JUnit 6). The fragment `MANIFEST.MF` imports only the Jupiter packages today, so check whether the DLTK parser classes are on the test classpath. After the merge with master the test uses the real parser through `ScriptParserPreferences` (mocked preferences) in `com.servoy.eclipse.core.tests.utils`.
6. `com.servoy.eclipse.notification/.../rss/RSSNotificationJob.java`: add `import java.io.IOException;` and the catch (3.3).
7. `com.servoy.eclipse.core/.../Activator.java`: overload and call (3.4).
8. `com.servoy.eclipse.debug/.../script/`: add `ValueCollectionCache` and rewire `ValueCollectionProvider` (3.7): replace `scriptCache`, route `getFromScriptCache`, `getDependencies` (line 329, 334) and the `getSuperFormContext` lookups through it, add `outermost` + `finally` in `getValueCollection`, keep `clear()` (`TypeCreator:856`) working.
9. New test fragment `com.servoy.eclipse.debug.tests` (none exists today: the only `com.servoy.eclipse.debug*` project in the repo is `com.servoy.eclipse.debug`) holding `com.servoy.eclipse.debug.script.ValueCollectionCacheTest` in the package of the class under test, JUnit 6. Model it on `com.servoy.eclipse.core.tests` (fragment, `pom.xml` that only sets `test.host`, entry in the root `pom.xml` modules; how `core.tests` is wired in the root pom and Jenkinsfile was not read, **check and copy**). `ValueCollectionCacheItem` needs `IFile` and `IValueCollectionReference`, so use Mockito mocks as in `core.tests` (`doReturn(...).when(mock)` style). If adding a fragment is not wanted, the fallback is manual verification only (section 5); decide before starting step 8.
10. Tools: `getCompilationErrors` on `com.servoy.eclipse.ui`, `.ui.tests`, `.core`, `.core.tests`, `.notification`, `.debug`, `.debug.tests`; `organizeImports`, `formatFile`. Run with `eclipse-ide_runJUnitTests`, `junitVersion: "6"`: project `com.servoy.eclipse.ui.tests` package `com.servoy.eclipse.ui.dialogs`; project `com.servoy.eclipse.core.tests` package `com.servoy.eclipse.core.util`; project `com.servoy.eclipse.debug.tests` package `com.servoy.eclipse.debug.script`. Spotbugs: fix the two highest levels in the touched code.

### Part B: `org.eclipse.dltk.javascript` fork (branch `servoy`; cherry-pick to `lts_2026` if that is the 2026.12 build branch, unverified)
1. `plugins/org.eclipse.dltk.javascript.debug.ui/plugin.xml`: delete the extension at lines 199-204 (3.9). Optional: drop the `ScriptExplorer` part after checking the MANIFEST dependency.
2. No automated test: the project has no test bundle for `plugin.xml` contributions (the fork's tests are `tests/org.eclipse.dltk.javascript.core.tests`, `.formatter.tests`, `.parser.tests`, `.ui.tests`; none touches action-set associations). Verify manually (section 5).
3. Commit in that repo (own approval), message with `SVY-21451` and `[ai]`.

### Part C: `org.eclipse.dltk.core` fork (branch `servoy`, no `lts` branch exists)
1. Ask the reviewer to open (or import) `org.eclipse.dltk.debug` (closed in the workspace) and, for the test, `core/tests/org.eclipse.dltk.debug.tests` (not imported).
2. `core/plugins/org.eclipse.dltk.debug/src/org/eclipse/dltk/internal/debug/core/model/ScriptStack.java`: add the `DbgpOpertionCanceledException` catch and import (3.8).
3. `core/tests/org.eclipse.dltk.debug.tests/.../ScriptStackTest.java` (JUnit 4, plug-in test): a cancelled operation produces no log entry (an `ILogListener` on `DLTKDebugPlugin.getDefault().getLog()`), a plain `DbgpException` is still logged. Run via `eclipse-pde` if the project builds; otherwise state that it could not be run (3.8).
4. Commit in that repo (own approval).

### Part D: sequencing and not touched
- The fork changes (B, C) are independent of A. For a Developer build to contain them, the DLTK p2 repository must be rebuilt and published; mention this in the Jira comment.
- Do not touch: `org.eclipse.jface` (vendored), the product config (`windows.defender.startup.check.skip`, keyring), `Value.mergeValue`/`ValueCollectionFactory` in the fork (3.7 option b/c), the Servoy removal of `launchActionSet` in `com.servoy.eclipse.core/Activator.java:329-343`.

## 5. Acceptance criteria

Automated (each test must fail when the code is reverted):
- [ ] `handleLoginTokenResponse` OK: the stub saw `flush()` **after** all three puts (the snapshot taken at flush time holds username, password and token).
- [ ] `handleLoginTokenResponse` ERROR on first login: `flush()` called, snapshot holds username and password.
- [ ] `handleLoginTokenResponse` ERROR on a non-first login: `flush()` not called.
- [ ] `handleLoginTokenResponse` LOGIN_ERROR: `clear()` then `flush()`, in that order.
- [ ] `clearSavedInfo(node)`: `clear()` then `flush()`.
- [ ] A stub whose `flush()` throws `IOException`, and one that throws a `RuntimeException`: `onLogin` still receives the token, and no exception escapes `handleLoginTokenResponse`.
- [ ] 3.10, `readStoredCredentials`: a stub whose `get` throws `new RuntimeException("simulated Win32Exception")` returns both values `null` and nothing escapes; with a `StorageException` it still returns both `null`; with a working stub it returns the stored values.
- [ ] 3.10, `readStoredToken`: `RuntimeException` and `StorageException` from `get` both return `null`, nothing escapes.
- [ ] 3.10, `saveSvyAiKey`: `put` throws `RuntimeException` -> nothing escapes (the future-never-completes case); `put` works -> the key is stored and `flush()` is called.
- [ ] 3.10, `clearSecureStore`/LOGIN_ERROR: `clear()` throws `RuntimeException` -> nothing escapes, `flush()` is still attempted, and `handleLoginTokenResponse` still schedules the re-prompt (`doLoginRecalled` true).
- [ ] 3.10, write failures: stub `put` throws `RuntimeException` in the OK branch and in the first-login ERROR branch -> no exception escapes, `onLogin` gets the token (OK) or `null` (ERROR).
- [ ] 3.10, narrowness: a `RuntimeException` that is not thrown by the store (for example from the `onLogin` consumer) is **not** swallowed by the new catches.
- [ ] `DocumentationUtilsTest`: a script that only has `/** doc */` calls the consumer with the doc text and does not throw (this is the NPE regression test); a plain `/* c */` only script calls the consumer; `/** doc */ var a;` does not call the consumer (the comment belongs to the variable); an empty script does not call the consumer.
- [ ] `ValueCollectionCacheTest` (3.7, two threads with latches, no sleeps): an item `putPending` on thread A is returned by `get` on thread A and is **not** visible on thread B; after `publishPending` on A, B sees it; `discardPending` removes it without publishing; after a failed outermost call nothing is published; `invalidate` removes the item and the items whose `files()` contain the resource, in `shared` and in `pending`; `clear()` empties `shared`. Each test fails if `putPending` writes to `shared`.
- [ ] `ScriptStackTest` (3.8), if it can be run: no log entry for `DbgpOpertionCanceledException`, one for another `DbgpException`.
- [ ] Existing `ServoyLoginDialog*Test` classes still pass.

Manual (no automated test, reasons given):
- [ ] Secure-store durability: delete `%USERPROFILE%\.eclipse\org.eclipse.equinox.security\secure_storage` on a test machine, start the Developer, log in to Servoy, then kill the process (`taskkill /F`) without a clean exit. Restart: no login prompt. Before the fix the prompt comes back.
- [ ] Two Developers at the same time (section 3.1 risk): log in in one, log out in the other. No modal "file modified" prompt from a background thread, no deadlock. If a prompt does appear, decide before merging.
- [ ] Broken store (3.10): on a Windows machine, replace `secure_storage` with a copy from another Windows user, start the Developer. The log has one error with the hint, no escaping exception, the Servoy login dialog opens, and logging in works for the session. No automated test can create a real DPAPI failure.
- [ ] RSS and `aiprovider`: with the network cable out, the RSS job logs at info, not error. Start the Developer without an `aiprovider` contribution and open an i18n editor: no warning. (These are log-level changes; extracting the code to make it unit-testable is not worth it.)
- [ ] `launchActionSet` (3.9): run the Developer from the workspace with `org.eclipse.dltk.javascript.debug.ui` open, first without the change (open a `.js` file: the error appears once per part), then with the plugin.xml change in a fresh start (open a `.js` file: no `Unable to associate action set` entry). Open *Window > Perspective > Customize*: the entry labelled `launchActionSet` is still there by design (3.9). The effect on the toolbar was not checked before; check that the Run/Debug toolbar buttons are still absent as today.
- [ ] DLTK `ConcurrentModificationException` (3.7): cannot be reproduced on demand. As a smoke test, open a solution with several modules, several editors with *Mark Occurrences* on, and edit `globals.js` while others are open; the log shows no `ConcurrentModificationException` and the editors still resolve `globals.*` and super form members. This does not prove absence of the race.

## 6. Out of scope
- Several instances sharing the default secure store (mechanism 2 of the triage): configuration only, in the Jira comment draft with the correct spelling (`-eclipse.keyring <path>` program argument or `ECLIPSE_KEYRING`, not `-D`).
- Giving Servoy its own default keyring, setting `windows.defender.startup.check.skip` in the product, changing or patching `org.eclipse.jface`.
- Anything in Eclipse, SWT, JDT, EGit or Equinox (upstream file U1-U5), including the `WindowsPasswordProvider` fix itself (U4) and the non-atomic `flush()` (U5).
- Changing `Value.mergeValue` or `ValueCollectionFactory` in the DLTK fork (3.7 options b and c), and the cosmetic `launchActionSet` label in the Customize Perspective dialog (3.9).
- `ExportPage` and `WarExportPage` secure-store reads (not read, 3.10).

## 7. Open questions
| Question | Owner | Status |
|---|---|---|
| Was the home directory or profile copied from or shared with another environment (VM, Boot Camp, roaming, re-image)? Which Developer build, and are there older `.metadata/.bak_*.log` files from before 2026-09-10? | Reporter | open (in the Jira comment draft) |
| Does `flush()` from a `CompletableFuture` thread risk a modal UI prompt? | Implementer | open, manual test above |
| Is `jdk 25` + `com.equo.chromium` missing in the reporter's install (designer on Edge)? | Servoy reviewer | open, low priority, `useChromiumBrowser()` is the check |
| Add the new test fragment `com.servoy.eclipse.debug.tests` (step A9), or accept manual verification only for 3.7? | Servoy reviewer | open |
| Which fork branch builds `dltk_repository/2026.12` (`servoy` or `lts_2026`), and must the `plugin.xml` change be cherry-picked? | Servoy reviewer | open |
| Extend 3.10 to `Activator.java:495-520` (proposed) and to `ExportPage`/`WarExportPage` (not read)? | Servoy reviewer | open |
| Drop the `ScriptExplorer` part from the second association (3.9 optional)? Needs the MANIFEST check | Implementer | open |
