---
name: tech-debt
description: "Use when deciding whether a Servoy Jira case is technical debt and should carry the label `tech-debt`: classify one case or a list of cases as ja / nee / borderline with a short reason, propose label changes, and learn from the user's decisions by updating the rules and examples in this skill. Triggered by 'tech debt', 'tech-debt', 'technical debt', 'is this tech debt', 'classify tech debt', 'tech debt label', or '/tech-debt'."
metadata:
  opencode/autoinvoke: false
---

# Skill: tech-debt

Classify Jira cases as technical debt (or not) for **our** situation, and keep improving the
rules as the team decides on borderline cases.

This skill builds on **`servoy-jira`** for connection, auth, the enhanced JQL endpoint and
platform details (Windows: PowerShell `Invoke-RestMethod`, never `curl`). Load it first.

## Living document

The rules, grey-zone decisions and examples at the bottom of this file are **meant to be
updated**. When the user decides on a case, or says "this kind of case is / is not tech debt",
add it to the relevant section (see "Learning loop"). Do not keep the decision only in chat.

## The label

- Jira label: **`tech-debt`** (with `b`, not `tech-dept`).
- Labels live in `fields.labels`. Never change `customfield_10063` (Operational
  categorization) as part of this skill.

## Definition

Tech debt is work on **existing** code, tooling or infrastructure that delivers **no new
user-visible behaviour** and that fixes something that was **left behind**: old, duplicated,
dead, deprecated or messy.

Central question: *does the work keep something that already exists healthy, or does it make
something new possible?* Healthy = maybe debt. New = not debt.

**Age of the code matters.** Debt is something that was *left behind over time*. Work on code,
tests or tooling that was only just released or built (for example Servoy AI / Copilot, the
new SDD skills and test setup) is **not** debt, even if it is a refactor, a cleanup or a
test. Old code (legacy clients, DLTK, Jasper, older plugins, older libs) is where debt lives.
When unsure about the age, check when the code was introduced before answering.

**Label and category are independent.** `tech-debt` is a label next to the Operational
categorization. Debt cases can be R&D (for example generating tests for old code is
R&D - General improvement and still `tech-debt`). Never infer the label from the
category or the category from the label.

## Decision procedure

Ask in this order, based on summary, description, issue type and linked cases. Stop at the
first match.

1. New behaviour or capability (feature, new tool, new endpoint, sync with new work)? -> **nee**
   Also **nee**: work on code that is itself new or just released (Servoy AI / Copilot, new
   SDD skills and test setup), and syncing between projects that share new code
   (Servoy AI Copilot is partly a fork of AssistAI).
2. Defect in behaviour the user sees (bug, wrong warning, crash, performance problem)? -> **nee**.
   Exception: the root cause is a deliberately postponed cleanup, such as a deprecated API
   that is still actively used (then **ja** or **borderline**, say why).
3. Removing or replacing something old (legacy / obsolete / dead code, old or vulnerable
   libs, deprecated APIs, old preferences, fallbacks for old builds)? -> **ja**
4. Refactor without behaviour change (merge duplicates, restructure, split classes)? -> **ja**
5. Migration of outdated tooling or frameworks to the standard (Karma -> Vitest, JUnit 4 -> 5,
   old API -> new API)? -> **ja**
6. In the grey zone (see below)? -> **borderline**, apply the recorded decision if there is one
7. Otherwise -> **nee**

Always:
- A version bump within a major, or to the next major while on the latest, is **never** tech
  debt (routine maintenance). Only what is deliberately left behind afterwards is debt.
- Be conservative: when in doubt answer **borderline**, not ja.
- Issue type alone does not decide. A `Bug` can be debt (SVY-21464 is a Task, but a `Bug`
  about a deprecated-but-used component can be) and a `Task` can be new work.
- The label may already be set wrongly. Judge the content, not the existing label.

## Grey zone

Answer **borderline** with a short reason unless a decision is recorded under "Decisions".

- CI / Jenkins work (debt only if it fixes something outdated, see Decisions)
- Support / question cases that look like debt (these belong to Maintenance - Support/Question)

Decided, no longer grey (see Decisions):
- Tests / e2e on somewhat older existing code -> **ja**; tests on new code (Servoy AI) -> **nee**
- Investigations whose goal is to find or fix debt (SVY-20645) -> **ja**; other research -> **nee**
- Replacing a test or build approach with a better way to do the same thing, on old setups -> **ja**
- Removing an old lib (also when filed as security) -> **ja**

Decided, no longer grey (see Decisions):
- Retroactively raising test coverage on old code -> **ja**
- Docs that are really outdated -> **ja**; new docs or docs for a new feature -> **nee**

