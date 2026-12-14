# SVY-21451 — Research on the secure store, and the Jira comment draft

Not posted. The comment text is in section 3; sections 1 and 2 are the evidence behind it.

Labels: **verified** (source read or page fetched), **inferred** (follows from verified facts, not run), **unverified** (search snippet, memory, or a guess).

## 1. Where is the secure store, and who can read it?

### 1.1 Default location (verified)
`StorageUtils.getDefaultLocation()` (Equinox `org.eclipse.equinox.security`, tags `R4_38` and `master`, identical):
- `new File(System.getProperty("user.home"), ".eclipse/org.eclipse.equinox.security/secure_storage")`.
- Only if `user.home` is `null` does it fall back to the Eclipse configuration area.

`SecurePreferencesMapper.open()` changes the location only for the program argument `-eclipse.keyring <path>` (case-insensitive) or the environment variable `ECLIPSE_KEYRING`. `@user.home` in the path is expanded. It is not read from a `-D` system property.

Servoy sets none of these (verified): `servoy.product` has no `-eclipse.keyring`; a search of the product, feature and `plugin_customization.ini` files found no `keyring`; the three `Command-line arguments:` lines of the attached log (lines 6, 708, 1797) have only `-os win32 -ws win32 -arch x86_64 [-data ...]`. An `ECLIPSE_KEYRING` environment variable set by the user or the machine cannot be excluded from the log (unverified).

The Windows password provider keeps its key inside the same file (verified): the master password is random, DPAPI-encrypted and stored base64-encoded under node `/org.eclipse.equinox.secure.storage/windows64`, key `encryptedPassword`. All other entries are encrypted with that master password. So the file is self-contained, but only readable in the DPAPI context that created it.

### 1.2 Question (a): would a Mac-hosted VM or another Windows profile use a different path?
- **Another Windows user profile on the same machine: yes, a different file.** `user.home` is the profile directory of the Windows user who runs the JVM (inferred: that is how the JDK sets `user.home` on Windows; it is not taken from the `HOME` environment variable, which is why EGit warns separately about `HOME`). Two profiles never share the file.
- **A Windows VM on a Mac (Parallels, VMware, UTM) or Boot Camp: a different file too**, because the VM has its own Windows profile, as long as the Windows user home stays on the VM's own disk. In this case nothing is shared and there is nothing to mix up. (inferred)
- **So an undecryptable store requires the file itself to arrive from somewhere else:** a copied or restored profile, a profile or `.eclipse` folder redirected to a network or shared drive (roaming, folder redirection, a Mac folder mounted into the VM and used as the Windows home), a re-imaged machine with the old home folder put back, or `ECLIPSE_KEYRING`/`-eclipse.keyring` pointing at a shared location. This confirms the triage statement.
- The log gives one hint about the home folder: EGit prints "The environment variable HOME is not set... 'C:\Users\HarjoK'" (lines 893-898 and 1811), so the user's EGit home is `C:\Users\HarjoK`. This tells nothing about the secure store directly (verified text; the conclusion that `user.home` is the same directory is inferred).

### 1.3 Question (b): does changing the Windows account password break decryption?
What is verified:
- `WindowsPasswordProvider` (Equinox `org.eclipse.equinox.security.win32`, `R4_38` = `master`) encrypts with `Crypt32Util.cryptProtectData(clearText, null, 0, "Equinox", null)` and decrypts with `Crypt32Util.cryptUnprotectData(encrypted)`: DPAPI with flags `0` (current user, no entropy). Not `CRYPTPROTECT_LOCAL_MACHINE`.
- Microsoft, `CryptProtectData` remarks (page fetched): "Typically, only a user with logon credentials that match those of the user who encrypted the data can decrypt the data. In addition, decryption usually can only be done on the computer where the data was encrypted. However, a user with a roaming profile can decrypt the data from another computer on the network." The Equinox win32 `ReadMe.txt` says the same (a different user cannot decrypt; a roaming profile can decrypt on another domain computer).
- Microsoft, "DPAPI backup keys on Active Directory domain controllers" (page fetched): "Normally, domain users encrypt DPAPI-protected data using keys that are derived from their own passwords. However, if the user forgets their password, or if their password is administratively reset or reset from another device, the previously encrypted data can no longer be decrypted using the new keys derived from the user's new password." Domain backup keys can recover it for domain users.
- Equinox does not try to recover: `WindowsPasswordProvider.retryOnError` returns `false` with the comment that changing this password "would permanently trash all entries in the secure storage"; clients must handle the failure and overwrite entry by entry.

What is not verified (search-result snippets, no page fetched; treat as likely, not proven):
- When the user changes his own password while logged in (he types the old one), Windows re-protects the DPAPI master key with the new password, and data protected earlier stays readable (StackOverflow "ProtectedData.Unprotect after User changes password", ServerFault "Windows DPAPI and password reset").
- A password reset by an administrator or from another device (forgotten password, Microsoft-account web reset, a local-account reset) without the old password leaves the old master key unreadable on a non-domain account, so earlier DPAPI data becomes unrecoverable (Microsoft Learn sample page snippet; the domain case is covered by the verified page above).

