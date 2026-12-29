# AGENTS.md - Servoy Developer Eclipse IDE

## Session Startup — Skills Check

At the start of each session, quickly verify that the repo's global skills are installed:

1. Read `~/.config/opencode/opencode.jsonc` (or `opencode.json`) and check if `skills.paths` contains this repo's `skills/` directory.
2. If not registered, tell the user: "This repo has global skills that aren't installed yet. Run `/install-skills` to make them available in all projects."
3. If registered, list the `skills/*/` directories in this repo and compare against `~/.config/opencode/commands/`. For each command file (`.md` files that are NOT `SKILL.md`), check both presence and contents: it is **missing** if no file with that name exists in the global commands dir, or **out of sync** if a file exists but its contents differ from the source. If any command is missing or out of sync, tell the user: "Skill commands are missing or out of date in skills/. Run `/install-skills` to update."

4. Verify the SDD pipeline can launch its worker subagents: check that the global config (`~/.config/opencode/opencode.json`) allows the `build` agent to launch the built-in `general` subagent — i.e. `agents.build.permissions` contains a rule with `action: "subagent"`, `resource: "general"` (or `"*"`), and `effect: "allow"`. The SDD phases dispatch with `subagent(agent='general', ...)` and this permission is not granted by default. If it is missing, tell the user: "The SDD pipeline needs permission to launch the `general` subagent. Run `/install-skills` to add it."

5. Verify the semantic codebase-search plugin is registered: check that the global config's `plugins` array contains an entry equal to `open-codebase-index` or starting with `open-codebase-index@`. This external package supplies the `codebase_context`/`codebase_search`/`implementation_lookup`/`call_graph`/`find_similar` tools that the `codebase-search` skill uses. If it is missing, tell the user: "The semantic codebase-search plugin (`open-codebase-index`) isn't registered. Run `/install-skills` to add it."

This check should be fast — just a directory listing and a file read. Do not block on it.

## Project Overview

This is the **Servoy Developer IDE** source code — a large Eclipse RCP application built as a multi-module Maven/Tycho project. It consists of ~40+ OSGi plugin bundles covering the IDE core, form designers (with Angular frontends), NG client, exporters, AI assistant integration, and platform-specific runtime bundles.

- **Version:** 2026.6.0-SNAPSHOT
- **Java version:** 21
- **Build system:** Maven 3.9.0+ with Eclipse Tycho 4.0.12
- **License:** AGPL v3 (compatible with all open source licenses except GPL)
- **Base platform:** Eclipse 2025-12

## Tool Usage Policy (MCP Servers)

This project has Eclipse MCP servers configured in `opencode.json`. **Always prefer the MCP server tools over built-in tools** for the operations below.

### ⚠️ Everything runs through Code Mode — READ THIS FIRST

The Eclipse MCP servers (`eclipse-coder`, `eclipse-ide`, `eclipse-git`, `eclipse-pde`, `eclipse-runner`, `eclipse-context`) and the other MCP tools (`memory`, `time`, the graph/search tools) are exposed **only through Code Mode**. There is **no direct top-level tool** for any of them.

- To call any Eclipse/MCP tool you MUST write JavaScript inside the **`execute`** tool and call the tool by its exact catalog `path`, using bracket notation:
  - `await tools["eclipse-coder"].replaceString({ ... })`
  - `await tools["eclipse-ide"].getCompilationErrors({ ... })`
  - `await tools["eclipse-git"].gitStatus({ ... })`
- **NEVER** call these as if they were plain tools (e.g. `eclipse-coder_replaceString`, `eclipse-ide_getCompilationErrors`, or `tools.eclipse_ide.getCompilationErrors`). Those names do **not** exist in Code Mode; the call fails with *"No tool named ... is currently available."* When that happens, **do not fall back to the built-in `edit`/`write`** — fix the call by wrapping it in `execute` with the bracket form instead.
- The Code Mode catalog is **partial**. If a tool is not shown, find it with `search(...)` **inside** an `execute` script (it is synchronous — call it without `await`), then call it by the returned `path`. Do not guess tool names.
- To run a single method, still write a one-line `execute` script that `await`s it and returns the result. There is no shortcut that bypasses `execute`.
- Throughout the rest of this document, whenever a tool is written as `eclipse-coder_replaceString` or `eclipse-ide_getCompilationErrors`, read it as shorthand for `tools["eclipse-coder"].replaceString(...)` / `tools["eclipse-ide"].getCompilationErrors(...)` called via `execute`.

**The only tools called directly (not through Code Mode):** the built-in `read`, `grep`, `glob`, and `shell`. Use them only for the narrow cases noted below (reading non-workspace files, full Maven builds, etc.). Everything else goes through `execute`.

### This tool list is your index

Under Code Mode the MCP tools are **not** loaded into context up front — the catalog is partial and their names and parameter schemas are hidden until you `search` for them. The lists below are therefore your always-available index of which tools exist and when to use each. Trust these names directly; you only need a `search(...)` inside `execute` to look up a tool's exact **parameter signature** at call time, not to discover that a tool exists. (This list is maintained by hand, so if a call reports an unknown tool, `search` the server's namespace to get the current name.)

### File Operations — MANDATORY

**Every file inside an Eclipse workspace project MUST be edited through the `eclipse-coder` tools**, never the built-in `edit`/`write` tools. The built-in tools write straight to disk behind Eclipse's back, so the open editor, the JDT model, incremental compilation, and local-history undo all drift out of sync. This is a hard rule, not a preference.

- Single targeted replacement → `tools["eclipse-coder"].replaceString`
- Multi-hunk change → `tools["eclipse-coder"].applyPatch` (or `replaceFileContent` for a full rewrite)
- Insert / delete lines → `tools["eclipse-coder"].insertIntoFile`, `tools["eclipse-coder"].deleteLinesInFile`
- New file → `tools["eclipse-coder"].createFile`
- Delete / rename → `tools["eclipse-coder"].deleteFile`, `tools["eclipse-coder"].renameFile`

The built-in `edit`/`write` are acceptable **only** for files that are NOT inside any Eclipse project — repo-root docs (`AGENTS.md`, `README.md`), CI YAML, `opencode.json`, shell scripts, and the like. **When in doubt** — if the file lives under a `com.servoy.*/`, `j2db*/`, `servoy_*/`, or any other plugin/`*.tests` project — **use `eclipse-coder`.**

