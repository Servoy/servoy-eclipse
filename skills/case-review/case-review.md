---
description: Review an issue implemented by someone else — change narrative, regression blast radius, security assessment, and a guided walkthrough with a manual test plan.
---

Load the `case-review` skill (do NOT use the `skill` tool, this skill is hidden from the model: read `<skills-dir>/case-review/SKILL.md` with the `read` tool, where `<skills-dir>` is the entry of `skills` in `~/.config/opencode/opencode.json` that contains `case-review/SKILL.md`; relative paths inside the skill resolve against that file's directory) and run the peer-review pipeline.

User input: $ARGUMENTS

The argument is an issue key, an issue URL, or a diff range, optionally followed by a scope
hint (`branch <name>`, `range <A>..<B>`, or `working tree`).

If no arguments are given, review the changes on the current branch relative to its merge
base with the mainline, and say so explicitly before starting.

This aid never pushes, and the reviewed code stays read-only. Its only writes are, each
behind your explicit confirmation:
- a single condensed review summary (committed at the end) and the deletion of the scratch
  phase reports;
- the Jira issue's assignee, status and worklog;
- a new proof test created by the `prove-finding` skill. It is deleted by default, kept only
  if you choose so, and committed (by default disabled, so CI stays green until the fix
  lands) only after a further separate explicit yes.
