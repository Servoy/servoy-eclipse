# SVY-21516 review summary

**Risk: LOW.** The fix is one `]` added to the generated `beforeEach` wait selector in `FormSpecGenerator`, and it is covered by a test. The open items are process questions, not code risk.

**Scope:** servoy-eclipse, master. Commits `ad7b3d32bf` (fix), `d57f2112d3` (fix plus test, same change), `5650b836dd` (corrects the expectation in `FormSpecGeneratorModelTest`).

**Release-target check**
- 2026.3.3 LTS: MATCH. The tag `2026.3.3` contains `d57f2112d3` and `5650b836dd`.
- 2026.12: INDETERMINATE. The only tag with the fix is the RC `2026.12_RC1`, and Jira says 2026.12 is unreleased.

**Branch containment** (remote refs, not freshly fetched)
- `d57f2112d3`: master, release, lts_2026.
- `ad7b3d32bf`: master and release, not lts_2026.
- `5650b836dd`: master and release. Its lts_2026 status was not checked.

## Manual test plan
1. Generate a spec for a form with at least one named element. The `beforeEach` line should read `cy.get('[data-cy^="<form>."]', { timeout: 30000 }).should('exist');`.
2. Run that spec in Cypress against a running form preview. The `beforeEach` should pass and the `it()` blocks should run, with no SyntaxError from querySelectorAll.
3. Negative check: a form with a quote in an element name. This is the pre-existing escaping issue, which this change does not address.
4. Delete a spec generated before the fix and regenerate it. `generateFormSpec` returns "already exists" while the old file is present.
5. On lts_2026 and release, confirm the `]` is present and the unit tests pass there.

## Possible improvements / follow-ups
- Names from the solution metadata are written into the generated JavaScript without escaping (the selector and `describe(` appends in `generateCypressSpecContent`). Separate hardening change; the risk is low because names come from the trusted solution metadata.
- Specs already on disk keep the malformed line until regenerated.
- Line numbers differ between the review reports (253, 343, 474). Unconfirmed.

## Open questions
1. Which of `ad7b3d32bf` and `d57f2112d3` is meant for master, and was the other a cherry-pick or a rewrite?
2. Was dropping the `AGENTS.md` change in `d57f2112d3` intentional?
3. Is the lts_2026 backport complete for the test-correction commit `5650b836dd`?
4. Is the final 2026.12 build expected to include this change?

## Not verified in this review
- No Java or Cypress tests were run.
- Remote-tracking refs were used without a fresh fetch.
- The Jira transition history was not checked.

## Reviewed commits
- servoy-eclipse `ad7b3d32bf`, `d57f2112d3`, `5650b836dd` (master)