- **Reading Java source:** use `tools["eclipse-ide"]` — `readProjectResource`, `getSource`, `getFilteredSource`, `getMethodSource`, `getClassOutline`, `readImageResource` (images), `getMarkdownOutline`/`getMarkdownSection` (large `.md` files).
- **Searching code:** use `tools["eclipse-ide"]` — `fileSearch`, `fileSearchRegExp`, `findFiles`, `findReferences`. Use the built-in `grep`/`glob` only for non-code files (Dockerfiles, shell scripts, configs) or when the Eclipse search returns nothing.
- **Understanding relationships:** `tools["eclipse-ide"].getTypeHierarchy`, `getMethodCallHierarchy`, `getJavaDoc`, `explainTypeResolution`, `getImportSuggestions`, `getProjectDependencies`, `getProjectLayout`, `getProjectProperties`.
- **Code-quality analysis:** `tools["eclipse-ide"].findDeadCode` (methods with zero workspace references, excluding entry points — heuristic *candidates to review*, not proof: reflection, DI, serialization and non-Java callers can still use a "dead" method) and `tools["eclipse-ide"].getMethodMetrics` (fan-in / fan-out connectivity, for finding hubs and refactor candidates). Both read live from JDT, so they replace the old `codebase-memory` graph's dead-code and fan-out queries with always-current results.
- **Editor / project state:** `tools["eclipse-ide"].getCurrentlyOpenedFile`, `getEditorSelection`, `openFile` (open a file in the editor at a line/column, e.g. to show the user a location), `listProjects`, `openProject`, `closeProject`, `deleteProject` (destructive: ask first; `deleteContents` removes files from disk), `getWorkspaceOverview`.
- **Edit safety parameters (`eclipse-coder`):** `replaceString`, `applyPatch`, `applyTextEdits`, `insertIntoFile`, `deleteLinesInFile`, `replaceFileContent` and `normalizeLineDelimiters` accept `preview` (show the result without writing it) and `expectedModificationStamp` (the edit is rejected if the file changed since you read it, so it will not overwrite a concurrent edit by the user or another tool). `applyPatch` also accepts `showDialog`. Use `preview` for risky multi-hunk edits and `expectedModificationStamp` when the user may be editing the same file.
- **Targeting a `replaceString` match:** when `oldString` occurs more than once, narrow it with `startLine`/`endLine` or pick a match with `occurrence`/`occurrenceIndex` instead of padding `oldString` with context.
- **Rename details:** `refactorRenameJavaElement` locates the element by `filePath` + `line` + `column` (and optional `elementName`), and has `updateReferences`, `updateTextualOccurrences` and `updateGettersAndSetters`. `refactorChangeMethodSignature` can also rename the method (`newMethodName`), change `visibility`, add or remove exceptions, and keep the old method as a delegate (`keepOriginalAsDelegate`).
- **More `eclipse-coder` edit ops:** `applyTextEdits` (batched edits), `moveResource`, `createDirectories`, `refactorChangeMethodSignature`, `refactorExtractTypeToNewFile`, `refactorRenameJavaElement` (fields/methods/vars), `organizeImportsInPackage`, `undoEdit`, and `normalizeLineDelimiters`/`getLineDelimiterPreference` for line-ending issues.

### Long-running operations (all Eclipse servers)

Builds, tests, launches, refactors and other slow calls run asynchronously. Every Eclipse server exposes `listOperations`, `getOperationStatus`, and `cancelOperation`. When a tool returns an `operationId` instead of a final result, poll `tools["<server>"].getOperationStatus({ operationId })` (via `execute`) until it finishes, or `cancelOperation` to abort. Do not assume a call is done just because `execute` returned.

### Navigation & Discovery Tools

For quick codebase orientation and type/method lookup, use the JDT-powered search tools (all via `execute`):

- **`tools["eclipse-ide"].searchTypes`** — Fuzzy type search via JDT SearchEngine. Supports wildcards (`*Payment*`), CamelCase (`PS` → `PaymentService`), prefix, and package-qualified patterns. Equivalent to Eclipse's Open Type (Ctrl+Shift+T). Use this instead of grep/glob when looking for a class by partial name.
- **`tools["eclipse-ide"].searchMethods`** — Method name search with the same pattern support, plus optional declaring type filter. Use when you need to find where a method is defined without knowing the full class name.
- **`tools["eclipse-ide"].getPackageSummary`** — Returns each type's name, kind, Javadoc first sentence, method/field counts, and interfaces for a package — a table-of-contents in one call. Use to quickly understand what a package contains.
- **`tools["eclipse-ide"].getWorkspaceOverview`** — High-level architectural map of projects → packages → type names for immediate orientation. Use as the first step when exploring an unfamiliar part of the codebase.

### Build, problems and logs (`eclipse-ide`)

- **Build:** `buildWorkspace` (`buildKind`, optional `refreshBeforeBuild`) builds the workspace and reports problems; `cleanProjects` cleans and rebuilds the named projects. Use these instead of a Maven run when you only need the Eclipse (JDT) build.
- **Only the new problems:** call `markProblems` before your change, then `getCompilationErrors` with `sinceMark: true` to see just the problems introduced since the mark (the workspace has many pre-existing ones).
- **Eclipse error log:** `getErrorLogStatus` (is anything logged), `markErrorLog` then `getErrorLog` with `sinceMark: true` (entries since the mark; `severity`, `includeStack` filter), `clearErrorLog`. Mark before launching or testing, then read the log to catch exceptions the Developer logged.
- **Console:** `getConsoleOutput` (`consoleName`, `maxLines`, `includeAllConsoles`) reads Eclipse console output of launched applications and Maven builds.
- **Export:** `exportJar` (`projectNames`, `outputPath`) exports projects to a jar.

### After Every Code Change
1. **Always call `tools["eclipse-ide"].getCompilationErrors`** after modifying code to check for compilation errors. Pair it with an earlier `markProblems` and `sinceMark: true` to isolate your own errors.
2. If errors are found and have quick fixes available, **use `tools["eclipse-ide"].executeQuickFix`** to resolve them automatically.
3. **Use `tools["eclipse-coder"].organizeImports`** to fix import issues after edits.
4. **Spotbugs:** Spotbugs errors of the **two highest severity levels** are treated as blocking errors. Always try to fix these in any new or modified code to keep the codebase robust and clean.

### Git Operations

> **ALWAYS ASK PERMISSION BEFORE EVERY COMMIT. EVERY COMMIT, EVEN IN THE SAME SESSION.**
>
> Permission is **per commit, and never implied**. It does not carry over:
> - An earlier "commit and push" authorises **that one commit only** — not the next one.
> - Approval to *change code* (answering a design question, picking an option, saying "fix it")
>   is **not** approval to commit it.
> - Ask for **commit** and **push** separately. Never push on the strength of a "yes" to committing.
> - Before each commit: show the staged file list and the proposed message, then wait.
> - Pushing to a shared branch (`master`, `release`, `lts_2026`, …) always needs its own explicit yes.
> - Never force-push or rewrite pushed history without the user confirming, in that moment, that it is safe.

- **Use `tools["eclipse-git"]`** instead of command-line git. Available: `gitStatus`, `gitDiff`, `gitAdd`, `gitRemove` (stage a deletion), `gitCommit`, `gitLog`, `gitShow`, `gitReadFile` (read a file at a revision), `gitBranch`, `gitCreateBranch`, `gitCheckout`, `gitDeleteBranch`, `gitMerge`, `gitRebase`, `gitCherryPick`, `gitRevert`, `gitReset`, `gitResetToRevision`, `gitDiscardChanges`, `gitStagePatch`, `gitStash`/`gitStashList`/`gitStashPop`, `gitTag`/`gitTagList`/`gitDeleteTag`, `gitFetch`, `gitPull`, `gitPush`, `gitRemoteList`.
- **After every `gitCommit`**, display the full commit message (subject line + body) in a formatted block so the user can verify the naming and content before moving on.
- **Never push directly.** You may create commits (once approved), but never run `git push` until the user has explicitly reviewed and approved the commit(s). Always wait for user confirmation before pushing.
- **Prefer new commits over `--amend`.** Only amend your own unpushed commits when explicitly asked. If in doubt, make a new commit — it's always safe.
- **Never create a new branch unless explicitly told to.** Default to committing and pushing on whatever branch is currently checked out (e.g. `master`). Only run `gitCreateBranch`/`gitCheckout` to a new branch when the user explicitly asks for one.

