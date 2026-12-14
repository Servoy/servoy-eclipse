---
name: servoy-component-release
description: "Use when releasing a Servoy component package: create a git tag and publish a GitHub release with a changelog and the built zip asset. Triggered by 'release', 'publish', 'github release', 'draft release', 'tag', or '/release'."
metadata:
  opencode/autoinvoke: false
---

# Servoy Component Release Pipeline

You are the **orchestrator** for releasing a Servoy component package. This skill tags the repository, builds the release zip, generates a changelog from git commits, and publishes a GitHub release using the GitHub CLI (`gh`).

## Run in the current session — do not delegate

Run every phase of this pipeline **directly in the session that invoked the skill**. Do **not** spawn a subagent or child session to carry out any phase. All confirmations (version, start tag, publish, version bump) and all status output **must appear in the user's current session** so the user sees them inline, without opening a separate session. If you are already running inside a subagent when the skill is invoked, continue there — but never hand a phase off to a *further* child session. Keeping the whole flow in one session is a requirement, not a preference: the user relies on seeing each question and each step as it happens.

## Design Principles

- **Visible-by-default**: The entire pipeline runs in the invoking session. No phase is delegated to a subagent, so every prompt and every status line is visible to the user inline.
- **Draft-first**: The default action creates a *draft* release — nothing is tagged or published until a human explicitly publishes. This is fully reversible.
- **State-aware**: Always detect what already exists at the target tag before acting, and tell the user what will happen.
- **Confirm before irreversible steps**: Never create/push a tag or publish a release without explicit user confirmation.
- **Never overwrite published assets**: A release that is already published is a hard stop.
- **Updatable**: When tooling or conventions change, update the relevant phase section.

## Prerequisites

Before this skill can run, the following must be available:

1. **GitHub CLI (`gh`)** installed and authenticated:
   - Install: use the OS package manager (e.g. `sudo apt install gh`, `brew install gh`) or https://cli.github.com. **Do not attempt to install it silently** — if it is missing, stop and instruct the user.
   - Authenticate: `gh auth login`, or set `GH_TOKEN` / `GITHUB_TOKEN` with `repo` scope.
2. **git** — used for tags and the changelog.

`gh` creates the release, uploads the built zip as an asset, and (on publish) creates the tag. GitHub automatically attaches the two source archives (`.zip` / `.tar.gz`), so the only asset this skill uploads is the built component zip.

---

## Command forms

| Command | Action |
|---------|--------|
| `/release` | Build → changelog → create a **draft** release (title `<Bundle-Name> <version>`). No tag pushed. |
| `/release publish` | Detect state at the target tag → tell the user + confirm → promote an existing draft, OR run a full publish if none exists, OR hard-stop if already published → then offer a version bump. |

The version is **always** read from the 3 version files. It is never passed as an argument. A `-pre` suffix in those files (e.g. `2026.9.1-pre`) is removed before the release (Phase 0b), and added again to the next version after the release (Phase 5).

---

## Phase 0 — Preflight & version confirmation

1. **Verify `gh`**:
   - `gh --version` — if not found, stop and tell the user to install the GitHub CLI.
   - `gh auth status` — if not authenticated, stop and tell the user to run `gh auth login` (or set `GH_TOKEN`/`GITHUB_TOKEN` with `repo` scope).

2. **Detect the repository** from the git remote:
   ```bash
   git remote get-url origin
   ```
   Derive `owner/repo` (e.g. `Servoy/aggridcomponents`).

3. **Read the version from all three files and verify they match:**
   - `package.json` → `.version`
   - `META-INF/MANIFEST.MF` → `Bundle-Version` (dot-separated numbers, e.g. `2026.9.0`, optionally followed by a `-pre` suffix, e.g. `2026.9.1-pre`)
   - `projects/*/package.json` → `.version` (the library package.json)

   If any of the three disagree, **report the mismatch and stop** — do not attempt to reconcile automatically.

   **Pre-release suffix (`-pre`).** Between releases the repo keeps the *next* version with a `-pre` suffix (e.g. `2026.9.1-pre`), so development and nightly builds can be told apart from the official release in the Servoy Package Manager. The same single string is used in all three files (no OSGi-style spelling). Call the value as read `<fileVersion>` and the value with the trailing `-pre` removed `<version>` (`2026.9.1-pre` → `2026.9.1`; a value without `-pre` is already `<version>`). The release is always for `<version>`. The suffix is always exactly `-pre` (a single lowercase token, never `-pre.1`).

