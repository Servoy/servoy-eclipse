# Spec: SVY-21781 — NoClassDefFoundError error in Developer (update NatTable to 2.8.0)

## 1. Goal
Stop the `NoClassDefFoundError: org/eclipse/e4/ui/css/core/impl/engine/AbstractCSSEngine` that Developer logs whenever a NatTable widget is disposed. The fix is to move the target platform from NatTable 2.7.0 to the latest release (2.8.0), which contains the upstream fix for Eclipse 2026-09 CSS incompatibilities. No Servoy source change is expected.

## 2. Background

### 2.1 Problem
The error is thrown from `org.eclipse.nebula.widgets.nattable.extension.e4.css.NatTableElementAdapter.dispose(...)` (NatTable E4 extension bundle `org.eclipse.nebula.widgets.nattable.extension.e4`). It references `org.eclipse.e4.ui.css.core.impl.engine.AbstractCSSEngine`, which the Eclipse 2026-09 platform no longer provides under that name. No Servoy code references `AbstractCSSEngine`.

### 2.2 Root cause
Upstream NatTable issue #198 ("[E4 Extension] CSS incompatibilities with Eclipse 2026-09") was caused by a change in the platform CSS engine class hierarchy. It was fixed upstream in commits 62d2a6a / 2f0a21b on 2 Nov 2026, and is expected in the 2.8.0 release.

### 2.3 Current state
- `launch_targets/com.servoy.eclipse.target.target` line 35 pins `http://download.eclipse.org/nattable/releases/2.7.0/repository/`. It is the only target file containing NatTable (confirmed by grep over `launch_targets/`). Lines 36-38 declare the units `core`, `extension.e4` and `extension.nebula` feature groups with version `0.0.0`.
- `com.servoy.eclipse.ui/META-INF/MANIFEST.MF` (lines 82-85) lists the NatTable packages `core`, `extension.nebula` and `extension.e4` (no version ranges on those lines as grepped).
- `com.servoy.eclipse.core` and `com.servoy.eclipse.ui` import `org.eclipse.e4.ui.css.swt.theme`.

### 2.4 Git history (from triage)
- `8172e06294` (2026-10-15) moved to Eclipse 2026-09 while NatTable stayed at 2.7.0. This is the incompatible combination.
- `1102ec0f7e` and `bf637a2f24` (2026-11-29) touched the target but left NatTable at 2.7.0.

## 3. Design

### 3.1 Approved approach
Bump the NatTable p2 repository location in the main target from `releases/2.7.0` to `releases/2.8.0`. Reload the target and verify. Alternatives (removing the E4 extension usage, or doing nothing) were rejected in triage.

### 3.2 Items that must be verified (not assumed)
- The triage did not inspect the 2.8.0 repository contents. Confirm that 2.8.0 contains the upstream fix (the `extension.e4` bundle's `NatTableElementAdapter` no longer depends on `AbstractCSSEngine` at the old location).
- Confirm that 2.8.0 is the latest version available at `https://download.eclipse.org/nattable/releases/`. If a newer release (e.g. 2.8.x) is present, use that one instead and record it in the commit message.
- Confirm that the unit IDs on lines 36-38 still exist in the new repository (the feature IDs could be renamed).
- Check that no other target (`eclipse_local.target`, `open_source.target`) or other file (poms, feature.xml, product files) references NatTable. The grep on `launch_targets/` found only the main target.

## 4. Implementation plan
1. Verify the latest NatTable release at the p2 site (list `https://download.eclipse.org/nattable/releases/`) and that its `extension.e4` bundle contains the fix for issue #198.
2. Edit `launch_targets/com.servoy.eclipse.target.target` line 35: replace `releases/2.7.0` with `releases/2.8.0` (or the confirmed latest). Keep the unit declarations unless step 1 shows they changed.
3. Check the `com.servoy.eclipse.ui` MANIFEST.MF NatTable import lines for version ranges that would exclude 2.8.0. Change them only if needed (72-byte line limit applies; edit with eclipse-coder).
4. Reload the target (`eclipse-pde_reloadTarget`) and confirm that the `extension.e4` bundle resolves.
5. Compile: `eclipse-ide_getCompilationErrors` for `com.servoy.eclipse.ui` (and workspace-wide) to catch any NatTable API changes between 2.7.0 and 2.8.0. Fix any usage breakage in `com.servoy.eclipse.ui`.
6. Check other build entry points for NatTable references (e.g. Tycho resolution of the product/feature), by running a resolve/build of `com.servoy.eclipse.ui` if feasible.
7. Manual verification: start Developer, open and close views/editors that use NatTable, and confirm there is no `NoClassDefFoundError` in the error log.

## 5. Acceptance criteria
- [ ] `com.servoy.eclipse.target.target` references the NatTable release confirmed as latest (2.8.0 unless a newer one exists).
- [ ] The target reloads and all NatTable bundles (`core`, `extension.e4`, `extension.nebula`) resolve.
- [ ] `com.servoy.eclipse.ui` and dependent bundles compile with no new errors.
- [ ] The 2.8.0 `extension.e4` bundle no longer references `org.eclipse.e4.ui.css.core.impl.engine.AbstractCSSEngine` at the old location.
- [ ] Disposing a NatTable widget in Developer no longer logs `NoClassDefFoundError`.
- [ ] NatTable-based UI (rendering, theming/CSS) shows no visible regression.

## 6. Out of scope
- Removing or replacing the NatTable E4 extension usage in `com.servoy.eclipse.ui`.
- Updating other third-party libraries in the target.
- Changing Eclipse platform version (stays 2026-09).

## 7. Open questions
| Question | Owner | Status |
|----------|-------|--------|
| Is 2.8.0 the latest release at the p2 site? | Implementer | open |
| Does 2.8.0 contain upstream fix 62d2a6a / 2f0a21b? | Implementer | open |
| Does 2.8.0 introduce API changes affecting `com.servoy.eclipse.ui`? | Implementer | open |
