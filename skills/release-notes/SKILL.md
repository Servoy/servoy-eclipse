---
name: release-notes
description: "Use when generating Servoy product release notes across the multi-repo checkout (sablo, server, servoy-client, servoy-eclipse, servoy-extensions, plus rhino, the DLTK repos and Servoy-Copilot when present): collect commits between two tags, filter to product-relevant cases, review each case's Jira security level (public vs private) with the user, then write the public cases into the GitBook major-release document (release-notes/<major>.md). Triggered by 'release notes', 'generate release notes', 'release notes for 2026.9_RC2', or '/release-notes'."
metadata:
  opencode/autoinvoke: false
---

# Release Notes — Cross-Repo Generator

You generate the release notes for a Servoy product release. The product is made of **five
core git repositories** checked out side by side under a common parent directory, plus a few
**additional repositories** that ship with the product but are checked out elsewhere (see
"The repositories"). This skill collects everything that changed between the previous release
tag and now, across all of them, filters to the product-relevant cases, reviews each case's
public/private status with the user, and writes the public cases into the **GitBook**
major-release document (one Markdown file per major release — **not** into the product repos).

**Pipeline:** locate repos (Phase 0) → confirm the tag range (Phase 1) → collect commits and
filter to relevant cases (Phase 2) → review each case's security level with the user, twice,
so nothing private is published (Phase 2.5) → dependency notes (Phase 3) → write into the
GitBook major-release file (Phase 4) → report (Phase 5).

## The repositories

No absolute paths are hard-coded in this skill. Two locations matter:

- `ROOT` — the directory that holds the core repos side by side (for a release this is a
  release checkout such as `<git root>/servoy_release`, for master `<git root>/servoy_master`).
- `GIT_ROOT` — the parent of `ROOT`, where the standalone checkouts live.

**Core repositories** (always required, directly under `ROOT`, tagged per release):

- `sablo`
- `server`
- `servoy-client`
- `servoy-eclipse`
- `servoy-extensions`

**Additional repositories** (optional — use each one that is found, skip the rest and say so):

| Repository | Where to look | Tags | Notes |
| :--- | :--- | :--- | :--- |
| `rhino` | `ROOT/rhino` | Per release, but not always the same names as the core repos | Sits next to the core repos like they do. |
| `org.eclipse.dltk.javascript` | `ROOT/` first, then `GIT_ROOT/` | None | DLTK fork. Part of the Developer. |
| `org.eclipse.dltk.core` | `ROOT/` first, then `GIT_ROOT/` | None | DLTK fork. Part of the Developer. |
| `Servoy-Copilot` | `GIT_ROOT/Servoy-Copilot` | None | Servoy AI / MCP. A separate product with its own version; its latest version is always built into the Developer and is also shipped in the previous LTS. Not branched per release. |

Component package repos (bootstrap components, extra components, nggrids, ngdesktop, sqwad,
...) are **not** part of this skill: they report their own release notes.

## Inputs

Two parameters drive everything:

- `PREVIOUS_TAG` — the tag the last release was cut from (e.g. `2025.3.6`).
- `NEW_VERSION` — the version these notes are for (e.g. `2025.3.7`).

The user may give one, both, or neither, optionally in the trigger phrase
("release notes for 2025.3.7", "notes from 2025.3.6 to 2025.3.7").

## Phase 0 — Locate the repositories

You may be started from inside one of the core repos (commonly `servoy-eclipse`) rather than
the parent. Do **not** assume the current directory is the parent.

1. Find the parent that holds the five core sibling checkouts. Start from the current repo root
   (`git rev-parse --show-toplevel`), go up one level, and confirm that the five core
   repository directories exist there as git repos. If the current repo is `servoy-eclipse`,
   its parent is the natural candidate.
2. If any of the five core repos are missing from that parent, list what you found and what you
   expected and **ask the user** for the correct parent directory rather than guessing.

Record the absolute parent path as `ROOT` and its parent as `GIT_ROOT`. All `git` calls below
run per-repo with `git -C "<ROOT>/<repo>"`.

3. **Find the additional repositories** from the table in "The repositories": look for each one
   in the location listed there, and check that it is a git repo (`git -C <path> rev-parse`).
   Do not fail when one is missing, and never use a repo from a different release checkout.
   Report what you found (and what you skipped) in one short line, and record the path of each
   found repo (`REPO_PATH[<repo>]`). Use `REPO_PATH[<repo>]` instead of `<ROOT>/<repo>` below
   for these. Check the branch of each found repo (`git branch --show-current`) and mention it
   when it is not what you expect (for example `master` for Servoy-Copilot, `servoy` for the
   DLTK repos).