4. **Read `Bundle-Name`** from `META-INF/MANIFEST.MF` — used for the release title.
   - **Join OSGi continuation lines.** Manifest headers fold long values onto the next line, which begins with a single leading space. For example `Bundle-Name: Bootstrap ` followed by ` Extra Components` is the single value `Bootstrap Extra Components`. A naive single-line read would yield just `Bootstrap` and produce a wrong title like `Bootstrap  2026.9.1`. When reading `Bundle-Name` (and any header), concatenate each continuation line (strip the one leading space) onto the previous line before using the value. This applies to `Bundle-Version` too, though versions rarely wrap.

5. **Compute** (always from `<version>`, i.e. **without** the `-pre` suffix):
   - Tag: `v<version>` (e.g. `v2026.9.0`)
   - Title: `<Bundle-Name> <version>` (e.g. `Servoy NG-Grids 2026.9.0`)

6. **Ask the user to confirm the version is correct** before continuing. If the files contain `<fileVersion>` with `-pre`, say so explicitly: *"The files say `2026.9.1-pre`; I'll release `2026.9.1` and remove the `-pre` suffix first (see Phase 0b)."*

7. **Confirm the working tree** is clean, on the correct release branch, and pushed to the remote. If there are uncommitted changes, report them and let the user decide.

8. **Capture the release branch (tag target).** Read the current branch and use it as the release target for every `gh release` call:
   ```bash
   git rev-parse --abbrev-ref HEAD
   ```
   Call this `<branch>` (e.g. `2024.3`). This is critical: `gh release create` without `--target` defaults the tag to the repository's **default branch** (usually `master`), NOT the branch you are releasing from. On a maintenance line (e.g. `2024.3`) that silently tags the wrong commit — a `master`-only commit that is not even on the release branch. **Always pass `--target <branch>`** so the tag lands on the branch tip you are actually releasing. Confirm `<branch>` is the intended release branch with the user.

---

## Phase 0b — Remove the `-pre` suffix (only when `<fileVersion>` ends with `-pre`)

Skip this phase entirely when the three files already hold a version without `-pre` (for example a draft was already prepared earlier, or a legacy repo that never used `-pre`).

The release zip and the tag must carry the clean version, and the tag is created on the tip of `<branch>` at publish time, so the clean version must be **committed and pushed** before building/publishing. Otherwise the zip, or the tagged commit, would still say `-pre`.

1. Tell the user what will happen and ask for confirmation: *"I'll change the version from `<fileVersion>` to `<version>` in the 3 files, commit it as `release <version> [skip ci] [ai]` and push it to `<branch>`."* Pushing is required here (the tag will point to this commit); do not push without the confirmation.
2. Replace `<fileVersion>` with `<version>` in all three files:
   - `package.json` → `version`
   - `META-INF/MANIFEST.MF` → `Bundle-Version`
   - `projects/*/package.json` → `version`

   Change only the version value, nothing else, and keep each file's line endings.
3. Re-read the three files and verify they all hold `<version>` now.
4. Commit only those three files (by explicit path, not `git add .`) with the subject `release <version> [skip ci] [ai]`. The `[skip ci]` is important: it stops the nightly workflow (`buildDraftRelease.yml`, which runs on every push to the branch) from republishing a nightly build that carries the clean version, which is exactly the situation the `-pre` suffix exists to prevent.
5. Push the commit to `origin <branch>`.

If the user declines, stop: a release must not be built from a `-pre` version.

---

## Phase 1 — Build the release zip

Each Servoy component repo exposes a script that builds **and** zips the package. **`npm run build` only runs `ng build` and does NOT produce a zip** — do not use it here. The zip-producing script is typically `make_release` (`ng build ... && node scripts/build.js`, where `build.js` writes the zip).

