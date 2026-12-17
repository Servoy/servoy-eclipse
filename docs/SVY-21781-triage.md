# Triage Report — SVY-21781

**Subject:** NoClassDefFoundError error in Developer

**Verdict:** PROCEED

## Reported problem
Developer logs an unhandled event loop exception:

```
java.lang.NoClassDefFoundError: org/eclipse/e4/ui/css/core/impl/engine/AbstractCSSEngine
  at org.eclipse.nebula.widgets.nattable.extension.e4.css.NatTableElementAdapter.dispose(NatTableElementAdapter.java:130)
  at ...NatTableElementAdapter.lambda$0(NatTableElementAdapter.java:66)
  at org.eclipse.swt.widgets.TypedListener.handleEvent(...)
```

It is thrown when a NatTable widget is disposed. The ticket proposes no fix. Laurian's comment says he will update NatTable to the 2.8 release, which fixes this.

## Root-cause assessment
- The failing class is in the NatTable E4 extension bundle (`org.eclipse.nebula.widgets.nattable.extension.e4`), in `NatTableElementAdapter`. It references `org.eclipse.e4.ui.css.core.impl.engine.AbstractCSSEngine`, which the platform no longer provides at that name.
- Upstream NatTable issue #198 is "[E4 Extension] CSS incompatibilities with Eclipse 2026-09". The cause is a change in the CSS engine class hierarchy in the Eclipse platform. It was fixed in commit 62d2a6a / 2f0a21b on 2 Nov 2026. The reporter asked about the 2.8.0 release date on 13 Nov, and the maintainer had no date at that point.
- `launch_targets/com.servoy.eclipse.target.target` currently pins NatTable `releases/2.7.0` (line 35). This is the only target file that contains NatTable. The Eclipse repo in the same file is `releases/2026-09`, which is the release with the breaking CSS change.
- Git history: commit `8172e06294` (2026-10-15, "update to the new eclipse/chromium/dltk and other mvn deps") moved to Eclipse 2026-09 while NatTable stayed at 2.7.0. Commit `1102ec0f7e` (2026-11-29, "Update third party libraries in the targets") did not change NatTable.
- `https://download.eclipse.org/nattable/releases/` now lists 2.8.0 (checked just now). The release is therefore available.
- Bundles involved:
  - `com.servoy.eclipse.ui` imports `org.eclipse.nebula.widgets.nattable.core`, `.extension.nebula`, `.extension.e4` and `org.eclipse.e4.ui.css.swt`.
  - `com.servoy.eclipse.core` and `com.servoy.eclipse.ui` import `org.eclipse.e4.ui.css.swt.theme`.
  - No Servoy code references `AbstractCSSEngine`. The failure is entirely inside the third-party NatTable E4 bundle.

I did not run the error myself. I did not check the 2.8.0 repo contents or whether it contains commit 2f0a21b. The upstream issue shows the fix was merged on 2 Nov, and 2.8.0 appeared after that, so the fix should be included. This is an inference and needs a check when the target is reloaded.

## Ticket premise check
The ticket proposes no solution. The user hint ("just update NatTable to latest") holds up: the target pins 2.7.0, the bug is upstream and fixed in a later version, and 2.8.0 exists. No Servoy source change appears to be needed.

## Approaches considered
1. Bump NatTable to 2.8.0 in `com.servoy.eclipse.target.target` (line 35) and reload the target.
   - Pros: it is the upstream fix, it is a one-line change, and it needs no Servoy code changes.
   - Cons: a minor-version bump may bring other API changes, so the build and the NatTable-using UI need a check. NatTable is also used in `com.servoy.eclipse.ui`, so a regression there is possible.
2. Remove the NatTable E4 extension usage in `com.servoy.eclipse.ui` and drop the `extension.e4` import.
   - Pros: removes the dependency on the E4 CSS integration.
   - Cons: larger change, possible loss of theming in the tables, and it is unnecessary when an upstream fix exists.
3. No code change.
   - Pros: nothing to do.
   - Cons: the exception stays in the Developer on every NatTable dispose, and the target stays at a version incompatible with Eclipse 2026-09. It is not acceptable.

## Recommendation
PROCEED with approach 1.
- Change line 35 of `launch_targets/com.servoy.eclipse.target.target` from `.../nattable/releases/2.7.0/repository/` to `.../nattable/releases/2.8.0/repository/`.
- Check whether `eclipse_local.target` or `open_source.target` need the same change. They did not contain NatTable in the grep, so likely not.
- Reload the target (`eclipse-pde_reloadTarget`). Then check that the `extension.e4` bundle resolves, compile `com.servoy.eclipse.ui`, and manually open and close a view that uses NatTable to confirm the exception is gone.
- Also confirm that the 2.8.0 `extension.e4` bundle no longer references `AbstractCSSEngine` at the old location.

## Git history findings
- `8172e06294` (2026-10-15) introduced the Eclipse 2026-09 platform together with NatTable 2.7.0, which is the incompatible combination.
- `1102ec0f7e` (2026-11-29) and `bf637a2f24` (2026-11-29) touched the target but left NatTable at 2.7.0.
- Upstream NatTable issue #198 was fixed in commit 62d2a6a / 2f0a21b (2 Nov 2026) and is included in the 2.8.0 line.