Answer: **a normal self-service password change should not break the store; an administrative or forgotten-password reset can** (inferred from the above). So (b) is a possible cause only if the reporter's Windows password was reset rather than changed.

### 1.4 What the failure looks like (inferred, not reproduced)
- If DPAPI cannot decrypt the master password, `Crypt32Util.cryptUnprotectData` throws a `Win32Exception` (a `RuntimeException`). `WindowsPasswordProvider.getPassword` has no catch for it (its `decryptedPassword == null` branch cannot be reached any more). `SecurePreferencesRoot.getModulePassword` catches only `IllegalBlockSizeException | BadPaddingException`. So `get(...)` ends with a `RuntimeException`, not the `StorageException` that EGit and `ServoyLoginDialog.doLogin` handle (see upstream issue U4). Servoy now also catches the `RuntimeException` in `ServoyLoginDialog` and falls back to the login dialog (spec 3.10).
- If the master password decrypts but the entries do not match (for example the file was merged from two sources), the result is `StorageException` `NO_PASSWORD` or `DECRYPTION_ERROR`.
- **None of these exceptions appears in the attached log** (no `StorageException`, `Win32Exception`, `equinox.security`; verified by search). The attached log therefore does not show what happened to the reporter.

## 2. Other ways Servoy or EGit can "forget" a credential (all from the Equinox source, verified)

1. **Unflushed write.** `put()`/`clear()` only mark the in-memory root as modified. The file is written only by `flush()` or when the security bundle stops. A hang, crash, kill, power loss or `Ctrl+Alt+Del` close loses the writes of that session. EGit flushes after each put; `ServoyLoginDialog` did not. This is the defect fixed by this case.
2. **Several Eclipse/Developer instances on the same file.** Each process loads the file once and `flush()` rewrites the whole file from its own in-memory copy, so the last writer wins. If the file changed since the last read and a UI callback exists, Equinox asks the user ("file modified, overwrite?"); answering "No" means `flush()` returns without writing. Without a callback it logs a warning and overwrites.
3. **Truncating write.** `flush()` writes with `new FileOutputStream(file)` (truncate, then write), not atomically. A kill during the write can leave a truncated or empty file (upstream issue U5).
4. **Undecryptable file** (section 1.2/1.3): copied or shared home, administrative password reset, a different DPAPI context.
5. **Not writable.** `flush()` throws `IOException` (read-only home, full disk, antivirus lock). EGit reports its own failure; before this fix Servoy did not call `flush()` at all.

The reporter's symptom ("entered the credentials, and the very next git operation, even a second later, asked again") fits 2 (another instance or a "file modified" answer), 4 (the store can be written but not read back) and 5, not 1: with 1 the credentials stay in memory for the running session. (inferred)

## 3. Jira comment draft (to post after the fix is merged)

Placeholders: `<fix version>`, `<commit>`.

---

**SVY-21451: what we found and what we changed**

We could not find the cause of the forgotten git credentials in the attached log. The log (3 sessions, 2026-09-10 to 2026-09-14) contains no secure-storage error at all (no `StorageException`, no `equinox.security` entry). What we did find is one defect on our side and several things that can produce exactly this symptom. Details below.

*What we fixed in `<fix version>` (`<commit>`)*
1. Servoy now saves its login info to the secure storage immediately after every change (first login, token refresh, cloud retry, AI key, invalid-credentials clear, logout). Before, the data was written only when the Developer shut down cleanly, so after a hang, crash or kill the Servoy login (not the git credentials) was asked again at the next start.
2. NullPointerException in `DocumentationUtils.extractWebObjectLevelDoc` (3x in the log): a web component or service `.js` file that contains only a doc comment and no code. Fixed, with a unit test.
3. "Error getting RSS notifications for 'Forum notification'" (2x, `ConnectException`): any network `IOException` of the forum RSS check is now logged as info, as the offline case already was.
4. "Could not find extension point com.servoy.eclipse.core.aiprovider" (1x warning): logged as info when no AI provider is installed.
5. A broken secure storage (for example a store copied from another Windows user, where Windows throws a `Win32Exception`) no longer aborts the Servoy login: the error is logged once with a hint and the Servoy login dialog opens, as it already did for a `StorageException`.
6. `ConcurrentModificationException` in `Value.mergeValue` (1x, mark occurrences): our value-collection cache published a half-built collection to other threads. It now publishes only after the outermost build finished. Not reproduced on demand; one event in four days, so we cannot prove it is gone.
7. `Action set org.eclipse.debug.ui.launchActionSet not found` (2x): the JavaScript debug UI declared the same action-set association twice, and Servoy removes that action set, which cleaned only one of the two. Fixed in the DLTK fork (`plugin.xml`).
8. DLTK debugger `DbgpOpertionCanceledException` (1x): a Suspend pressed while the debug session ends is now ignored instead of logged as an error. Fixed in the DLTK fork.

