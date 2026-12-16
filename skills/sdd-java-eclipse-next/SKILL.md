---
name: sdd-java-eclipse-next
description: "SDD pipeline for Servoy Java / Eclipse-OSGi repositories whose Java tests follow the current Java test rules (today: servoy-eclipse, servoy-client, Servoy-Copilot, server). Same pipeline as sdd-java-eclipse, with the new test rules in the Test Gen and Test Review phases (unit tests in the plugin's .tests fragment in the package of the class under test; integration tests in the plugin's .integration.tests project in <package of the class>.integration; shared infrastructure in the repo's integration support project; selection by the @Test annotations). Triggered by the /sdd command of a repo that names this skill; repos whose tests are not converted yet use sdd-java-eclipse."
metadata:
  opencode/autoinvoke: false
---

# SDD — Spec-Driven Development Pipeline (Java / Eclipse-OSGi), current Java test rules

This skill is used by the repos whose Java tests have been converted to the current Java test rules
(the rules of the Test Gen and Test Review phases below):
their `/sdd` command names this skill (today: servoy-eclipse, servoy-client, Servoy-Copilot, whose command is `/sdd-java`, and server). The other Java / Eclipse-OSGi repos
keep using `sdd-java-eclipse` until their tests are converted, one repo at a time.

It is the `sdd-java-eclipse` pipeline with one difference: the **Test Gen** and **Test Review**
phases. Everything else (triage, PM agent, coding, code review, prove-finding, commit, session
title, project context, approval gates) is taken unchanged from `sdd-java-eclipse`, so the two
skills cannot drift apart.

## How to run this skill

1. Resolve the location of the skill `sdd-java-eclipse`: it is the sibling directory
   `../sdd-java-eclipse/` of this `SKILL.md` (the directory of this `SKILL.md`, which you read to start this skill). Read its `SKILL.md` with the `read` tool and follow it **exactly** as the orchestrator,
   from the first step to the last.
2. The phase files are resolved as follows. This overrides the section "Resolving this skill's own
   files" of `sdd-java-eclipse`:

   | Phase file | Read it from |
   |------------|--------------|
   | `phases/test-gen.md` | **this** skill: `sdd-java-eclipse-next/phases/test-gen.md` |
   | `phases/test-review.md` | **this** skill: `sdd-java-eclipse-next/phases/test-review.md` |
   | `phases/triage.md`, `phases/pm-agent.md`, `phases/coding.md`, `phases/code-review.md` | `sdd-java-eclipse/phases/` |

Everything not named here is exactly as `sdd-java-eclipse/SKILL.md` says.