### Running and Debugging
- **Use `tools["eclipse-runner"]`** for launching, debugging, and testing Java applications: `runJavaApplication`, `debugJavaApplication`, `launchConfiguration`, `listLaunchConfigurations`, `listActiveLaunches`, `stopApplication`.
- **Debugger control:** `toggleBreakpoint`, `setConditionalBreakpoint`, `listBreakpoints`, `removeAllBreakpoints`, `resumeDebug`, `stepInto`, `stepOver`, `stepReturn`, `getStackTrace`, `evaluateExpression`, `hotCodeReplace`.
- **Use `tools["eclipse-pde"]`** for PDE-specific operations: `runJUnitPluginTests`, `getActiveTarget`, `setActiveTarget`, `reloadTarget`, `reloadWorkspaceBundle`, `restartMcpServers`.

### Testing
- **Use `tools["eclipse-ide"].runJUnitTests`** for plain JUnit tests (pass the class/method to scope the run); use `tools["eclipse-ide"].findTestClasses` to discover test classes first.
- **Past test runs:** `tools["eclipse-ide"].listTestRuns` lists the runs of the session and `getTestRunResults` (`runId` or `file`, optional `showInJUnitView`) returns the results of one, so you can re-read failures without re-running.
- **TestNG:** `findTestNGTests` and `runTestNGTests` (`suiteFile`, `groups`, `excludeGroups`, `rerunFailed`, `withCoverage`) exist but this repo uses JUnit 6 only.
- **Coverage while writing tests:** add `withCoverage: "true"` to `runJUnitTests` / `runJUnitPluginTests`. The result's `coverage.report` lists per source file the uncovered and partly covered lines (EclEmma, current workspace source) in seconds; use it to find untested branches and to check that a test reaches the path it claims. It covers only the classes you ran, so its "Overall" figure is not the module coverage: that comes from the Maven JaCoCo run (see "Maven/Tycho wiring").
- **Use `tools["eclipse-pde"].runJUnitPluginTests`** for plugin integration tests (PDE harness).
- Test projects (see "Test types, naming convention & how to Run Tests"): unit-test fragments `com.servoy.eclipse.{core,debug,model,model.exporter.mobile,ui,ui.tweaks,designer,designer.rfb,designer.wpm,ngclient,ngclient.ui,cypress,jsunit}.tests` and `j2db_documentation.tests`; integration projects `com.servoy.eclipse.{core,model,ui,designer,cypress,ngclient.ui,exporter.ngdesktop,exporter.mobile,exporter.war}.integration.tests`
- **JUnit engine version matters — pass the right `junitVersion`.** The launcher's auto-detect can pick the wrong engine and fail with `Cannot find 'org.junit.platform.commons.annotation.Testable' or report no tests found etc. on project build path.` If that happens, re-run with the explicit `junitVersion` for that project. Per test fragment (from each one's `META-INF/MANIFEST.MF` `org.junit.jupiter.api` import range):
  - all test projects in this repo use → **JUnit 6** (`junitVersion: "6"`, Jupiter `[6.0.0,7.0.0)`)
  - `j2db_test` from another repo and others might still use plain-JUnit-4 → **JUnit 4** (`junitVersion: "4"`)
  - when in doubt, read the test fragment's MANIFEST `org.junit.jupiter.api;version="[X.0.0,...)"` range — `X` is the engine version.
  - when you can choose (new projects for example), use the newer one (junit 6)

### Refactoring
- **Use `tools["eclipse-coder"].refactorRenameJavaType`** to rename classes, interfaces, enums, or records — this updates all references across the workspace.
- **Use `tools["eclipse-coder"].refactorRenamePackage`** to rename packages — updates all package declarations and references.
- **Use `tools["eclipse-coder"].refactorMoveJavaType`** to move types between packages.
- **Use `tools["eclipse-coder"].refactorRenameJavaElement`** to rename methods, fields, and local variables — this updates all references. If you must do it by hand, run `tools["eclipse-ide"].findReferences` first to find every usage, then apply the rename consistently. Prefer Eclipse refactor tools over manual find-and-replace.
- **Use `tools["eclipse-coder"].refactorChangeMethodSignature`** to change a method's parameters/return type, and `refactorExtractTypeToNewFile` to pull a type into its own file.

### Other Tools
- **Formatting:** `tools["eclipse-coder"].formatFile` (a specific file) or `tools["eclipse-ide"].formatCode` after editing. `tools["eclipse-ide"].searchAndReplace` does a workspace-wide find/replace when a single-file edit is not enough.
- **File history / undo:** `tools["eclipse-context"]` — `getFileHistory`, `getFileHistoryContent`, `compareWithHistory`, `restoreFileVersion` (Eclipse local history), plus `listCachedResources`, `getCachedResource`, `getCacheStats` for the resource cache.
- **Maven / build:** `tools["eclipse-ide"].runMavenBuild`, `getEffectivePom`, `listMavenProjects`, `getProjectDependencies`, `updateMavenProject`, plus `buildWorkspace`/`cleanProjects` (see "Build, problems and logs"). Use the built-in `shell` only for a full reactor `mvn clean verify`.
- **Use `tools.time`** for time-related operations.

## Workflow for Code Changes

All Eclipse tool calls below go through the **`execute`** tool using the bracket notation shown (never as direct `eclipse-*_*` tools, never the built-in `edit`/`write`).

```
1. Read/understand code:      tools["eclipse-ide"].getClassOutline / getMethodSource / getFilteredSource
2. Make changes:              tools["eclipse-coder"].replaceString / applyPatch / insertIntoFile / createFile
3. Organize imports:          tools["eclipse-coder"].organizeImports
4. Format file:               tools["eclipse-coder"].formatFile
5. Check errors:              tools["eclipse-ide"].getCompilationErrors
6. If errors have quick fixes: tools["eclipse-ide"].executeQuickFix
7. If errors remain: fix manually (again via eclipse-coder) and repeat from step 5
8. Run relevant tests:        tools["eclipse-ide"].runJUnitTests (className/methodName) or tools["eclipse-pde"].runJUnitPluginTests (className/methodName)
```

## Debugging CI-only Failures

When tests or builds fail on CI (Jenkins) but work locally, **do NOT spend multiple rounds theorizing about root causes**. Instead:

1. **Add diagnostic logging immediately** — log the state of the failing object/environment (e.g. `typeof`, `constructor.name`, `Object.keys()`, `JSON.stringify`) at the point of failure
2. **Push and let CI run** — get real data from the actual environment
3. **Analyze the output** — the diagnostics usually reveal the root cause in one CI round
4. **Fix based on evidence** — not on theory

Example: if `document.querySelector is not a function` on CI, don't guess why — log `typeof document`, `document.constructor.name`, `Object.keys(document)` in a setup file, push, and read the CI output. This approach saves 3-5 failed attempts.

This same principle applies to **local debugging**: when facing unclear errors, add diagnostic logging FIRST and run — don't immediately attempt code/config fixes based on assumptions. One log statement that shows the actual state is worth more than three speculative fixes.

## Project Structure

### Core Plugins
| Module | Purpose |
|--------|---------|
| `com.servoy.eclipse.core` | Main plugin, launch configs, schemas |
| `com.servoy.eclipse.model` | Data model layer |
| `com.servoy.eclipse.ui` | UI components |
| `com.servoy.eclipse.ui.tweaks` | UI customizations/icons |
| `com.servoy.eclipse.debug` | Debugger support |
| `com.servoy.eclipse.cloud` | Cloud integration |