Items 6 to 8 are in the Servoy DLTK forks (`org.eclipse.dltk.javascript`, `org.eclipse.dltk.core`) and reach a build when the DLTK p2 repository is republished; item 6 is in the Developer sources.

*What can make credentials be forgotten (Eclipse/EGit behaviour, not changed by us)*
- **Copied, restored or shared home folder.** The store is `<user home>\.eclipse\org.eclipse.equinox.security\secure_storage`. On Windows the master key is protected with the Windows data-protection API (DPAPI), tied to the Windows user on that computer. If that file comes from another profile, another PC/VM, a re-installed system or a roaming/redirected folder, it cannot be decrypted and the entries stay unreadable until the file is deleted or cleared (*Window > Preferences > General > Security > Secure Storage > Contents > Delete*). A VM on a Mac or another Windows user profile uses its own file, so these alone do not cause it.
- **Windows password reset.** A normal password change by the user keeps DPAPI data readable (as far as we could verify; Microsoft's own documentation only states this for domain accounts with backup keys). A reset by an administrator or a "forgotten password" reset without the old password makes the earlier data unreadable.
- **Several Developers/Eclipses at the same time.** All of them share the default file and the last one to save wins; Eclipse can also ask "file modified, overwrite?" and skips the save if you answer No. Workaround: give each instance its own file. Use the program argument `-eclipse.keyring <path>` (on the command line or in the `.ini` file, in the program-argument part before `-vmargs`) or the environment variable `ECLIPSE_KEYRING`. A `-Declipse.keyring=...` system property has no effect. Note for the earlier comment on the case: if that workaround was tried with `-D`, it did nothing.
- **Hang or crash before saving** (the Servoy part is fixed above; EGit saves immediately).
- **Read-only or full home folder, antivirus locks** on the file.

*Exceptions in the attached log that are not ours (all logged only, none corrupts the store)*
| Entry | Count | What it is | Action |
|---|---|---|---|
| `TemplateException: Pattern is not a valid Java comment` (JDT markdown templates) | 27 | Eclipse JDT regression in 4.38 (JDK 25 / JLS 25), fixed in 4.39 M1 (eclipse.jdt.ui #2679) | Gone with the Eclipse update; nothing to do |
| `WinDefend` "Process timed-out" | 3 | Eclipse's Windows Defender check, false time-out on Java 25, fixed in the platform (eclipse.platform.ui PR #3994, May 2026). Not related to the secure store | Gone with the Eclipse update. Workaround: preference `org.eclipse.ui/windows.defender.startup.check.skip=true` (also disables the Defender exclusion prompt) |
| SWT Edge `Widget is disposed` (`Edge.scheduleFallbackMouseMovementHandlingIfNeeded`) | 4 | SWT bug: the Edge timer touches the browser after a tooltip closed it. Cosmetic | To be reported to SWT (draft prepared) |
| DLTK `ConcurrentModificationException` in `Value.mergeValue` | 1 | Race in our own value-collection cache while a module's globals are merged in the mark-occurrences job | Fixed by us (item 6 above); one event, no reproduction |
| DLTK debugger `DbgpOpertionCanceledException` | 1 | Suspend pressed while the debug session ended | Harmless; silenced in our DLTK fork (item 8 above) |
| `Action set org.eclipse.debug.ui.launchActionSet not found` | 2 | Duplicate association in the JavaScript debug UI plug-in, left over after Servoy removes the action set | Fixed in our DLTK fork (item 7 above) |
| EGit "HOME is not set ... C:\Users\HarjoK" | 2 | Environment warning (EGit uses `C:\Users\HarjoK` for its global git config) | Can be switched off in *Team > Git > Confirmations and Warnings* |

*Questions for the reporter*
1. Was the home folder or Windows profile copied from, restored from, or shared with another environment (another PC, a VM, Boot Camp, roaming profile, folder redirection)? Is `C:\Users\HarjoK` the profile that is used to run the Developer?
2. Was the Windows password reset (administrator, forgotten password, web reset), or only changed in the normal way, before it started?
3. Did you run more than one Developer or Eclipse at the same time when it happened? Is `ECLIPSE_KEYRING` set on the machine?
4. Next time it happens, please send the **whole** `.metadata/.log` plus the older `.metadata/.bak_*.log` files and the file listing of `C:\Users\HarjoK\.eclipse\org.eclipse.equinox.security\` (names and sizes only, do not send the file itself: it contains your encrypted secrets). If the log contains `StorageException`, `Win32Exception` or "secure storage", that tells us which of the cases above applies.
5. Which exact Servoy Developer build (*Help > About*) is it, 2026.3.1?

---

Editor note for the person posting (not part of the comment): fill in `<fix version>` and `<commit>`; check that `-eclipse.keyring` sits before `-vmargs` in `servoy.ini`, it is an Eclipse program argument (verified in `SecurePreferencesMapper`), not a VM argument; the sentence about the earlier `-D` comment is aimed at Marian, whose comment on the case used `-Declipse.keyring`; and drop the DPAPI sentence "as far as we could verify" if Microsoft's single-user behaviour is confirmed in the meantime.
