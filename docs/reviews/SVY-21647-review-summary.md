# SVY-21647 review summary

Case: go over all main webpackages and check if we need releases.

**Verdict: LOW risk.** No code change to review. The work is component releases, and after one round of questions every open release problem was fixed or explained.

## Scope reviewed

Component repos in `D:\GitSourcesComponents` (aggridcomponents, bootstrapcomponents, servoy-extra-components, bootstrapextracomponents, fullcalendarcomponent2, 12grid, svyChartJS, svyPDFViewer, svykanban). No commits reference SVY-21647. The check compared tags, branch Bundle-Version and `webpackage.json` release lists against Vid's audit (Oct 27) and Gabor's release comments (Nov 11, Dec 22).

## Round 1 findings (posted as questions, comment 236065)

- aggrid 2025.3.6 was tagged on master (Bundle-Version 2026.9.1, Angular 22) but offered to Servoy 2025.3.x.
- svyPDFViewer 2025.3.1 was tagged on master (same code as 2026.9.2) but offered to 2025.3 - 2026.6.x. SVYX-1143 was unreleased on the 2025.3 branch.
- svyChartJS 2024.3 branch was at 2024.3.5 with no tag and no `webpackage.json` entry.
- fullcalendar2, 12grid and svykanban had commits after `v2026.9.0` and no release.

## Round 2 (Gabor's answers, Dec 22) checked against git

| Item | Result |
|---|---|
| aggrid 2025.3.6 | Confirmed. Commit `78391c1` removes it from `aggrid/webpackage.json` on master. |
| svyPDFViewer | Confirmed. `v2025.3.2` is on `origin/2025.3` (Bundle-Version 2025.3.2, includes SVYX-1143). Master `webpackage.json` lists 2025.3.2 and no longer 2025.3.1. |
| svyChartJS | Confirmed. `v2024.3.5` is on `origin/2024.3`. The 2024.3.4 and 2024.3.5 entries say `2024.3`. |
| fullcalendar2 | `v2026.9.1` is on master. |
| svykanban | `v2026.9.1` is on master. `v2025.3.1` is on `origin/2026.6`. |
| 12grid "no release needed" | Plausible. Since `v2026.9.0` the diff is a pnpm migration, vitest setup, one new spec file, and Angular 22.1 to 22.3 dependency bumps. The only source change is the new `collapse.directive.spec.ts`. |

## Release-target check

Not applicable. The Fix Versions are Developer versions, while the component packages have their own version numbers.

## Not verified

- svykanban claim that `v2026.9.0` imported the polyfill that SVY-21465 removed.
- fullcalendar2 claim of Angular 22.3 and the new `webpackage.json` entries for svykanban and fullcalendar2.
- The "no unreleased code" claims for the 2026.6 and 2024.3 branches, and the ng-grids answer.
- Gabor's "no changes needed" for the Jira data items (SVY-20989, SVY-21198, SVY-21419, SVYX-1146).

## Manual test plan

1. In a Servoy 2025.3 developer, open SPM and confirm aggrid offers 2025.3.7 (not 2025.3.6) and the PDF viewer offers 2025.3.2.
2. In a Servoy 2024.3 developer, confirm svyChartJS offers 2024.3.5.
3. Install svykanban 2026.9.1 and fullcalendar2 2026.9.1 in a 2026.9 solution and confirm the components render.
4. Open the release zip of `v2025.3.2` of svyPDFViewer and confirm it contains the Angular 19 build.

## Possible follow-ups

- The tag and GitHub release `v2025.3.6` of aggrid still exist and can still be downloaded directly.
- Several cases listed in Vid's audit (SVY-21519, SVY-21649, SVY-21650, SVY-20479) were not InReview-clean at the time. Their release status was not rechecked.
