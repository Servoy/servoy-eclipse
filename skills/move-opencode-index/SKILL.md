---
name: move-opencode-index
description: "Use when the open-codebase-index plugin keeps writing its index/heartbeat files under <repo>/.opencode/index and Eclipse (native hooks/refresh) keeps refreshing the Servoy repos because of it. Checks that the installed open-codebase-index plugin supports the `indexPath` setting (0.39.0+), then helps the user move every repo's .opencode/index into ~/.local/share/open-codebase-index with a generated per-OS script (Windows PowerShell or Linux/macOS bash) that the user runs OUTSIDE OpenChamber, and writes a git-excluded .opencode/codebase-index.json per repo. Triggered by 'move opencode index', 'move the index dirs', 'index keeps refreshing eclipse', 'indexPath', or '/move-opencode-index'."
metadata:
  opencode/autoinvoke: false
---

# Move the open-codebase-index index out of the git checkouts

The semantic-search plugin (`open-codebase-index`) stores its index in `<repo>/.opencode/index/` and rewrites a heartbeat file in there every few seconds while OpenChamber/opencode is open. With native hooks/refresh enabled, Eclipse sees those writes and refreshes the workspace over and over. The fix is to point each repo at an index folder **outside** the checkouts, using the plugin's `indexPath` setting.

## What the scripts do

`scripts/move-opencode-index.ps1` (Windows) and `scripts/move-opencode-index.sh` (Linux/macOS) do the same thing, for each known repo under the user's git roots:

1. Move the existing `.opencode/index/` to `~/.local/share/open-codebase-index/<key>/` (`<key>` is derived from the git root path plus the repo path, so every checkout, also several branches of one repo, gets its own index and parallel checkouts never share one).
2. Write `.opencode/codebase-index.json` with `"indexPath": "~/.local/share/open-codebase-index/<key>"` (merged into an existing file).
3. Add `**/.opencode/codebase-index.json` to the repo's `.git/info/exclude`, so the machine-specific path is never committed.

Repos handled: `aggridcomponents`, `servoy-client`, `Servoy-Copilot`, `servoy-extra-components`, `servoy-mobile`, `bootstrapcomponents`, `bootstrapextracomponents`, `rhino`, `server`, `servoy-extensions`, `servoy_test`, `servoy-eclipse`, and the three `servoy-eclipse/com.servoy.eclipse.{designer.rfb,designer.wpm,ngclient.ui}/node` folders. A repo that is not checked out is skipped. A repo without `.opencode` or without an index still gets the config.

Safety: the scripts are a **dry run by default** (`-Apply` / `--apply` executes), refuse to touch an index whose lease heartbeat is fresh or whose database is locked, never overwrite a non-empty target, and are safe to rerun.

## Phase 1: check the plugin version (do this first)

`indexPath` exists from `open-codebase-index` **0.39.0**. An older plugin silently ignores it and keeps writing into the repo.

1. Find the installed version: look for `package.json` under `~/.cache/opencode/npm/open-codebase-index@*/**/node_modules/open-codebase-index/` (Windows: `%USERPROFILE%\.cache\opencode\npm\...`) and read its `version`. If several are found, use the newest. (Fallback if the folder does not exist: ask the user what the OpenChamber plugin settings show.)
2. Read `plugins` in `~/.config/opencode/opencode.json` and report how the plugin is referenced (bare `open-codebase-index` = whatever version is cached; `open-codebase-index@x.y.z` = pinned).
3. If the version is **below 0.39.0**, stop and tell the user to update the plugin first, then restart OpenChamber and rerun this command. Ways to update: the plugin update action in OpenChamber's settings, or change the entry to a pinned newer version (`open-codebase-index@<latest>`), or delete the cached `open-codebase-index@latest` folder so the next start fetches the latest. Do not continue until the version is >= 0.39.0.
4. If the version is >= 0.39.0, continue.

## Phase 2: collect the inputs

1. Detect the OS (Windows, Linux or macOS) and pick the matching script.
2. Ask the user for the **git roots**: the folders that directly contain their Servoy checkouts (for example `D:\git` or `~/git`). At least one is required, there is no default. Several roots are fine (for example one per branch). Verify every root exists, and list which of the known repos were found in each.
3. The skill directory is `skills/move-opencode-index/` inside the Servoy Eclipse checkout registered under `skills.paths` in `~/.config/opencode/opencode.json`. Use the absolute path of the script from there.

## Phase 3: dry run, then hand over to the user

1. Run the script **without** `-Apply` / `--apply` (it only prints) and show the user the result: which indexes would be moved, which configs written, and any `skipped: ... in use` warnings.
   - Windows: `powershell -NoProfile -ExecutionPolicy Bypass -File "<skill-dir>\scripts\move-opencode-index.ps1" -GitRoots "<root1>","<root2>"`
   - Linux/macOS: `bash "<skill-dir>/scripts/move-opencode-index.sh" --git-root "<root1>" --git-root "<root2>"`
   - The dry run reports `skipped: ... in use` for the repo of the current session, because this very session holds its index. That is expected.
2. **Do not run the real move yourself.** OpenChamber (the opencode server) holds the index open and keeps writing to it, so it must be closed first. Give the user these steps, with the exact commands filled in:
   1. Close OpenChamber completely (also check the tray/background process and any `opencode` processes).
   2. Open a terminal **outside OpenChamber** and run the same command as above with `-Apply` (PowerShell) or `--apply` (bash).
   3. If a repo is reported as in use, close whatever still uses it and rerun. The script can be rerun safely.
   4. Start OpenChamber again.
3. Optional flags: `-IndexRoot` / `--index-root <dir>` to choose another location (the config then gets absolute paths), `-AbsolutePaths` / `--absolute-paths` to write absolute paths instead of the `~/` form (use it if `~` does not resolve on that machine).

## Phase 4: verify (after the user restarted)

1. Call `index_status` and check that `Location` is under `~/.local/share/open-codebase-index/`.
2. Check that no `.opencode/index` folder was recreated in the repo and that a fresh `background-worker.*.lease/heartbeat.*.json` appears in the new location.
3. If the old location is used again: the plugin is older than 0.39.0 (Phase 1), the config is in the wrong `.opencode` folder (it must be the one of the project OpenChamber was opened in), or the JSON is invalid.
4. The first run after the move may re-index if the plugin reports the moved index as incompatible; `/index` with `force` rebuilds it (this costs embeddings).

Notes for the user: the move is per checkout and local only (nothing is committed). New checkouts and new branch clones need the command again. Moved indexes are not deleted by `git clean`, so remove stale folders under `~/.local/share/open-codebase-index/` yourself when a checkout is deleted.
