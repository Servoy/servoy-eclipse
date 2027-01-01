# Eclipse MCP tools (all Servoy repos)

Applies to every repo whose `opencode.json` configures the Eclipse MCP servers
(`eclipse-ide`, `eclipse-coder`, `eclipse-git`, `eclipse-pde`, `eclipse-runner`,
`eclipse-context`). Repo AGENTS.md files add only what is specific to their repo.
This file is loaded through `/install-skills` (global `instructions`).

## 1. Call them through Code Mode
- These servers are reachable only from a JavaScript `execute` call, as
  `await tools["eclipse-ide"].getCompilationErrors({ ... })`. There is no direct tool named
  `eclipse-ide_foo`; if a call fails with "No tool named ...", wrap it in `execute`.
  Do not fall back to the built-in `edit`/`write`.
- The catalog is partial. Before the first use of a tool, call `search("name")` or
  `search({ namespace: "eclipse-ide" })` inside `execute` (synchronous, no `await`) and use the
  returned `path` and `signature`. Never guess names or parameters.
- Await every call. One script can chain several calls and return only what matters, for example
  an edit plus the compile check.
- Only `read`, `grep`, `glob` and `shell` are direct tools.
- Long operations (builds, tests, launches, refactors) may return an `operationId`: poll
  `getOperationStatus({ operationId })` with growing waits, or `cancelOperation`.

## 2. Studying Java: JDT tools, not `read` or `grep` (hard rule)
- Use `eclipse-ide`: `searchTypes` / `searchMethods` (find by name), `getPackageSummary` and
  `getWorkspaceOverview` (orientation), `getClassOutline` then `getMethodSource`
  (`fullyQualifiedClassName`, `methodNames`), `findReferences`, `getMethodCallHierarchy`,
  `getTypeHierarchy`, `getJavaDoc`. `getFilteredSource` / `getSource` only when you need more
  of a file. Batch several calls in one `execute`.
- Do not `read` whole `.java` files and do not `grep` Java code. `read`/`grep` are fine for
  non-Java files (XML, properties, MANIFEST.MF, pom.xml, Markdown, configs) and for string
  literals or messages. For a non-Java file in a workspace project, `readProjectResource`
  (`projectName`, `resourcePath`, `startLine`, `endLine`) also works.
- Other live-JDT tools: `findDeadCode` (candidates, not proof), `getMethodMetrics` (fan-in/out),
  `explainTypeResolution`, `getImportSuggestions`, `getProjectDependencies`, `getProjectLayout`.
- **Subagents:** put this section's rule in every subagent prompt. A subagent with a fresh
  context otherwise falls back to `read`/`grep`.

## 3. Writing files
- Every file inside an Eclipse project is changed with `eclipse-coder`, never the built-in
  `edit`/`write` (they bypass the editor, the JDT model and local history):
  `replaceString`, `applyPatch`, `applyTextEdits`, `insertIntoFile`, `deleteLinesInFile`,
  `replaceFileContent`, `createFile`, `createDirectories`, `renameFile`, `moveResource`,
  `deleteFile`, `deleteDirectory`.
- The built-in `edit`/`write` are fine only for files outside any Eclipse project (repo-root docs
  such as AGENTS.md, CI YAML, `opencode.json`, shell scripts). Check with `listProjects` or
  `findFiles` whether the repo root is itself a project. When in doubt, use `eclipse-coder`.
- Safety parameters: `replaceString`, `applyPatch`, `applyTextEdits`, `insertIntoFile`,
  `deleteLinesInFile`, `replaceFileContent` and `normalizeLineDelimiters` accept `preview`
  (show the result without writing) and `expectedModificationStamp` (reject the edit if the file
  changed since you read it). `applyPatch` also has `showDialog`. When `oldString` occurs more
  than once, narrow with `startLine`/`endLine` or pick a match with `occurrence`/`occurrenceIndex`.
- Refactors go through Eclipse: `refactorRenameJavaType`, `refactorRenamePackage`,
  `refactorMoveJavaType`, `refactorRenameJavaElement` (`filePath` + `line` + `column`),
  `refactorChangeMethodSignature`, `refactorExtractTypeToNewFile`. Not by find-and-replace.
- After editing: `organizeImports`, `formatFile`. `undoEdit` reverts your last edit.
  `getFileHistory` / `restoreFileVersion` (`eclipse-context`) use Eclipse local history.

## 4. After every code change: compile and quick-fix loop
1. Before the change: `markProblems`.
2. After it: `getCompilationErrors({ sinceMark: true })` (add `projectName`/`resourcePath` to scope).
3. Apply a safe quick fix with `executeQuickFix({ markerId, proposalIndex })`.
4. Re-check until clean. Fix the two highest Spotbugs severities in code you touched.

## 5. Build, logs, tests
- `buildWorkspace` (`buildKind`, `refreshBeforeBuild`), `cleanProjects`, `runMavenBuild`,
  `updateMavenProject`. Use the `shell` only for a full reactor `mvn` build.
- Logs: `markErrorLog`, then `getErrorLog({ sinceMark: true, severity, includeStack })`;
  `getErrorLogStatus`, `clearErrorLog`. `getConsoleOutput` reads launched apps and Maven builds.
- Plain JUnit: `findTestClasses`, then `runJUnitTests({ projectName, className | packageName,
  methodName, timeout, withCoverage })`. Plugin (PDE) tests: `eclipse-pde.runJUnitPluginTests`
  (needs a launcher; see the repo AGENTS.md). Pass the right `junitVersion` if the engine is not
  detected. Re-read earlier runs with `listTestRuns` / `getTestRunResults`. Poll long runs with
  `getOperationStatus`.
- Launch and debug: `eclipse-runner` (`runJavaApplication`, `debugJavaApplication`,
  `launchConfiguration`, breakpoints, `stepInto/Over/Return`, `evaluateExpression`).

## 6. Git
- Shell `git` is fine for everything, in any repo, whether or not it is an open Eclipse project.
  `eclipse-git` (`gitStatus`, `gitDiff`, `gitLog`, `gitShow`, `gitAdd`, `gitRemove`, `gitCommit`,
  `gitPush`, and so on; every call takes `projectName`) is an option only when the repo is an open,
  git-mapped project in the workspace. It fails otherwise (closed or unmapped project).
- Reason to prefer `eclipse-git` for commits: the `commit-lint` plugin checks the subject of
  `gitCommit` (` [ai]` suffix, 100 characters, Jira key in the SDD skill). Shell `git commit` skips
  that check, so apply the commit subject rules yourself. Commands that change files on disk
  (`checkout`, `pull`, `merge`, `rebase`, `stash`) are also better through `eclipse-git`, so the
  workspace sees the change at once.
- Always confirm what is staged before committing. With `eclipse-git`, `gitAdd` takes `projectName`,
  `filePattern` (comma-separated, relative to the project) and `repoRelative` (boolean); a wrong
  parameter name once staged nothing and the next `gitCommit` made an empty commit. So: add, then
  `gitStatus` / `git status` in a separate call, then commit. With shell git, add explicit paths,
  never `git add .`, and use `git commit -F <message file>` for multi-line messages.
- Check the status first and never stage or discard changes you did not make.
- Ask before every commit and before every push (separately). Never force-push or amend a pushed
  commit. No new branch unless asked. Commit subjects end with ` [ai]` for AI-generated work and
  contain the Jira key when there is one.
