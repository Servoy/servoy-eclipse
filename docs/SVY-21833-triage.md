# Triage Report — SVY-21833
**Subject:** Raise unit test coverage of the exporters to 70%
**Verdict:** NEEDS_INPUT

## Reported problem
Four exporter bundles are at or near 0% JaCoCo line coverage (Jenkins master/servoy-eclipse build 518). The ticket wants each at least 70% in the "Java Coverage (JaCoCo, unit + integration)" result:

| Bundle | Lines | Coverage | Covered lines needed for 70% |
|---|---|---|---|
| `exporter.war` | 3406 | 0% | 2385 |
| `exporter.mobile` | 2012 | 0% | 1409 |
| `exporter.solution` | 1176 | 5.8% | 756 |
| `exporter.ngdesktop` | 525 | 0% | 368 |

The ticket also says wizard page widgets are out of scope.

## Root-cause assessment
There is no defect. The bundles are untested because most of their code is SWT/JFace wizard UI.

I used physical file lines as a rough proxy, since JaCoCo counts executable lines only. Files whose names or paths contain wizard/Page/Wizard/Tab/Handler/Contribution/Activator are counted as UI:

| Bundle | Physical lines | UI-type files | Share |
|---|---|---|---|
| `exporter.war` | 7776 | 6525 | 84% |
| `exporter.mobile` | 4111 | 3606 | 88% |
| `exporter.ngdesktop` | 1142 | 1142 | 100% |
| `exporter.solution` | 3887 | 133 | 3% |

The non-UI logic in `war` is mainly `ExportWarModel` (1199 file lines, 486 missed executable lines). In `mobile` it is `MobileLaunchUtils`, `PhoneGapConnector` and the launch delegate. In `ngdesktop` there is almost none. In `solution` it is `AbstractWorkspaceExporter`, `WarWorkspaceExporter`, the `*ArgumentChest` parsers and `ExportServoyModel`.

## Ticket premise check
- **The 70% target contradicts the scope exclusion.**
  - If wizard widgets are excluded, the testable code is roughly 15–20% of `war`'s 3406 executable lines. For `mobile` it is a similar share, and for `ngdesktop` it is close to 0%. Reaching 70% per bundle without testing wizard pages is not realistic.
  - The 70% target is only feasible for `exporter.solution`.
  - Reaching 70% on the other three bundles needs one of three things: driving the wizards in PDE/SWT integration tests, extensive SWT mocking, or refactoring logic out of the wizards. The ticket rules out the first two, and the third is a large production change.
- **"Done when" is per bundle** and reads the combined unit and integration result. Unit tests alone will not get there.
- **The test-layout instructions are outdated.** The ticket says `plainjunit`/`integrationpde` packages. AGENTS.md now says a `<plugin>.tests` fragment holds unit tests in the package of the class under test, and `<plugin>.integration.tests` uses `<pkg>.integration`.
- **The test-project statement is only partly right.** `com.servoy.eclipse.exporter.solution.tests` already exists. It has one test, `PrematureEndOfFileFilterStreamTest` (SVY-21579). `war`, `mobile` and `ngdesktop` have no `.tests` fragment.
- **The baseline is probably inflated by the untested modules.** `model.exporter.mobile` is a separate bundle with its own `.tests` and is not in scope. Confirm the ticket means `exporter.mobile`, not `model.exporter.mobile`.

## Approaches considered
1. **No code change needed.** This does not apply. Coverage is genuinely 0%, but the ticket's goal is a coverage number, not a defect.
2. **Literal 70% per bundle.** Test the logic (models, argument chests, `AbstractWorkspaceExporter`) and also the wizards, through integration tests or large refactors. This has the highest effort and risk, and it contradicts the stated scope.
3. **70% on `exporter.solution`, targeted logic tests elsewhere.**
   - `exporter.solution`: add 70% on its 3887 physical lines (argument chests, `AbstractWorkspaceExporter` and the exporters, with the app server and workspace behind seams).
   - `exporter.war`: unit-test `ExportWarModel` through seams.
   - `exporter.mobile`: unit-test `MobileLaunchUtils` and `PhoneGapConnector`.
   - `exporter.ngdesktop`: leave it out or give it a small canary.
   - Realistic per-bundle outcome: solution ≥70%, war about 12–18%, mobile about 8–12%, ngdesktop about 0%.
   - To make the number honest, exclude wizard/UI packages from the JaCoCo target (or define the metric as "non-UI logic") and update the ticket's "Done when".
4. **Move logic out of the wizards** (for example an `ExportWarModel`-style model for ngdesktop and mobile pages), then test it. This is the only way to raise the totals legitimately, but it is a refactor beyond the ticket.

## Recommendation
Do not start until the owner chooses the target definition.

My recommendation is approach 3 with a redefined target:
- 70% on `exporter.solution`.
- 70% on the non-UI logic classes of `war` and `mobile`.
- Wizards and `ngdesktop` excluded or covered by a thin canary.

It needs three new `.tests` fragments (`war`, `mobile`, `ngdesktop`), each registered in the root pom and copied from `com.servoy.eclipse.designer.rfb.tests/pom.xml`. The first step is to measure the real per-class coverage with `skills/jenkins/scripts/jacoco-baseline.ps1` to fix the scope.

## Git history findings
- `exporter.solution.tests` has two commits, both for SVY-21579 (`399c8dc63f`, `6d9a82d4a5`).
- No exporter-specific specs exist under `docs/`.
- Sibling coverage tickets exist as `docs/SVY-21832-triage.md` and `docs/SVY-21834-triage.md`, with specs. They are the pattern to follow for scope definition.

## Questions for the reporter (NEEDS_INPUT only)
1. Should the 70% apply per bundle on the raw JaCoCo number, which cannot be met without covering wizards, or only on non-UI logic (UI packages excluded from the target)?
2. If wizards count, may logic be refactored out of them? Otherwise, is a heavy SWT mock or integration effort acceptable?
3. Is `exporter.ngdesktop` (almost entirely UI) allowed to be dropped from the target or held to a canary test?
4. Is `exporter.mobile` meant to include `model.exporter.mobile`, which already has tests?
5. Can the "Done when" be changed from "each bundle ≥70%" to a combined or scoped figure?