## Phase 1 — Infer the tags, then CONFIRM (always ask)

Auto-infer sensible defaults, then **always** ask the user to confirm before doing any work —
never run the collection on inferred values silently.

1. **Infer `PREVIOUS_TAG`** if the user did not give it. In `servoy-eclipse` (the reference
   repo), list tags newest-first and pick the most recent real release tag:

   ```
   git -C "<ROOT>/servoy-eclipse" tag --sort=-creatordate
   ```

   Prefer a plain release tag over pre-release/RC/LTS variants unless the user asked for one
   — skip tags containing `_RC`, `_LTS`, `RC1`, etc. when picking the "last release", but show
   them in the list so the user can override. Tag naming varies (`2025.3.6`, `2026.06.0`,
   `2026.03`), so present the top handful rather than trusting a single guess.

2. **Infer `NEW_VERSION`** if the user did not give it, by bumping the inferred
   `PREVIOUS_TAG`'s last numeric segment (`2025.3.6` → `2025.3.7`). This is a guess and must
   be confirmed.

3. **CONFIRM with the `question` tool** — this gate is mandatory even when both values were
   given explicitly, because a wrong tag silently produces wrong notes:

   - Header: "Release Range"
   - Question: "Generate release notes for `<NEW_VERSION>`, collecting commits in all five
     core repos from `<PREVIOUS_TAG>` to `HEAD` (plus the additional repos found: <repo> from
     <tag or date>, ...). Is that right?"
   - Options:
     - "Yes, that's correct (Recommended)"
     - "Different previous tag" — then ask which (offer the tag list you gathered)
     - "Different new version" — then ask for it
     - "Let me specify both"

   Do not proceed to Phase 2 until the user confirms the final `PREVIOUS_TAG` and
   `NEW_VERSION`. If the confirmed `PREVIOUS_TAG` does not exist in a repo (tags can differ
   per repo), say so and ask how to handle that repo (a different tag, or skip it).

4. **Range for the additional repositories.** Repos without tags (DLTK, Servoy-Copilot) cannot
   use `<PREVIOUS_TAG>..HEAD`. Use the **commit date of `PREVIOUS_TAG` in `servoy-eclipse`**
   instead:

   ```
   git -C "<ROOT>/servoy-eclipse" log -1 --format=%cI "<PREVIOUS_TAG>"
   ```

   and collect with `git log --no-merges --since="<that date>"`. For a repo that does have the
   tag (`rhino` usually), use the tag range; if the tag name differs, ask. Show the user which
   range is used per additional repo as part of the confirmation above (add it to the question
   text), because a date range can include commits that were already shipped in an earlier
   build.

## Phase 2 — Collect commits and filter to the relevant cases

For each core repo, get the commit list between the confirmed tag and HEAD (use `--no-merges`
for the case extraction; merge commits only repeat the cases of the branch they merge):

```
git -C "<ROOT>/<repo>" log --oneline "<PREVIOUS_TAG>..HEAD"
```

For the additional repositories use the range from Phase 1 step 4 (tag range for `rhino`, the
`--since` date of `PREVIOUS_TAG` for the repos without tags), with `REPO_PATH[<repo>]` as the
path.

Extract every case reference (`SVY-\d+`, `SVYX-\d+`, `SERVOY-\d+`) and deduplicate across all
the repos. A commit may carry several cases; keep each. Also keep the non-case commits that
are genuinely meaningful for an "Other Changes" summary.

**Servoy-Copilot is different.** It is a separate product and its history is not tied to a
Servoy release, so a commit in its date range does not mean the case is part of this release.
Only keep a Servoy-Copilot case when its Jira **fix version** is the version of this release
(for example `2026.12`). Cases from the other repos are not filtered this way (see the next
section for the fix version check). Group the Servoy-Copilot cases in the notes under their
`Servoy AI` component.

**Check the fix version for every case.** A case in the commits that does not have the fix
version of this release in Jira is either (a) a fix that landed earlier and only got a follow-up
test or doc commit (do not report it), or (b) a fix made on an older LTS branch and merged
forward, which **is** in this release (report it, and ask the user whether to add the fix
version of this release in Jira). Ask the user about every case in group (b); never guess.
The same check works in reverse: list the cases that **have** this fix version in Jira but no
commit in the repos above, and ask whether their fix lives in a repo that is not part of this
skill (a component package, for example) or still has to be pushed.