## Output format

Per case, one line, and nothing else changed:

```json
{ "key": "SVY-21528", "verdict": "ja|nee|borderline", "confidence": "hoog|middel|laag", "reason": "max 1 sentence", "currentLabel": true, "action": "add|remove|keep|ask" }
```

- `action`: `add` (verdict ja, no label), `remove` (verdict nee, has label), `keep` (agrees with
  current state), `ask` (borderline, user decides).
- For a list, end with a table summary: per action, the count and the keys.
- Reply in the user's language (Dutch by default).

## Fetching cases

PowerShell, enhanced JQL endpoint, paged with `nextPageToken`:

```powershell
$headers = @{ "Authorization" = "Basic $env:ATLASSIAN_AUTH_BASIC" }
$jql = [uri]::EscapeDataString("key in (SVY-1,SVY-2) ORDER BY key")
$u = "https://api.atlassian.com/ex/jira/7c2b3b79-12a3-4f2c-81e2-0d61b19464b3/rest/api/3/search/jql?jql=$jql&maxResults=100&fields=summary,issuetype,labels,customfield_10063,description"
$r = Invoke-RestMethod -Uri $u -Headers $headers
```

- Fetch `description` only when the summary is not enough to decide (it is ADF and large).
- Useful JQL: `labels = tech-debt`, `labels != tech-debt OR labels is EMPTY`,
  `summary ~ "remove" OR summary ~ "obsolete" OR summary ~ "legacy" OR summary ~ "deprecated"`.

## Changing labels (only after the user confirms)

Never change labels on your own. Present the proposal, wait for approval, then apply.

Use the `update.labels` add / remove operations so other labels are preserved:

```powershell
$headers = @{ "Authorization" = "Basic $env:ATLASSIAN_AUTH_BASIC"; "Content-Type" = "application/json" }
$body = '{"update":{"labels":[{"add":"tech-debt"}]}}'     # or {"remove":"tech-debt"}
Invoke-RestMethod -Uri "https://api.atlassian.com/ex/jira/7c2b3b79-12a3-4f2c-81e2-0d61b19464b3/rest/api/3/issue/{KEY}" `
  -Method PUT -Headers $headers -Body ([System.Text.Encoding]::UTF8.GetBytes($body)) -ContentType "application/json"
