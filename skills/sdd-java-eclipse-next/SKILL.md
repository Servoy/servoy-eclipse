---
name: sdd-java-eclipse-next
description: "IN PREPARATION (SVY-21819), do not use for real work: use sdd-java-eclipse. Same SDD pipeline as sdd-java-eclipse for Servoy Java / Eclipse-OSGi repositories, with the new Java test rules in the Test Gen and Test Review phases (unit tests in the plugin's .tests fragment in the package of the class under test; integration tests in the plugin's .integration.tests project in <package of the class>.integration; shared infrastructure in the repo's integration support project; selection by the @Test annotations). Only triggered by a /sdd-next (or /sdd-java-next) command."
---

# SDD — Spec-Driven Development Pipeline (Java / Eclipse-OSGi), next test rules

This skill is **in preparation** (SVY-21819). It is used only through a `/sdd-next` command, in
repos whose test structure already follows the new rules. For real work use `sdd-java-eclipse`.

It is the `sdd-java-eclipse` pipeline with one difference: the **Test Gen** and **Test Review**
phases. Everything else (triage, PM agent, coding, code review, prove-finding, commit, session
title, project context, approval gates) is taken unchanged from `sdd-java-eclipse`, so the two
skills cannot drift apart.

## How to run this skill

1. Resolve the location of the skill `sdd-java-eclipse`: it is the sibling directory
   `../sdd-java-eclipse/` of this `SKILL.md` (the absolute path is in your available-skills
   listing). Read its `SKILL.md` with the `read` tool and follow it **exactly** as the orchestrator,
   from the first step to the last.
2. The phase files are resolved as follows. This overrides the section "Resolving this skill's own
   files" of `sdd-java-eclipse`:

   | Phase file | Read it from |
   |------------|--------------|
   | `phases/test-gen.md` | **this** skill: `sdd-java-eclipse-next/phases/test-gen.md` |
   | `phases/test-review.md` | **this** skill: `sdd-java-eclipse-next/phases/test-review.md` |
   | `phases/triage.md`, `phases/pm-agent.md`, `phases/coding.md`, `phases/code-review.md` | `sdd-java-eclipse/phases/` |

3. The session title starts with `[SDD-next]` instead of `[SDD]`, so a test run of this skill is
   recognisable in the session list.

Everything not named here is exactly as `sdd-java-eclipse/SKILL.md` says.