1. **Detect the zip-producing script** from the repo's `package.json` `scripts` — look for the one that runs the zip step (e.g. invokes `scripts/build.js` / writes a `.zip`). In the current component repos this is `make_release`:
   ```bash
   npm run make_release
   ```
   If the repo names it differently, use the detected script. Do NOT fall back to `npm run build`.
2. **Locate the produced zip by globbing `*.zip`** in the build output directory. The zip has a **fixed per-repo name** (e.g. `aggrid.zip`, `bootstrapcomponents.zip`, `bootstrapextracomponents.zip`, `servoyextra.zip`) that is **not derived from the version, the tag, or the Bundle-SymbolicName** — so never guess the name from the version. Glob for the zip instead. If exactly one zip is produced, that is the asset; if several match, ask the user which one.
3. If no zip is produced (after running the correct script), **stop and report** — do not create a release without the asset.

> Skipped when Phase 3 (publish) is promoting an existing draft — that draft already has its asset.

---

## Phase 2 — Changelog table from git commits

The changelog is built from git commits (subject + body) — no Jira lookup. All real-work commits are included (keyed and keyless); only version-maintenance / release-plumbing commits are filtered out.

### Detect the start tag

The changelog covers commits since the previous release tag. The tag history is mixed, so detect the start tag robustly:

1. List all tags: `git tag`.
2. **Normalize** each candidate: strip a leading `v`. **Ignore any tag containing `_`** (underscore tags are noise and must be excluded entirely).
3. Find the immediate predecessor of the new version (`<version>`, without any `-pre` suffix) by decrementing the last numeric segment (e.g. new `2026.9.3` → look for `2026.9.2`), matching either `v<pred>` or the bare `<pred>` form (old tags were sometimes created without the `v` prefix).
4. If the exact predecessor is not found, fall back to the **highest normalized version tag that sorts below the new version** (version-aware numeric-segment sort, underscore tags excluded).

### Confirm the start tag

**Show the detected start tag to the user and ask for confirmation.** If it is wrong, allow the user to enter a different tag or ref (another tag, a commit SHA, or `HEAD~N`).

### Build the table

1. `git log <startTag>..HEAD --pretty=format:%h%x09%s%x09%b` to get, per commit, the short hash, subject, and body (so a richer description can be written — see step 6).
2. **Filter out version-maintenance / release-plumbing commits.** These are noise and must NOT appear in the changelog, whether or not they carry a Jira key. Drop a commit when its subject matches (case-insensitive) any of:
   - `bump version` / `version bump` / a bare version-only subject like `2026.9.1`
   - `release` used in the plumbing sense (e.g. `prepare release`, `release 2026.9.1`, `tag release`) — do NOT drop a commit that merely fixes a bug *for* a release if it describes real work
   - `publish to SPM` / `publish to spm`
   - merge commits (`Merge branch ...`, `Merge remote-tracking ...`)

   When in doubt about whether a commit is real work or plumbing, keep it and let the user remove it during review (step 7).
3. Extract Jira keys matching `SVY-`, `SVYX-`, or `SERVOY-` (e.g. `SVY-20489`, `SVYX-1127`, `SERVOY-293`) from each remaining subject.
4. **Include every remaining commit**, keyed or not:
   - Commits **with** a Jira key come first, in commit order, with the key in the Case cell.
   - Commits **without** a Jira key are appended **after** the keyed ones, with an empty Case cell (`—`).
5. Format as a Markdown table (bootstrapcomponents style):
   ```markdown
   | Case | Description |
   | --- | --- |
   | [SVY&#8209;20489](https://servoy-cloud.atlassian.net/browse/SVY-20489) | Configured basic properties across all core packages and components so they surface correctly in the designer. |
   | [SVYX&#8209;1127](https://servoy-cloud.atlassian.net/browse/SVYX-1127) | Added an `onCellFocusGained` event to NG Grid. It fires when a cell receives focus, letting solutions react to keyboard/mouse navigation. |
   | — | Fixed a rendering glitch where the typeahead dropdown caret was misaligned on the first open. |
   ```
   - The Case cell links to `https://servoy-cloud.atlassian.net/browse/<KEY>`, or is `—` for keyless commits.
   - **Keep the case number on one line.** Use a non-breaking hyphen (`&#8209;`) instead of a plain `-` in the **link text** (e.g. `SVY&#8209;20489`), so GitHub cannot wrap the key across two lines. The URL in the link target keeps the normal `-` (`.../browse/SVY-20489`) — only the displayed text uses `&#8209;`.

