# Triage Report — SVY-21451

**Subject:** [Hackathon 2026] Secure store kept forgetting credentials

**Verdict:** PROCEED

## Reported problem

On a Windows machine (hardware possibly a Mac, OS Windows), the git password saved in the Eclipse secure store stopped working. It only worked again after the `userdir/.eclipse/...` secure-store files were deleted by hand. After "the hang in the stack trace" the Developer asked for the password again. Cleaning the store from the developer preferences also helped.

Comments:
- Andrei asked whether the `WindowsDefenderConfigurator ... Process timed-out` exceptions are related.
- Johan thinks it is pure Eclipse and we can do nothing.
- Marian (Mac) says it always happens when several Eclipse/Developer instances share the default secure store. His workaround is an explicit per-instance keyring path (`-Declipse.keyring=...`).

The ticket proposes no solution. Its description has no stack trace. The only attachment is a developer `.log` (ATT64182.log, 3296 lines, 3 sessions, 2026-09-10 to 2026-09-14, Windows, nl_NL, `java.version=25.0.3`, workspace `fitcrm_new`).

## Root-cause assessment

### What the log says about the ticket
There is no secure-store failure in the attached log. I found no `StorageException`, no `SecurePreferences` or `equinox.security` entry, and no login-dialog error. `ServoyLoginDialog.notifyLoginListeners: login complete` appears at each session start. The log is therefore not evidence of the reported failure. The `WinDefend` timeout is in the log, but I could not tie it to the secure store. The log shows no secure-store access near it.

### What the code and Equinox source show
Servoy does not configure the secure-store location. A search of `servoy.product`, the `.ini` files, `plugin_customization.ini` and the source found no `-eclipse.keyring`, no `ECLIPSE_KEYRING` and no `eclipse.keyring`. Everything uses `SecurePreferencesFactory.getDefault()`, which is `~/.eclipse/org.eclipse.equinox.security/secure_storage`. That is the same file EGit uses for git credentials. Servoy keeps its login info in node `SERVOY_LOGIN_INFO`: username, password, token and `svy_ai_key`.

I read the Equinox source (`SecurePreferences`, `SecurePreferencesRoot`, `SecurePreferencesMapper`, master branch; not checked against the exact bundle version in the product). Three mechanisms can explain "forgets credentials":

1. **Servoy never flushes its writes.** `ServoyLoginDialog` calls `node.put(...)` and `node.clear()` in `handleLoginTokenResponse`, `scheduleCloudRetry`, the AI-key store and `clearSavedInfo`. A grep found no `flush()` on secure preferences anywhere in Servoy code. In Equinox, `put()` and `clear()` only mark the in-memory root as modified. The file is written on `flush()`, or at bundle stop through `SecurePreferencesMapper.stop()`. EGit calls `node.flush()` explicitly after every put (`EGitSecureStore`), which suggests `put` does not auto-flush. I did not read `SecurePreferencesWrapper`, so that is an inference. If the Developer hangs, crashes or is killed, the credentials stored in that session are never written. The next start asks for the password again, which matches "after the hang... it asked for the password again". This is the only defect on the Servoy side.
2. **Several instances share one store.** `SecurePreferencesRoot` loads the file once per process and `flush()` rewrites the whole file from its own in-memory copy. So with two running Developers, or Developer plus another Eclipse, the last writer overwrites the other's entries. This is Marian's Mac case. It is Eclipse behaviour. The fix is configuration (a per-instance keyring), not code.
3. **Undecryptable store.** On Windows the master password comes from the win32 provider. If the secure-storage file was created under a different environment, such as a Mac-hosted VM, another profile or a copied home directory, decryption fails with `StorageException`, either `NO_PASSWORD` or `DECRYPTION_ERROR`. Entries stay stuck until the store is deleted or cleared. That matches "worked only after deleting the files" and "cleaning the store helped". This is Eclipse/EGit behaviour. In `doLogin`, Servoy already logs the `StorageException` and falls back to the login dialog.

**Correction to Marian's workaround.** The keyring is read in `SecurePreferencesMapper` from the program argument `-eclipse.keyring <path>` or the environment variable `ECLIPSE_KEYRING`. It is not read from a `-D` system property, so `-Declipse.keyring=...` as written has no effect. Please verify with him which form he actually used. A VM-args entry would not work.

### The reporter's case
The log cannot tell us which of the three mechanisms hit the reporter. The comments only support (2) for Marian on Mac. Only (1) is a defect in this repo. (2) and (3) are Eclipse behaviour that we can document or work around by configuration.

## All exceptions and warnings in the log

Counts are from the `!ENTRY` blocks of the three sessions.