### Designer Plugins
| Module | Purpose |
|--------|---------|
| `com.servoy.eclipse.designer` | Form designer (Java: commands, handlers, palette) |
| `com.servoy.eclipse.designer.rfb` | RFB designer (Angular frontend in `node/`, communicates via websocket) |
| `com.servoy.eclipse.designer.rib` | RIB designer (legacy) |
| `com.servoy.eclipse.designer.wpm` | Web Package Manager (Angular frontend in `node/`) |

#### Form Designer Architecture

The form designer is a multi-layer system:

1. **Java server** (`com.servoy.eclipse.designer` + `com.servoy.eclipse.designer.rfb`)
   - `DesignerFilter.java` — serves palette JSON data (`/designer/palette` endpoint)
   - `CreateComponentCommand.java` — creates persists on drop
   - `ElementFactory.java` — programmatic component creation (Place Field wizard)
   - `EditorServiceHandler.java` — routes websocket calls from Angular to Java handlers

2. **Angular designer frontend** (`com.servoy.eclipse.designer.rfb/node/`)
   - `palette.component.ts` — drag/drop from palette, sends `createElement` to iframe
   - `mouseselection.component.ts` — selection decorators, resize knobs
   - `ghostscontainer.component.ts` — ghost elements (parts, tabs)
   - `editorsession.service.ts` — websocket communication with Java server

3. **Angular content iframe** (`com.servoy.eclipse.ngclient.ui/node/src/designer/`)
   - `designform_component.component.ts` — renders the actual form being designed
   - Receives `createElement` messages for drag preview rendering

**Component sizing:** All spec lookups for default dimensions use `IContentSpecConstants.PROPERTY_DESIGN_SIZE` first, fallback to `PROPERTY_SIZE`. The `designsize` property is server-only and declared in component `.spec` files.

### Client Plugins
| Module | Purpose |
|--------|---------|
| `com.servoy.eclipse.ngclient` | NG Client support |
| `com.servoy.eclipse.ngclient.ui` | NG Client UI (Angular workspace in `node/`) |

### Exporters
| Module | Purpose |
|--------|---------|
| `com.servoy.eclipse.exporter.solution` | Solution exporter |
| `com.servoy.eclipse.exporter.war` | WAR exporter |
| `com.servoy.eclipse.exporter.ngdesktop` | NG Desktop exporter |
| `com.servoy.eclipse.exporter.mobile` | Mobile exporter |

### AI/Pilot
| Module | Purpose |
|--------|---------|
| `com.servoy.eclipse.servoypilot` | AI assistant UI |
| `com.servoy.eclipse.servoypilot.langchain4j` | LangChain4j integration |
| `com.servoy.eclipse.aibridge` | AI bridge |

### Product/Feature
| Module | Purpose |
|--------|---------|
| `com.servoy.eclipse.feature` | Eclipse feature definition |
| `com.servoy.eclipse.product` | Product definition |

### Platform Bundles
- `com.servoy.eclipse.jre.*` — Bundled JREs per platform
- `com.servoy.eclipse.nodejs.*` — Bundled Node.js per platform

## Build

