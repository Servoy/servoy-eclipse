---
description: Generate Servoy product release notes across the five-repo checkout between two tags — Bug Fixes / Other Changes / Dependency Updates tables and a case list.
---

Load the `release-notes` skill (do NOT use the `skill` tool, this skill is hidden from the model: read `<skills-dir>/release-notes/SKILL.md` with the `read` tool, where `<skills-dir>` is the entry of `skills` in `~/.config/opencode/opencode.json` that contains `release-notes/SKILL.md`; relative paths inside the skill resolve against that file's directory) and run the release-notes pipeline.

User input: $ARGUMENTS

The argument may name the previous tag and/or the new version (e.g. "2025.3.7", or
"from 2025.3.6 to 2025.3.7"), or be empty.

Auto-infer the previous tag (latest release tag) and the new version (next bump) when not
given, but ALWAYS confirm the final range with the user via the question tool before
collecting anything — a wrong tag silently produces wrong notes.

This skill writes `release_notes/RELEASE_NOTES_<version>.md`. It does not commit or push
unless you explicitly ask.