**Cases labeled `release_notes`.** Developers mark a case that changed something worth
announcing with the Jira label `release_notes` and a comment that starts with `Release notes
<version>:` (see the `servoy-jira` skill, "Release notes: the `release_notes` label and
comment"). Query them for this release:

```
GET /rest/api/3/search/jql?jql=labels = release_notes AND fixVersion = "<NEW_VERSION major>"&fields=summary,security,components,status,resolution,comment
```

- The commits in the range decide which cases belong to this release. A labeled case with
  **no commit** in `<PREVIOUS_TAG>..HEAD` in any of the repos is **not** part of this release,
  even when the label and the fix version are set (its fix may be in a repo outside this skill,
  or in a later release). Do not add it to `RELEVANT_CASES`. Mention it to the user in one line
  (key and fix version) and move on. The reverse question about cases with the fix version but
  no commit is also only a report, never a reason to include the case.
- A labeled case that **does** have a commit in the range is relevant and runs the same checks
  as the others: the resolution gate and the Phase 2.5 privacy review still apply.
- A labeled case with a commit is exempt from the "irrelevant case" filter below. The label is
  the developer saying it matters. It still needs a real code commit and is dropped when the
  resolution is a non-delivery outcome.
- Read its latest comment that starts with `Release notes`. Keep that text as the case's
  `RELEASE_NOTE_TEXT`. In Phase 4 use it for the prose section or as the Summary instead of the
  raw commit subject, and show it to the user in the Phase 2.5 table (extra column or line
  under the row) so it is reviewed before it is published. If a labeled case has no such
  comment, ask the user for the text rather than inventing it.
- Cases without the label are collected and filtered exactly as before.

**Filter out irrelevant cases and commits right away** — these never reach the review list or
the notes, because they are not user-facing product changes:

- merge commits, pure version bumps ("updated version", "rc2", "bumped the plugin code"),
  and Jenkins/CI/build-file-only changes;
- cases that are purely **internal development, tooling, or release plumbing** — e.g. build
  infrastructure, test-only migrations/speed-ups, `skill`/`opencode`/AI-agent config work,
  repo/URL/port changes, or anything whose only effect is on how Servoy is built or released
  rather than on the product a customer runs.

When in doubt about whether a case is product-relevant, keep it for now — the user reviews the
list in Phase 2.5 and can drop it there. But obvious build/release/internal noise should be
dropped here so the review list stays focused.

**Drop cases that were not actually delivered (resolution gate).** A case whose Jira
**resolution** is a non-delivery outcome — `Won't Do` / `Won't Fix`, `Duplicate`,
`Cannot Reproduce`, `Incomplete`, `Rejected` — must NOT be reported, even if it has a commit in
the range (the commit may just revert diagnostics or back out the change). Only genuinely
delivered cases belong in the notes (`resolution == Fixed`/`Done`, or still open/in-review but
with a real shipping fix on the branch). Fetch the resolution together with security/components
in Phase 2.5 and drop any non-delivery resolution there, reporting the count to the user.

**Require a real code commit in the range.** A case belongs in the notes only if at least one
of its commits in `<PREVIOUS_TAG>..HEAD` touches actual product source. **Drop any case whose
only commits in the range touch nothing but** `docs/**` (triage/spec/review-summary `.md`),
`AGENTS.md`, `.gitignore`, or similar non-product files — the real fix for such a case landed
in an earlier RC and is already documented. Verify per case with:

```
git -C "<ROOT>/<repo>" show --name-only --format="" <sha>
```

Examples seen in practice: `SVY-21299`/`SVY-21483` (only a `docs/reviews/*-review-summary.md`),
`SVY-21529` (only `docs/SVY-21173-*.md`; its code shipped under SVY-21173). All three were
correctly excluded. A case that touches `.java`/`.ts`/`.html`/spec component files (even if
some commits are docs-only) stays. Test-only commits still count as real code.

Keep descriptions concise — the commit subject, cleaned up (drop trailing markers like `[ai]`,
drop the case key from the description column since it has its own column).

The output of this phase is `RELEVANT_CASES`: the deduplicated set of product-relevant case
keys, each with its summary and originating component/repo.

## Phase 2.5 — Case review & privacy gate (MANDATORY — these notes are published publicly)

The release notes are published on the public GitBook, so **no private/customer-confidential
case may end up in them**. Jira carries a per-issue **security level** that decides this, and
it is machine-readable. But the user also wants a chance to flip cases either way (make a
currently-public case private, or clear a private flag that should be public) *before* the
notes are cut — so this phase is a full review of the whole relevant list, not just the
already-restricted ones.

1. **Fetch the security level, summary and components for every case in `RELEVANT_CASES`**
   from Jira (load the `servoy-jira` skill for the base URL + `ATLASSIAN_AUTH_BASIC` auth).
   The security field is `security`; also pull `components` because the Phase 4 table is keyed
   on it:

   ```
   GET /rest/api/3/issue/{KEY}?fields=security,summary,components,status,resolution
   ```

   - `security` is **`null`** → no security level set → currently **PUBLIC** (the normal state
     for a public case).
   - `security` is **non-null** (e.g. `security.name == "Private"`) → currently **RESTRICTED**.

2. **Show the user the WHOLE relevant list** as a single table with **clickable links**, so
   they can open any case and adjust its security level AND its components in Jira as they see
   fit — the user may want some public ones made private and some private ones made public, and
   will usually fix missing/wrong components here too:

   - Link format: `https://servoy-cloud.atlassian.net/browse/{KEY}`
   - Columns: **Key (linked) | Security (Public / Private) | Components | Summary**. Always
     include the Components column — the user reviews it alongside security, and cases often
     have no component set.
   - Tell the user plainly: "Here is the full relevant case list with its current security
     level and components. Go over them and adjust in Jira for any that are wrong. Tell me when
     you're done and I'll re-query."

   **Setting components for the user via the API.** The user may ask you to set the components
   rather than clicking in Jira (the Jira UI sometimes fails to persist a component edit). Set
   it with a `PUT` — valid component names come from `GET /project/SVY/components`:

   ```
   PUT /rest/api/3/issue/{KEY}
   {"fields":{"components":[{"name":"NGClient"}]}}
   ```

   Then re-GET the case to confirm it stuck (API writes persist reliably where the UI edit
   did not). **Servoy component naming rules learned in practice:**
   - **SmartClient is retired** — never assign it. A client-side fix in NG2/TiNG is `NGClient`.
   - A pure **public-API change valid for all client types** (not server-internal) is
     `Runtime`, even if the code lives in a server module.
   - MCP / headless-test / IDE-tooling work is usually `Developer` (or `Developer, Testing`).
   - Servoy AI / Servoy-Copilot work is `Servoy AI` (often together with `Developer`).
   - A fix in the DLTK repos (script editor / type inference) is `DLTK`.
   - The valid SVY component list is: API, Developer, DLTK, Documentation, Extensions,
     Installer, MobileClient, NGClient, NGDesktop, NGMobile, Runtime, Server, Servoy AI,
     SmartClient (retired), Testing, WebClient. A case that is still tagged `SmartClient`
     is fine when the work really is about removing that code; do not change it silently.
     Confirm the exact list with `GET /project/SVY/components`.

3. **Wait for the user**, then **re-query security AND components for every case** (same GET as
   step 1) so the table reflects their edits — do not reuse the first result. If the user said
   they edited in the UI but a re-query shows no change, the UI edit did not save: offer to set
   it via the API (see step 2) and re-query again.

4. **Show the FINAL table** (same four columns, clickable links) reflecting the re-queried
   state, and confirm it with the user before writing anything.

5. **Split by the final security level:**
   - **Public** cases (`security == null`) → included in the release notes.
   - **Restricted** cases (`security != null`) → **excluded** from the public notes.

   Do not name the excluded restricted cases in any public artifact — only report the count to
   the user in chat. When in doubt, leave a case out.

Never write a restricted case into the public notes. The final published set is exactly the
cases that are `security == null` in the re-queried Phase 2.5 table.

## Phase 3 — Dependency updates

Diff the dependency-bearing files between the tag and HEAD and record real version changes or
newly added dependencies (skip pure formatting/whitespace, skip pure project-version bumps):

- `servoy-extensions/com.servoy.extensions/pom.xml`
- All `pom.xml` files in `servoy-eclipse`:

  ```
  git -C "<ROOT>/servoy-eclipse" diff "<PREVIOUS_TAG>..HEAD" -- "*/pom.xml"
  ```

- `servoy-eclipse/launch_targets/com.servoy.eclipse.target.target`

Record each change as **Dependency | From | To**, grouped per repo/file.

## Phase 4 — Write into the GitBook major-release document

Release notes are **not** kept in the servoy-eclipse repo. They live in the separate **GitBook
repository**, one Markdown file per **major release**, at:

```
<GITBOOK_ROOT>/release-notes/<major>.md      e.g. release-notes/2026.09.md
```

Locate `<GITBOOK_ROOT>` — the `gitbook` checkout, usually a sibling of the product repos
(e.g. `C:\Users\jcomp\git\gitbook`). If you cannot find it, ask the user for its path. The
`<major>` is the marketing version the release belongs to (`2026.09`), derived from
`NEW_VERSION` — an RC like `2026.9_RC2` or the `2026.9.0` final both belong to the `2026.09`
document.

**Path gotchas (confirm you have the right file):**
- There can be more than one gitbook checkout (e.g. `gitbook` and `gitbook2`). Prefer the one
  whose `release-notes/<major>.md` is the live/most-recently-edited file, and if unsure ask the
  user which checkout is the publishing one.
- The product release notes are `<GITBOOK_ROOT>/release-notes/<major>.md`. There is also a
  **nested** `release-notes/release-notes/` directory holding `*-servoy-cloud*.md` files —
  those are a different (Servoy Cloud) product and are **not** where these notes go.

**Two cases:**

### A. The major-release file already exists (a later RC of an existing major)

This is the common case: RC1 (or the final) already produced `release-notes/<major>.md` with
the big prose sections (headline features, Security Hardening, Platform & Infrastructure, the
themed lists, and per-RC "All Cases" tables). You are **adding this RC's delta**, not
regenerating the file:

1. **Read the existing file first** and match its structure and heading style exactly.
2. **Generic / thematic improvements** (things worth describing in prose — a dependency bump,
   a signing change, a cross-cutting improvement) go into the relevant existing themed section,
   or a new `## <Theme>` section if none fits. This is where non-case build/tooling notes that
   ARE worth mentioning to customers can go, phrased generically.
3. **The release's cases** go into a new **`## <major> RC<n> — All Cases`** table (for the
   final build use **`## <major> Final — All Cases`**), matching the exact column style already
   in the file (typically **Components | Key | Summary**, every Key and Summary a clickable
   `https://servoy-cloud.atlassian.net/browse/{KEY}` link, Components linked to the
   project+component JQL as in the existing rows).

   **Ordering is newest-first.** Insert the new table **above** the previous one, not appended
   at the bottom — the latest RC/Final sits at the top of the "All Cases" stack. (Confirm by
   reading an existing multi-RC file, e.g. `2026.06.md`, where `RC2` sits above `RC1`.) Within
   a table, order rows by Components then Key, as the existing tables do.