### Write a clear, concise description (2–4 sentences)

6. The Description cell is **not** the raw commit subject. Write a short, human-readable summary of **what was done**, in **2–4 sentences**:
   - Use the commit subject AND body for context. Prefer plain, user-facing language (what changed and why it matters), not internal implementation jargon.
   - Strip the leading Jira key from the text (it already appears in the Case cell, so it isn't duplicated).
   - Keep it tight: 2 sentences for a simple fix, up to 4 for something with notable behavior/impact. Never a wall of text.
   - Do not invent details that aren't supported by the commit — if the subject/body is thin, a single clear sentence is fine.

7. **Sanitize each Description cell before writing it.** GitHub renders release notes as Markdown, so raw tokens get turned into unintended links or mentions:
   - `@word` (e.g. `@input`) is rendered as a **@-mention of a GitHub user** — if that account exists, it links to it and the release's auto-generated **Contributors** section lists that account. This is how a phantom "input" contributor appears from a subject like `add serveronly tag to spec properties without @input`.
   - `#123` is rendered as an **issue/PR link**.
   - `<...>` may be interpreted as an HTML tag and disappear.

   **Backtick-wrap each offending token so it renders literally.** A backslash escape (`\@input`) is NOT reliable for @-mentions — GitHub still resolves the mention and lists the phantom contributor. Backtick-wrapping is the only method confirmed to neutralize all three token types:
   - `@word` → `` `@input` `` (backtick-wrap). Do not use `\@` — it does not stop the mention. As a plain-text alternative that avoids inline-code styling, replace the leading `@` with the HTML entity `&#64;` (`&#64;input` renders as `@input` with no mention).
   - `#123` → `` `#123` `` (backtick-wrap).
   - `<Foo>` → `` `<Foo>` `` (backtick-wrap).

   Apply this only to the Description text — never to the Case link. The goal is that no description can trigger a GitHub mention, issue link, or HTML interpretation.

8. Write the table to a notes file (e.g. a temp file) and **present it to the user for review/edit** before it is used.

---

## Phase 3 — Create draft (default `/release`)

This is the default action when no `publish` argument is given.

```bash
gh release create v<version> \
  --draft \
  --target <branch> \
  --title "<Bundle-Name> <version>" \
  --notes-file <changelog-file> \
  <path-to-built.zip>
```

- `--target <branch>` pins the tag to the release branch captured in Phase 0 (e.g. `2024.3`). **Never omit this** — without it GitHub targets the repository's default branch (`master`) and, when the draft is later published, tags the wrong commit. This is the single most common cause of a maintenance release being tagged on `master`.
- `--draft` means **no git tag is created or pushed yet** — the tag is only created when the draft is published. The draft is fully reversible (delete it and nothing was tagged). The `--target` is stored on the draft and applied at publish time.
- The built zip is attached as the asset.
- Output the **draft edit URL** returned by `gh` so the user can review and edit it in the GitHub UI.
- **No version bump** on draft creation — the version is not consumed until the release is actually published.

---

## Phase 3 — Publish (`/release publish`)

Query the state of the release at the target tag, **tell the user exactly what will happen, and get confirmation before acting.**

```bash
gh release view v<version>
```

Determine one of three states:

### Draft exists
**First verify the draft's tag target matches the release branch.** A draft created without `--target` carries `master` as its `targetCommitish`; promoting it then tags the wrong commit. Check it:
```bash
gh release view v<version> --json targetCommitish --jq .targetCommitish
```
If it does not equal `<branch>` (the current release branch from Phase 0), **repoint it before publishing**:
```bash
gh release edit v<version> --target <branch>
```
Then tell the user: *"A draft release for `v<version>` exists at `<url>`, targeting `<branch>`. Publishing will promote it: it creates and pushes the tag `v<version>` at the tip of `<branch>` and makes the release public."* Ask for confirmation, then:
```bash
gh release edit v<version> --draft=false --target <branch>
```
Promoting a draft is when the tag `v<version>` is created on GitHub. No rebuild — the draft already has its notes and asset.

**After publishing, verify the tag landed on the release branch:**
```bash
git fetch origin --tags
git merge-base --is-ancestor $(git rev-list -n1 v<version>) origin/<branch> && echo "tag on <branch>" || echo "WRONG: tag not on <branch>"
```
If the tag is on the wrong commit, the corrective retag is: delete the remote tag (`git push origin :refs/tags/v<version>` — the release reverts to draft), recreate the tag on the branch tip (`git tag v<version> <branch-tip-sha> && git push origin v<version>`), then `gh release edit v<version> --draft=false --target <branch>`. The release notes and zip asset are preserved throughout.

### No release exists
Tell the user: *"No release exists for `v<version>`. I'll run a full publish: build the zip, generate the changelog, then create and push the tag `v<version>` and publish immediately."* Ask for confirmation, then run **Phase 1** and **Phase 2**, and:
```bash
gh release create v<version> \
  --target <branch> \
  --title "<Bundle-Name> <version>" \
  --notes-file <changelog-file> \
  <path-to-built.zip>
```
(No `--draft` — this creates the tag and publishes in one step. `--target <branch>` ensures the tag lands on the release branch, not the default branch.)

### Published (non-draft) release already exists
Tell the user: *"`v<version>` is already published at `<url>`. Published assets are never overwritten."* → **HARD STOP.** Do nothing further.

> Per project git-safety rules: never create/push a tag or publish a release without the explicit confirmation above.

---

## Phase 4 — Verify

- **Draft:** print the draft edit URL. Note that the tag `v<version>` is **NOT** yet created, and remind the user to publish it (via the GitHub UI or `/release publish`).
- **Published:** print the public release URL. Confirm the tag `v<version>` exists (`gh release view v<version>`), that the zip asset uploaded successfully, and that the **tag commit is on the release branch** (`git merge-base --is-ancestor $(git rev-list -n1 v<version>) origin/<branch>`). A tag that is not an ancestor of `<branch>` means it was targeted at the wrong branch — apply the corrective retag from Phase 3 (publish).

---

## Phase 5 — Post-publish version bump

Run this **only after a promote or a full publish** — NOT after creating a draft.

1. Tell the user the current released version (e.g. `2026.9.1`).
2. Propose a bump of the **last numeric segment** (e.g. `2026.9.1` → `2026.9.2`, `2026.9.0` → `2026.9.1`) and **always add the `-pre` suffix** to the proposed value, so development/nightly builds are not mistaken for the official release: `2026.9.1` → `2026.9.2-pre`. (When the user enters a different version, append `-pre` to it as well unless it already ends with `-pre`.)
3. Ask whether to update the version in the 3 files. Let the user accept the proposal or enter a different version.
4. If the user chooses a new version, update all three files to the new `<newVersion>-pre` string, the same spelling in all three:
   - `package.json` → `version`
   - `META-INF/MANIFEST.MF` → `Bundle-Version`
   - `projects/*/package.json` → `version`
5. Commit the change with subject: `bump version to <newVersion>-pre [ai]`. **Do not push** — leave the commit for the user to review.
6. If the user declines, skip without changes. (The files then keep the released version without `-pre`, and the next nightly build is indistinguishable from the release, so mention this to the user.)

---

## Versioning & Future Updates

This skill is designed to be updated as tooling and conventions evolve:

- **`gh` changes**: update the Phase 3 commands if the GitHub CLI release syntax changes.
- **Tag prefix**: tags are always `v<version>`. Change Phase 0 / Phase 2 detection if this convention changes.
- **Version files**: if a new version-bearing file is added to component repos, add it to Phase 0 detection, Phase 0b (suffix removal) and Phase 5 bump.
- **Pre-release suffix**: the `-pre` suffix is removed in Phase 0b and added back in Phase 5. If the suffix spelling ever changes, update both phases and Phase 0 step 3.
- **Changelog format**: the table format mirrors the Servoy component release notes. Update Phase 2 if the release-notes style changes.
