---
description: Run the Servoy component package migration pipeline — upgrades Angular, tests, lint, standalone, signals.
---

Load the `servoy-component-migration` skill (do NOT use the `skill` tool, this skill is hidden from the model: read `<skills-dir>/servoy-component-migration/SKILL.md` with the `read` tool, where `<skills-dir>` is the entry of `skills` in `~/.config/opencode/opencode.json` that contains `servoy-component-migration/SKILL.md`; relative paths inside the skill resolve against that file's directory) and execute the full migration pipeline for this component package.

User input: $ARGUMENTS

If no arguments are given, run the status detection phase first and present a summary of what needs to be done. If the user provides a specific phase name (e.g. "angular", "eslint", "vitest", "standalone", "signals"), run only that phase.