4. **Do not repeat a case** that already appears elsewhere in the document (an earlier RC/Final
   table or a themed list) — check with a grep for each key before adding; a case fixed across
   RCs may already be in a prose section.
5. Only the **public** cases from the final Phase 2.5 table are included.

### B. First RC of a brand-new major (the file does not exist yet)

Create `release-notes/<major>.md`. Match the structure of the most recent existing major file
(read the newest `release-notes/*.md` as a template): a title (`# Servoy <major> — Release
Notes`), a "Changes since the **<previous major>** release." line, the headline/prose sections
for the big features, themed sections where they help, and a first
`## <major> RC1 — All Cases` table. Again, public cases only.

In both cases, use the **Dependency Updates** findings from Phase 3 as prose (a themed section
or bullet), not as a raw table, unless the existing file uses a table for them.

## Phase 5 — Report

Tell the user the GitBook file written (created or appended), which RC table was added, the
counts (public cases published, restricted cases excluded, dependency/prose notes added), and
the confirmed range. **Do not commit or push** — the GitBook repo is the user's to commit. If
the user asks to commit, follow that repo's convention and never push without explicit
approval.

## Notes

- If a repo has no commits in the range, say so rather than omitting it silently.
- If `git` is unavailable or a repo is missing, stop and report which one — the notes would be
  incomplete otherwise.
- The output lives in the **GitBook repo**, one file per major release — never write release
  notes back into the servoy-eclipse repo.
- This skill replaces the old copy-paste `release_notes_prompt.md` that used to live in
  `servoy-eclipse/release_notes/` — it is the single source of truth for release-notes
  generation now.
