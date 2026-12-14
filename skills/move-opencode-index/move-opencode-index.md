---
description: Move the open-codebase-index index dirs out of the Servoy repos (stops Eclipse from constantly refreshing them) - checks the plugin version, then generates the Windows/Linux/macOS script you run outside OpenChamber.
---

Load the `move-opencode-index` skill (do NOT use the `skill` tool, this skill is hidden from the model: read `<skills-dir>/move-opencode-index/SKILL.md` with the `read` tool, where `<skills-dir>` is the entry of `skills` in `~/.config/opencode/opencode.json` that contains `move-opencode-index/SKILL.md`; relative paths inside the skill resolve against that file's directory) and follow it from Phase 1: check that the installed `open-codebase-index` plugin supports `indexPath` (0.39.0 or newer), ask for the git root folder(s) that contain the Servoy repo. checkouts as siblings (required, no default), do a dry run of the script for this OS, and then give the exact commands to run **outside OpenChamber** with OpenChamber closed.

User input: $ARGUMENTS

The argument may contain one or more git root folders. When it is empty, ask for them.

Never run the script with `-Apply` / `--apply` yourself: the index is in use by this very session.