### Maven Profiles
| Profile | Command | Purpose |
|---------|---------|---------|
| `plugins` (default) | `mvn clean verify` | Build all plugin modules |
| `product` | `mvn clean verify -Pproduct` | Build full product with JREs/Node.js |
| `only_product` | `mvn clean verify -Ponly_product` | Build just feature and product |
| `target` | `mvn clean verify -Ptarget` | Build target platform definition |
| `integration` | `mvn verify -Pintegration -pl <projects> -am` | Run the integration tests of the listed `.integration.tests` projects (Jenkins: the list in the root pom's `integration.test.projects`) |

### Target Platforms
Located in `launch_targets/`:
- `com.servoy.eclipse.target.target` — Main target (Eclipse 2025-12, GEF, NatTable, Nebula, Chromium/CEF)
- `eclipse_local.target` — Local development target
- `open_source.target` — Open source target

## Spec / Design Documents

Feature specs and design documents live in **`docs/`** at the repository root.

- Name files after the Jira case with a `.spec.md` extension: `docs/SVY-21080-embedded-opencode.spec.md`
- Never place spec files inside a plugin or module subdirectory.
- When asked to write a spec, always create it in `docs/` unless explicitly told otherwise.

## Jira API

When asked to create, update, or link Jira issues, use the `servoy-jira` skill (global opencode skill).

## Code Style & Conventions

- Follow existing code style and conventions for each language and module
- Java: standard Eclipse plugin conventions, OSGi declarative services
- TypeScript/Angular: follows Angular CLI conventions in `node/` subdirectories
- **Angular sub-projects have their own `AGENTS.md`** — always read those first when working on Angular code for project-specific commands, conventions, and dependencies:
  - `com.servoy.eclipse.ngclient.ui/node/AGENTS.md` — NG Client UI (TiNG)
  - `com.servoy.eclipse.designer.rfb/node/AGENTS.md` — Form Designer (RFB)
  - `com.servoy.eclipse.designer.wpm/node/AGENTS.md` — Web Package Manager (WPM)
- Each Angular sub-project has its own `opencode.json` with Angular CLI MCP configured — for Angular-specific guidance (best practices, API docs), open that sub-project directory directly.
- **Cross-project Angular changes** (shared libraries, dependency wiring): work from this root directory. The Angular CLI MCP won't be available, but Eclipse MCP tools and git work across all projects.
- **After every Angular code change:** run lint (`npm run lint`) and build, then tests if applicable. All three projects must pass lint with zero warnings before committing.
- No hardcoded secrets, credentials, or proprietary information
- All code must be compatible with open source licenses (except GPL)
- **Commit messages:** When the code is mostly AI-generated, the commit subject line must end with `[ai]`
- **Commit messages for cases:** When a commit is related to a Jira case, the case number (e.g. `SVY-123`, `SVYX-456`, `SERVOY-293`) must be included in the commit subject line. Example: `SERVOY-293 fix NPE in WAR export copyRequiredBundles [ai]`

## Testing

- **Model tests:** `com.servoy.eclipse.model.tests` (eclipse-test-plugin packaging)
- **NG Client UI tests:** `com.servoy.eclipse.ngclient.ui.tests` (eclipse-test-plugin packaging)
- **Designer tests:** `com.servoy.eclipse.designer.tests` â `TestCssValues`, `TestSnapCSSPosition` [JUnit]
- **Cypress plugin tests:** `com.servoy.eclipse.cypress.tests` — fragment of `com.servoy.eclipse.cypress` with its unit tests; its integration tests (OSGi/workbench, PDE runner) are in `com.servoy.eclipse.cypress.integration.tests` (see "Test types, naming convention & how to Run Tests" below).
- **NG Desktop export wizard integration tests:** `com.servoy.eclipse.exporter.ngdesktop.integration.tests` (SVY-21833), package `com.servoy.eclipse.exporter.ngdesktop.ui.wizard.integration`. They take the wizard from the export wizard registry and open it in a real `WizardDialog` with `setModal(false)` (the dialog guard closes a modal wizard dialog as an unexpected dialog) and `setBlockOnOpen(false)`, then drive the page widgets through the public API only (walking the control tree, no reflection). Every validation dialog is declared with `TestDialogInterceptor.expect` before Finish is pressed. The login and the HTTP send are never reached: each Finish case stops in validation.
- **Mobile export wizard and mobile launch tab integration tests:** `com.servoy.eclipse.exporter.mobile.integration.tests` (SVY-21833). `AbstractMobileSolutionIntegrationTest` creates the solution `mob_it` with `solutionType:256` (`SolutionMetaData.MOBILE`) and three text media (`medias.obj` + `medias/`) through the `ensureTestSolutionInWorkspace` setup callback, and asserts that the solution has no error markers (otherwise the wizard shows only its error page). Package `com.servoy.eclipse.exporter.mobile.ui.wizard.integration` opens the wizard the same way as the ngdesktop tests and moves between pages with the dialog's Next button and `showPage`. Next on the output page is never pressed, because it starts the WAR export (WAR) or logs in to build.phonegap.com (PhoneGap). Package `com.servoy.eclipse.exporter.mobile.launch.integration` takes the tab from the `launchConfigurationTabGroups` extension (`launch` is not exported), puts it in a test `Shell`, and drives it with a never-saved working copy of type `com.servoy.eclipse.mobile.launch`.
- **WAR export wizard integration tests:** `com.servoy.eclipse.exporter.war.integration.tests` (SVY-21833), package `com.servoy.eclipse.warexporter.ui.wizard.integration`. `AbstractWarSolutionIntegrationTest` creates the active NG solution `war_it` and a second solution `war_it_other` on the same resources project `war_it_resources` (it appears on the non-active solutions page). The wizard is opened as in the ngdesktop tests; the dialog settings are written before `init` (the `ExportWarModel` constructor reads them), with `export.warfilename` pointing to a file in a `@TempDir` that does not exist. Pages are reached with Next/Back or `showPage`, Restore Defaults through `IRestoreDefaultWizard.restoreDefaults()`, and the components/services pages only after the model's search job ("Searching used components and services data") has finished. **Finish is never pressed and Next is never pressed where it would end the wizard**: `performFinish` runs the WAR export, and in that test runtime `WarExporter` opens a "select the directory where org.freemarker*.jar is located" dialog. "Save license" on the license page is not pressed either: an unknown code makes `LicenseManager.upgradeLicense` call crm.servoy.com. The test application server has no database servers in the servers page list besides `repository_server`, so only its configuration page is reachable. The Setup Pipeline wizard is not tested: its details page needs a Servoy Cloud login token and an HTTP call when it is created.
- **Debug tests:** `com.servoy.eclipse.debug.tests` — fragment of `com.servoy.eclipse.debug` (JUnit 6, Mockito). Code that touches DLTK JavaScript types (`RTypes`, `Types`, `TypeInfoModelLoader`) or `TypeCreator` fails to initialize outside OSGi (no extension registry, no preference location) and then stays broken for the whole JVM: call `com.servoy.eclipse.debug.tests.utils.DltkTypeInfoFixture.ensureLoaded()` in `@BeforeAll` first; it loads DLTK's builtin type models from the `org.eclipse.dltk.javascript.core` jar behind a mocked `Platform.getExtensionRegistry()` and initializes `TypeCreator` with `com.servoy.eclipse.ui.Activator` mocked (icons stay null). `ScriptContextFixture` (same package) gives an active solution "sol", a mocked `ITypeInfoContext` for a file of it (`file("forms/f1.js")`; every `getType(name)` answers an empty type of that name), mocked `ServoyModelFinder`/`ServoyLog`/core and UI `Activator`; close it in `@AfterEach`. Entity JS files are `<table>_entity.js` (`SolutionSerializer.FOUNDSET_POSTFIX`), not `_foundset.js`.
- **JSUnit tests:** `com.servoy.eclipse.jsunit.tests` — fragment of `com.servoy.eclipse.jsunit` (eclipse-test-plugin, Mockito + JUnit 6 Jupiter on the classpath). Unit tests only (no integration project): `JSUnitCoverageWriterGlobalModuleTest` exercises `JSUnitCoverageWriter.buildJson`'s per-module global-coverage grouping (SVY-21680) with a mocked `FlattenedSolution` and an inline JSON parser. Mock the persist types (`Solution`, `ScriptMethod`, `FlattenedSolution`) with `doReturn(...).when(mock).call()` rather than `when(mock.call()).thenReturn(...)` — their `AbstractBase`/`AbstractRootObject` supertypes have heavy static init, so the `when(...)` form can invoke the real method and fail stubbing.
- **SVY-21431 builder duplicate-UUID check without file reads:** `com.servoy.eclipse.model.tests` → `com.servoy.eclipse.model.builder.ServoyBuilderDuplicateUUIDTest` [unit, JUnit 6] — calls `ServoyBuilder.isDuplicateConfirmedInMemory(IPersist, Map<UUID, List<IPersist>>, String ownFilePath, Predicate<String> otherFileExists)` directly (it decides whether a persist flagged `POSSIBLE_DUPLICATE_UUID` is a real duplicate from in-memory state only). Asserts: two distinct persists in the index confirm the duplicate without ever consulting the file check; an index entry holding only the persist itself is not a duplicate; a recorded `SolutionDeserializer.DUPLICATE_UUID_OTHER_FILE` confirms only while that file still exists, and a recorded file that is the persist's own file never confirms (external rename, peer review R1); when the copy also changed the inner name (own file = other file), `DUPLICATE_UUID_PREVIOUS_FILE` is the duplicate and confirms while it exists (round 3, finding 1); no index entry and no recorded file is not a duplicate. `com.servoy.eclipse.model.repository.SolutionDeserializerDuplicateUUIDTest` [unit] drives the real `SolutionDeserializer.updateSolution` through `RepositoryFixture` on a temp solution: copying `forms/orig.frm` to `copy.frm` and re-reading it records both files on the form, and giving the copy a new UUID and re-reading it clears both (peer review R2). `com.servoy.eclipse.model.DeveloperPersistIndexDuplicateUUIDTest` [unit] pins the `DeveloperPersistIndex.getDuplicateUUIDList()` contract the builder reads (two instances sharing a UUID are reported, a unique one or a re-cached same instance is not). Run with `eclipse-ide_runJUnitTests` (`junitVersion: "6"`, package `com.servoy.eclipse.model.builder`). The form-element skip, the workspace `IFile.exists()` lookup on a real workspace and the progress/cancel code have no automated test; see `docs/reviews/SVY-21431-review-summary.md` for the manual test plan.
- **Angular tests:** `com.servoy.eclipse.ngclient.ui/node/run_tests.bat`
- **Designer RFB tests:** `com.servoy.eclipse.designer.rfb/node/` → `npm test` (Vitest, 307 tests)
- **WPM tests:** `com.servoy.eclipse.designer.wpm/node/` → `npm test` (Vitest, 94 tests)
- **SVY-21576 form `.less` edit refreshes designer preview without discarding unsaved editor state:** `com.servoy.eclipse.core.tests` (fragment of `com.servoy.eclipse.core`) → `com.servoy.eclipse.core.ServoyModelOwnFileChangedTest` [unit, JUnit 6] — pure path-logic tests over `ServoyModel.classifyOwnCompositeFileChange(IPersist, File, Set<String>)`, the helper `handleChangedFiles` uses to decide how to refresh the editing copy of a composite-with-items persist. It returns a 3-way `ServoyModel.OwnFileChange`: `OWN_FILE` (the `.frm`, or both `.frm`+`.less`, changed → full `updateEditingPersist`), `FORM_CSS_ONLY` (only `forms/<form>.less` changed → refresh ONLY the editing form's `formCss`, so the preview repaints without overwriting unsaved designer edits — the SVY-21576 fix for the ELEVATED review finding that the earlier full-overwrite reverted unsaved component moves/deletes/adds, reintroducing the SVY-21249/SVY-21697 data-loss class), or `NONE` (only a child `.js` changed → do not touch the editing composite, SVY-21249 skip preserved). Builds a `Solution` through `CoreTestSolution` (no reflection; fileVersion `VERSION_38` so `Form`/`Relation` are composites-with-items) + `Form`/`Relation`, feeds `changedFilePaths` composed with the same `solutionParentDir + SolutionSerializer.getRelativeFilePath/getRelativePath` convention as production, and asserts: `.less`-only → `FORM_CSS_ONLY` (the key no-data-loss guard; would be `OWN_FILE` if reverted) with the matched path pinned as `<parent>/<solution>/forms/<form>.less`; both `.frm`+`.less` → `OWN_FILE`; `.frm`-only → `OWN_FILE`; `.js`-only and empty set → `NONE`; a non-`Form` composite (`Relation`) with a `.less`-named sibling → `NONE` (the `.less`/`FORM_CSS_ONLY` path is form-only) while its real own file → `OWN_FILE`. 8 tests, verified green via `eclipse-ide_runJUnitTests` (plain JUnit runner).

## Troubleshooting: Angular Source Build Failures

When the generated ngclient build (`target/<solution>/`) fails with errors like:
- `NG8002: Can't bind to 'xxx' since it isn't a known property of 'div'`
- `NG6002: 'XxxModule' does not appear to be an NgModule class`
- `NG8004: No pipe found with name 'xxx'`

And the errors only affect packages in `packages/` (source-included external packages), NOT `projects/` (workspace libraries):

### Root cause: dependency version conflicts between packages

Angular's compiler fails to process a module if ANY of its imported dependencies has a version conflict with other packages in the build. This cascades: the entire module becomes unresolvable, making all its exported directives/pipes invisible.

### How to diagnose

1. Check which package fails: the error mentions the component/module path
2. Compare `package.json` dependency versions between the failing package and other packages that use the SAME library (e.g., `@ng-bootstrap/ng-bootstrap`, `@angular/cdk`, `ng-select2-component`)
3. Use `npm ls <package-name>` in the target folder to check for duplicate/conflicting versions
4. Key conflict pattern: one package requires `^21` and another requires `^20` of the same library → npm installs TWO versions → Angular compilation breaks

### How to fix

Align dependency versions across ALL package.json files:
- `com.servoy.eclipse.ngclient.ui/node/projects/servoydefault/package.json`
- `servoy-extra-components/components/projects/servoyextracomponents/package.json`
- `servoy-bootstrap-components/.../package.json`
- `servoy-nggrids/.../package.json`

All packages must use the SAME major version for shared Angular ecosystem libraries (especially `@ng-bootstrap/ng-bootstrap`, `@angular/cdk`, `ng-select2-component`).

### Example

servoyextra had `@ng-bootstrap/ng-bootstrap: "^21"` while servoydefault still had `"^20"`. npm installed both versions, breaking Angular's compilation of the source-included package.

---

## Shared Angular Libraries (@servoy/public, @servoy/sablo, @servoy/designer)

The Angular sub-projects share code via pre-built library packages:

- **Source:** `com.servoy.eclipse.ngclient.ui/node/` (sablo, designer, public)
- **Build:** `cd com.servoy.eclipse.ngclient.ui/node && npm run build_libs`
- **Output:** `dist-public/`, `dist-sablo/`, `dist-designer/` (each with a `.tgz` file)
- **Consumed by:** `com.servoy.eclipse.designer.rfb/node/package.json` as `file:` references to tgz

**Critical rules:**
- NEVER use tsconfig `paths` pointing to source in another Angular project — this causes duplicate `@angular/core` module instances, breaking signals, TestBed, and runtime behavior
- Use `npm pack` to create tgz files, then reference them with `file:path/to/package.tgz`
- `file:` to a tgz works like a real npm registry install (peer deps resolve from consumer)
- `file:` to a directory does NOT work (causes signal INPUT_SIGNAL_BRAND_WRITE_TYPE mismatch)
- Maven build handles the lib build step automatically via frontend-maven-plugin

---

### Test types, naming convention & how to Run Tests

The Java tests of a plugin live in two kinds of projects, separated by **project**, not by package and not by class-name suffix. In both, a test class is in the **package of the class it tests**:

| Test type | Project | Package | Runner | Needs |
|-----------|---------|---------|--------|-------|
| Unit test (the default) | `<plugin>.tests`, a fragment of the plugin (`Fragment-Host:`) | the package of the class under test | `eclipse-ide_runJUnitTests` | Nothing — no OSGi container, no live workspace; what the code reaches of those is mocked |
| Integration test | `<plugin>.integration.tests` | `<package of the class under test>.integration` | `eclipse-pde_runJUnitPluginTests` + the shared launcher | Eclipse workbench + OSGi container: a test Servoy Developer is started (`ResourcesPlugin`, `Display`, `ServoyModelManager`, extension points) |

- e.g. `com.servoy.eclipse.designer.util.DesignerUtil` is tested by `com.servoy.eclipse.designer.util.DesignerUtilAllowedChildrenTest` in `com.servoy.eclipse.designer.tests`; the designer's integration tests are in `com.servoy.eclipse.designer.integration.tests`, e.g. package `com.servoy.eclipse.designer.editor.integration`.
- A unit test sits in the fragment of the plugin that **contains the class under test**, so it reaches package-private members without reflection. A class of another plugin is tested in that plugin's fragment (a fragment shares the classloader of its own host only).
- **Unit test with mocks first.** When the code under test reaches OSGi, the workspace or the model (also transitively, e.g. `Activator.getInstance()`, which is `null` outside OSGi), mock that dependency. An integration test is for a complete flow or the bindings between components, never for the behaviour of one class, and uses the public API only. The detailed rules (reflection, structural tests, allowed production changes for testability) are in the SDD skill `sdd-java-eclipse` (`phases/test-gen.md`).
- **Selection by annotation:** the build hands every class of a test project to JUnit (`**/*.java`), which runs the classes with Jupiter test annotations; a class name selects nothing. Name a test class after its class with the suffix `Test` (convention). Shared helpers and base classes carry no test annotation.
- **Shared test helpers:** a helper used in several packages of a fragment goes in `<plugin>.tests.utils` (e.g. `DesignerTestSolution`); a helper that needs package-private members of another package of the host is a `XxxTestAccess` class in that package (e.g. `ModelTestAccess` in `com.servoy.eclipse.model`). A fragment cannot be `Require-Bundle`d: `com.servoy.eclipse.model.exporter.mobile.tests` uses model.tests' helpers through `Export-Package` (model.tests) / `Import-Package` (mobile.tests).
- **suite classes are not used**: there are no `@Suite`/`AllXxxTests` aggregator classes — so that they don't go out of date & running a package or the whole project directly executes each test class exactly once.
- all tests use **JUnit 6 (Jupiter) APIs**; no `plainjunit` / `integrationpde` packages any more (the old layout).

**Polling:** Tests could take a long time to run. If the tool times out saying the tests are still running, poll with `eclipse-pde_getOperationStatus` using increasing wait times (e.g. 5 s, 10 s, 20 s, you decide) to reduce token usage between checks. While an operation is still running, `getOperationStatus` also surfaces intermediate `summary` and `results` — you can request those to see if everything is ok using `includeResults` to see how many tests have passed/failed so far, without waiting for the whole run. You can also check console output and the progress of what was already tested.

**The shared PDE integration-test infrastructure lives in `com.servoy.eclipse.integration.support`**: a plain `eclipse-plugin` without tests of its own, package `com.servoy.eclipse.integration.support` (`TestUtilitiesClass`, `ServoyRunnerTestBase`, `DialogGuardRule`, `DialogGuardBase`, `DialogExpectation`, `TestDialogInterceptor`, `RunOnDisplayThreadExtension`). It also holds `testresources/servoy.properties`, which every integration run points `-Dproperty-file` at, and the `PDEIntegrationTestsBase.launch` launcher. `com.servoy.eclipse.core.tests` is a fragment of `com.servoy.eclipse.core` holding its unit tests, each in the package of the class it tests (e.g. `com.servoy.eclipse.core.ServoyModelOwnFileChangedTest`); run them with `eclipse-ide_runJUnitTests` (`projectName=com.servoy.eclipse.core.tests` + `packageName` or `className`).

### Unit tests — the plugin's `<plugin>.tests` fragment

These tests use no live Eclipse workspace or OSGi container — pure Java and mocking.

**Runner:** Plain JUnit tool (`eclipse-ide_runJUnitTests`).
**Target to test** give it the `projectName` and the `packageName` or `className` or ... that you want to test, according to the available parameters. The package is the production package of the classes under test, e.g. project `com.servoy.eclipse.designer.tests` + package `com.servoy.eclipse.designer.util`. Don't give it a package that only holds helpers (e.g. `...tests.utils`): it has no tests.

#### Troubleshooting: JUnit 6 `NoSuchMethodError` (e.g. `Namespace.getParts()`)

If a JUnit 6 (Jupiter) test fails at runtime with:
```
java.lang.NoSuchMethodError: 'java.util.List org.junit.jupiter.api.extension.ExtensionContext$Namespace.getParts()'
```

**Root cause:** The `org.eclipse.dltk.javascript.rhino` workspace project (or others) used to bundle an older `junit-jupiter-api-5.x.jar` in its `test-libs/` folder. When PDE builds the flat classpath for a plain JUnit launch, it includes all workspace project dependencies — including rhino's test-libs. The older 5.x API jar appears earlier on the classpath than the target platform's 6.x jar, causing version conflicts.
**Fix:** Open `org.eclipse.dltk.javascript.rhino` → Java Build Path → Libraries tab → remove or uncheck the `test-libs/junit-jupiter-api-*.jar`, `test-libs/junit-4.*.jar`, and `test-libs/hamcrest-*.jar` entries. Alternatively, remove the `test-libs` folder from rhino's `.classpath` entirely. The test sources can also be removed from the Source tab if rhino tests are not being developed.

### Integration tests — the plugin's `<plugin>.integration.tests` project

These tests require a full Eclipse workbench (Servoy Developer, that also includes the Servoy App Server). They use `ResourcesPlugin`, `Display`, `ServoyModelManager`, etc.

**Runner:** Plugin PDE JUnit tool (`eclipse-pde_runJUnitPluginTests`).

**Parameters:**
- **Use the existing launch configuration as `launcherName`: `/com.servoy.eclipse.integration.support/PDEIntegrationTestsBase.launch`** (or a copy of it from the same place that targets the correct OS you are running); that should start-up correctly a test Servoy Developer. It takes a while to start, but then it should have all that is needed for plugin PDE intgration JUnit tests operational. You can use `eclipse-runner_listLaunchConfigurations` (with `typeFilter="junit-plugin"`) to discover the available saved launch configurations. On Windows, use the configuration **without** a `_mac` suffix.
- **Target to test** give it the `projectName` to run all tests in that integration project, or the `projectName` and the `packageName` (a `<package>.integration` package) or `className`. When you only need to verify a specific class after a code change, pass `launcherName` + `projectName` + `className`
- There are other parameters that can be used to tweak the launcher if needed.

**Polling:** these tests start the Servoy Developer & typically take 60–120 s or more due to a long time starting it up - and the initial MCP call will likely time out before they finish. So use the polling mechanism described above.

### When working on junit tests
**No `Assume.*` to skip tests.** A test that silently passes because a precondition (app server, Servoy project, workspace state, etc.) was not met provides zero value. If the setup is missing, fix the setup/launcher instead of skipping the test — a test must always exercise and assert a specific expected behaviour, not "did something happen" in general.

**No green-for-the-sake-of-green tests.** Every assertion must fail if the code under test is broken. Reject assertions that accept multiple outcomes (e.g. `result.contains("passed") || result.contains("failed")`) — assert the one specific outcome the scenario should produce.

### Maven/Tycho wiring

The test configuration is written **once, in the root `pom.xml`**; a test project repeats none of it.
- **Unit tests:** `maven-surefire-plugin` in the root's `pluginManagement` — execution `unit-tests`, `**/*.java` (JUnit finds the tests by their annotations), `-ea`, the JaCoCo agent, and the host plugin's `target/classes` on the classpath instead of its signed jar (a test class in a production package is unsigned; mixing it with the signed classes of that package fails with `signer information does not match`). A `.tests` `pom.xml` only sets `<test.host>` to its host plugin and names `maven-surefire-plugin`: copy `com.servoy.eclipse.designer.rfb.tests/pom.xml`. Local additions stay in the project's own pom (the SWT profiles of `designer.tests` / `ngclient.ui.tests`, the extra jars of `model.exporter.mobile.tests`). They run in every build (`mvn clean verify`; Jenkins' "Build with Tycho" stage).
- **Integration tests:** the workbench run (`tycho-surefire-plugin`, `useUIHarness`, product/application), the extraction of a real Servoy install from `${servoy.install.tarball.for.appserver}` into `testresources/servoy_lts_extracted` (only when that tarball exists on disk — a no-op locally) and the JaCoCo agent are configured in the root and skipped by default (`servoy.pde.tests.skip`). A `.integration.tests` `pom.xml` only has an `integration` profile that sets it to `false` (and adds `com.servoy.eclipse.extension.compatibility` to the test runtime): copy `com.servoy.eclipse.core.integration.tests/pom.xml`. The run points `-Dproperty-file` at the shared `com.servoy.eclipse.integration.support/testresources/servoy.properties`.
- **Which integration projects run:** the root `pom.xml` lists them in the property `integration.test.projects`. The Jenkinsfile stage "Integration Tests" reads that list and runs `mvn verify -Pintegration -pl <list> -am`; it fails when a `*.integration.tests` project of the repository is missing from the list. A **new integration project** goes in the modules of the `plugins` profile **and** in `integration.test.projects`.

Run unit tests: `mvn clean verify -pl <project> -am`.
Run integration tests: `mvn verify -Pintegration -pl <project> -am` (on macOS this Maven run fails at SWT startup with `Invalid thread access`; run them from Eclipse with the launcher above).
But when developing, use the eclipse MCP tools mentioned above to run tests instead.

### `PDEIntegrationTestsBase` — the shared cross-repo PDE integration-test launcher

`com.servoy.eclipse.integration.support/PDEIntegrationTestsBase.launch` is a saved JUnit Plug-in Test launch config meant to be **reused by any `.tests` project in this repo or in Servoy-Copilot that needs a full-workbench PDE integration-test run** (Tomcat/app-server startup, full target platform + workspace bundle selection), instead of every project hand-rolling its own `.launch` file from scratch.

- It currently targets the project `com.servoy.eclipse.ui.integration.tests` (`org.eclipse.jdt.junit.CONTAINER` set to that project, `TEST_KIND` set to `junit6`). To point it at a different project/package temporarily, pass `launcherName="PDEIntegrationTestsBase"` plus `projectName`/`className`/`packageName` overrides to `eclipse-pde_runJUnitPluginTests` — do **not** edit and save over the checked-in file for a one-off run. Make sure `packageName` points at an actual `<package>.integration` test package, not a package that only holds shared base/utility classes — that has no `@Test` classes and reports zero tests, not an error.
- It carries the **full** `selected_workspace_bundles`/`selected_target_bundles` sets inherited from the old `AllDeveloperMcpIntegrationTests` launcher (Servoy-Copilot) — deliberately not trimmed down to only what one project needs, so that other test projects reusing this launcher are likely to already have their dependencies covered. Don't remove bundles from these sets when adapting the launcher for a new target; add to them if a new target needs something not already selected.
- Servoy-Copilot has its **own copies**, one per Servoy branch it builds against: `com.servoy.eclipse.developer.mcp.integration.tests/PDEIntegrationTestsBaseCopy-<branch>.launch` (`-release`, `-lts_2026`) — same shape, but their `-Dproperty-file` points at that repo's own `testresources/servoy.properties`. **Keep each copy in sync with this launch file on the same branch** (bundle selections, VM args, structure) whenever you change one; only the target project/package and the property-file path are expected to differ between them.

### No cross-repo test-project dependency; "Copy"-suffixed duplicated utility classes

Earlier in this effort, `com.servoy.eclipse.developer.mcp.tests` (Servoy-Copilot) was supposed to depend on this repo's `com.servoy.eclipse.core.tests`/`com.servoy.eclipse.ngclient.ui.tests` via OSGi `Require-Bundle`, to reuse the shared PDE test-infra base classes (`TestUtilitiesClass`, `ServoyRunnerTestBase`, `DialogGuardRule`, `AbstractTitaniumIntegrationTest`, etc.) instead of duplicating them. **That cross-repo dependency intention has been dropped for now.** It only ever resolved in a live combined Eclipse workspace (both repos open together); Servoy-Copilot's actual Jenkins/Tycho build has no path to those bundles, because `.tests` projects are correctly excluded from `com.servoy.eclipse.feature`'s p2 update site, and standing up a proper publish/consume pipeline for test-only bundles was judged not worth the extra Jenkins infrastructure.

Instead:
- The shared base classes still live here, in `com.servoy.eclipse.integration.support` (`TestUtilitiesClass`, `ServoyRunnerTestBase`, `DialogGuardRule`, `DialogGuardBase`, `DialogExpectation`, `TestDialogInterceptor`), and `AbstractTitaniumIntegrationTest` next to the ngclient.ui integration tests — this remains the canonical/original copy.
- Servoy-Copilot keeps its **own duplicate** of each one, in `com.servoy.eclipse.developer.mcp.integration.tests`, package `com.servoy.eclipse.developer.mcp.integration.utils`, with a **`Copy` suffix** on every class name (`TestUtilitiesClassCopy`, `ServoyRunnerTestBaseCopy`, `DialogGuardRuleCopy`, `DialogGuardBaseCopy`, `DialogExpectationCopy`, `TestDialogInterceptorCopy`, `AbstractTitaniumIntegrationTestCopy`). The `Copy` suffix is intentional and permanent — it's not a TODO to remove, it's how both repos' agents recognize "this class must be kept behaviorally identical to its non-`Copy` counterpart in the other repo."
- **Whenever you change one of these classes, make the matching edit to its counterpart in the other repo** (same method bodies, same lifecycle behavior) — check each class's Javadoc, which cross-references its counterpart and says so explicitly.
- The integration-test projects in **this** repo depend on `com.servoy.eclipse.integration.support` via `Require-Bundle` — that part of the convention (shared infra within a single repo) is unaffected; only the *cross-repo* dependency was removed.

### Integration test infrastructure

PDE integration tests that activate a Servoy solution should extend a shared base class providing common utilities rather than reimplementing them — e.g. an SWT event-pump helper (`pumpEventsUntil(maxMs, assertions)` instead of raw `Thread.sleep`), `waitForWorkspaceBuildJobs()`, `waitForAppServer()`, solution creation/activation helpers, and a dialog guard that fails a test immediately if an unexpected SWT dialog pops up instead of hanging the run. If no such base class exists yet for a given `.tests` project, check whether one already exists in a sibling `.tests` project (e.g. in the Servoy-Copilot workspace) before writing new plumbing from scratch — it is often better to share/move the base class than to duplicate it.

**Convention: where shared PDE integration-test infrastructure lives.** Shared helpers (event-pump utilities, app-server wait, dialog guard, solution-activation base classes, etc.) live in `com.servoy.eclipse.integration.support`; a helper used by the integration tests of only one plugin (e.g. the titanium-build `AbstractTitaniumIntegrationTest`) stays next to those tests. Other test projects **within this repo** depend on `com.servoy.eclipse.integration.support` via `Require-Bundle` rather than duplicating the classes. **Across repos this is different** — see "No cross-repo test-project dependency" above: Servoy-Copilot keeps its own `Copy`-suffixed duplicate instead of a `Require-Bundle` dependency, because that cross-repo bundle dependency doesn't resolve in Servoy-Copilot's actual Jenkins/Tycho build.

Such shared-infra `.tests` projects **must be plain (non-fragment) OSGi plugins** if other, unrelated bundles need to `Require-Bundle` them: a fragment (`Fragment-Host: X`) can only be used by its single declared host, not by arbitrary other bundles. Converting a fragment to a plain plugin means dropping `Fragment-Host`, adding an explicit `Require-Bundle` for whatever it still needs from its former host, and adding `Export-Package` for what it shares. Its classes should also live in a package distinct from the host's own package, to avoid a split-package situation across two bundles. Helper methods meant to be called by subclasses living in other packages/bundles must be `public`, not `protected` — `protected` does not satisfy cross-package inheritance-based reuse the way this codebase uses it.

These PDE tests are typically run **without** cleaning the workspace between runs (to reuse node/cypress/... caches under `.metadata`). Because of that, each integration test class must delete the workspace projects it uses in `@BeforeAll`, so every run starts from a known state.

## Dependencies

Key external dependencies (from target platform):
- Eclipse 2025-12 release train
- Eclipse TM4E 0.17.1
- Eclipse GEF Classic 3.26.0
- Eclipse NatTable 2.6.0
- Eclipse Nebula 3.2.0
- Equo Chromium/CEF (embedded browser)
- Auth0 JWT
- Servoy DLTK (custom fork)

## Shared Memory (`.assistai/memory.json`)

The file `.assistai/memory.json` is a **shared knowledge base** persisted via the `memory_remember` tool. It contains cross-session learnings, patterns, and architectural decisions discovered during development.

- **Always commit this file** when it changes — it is shared across developers and sessions via git
- It is NOT internal tooling state — it is deliberately accumulated project knowledge
- Use `memory_listMemories` at the start of a session to load relevant context
- Use `memory_remember` to persist new learnings that should survive across sessions