```

Success is `204 No Content`. Verify by reading `fields.labels` afterwards.

## Learning loop

After the user corrects or confirms a verdict:

1. Add the case to "Examples" (ja / nee / borderline-decided) with its key, a short
   summary and the **reason**, since the reason is what generalises.
2. If it reveals a pattern, add or change a line under "Decisions" and, where needed, the
   decision procedure above.
3. Keep entries short. Merge near-duplicate examples into one rule.
4. Tell the user which lines of this file you changed.

## Decisions

Recorded team decisions on grey-zone categories. Empty means: still answer **borderline**.

| Category | Decision | Since |
|---|---|---|
| Retroactive test coverage on old code (SVY-21828..21836) | **Debt (ja).** Suddenly writing tests for existing old code is catching up on something left behind. | 2026-12-09 |
| Docs that are outdated (SVY-20866, SVY-20867) | **Debt (ja)**, only when the existing docs/samples are really outdated and get corrected or replaced. | 2026-12-09 |
| New docs, or docs for a new feature | **Not debt (nee).** | 2026-12-09 |
| CI / Jenkins work | **Debt only if it fixes something outdated or left behind**, not when it adds new pipeline capability. Judge per case. | 2026-12-09 |
| Making tests run in Jenkins (SVY-21241) | **Not debt (nee).** It is a feature: it makes something run in the pipeline. | 2026-12-09 |
| Optimizing how we run things internally, e.g. faster integration tests (SVY-21284) | **Not debt (nee).** Internal process optimization, little to do with the product itself. | 2026-12-09 |
| Tests / e2e on somewhat older existing code (SVY-21345) | **Debt (ja).** Adding tests to code that was never covered. | 2026-12-09 |
| Tests / unit tests on new Servoy AI (Copilot) code (SVY-21187) | **Not debt (nee).** The code is new. | 2026-12-09 |
| Refactor, cleanup or move work on Servoy AI (Copilot) code (SVY-21012, SVY-21143, SVY-21171) | **Not debt (nee).** The code is just released, nothing was left behind yet. | 2026-12-09 |
| Sync between projects sharing new code (SVY-21303, Servoy AI Copilot vs AssistAI) | **Not debt (nee).** | 2026-12-09 |
| Optimizing our own skills and test setup (SVY-21822) | **Not debt (nee).** The setup is new, this is optimization. | 2026-12-09 |
| Tests on old code, e.g. DLTK (SVY-21821) | **Debt (ja).** | 2026-12-09 |
| A better way to do the same old test or build step (SVY-20478) | **Debt (ja).** | 2026-12-09 |
| Investigation that is itself a search for debt (SVY-20645) | **Debt (ja).** | 2026-12-09 |
| Removal of an old lib filed under Security & Compliance (SVY-21062) | **Debt (ja).** The label is independent of the category. | 2026-12-09 |
| External forced change filed as support question (SVY-20896, Bitbucket app passwords) | **Not debt (nee).** Category was changed to Maintenance - Support/Question. | 2026-12-09 |
| JUnit coverage generation cases (SVY-21828..21836) | **Debt (ja) and category R&D - General improvement.** Both apply. | 2026-12-09 |

## Examples

Initial set, from the first review of 107 cases. Verdicts are proposals until the user confirms.

### ja
- SVY-21464: remove vulnerable legacy jars from mobile exporter. Removing old libs.
- SVY-21330: remove obsolete smart and webclient code. Removing legacy code.
- SVY-21548: remove dead servoycore-portal / BodyPortal generation. Dead code.
- SVY-21528: consolidate duplicate CLIENT_ENDPOINT WebSocket session factory registrations. Refactor, no behaviour change.
- SVY-21309: refactor ColumnInfo into immutable base plus subclasses. Refactor.
- SVY-20838: refactor common code in WarUserManager and WorkspaceUserManager. Merge duplicates.
- SVY-20949: refactor duplicate code for the stateless login. Merge duplicates.
- SVY-20858: remove the old parser preference. Removing legacy.
- SVY-21482: migrate servoy_ngclient.tests from JUnit 4 to 5. Tooling migration.
- SVY-21489: migrate mcp tests to JUnit 5/6. Tooling migration.
- SVY-21297: migrate unit test runner from Karma/Jasmine to Vitest. Tooling migration.
- SVY-21463: modernize plugin, drop bundled jars, newer validator. Modernization of old code.
- SVY-21904: Skill4Servoy pack cleanup, drop older-build fallbacks. Removing fallbacks for old builds.
- SVY-21907: resolve AG Grid deprecation warnings. Deprecated API still used.
- SVY-21828..21836: raise unit test coverage to 70%. Retroactive tests for existing old code (decided 2026-12-09).
- SVY-20866, SVY-20867: outdated Jasper docs and samples. Docs that are really outdated (decided 2026-12-09).
- SVY-21345: e2e tests for Advanced Renderers. Tests on somewhat older code (decided 2026-12-09).
- SVY-21821: fix failing DLTK tests and run them in Jenkins. Old DLTK code (decided 2026-12-09).
- SVY-20478: better way to do the same E2E test / WAR creation. Replaces an old approach (decided 2026-12-09).
- SVY-20645: investigate scriptObject for legacy API methods. A search for debt (decided 2026-12-09).
- SVY-21062: security warning apache-mime4j, an old lib that was removed (decided 2026-12-09).

### nee
- SVY-21557: sync admin UI with new REST endpoints. New functionality, even though it is a Task.
- SVY-21324: NgDesktop-Service documentation and git repo. Documentation and repo creation, no cleanup.
- SVY-21188: run integration tests on macOS. New capability for the pipeline.
- SVY-21012: tool and service refactoring on Servoy AI (Copilot). New, just released code (decided 2026-12-09).
- SVY-21143: "openXxxx" cleanup in Servoy AI (Copilot). New code (decided 2026-12-09).
- SVY-21171: move Cypress form test files out of media. Servoy AI related, new code (decided 2026-12-09).
- SVY-21187: integration/unit tests for the tools. Unit tests on new Servoy AI code (decided 2026-12-09).
- SVY-21303: update Servoy code similar to AssistAI. Sync between two projects, not cleanup (decided 2026-12-09).
- SVY-21822: revise the SDD test rules. Optimization of our own new skills and test setup (decided 2026-12-09).
- SVY-20896: Bitbucket deprecation of app passwords. Support question, category changed (decided 2026-12-09).
- SVY-21324: NgDesktop-Service docs and git repo. New docs and repo, no cleanup.
- SVY-21508: test for FormPreviewNGClient reuse. Test for new work.
- SVY-21160, SVY-21232, SVY-21009: hanging test fix, test project investigation, e2e for sidenav. Bug fix, research without cleanup goal, new tests.
- SVY-21241: run all PDE-integration tests in Jenkins. Feature for the pipeline (decided 2026-12-09).
- SVY-21284: investigate running integration tests faster. Internal process optimization (decided 2026-12-09).

### borderline