| # | Exception / message | Count | Origin | Actionable here? |
|---|---|---|---|---|
| 1 | `NullPointerException: ... "firstScriptChild" is null` at `DocumentationUtils.extractWebObjectLevelDoc:63`, logged as `Unexpected Exception` | 3 | **Servoy code**, via `SolutionExplorerListContentProvider.extractDocsFromJsFile` ← `TypeCreator.createWebComponentType` | **Yes, real bug** |
| 2 | `ConnectException: Connection refused / timed out` in `RSSNotificationJob.getRSSNotifications` ("Error getting RSS notifications for 'Forum notification'") | 2 | Servoy code (log level only; the cause is the user's network) | **Yes, noise** |
| 3 | `TemplateException: Pattern is not a valid Java comment` (9 markdown comment templates, e.g. `markdowngettercomment`, once per session) | 27 | Eclipse JDT. It is triggered when JDT UI starts from the JS editor's spelling reconcile (`ScriptSpellingReconcileStrategy` → `SpellingService` → `JavaPlugin.start`). The user runs JDK 25 | Upstream. Platform upgrade |
| 4 | `IOException: Process timed-out ...` ("Failed to obtain 'WinDefend' service state") | 3 | Eclipse platform `WindowsDefenderConfigurator`, once per start | Configuration option only |
| 5 | `SWTException: Widget is disposed` at `Edge.scheduleFallbackMouseMovementHandlingIfNeeded` ("Unhandled event loop exception") | 4 | SWT Edge browser. The Edge mouse-move fallback timer fires after the browser (form-designer editor) was disposed. No Servoy frames in the stack | Upstream SWT. Not fixable here |
| 6 | `ConcurrentModificationException` at `HashMap.putAll` ← `Value.mergeValue` ← `ValueCollectionFactory.copyInto` ← `ValueCollectionProvider.getGlobalModulesValueCollection:430`. Logged twice for one event ("Error processing PropertyExpression globals.subscription_filter in subscriptions_list.js", then the bare exception). It happened in the mark-occurrences job | 1 event | A race inside the DLTK fork's `Value` while a cached module-globals value collection is merged | Low value. See approaches below |
| 7 | `DbgpOpertionCanceledException: ... ResponsePacketWaiter already terminated`, from `ScriptThread.suspend` | 1 | DLTK debugger. A suspend request raced with the debug session ending | No (benign race) |
| 8 | Warning `Could not find extension point com.servoy.eclipse.core.aiprovider` | 1 | `core.Activator.createExtensionPoint`. Nothing contributes to the extension point in that install | Optional (noise) |
| 9 | `Unable to associate action set with part: ...JavascriptEditor. Action set org.eclipse.debug.ui.launchActionSet not found` | 2 | Comes from a plug-in that is not in this repo. A grep of this repo's `plugin.xml` files for `launchActionSet` found nothing, so I suspect the DLTK editor plug-in (not verified) | No |
| 10 | EGit warning "environment variable HOME is not set... 'C:\Users\HarjoK'" | 2 | Environment | No. Could matter for git config, not for the secure store |

### Git history
- Item 1: `DocumentationUtils.java` line 63 and the surrounding block come from `376b7126e6` (Andrei Costescu, 2025-10-17, "For SVY-18841: make support for header comments on components and services"), the only commit that touches it.
  - Cause: `isWebObjectComment` starts as `true` when `firstScriptChild == null || ...`. It then calls `firstScriptChild.traverse(...)` when the first comment is a doc comment. A spec JS file that contains only comments therefore throws.
  - The same method is used by `j2db_documentation/.../SpecMarkdownGenerator`.
  - Which file in the reporter's solution triggers it cannot be told from the log.
- Items 2 and 8: older logging choices. `RSSNotificationJob` already downgrades `UnknownHostException` and `FileNotFoundException` to info and logs every other `Exception` as an error.
- `ServoyLoginDialog` has had no flush since the Crowd login (`5111ad4c5b`, 2020). It was last reworked in `3e77f2e269` (SVY-21312), `fa0e23d38f` (SVY-21750, AI key in secure storage) and `ab336ced53` (SVY-21819, tests).
- Item 3: upstream is `eclipse-jdt/eclipse.jdt.ui#2679` ("Markdown comment errors on start-up with JLS 25"), closed 2025-12-04 under milestone 4.39 M1. `launch_targets/com.servoy.eclipse.target.target` points at the `2026-09` release train, which should contain the fix. The reporter's build could not be identified (`eclipse.buildId=unknown`). If it is an LTS line on an older platform (the 2026.3 announcement says Eclipse 2025.12 / 4.38), it would still show the errors. I did not verify the build.
- Item 4: Eclipse platform issues #3591 (open) and #1884 describe the same powershell-timeout error. The documented switch is the preference `org.eclipse.ui/windows.defender.startup.check.skip=true`. I confirmed the key string in the installed `org.eclipse.ui.workbench_3.140.0` jar. The check only runs when the product application is `org.eclipse.ui.ide.workbench`.
- Item 5: the Edge mouse-movement handling was added upstream by SWT commit `58d0538` (2024-10). I did not find an upstream issue for this exact stack in my search, so I cannot say whether it is already fixed.

## Ticket premise check

The ticket has no proposed fix. Johan's "nothing we can do, pure Eclipse" is only partly right. The git-credential corruption and cross-instance overwrite are Eclipse behaviour. Servoy's own writes are never flushed, so they depend on a clean shutdown. That part is in our code and is cheap to fix. Andrei's guess that the `WinDefend` timeout is related is not supported by the log. That check runs in an independent job. I found no path from it to the secure store. The "hang" the reporter mentions may well be this hang, but a stalled powershell launch does not corrupt the store.

## Approaches considered

1. **Flush Servoy's secure-store writes and fix the log noise** (recommended)
   - Call `node.flush()` right after the puts and clears in `ServoyLoginDialog`: first login, token refresh, cloud retry, AI key, LOGIN_ERROR `node.clear()` and `clearSavedInfo()`. Handle `IOException`. `ServoyLoginDialogDoLoginBehaviorTest`'s `StubSecurePreferences` must implement `flush()`.
   - Fix the NPE with a `firstScriptChild != null` guard. With no statements, the doc comment is a standalone web-object comment, so no traversal is needed.
   - Downgrade RSS network errors (`IOException`) to info like the `UnknownHostException` case.
   - Pros: small, local, low risk. It removes the one defect that can lose Servoy credentials, and it cuts the log noise the user asked about.
   - Cons: does not touch the cross-instance overwrite or the undecryptable-store cases.
2. **Give Servoy its own keyring by default**, for example by setting `-eclipse.keyring @user.home/.servoy/secure_storage` in the product's program args.
   - Pros: isolates us from other Eclipse installs and EGit.
   - Cons: existing stored git credentials and other Eclipse secrets would "disappear" for all users. Multi-instance Developers would still overwrite each other. Behaviour change for everyone, so not recommended.
3. **Document the per-instance keyring workaround** with the correct spelling (`-eclipse.keyring` program argument or `ECLIPSE_KEYRING`), plus "clear Secure Storage" for the corrupted-store case. No code. Complements 1.
4. **Set `org.eclipse.ui/windows.defender.startup.check.skip=true`** in `plugin_customization.ini` to avoid the powershell timeout. It also hides the useful Defender exclusion prompt (a startup-performance feature) for all Windows users, so it is a product decision. I would not change it by default.
5. **No code change.**
   - Pros: it is Eclipse behaviour, as Johan says.
   - Cons: leaves the unflushed writes (we are the cause of lost Servoy credentials after a hang or crash), the real NPE bug, and the avoidable error-level noise.

## Recommendation

**PROCEED with approach 1**, plus the documentation in approach 3. Approaches 2, 4 and 5 are the alternatives.

Scope in order:
1. `ServoyLoginDialog` (and the `Activator.getInstance` tests): flush after secure-store writes and clears. This is the case fix.
2. `DocumentationUtils.extractWebObjectLevelDoc`: null guard. Add a unit test with a script that has only a doc comment and no statements.
3. `RSSNotificationJob`: catch `IOException` (`ConnectException`, `SocketTimeoutException`, ...) and log at info, like the `UnknownHostException` branch.
4. Optional: log the missing `aiprovider` extension at info instead of warning in `core.Activator.createExtensionPoint`.

Left alone on purpose:
- JDT templates (3), `WinDefend` (4), SWT Edge (5), DLTK debugger (7) and the unknown action-set (9) are upstream or platform issues. If the user wants to chase them, the first step is to confirm the platform and SWT versions of the reporter's build.
- The `ConcurrentModificationException` (6) is a thread-safety problem in the DLTK fork's `Value.mergeValue`. Fix it there. As a stop-gap, `ValueCollectionProvider.getGlobalModulesValueCollection` could retry the `copyInto` once, but DLTK already logs the error itself and one retry may not fix a real race, so I would not do it without a reproduction.

Non-blocking questions for the reporter or the reviewer (they do not hold up the fix above):
- Does the reporter run several Developers or Eclipses at once? Was the home directory or profile copied from, or shared with, another environment (VM, Boot Camp, roaming)?
- Which Developer version and platform build does the reporter use? That tells us if items 3 and 5 are already fixed upstream.

Not verified: the exact Equinox version in the product (I read master), whether `SecurePreferencesWrapper.put` auto-flushes (inferred from EGit always flushing), which JS file triggers the NPE, and the impact of the NPE beyond the logged error.

## Git history findings

See the section above. Key points: `376b7126e6` introduced the NPE. `ServoyLoginDialog` has never flushed the secure store. No prior `docs/` spec for SVY-21451.
