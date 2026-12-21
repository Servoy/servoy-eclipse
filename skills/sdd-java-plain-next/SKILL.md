---
name: sdd-java-plain-next
description: "SDD pipeline for plain-Java repositories (standard Maven, or Gradle as in rhino) whose Java tests follow the current Java test rules (today: servoy_jasperreports, servoy-extensions, rhino, servoy-mobile, AIPlugin, servoy_sqwad). Same pipeline as sdd-java-plain, with the new test rules in the Test Gen and Test Review phases (test in the package of the class under test; selection by the Jupiter test annotations, not by the class name; reflection only as the last resort, with a closed list of production changes for testability; no structural or brittle tests; the build report checked for every new test class). Triggered by the /sdd command of a repo that names this skill; repos whose tests are not converted yet use sdd-java-plain."
metadata:
  opencode/autoinvoke: false
---

# SDD — Spec-Driven Development Pipeline (plain Java / Maven), current Java test rules

This skill is used by the plain-Java / standard-Maven repos whose Java tests have been converted to the
current Java test rules (the rules of the Test Gen and Test Review phases below): their `/sdd` command
names this skill (today: servoy_jasperreports, servoy-extensions, rhino, servoy-mobile, AIPlugin, servoy_sqwad). The other plain-Java repos keep using
`sdd-java-plain` until their tests are converted, one repo at a time.

It is the `sdd-java-plain` pipeline with one difference: the **Test Gen** and **Test Review** phases.
Everything else (triage, PM agent, coding, code review, prove-finding, commit, session title, project
context, approval gates) is taken unchanged from `sdd-java-plain`, so the two skills cannot drift apart.

## How to run this skill

1. Resolve the location of the skill `sdd-java-plain`: it is the sibling directory `../sdd-java-plain/`
   of this `SKILL.md` (the directory of this `SKILL.md`, which you read to start this skill). Read its
   `SKILL.md` with the `read` tool and follow it **exactly** as the orchestrator, from the first step to
   the last.
2. The phase files are resolved as follows. This overrides the section "Resolving this skill's own
   files" of `sdd-java-plain`:

   | Phase file | Read it from |
   |------------|--------------|
   | `phases/test-gen.md` | **this** skill: `sdd-java-plain-next/phases/test-gen.md` |
   | `phases/test-review.md` | **this** skill: `sdd-java-plain-next/phases/test-review.md` |
   | `phases/triage.md`, `phases/pm-agent.md`, `phases/coding.md`, `phases/code-review.md` | `sdd-java-plain/phases/` |

Everything not named here is exactly as `sdd-java-plain/SKILL.md` says.
