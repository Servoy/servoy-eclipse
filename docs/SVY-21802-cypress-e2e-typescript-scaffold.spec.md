# Spec: SVY-21802 — generateCypressE2ETest defaults to .cy.ts but nothing provides tsconfig.json or TypeScript

## 1. Goal

A freshly generated Cypress E2E spec (`<form>.cy.ts`) must run in a clean workspace without `TsConfigNotFoundError` / `TypeScriptNotFoundError`. The generated output must also be type-checkable with the TypeScript compiler (`tsc --noEmit`), as the user prefers TypeScript when the generator can verify types.

Scope (approved Approach 3 from `docs/SVY-21802-triage.md`):

- Keep `.cy.ts` as the default E2E extension.
- Scaffold `tsconfig.json` and a pinned `typescript` devDependency in `jenkins-custom/e2e-test-scripts/`.
- Provide a `tsc --noEmit` type-check path.
- Make `generateCypressE2ETest` call `resolveE2EFileName` instead of repeating its logic.
- Add a test that generates a spec in a clean workspace and runs and type-checks it.

## 2. Background

Problem (from the ticket, confirmed by reading the code, not reproduced): `generateCypressE2ETest` writes `<targetForm>.cy.ts`. The scaffold step writes only `cypress.config.js`, `cypress/support/` and the SVY-21619 measurement support. No `tsconfig.json`, TypeScript or `package.json` is written, so Cypress cannot compile the `.ts` spec on the first run.

Where the code lives:

| Concern | Repo | File |
|---|---|---|
| Generator tool, inline file-name logic (lines ~1277-1280), `resolveE2EFileName` (~1384), config scaffold (~1305-1333) | Servoy-Copilot | `bundles/com.servoy.eclipse.developer.mcp/src/com/servoy/eclipse/developer/mcp/servers/ServoyTestingServer.java` |
| Scaffold helpers (`CypressSupportScaffold.ensureMeasurementSupport`, `setupNodeEventsDeclaration`) | servoy-eclipse | `com.servoy.eclipse.cypress/src/com/servoy/eclipse/cypress/services/CypressSupportScaffold.java` |
| Runner, Cypress install, `DEFAULT_CYPRESS_VERSION = "^15.13.1"` | servoy-eclipse | `com.servoy.eclipse.cypress/src/com/servoy/eclipse/cypress/services/FormSpecRunner.java` |

How dependencies get installed today (read from `FormSpecRunner`):

- `ensureProjectCypressInstalled(scriptsDir)` (~line 1092) only runs a package install in `jenkins-custom/e2e-test-scripts` when a `package.json` already exists there AND it contains `"cypress"` AND `node_modules/.bin/cypress` is missing. The scaffold writes no `package.json`, so this path is not taken in a clean workspace.
- Otherwise `ensureCypressInstalled(cypressDir)` (~line 1139) installs Cypress into an internal directory under `.metadata`, with a generated `package.json` containing only `cypress`. TypeScript is not installed there either.

Compatible TypeScript range (from the Cypress TypeScript docs, https://docs.cypress.io/app/tooling/typescript-support, History table): Cypress needs TypeScript 5.x, 6.x or 7.x. TS 6.0 support was added in Cypress 15.14.0 and TS 7.0 support in 15.19.0. So both CI Cypress 15.21.2 and local 16.2.0 support TS 5, 6 and 7. The docs recommend a `tsconfig.json` in the cypress folder with `"types": ["cypress", "node"]`, `target` `es6`, `lib` `["es6","dom"]`, `include` `["**/*.ts"]`.
The npm registry's latest `typescript` is 7.0.2 at the time of writing. I did not run Cypress against any version, so the pin below is a recommendation to be verified by the test in 4.5.

Cypress transpiles only. It does not type-check, so `tsc --noEmit` is a separate step. Today the generated spec content is mostly untyped JS-compatible code, so a type check would pass trivially. It becomes meaningful once `types: ["cypress"]` is in place and the custom commands (`measureAtViewport`, `measureContainer`, `cy.login`) are declared (see 3.4).

## 3. Design

### 3.1 Git history (carried over from triage)

- `resolveE2EFileName` and the `.cy.ts` default come from SVY-21102 (Servoy-Copilot `docs/SVY-21102-cypress-e2e-ting-selectors.spec.md`, section 3.1, "Gap A": default extension changed to `.cy.ts` because the `E2E-Tester` agent skill in `skill4servoy/.opencode/agents/E2E-Tester.md` writes only `.cy.ts`; "Gap B" added `cy.ts` to the specPattern). So `.cy.ts` is a deliberate design requirement; switching to `.cy.js` (the ticket's own pick) would reintroduce the skill mismatch and is rejected.
- `git log -S"resolveE2EFileName"` in servoy-eclipse returns only unrelated commits. The code was never in this repo. I did not run blame in Servoy-Copilot, so no commit hash is cited.
- Related issues: SVY-21102 (caused by), SVY-21525 (tool description says `.cy.js` but runner also resolves `.cy.ts`; in review, overlaps with the description edit here), SVY-21619 (stale-config pattern reused here), SVY-21665.

### 3.2 File-name resolution

`generateCypressE2ETest` calls `resolveE2EFileName(outputFileName, targetForm)` and the inline copy is deleted. Behaviour stays identical (default `<targetForm>.cy.ts`; names not ending in `.cy.js`/`.cy.ts` get `.cy.ts` after stripping a trailing `.js`/`.ts`). Existing `ServoyTestingServerTest` cases (~lines 926-960, ~1473) stay valid.

### 3.3 TypeScript scaffold in `jenkins-custom/e2e-test-scripts/`

A new pure helper `CypressTypeScriptScaffold` (servoy-eclipse, `com.servoy.eclipse.cypress.services`, next to `CypressSupportScaffold`) with `ensureTypeScriptSupport(Path scriptsRoot)`. Keeping it in servoy-eclipse makes it plain-JUnit testable and lets `FormSpecGenerator` reuse it later. Servoy-Copilot calls it right after `ensureMeasurementSupport`.

It writes, only when missing or stale (same idempotent, never-clobber-user-edits approach as SVY-21619):

- `tsconfig.json` in `scriptsRoot`:
  ```json
  {
    "compilerOptions": {
      "target": "es2020",
      "lib": ["es2020", "dom"],
      "module": "commonjs",
      "moduleResolution": "node",
      "strict": true,
      "noEmit": true,
      "skipLibCheck": true,
      "sourceMap": true,
      "types": ["cypress", "node"]
    },
    "include": ["cypress/**/*.ts", "cypress/support/**/*.d.ts"]
  }
  ```
  Placed at `scriptsRoot` (not under `cypress/`) so both the specs and `cypress.config.js`-adjacent files resolve it, and so `tsc -p` works from the folder that has the `package.json`. `module: commonjs` matches the scaffolded `cypress.config.js` (CommonJS `module.exports`), per the Cypress docs on aligning module format. `skipLibCheck` avoids unrelated `@types` conflicts. Staleness rule: rewrite only when the file is missing, unreadable, or lacks `"cypress"` in `types`. A user-edited tsconfig that still lists `cypress` is left alone.
- `package.json` in `scriptsRoot` when missing. Minimal content: `private: true`, `devDependencies` with `cypress` (same version string as `FormSpecRunner.DEFAULT_CYPRESS_VERSION`), `typescript` (pinned, see 3.5), `@types/node`, and `scripts.typecheck = "tsc --noEmit -p tsconfig.json"`. When a `package.json` already exists, merge in only the missing `typescript`/`@types/node` devDependencies and the `typecheck` script. Never touch other fields or existing versions.
- A `.gitignore` entry for `node_modules/` if absent (reuse the idempotent `ensureGitignoreEntry` approach).

Side effect to handle: writing a `package.json` with `cypress` makes `ensureProjectCypressInstalled` take the project-local path (package install in the scripts dir) instead of the internal `.metadata` install. That is the intended behaviour, because the project-local install is the only place `typescript` and `@types/node` get installed and found by Cypress. It must be called out in the test (4.5) and tested on Windows and CI. If the existing project-local trigger condition (`node_modules/.bin/cypress` missing) is false but `typescript` is missing, install would not run. So the check in `doEnsureProjectCypressInstalled` also tests for `node_modules/typescript` (see 4.3).

### 3.4 Typing the generated output and support files

For `tsc --noEmit` to be a real check:

- Generated specs must not rely on untyped globals. Custom commands used by generated specs (`cy.login`, `cy.measureAtViewport`, `cy.measureContainer`) get declarations in a scaffolded `cypress/support/index.d.ts` (ambient, no imports, `declare namespace Cypress { interface Chainable { ... } }`), included by the tsconfig `include`. Declarations are written together with the command definitions (`CypressSupportScaffold`, `CypressLoginSupport.writeLoginCommand`) and use the same sentinel/merge idempotency.
- The generated spec content (`navigationService.generateCypressTestContent`, Servoy-Copilot) is reviewed for implicit-`any` or untyped callbacks under `strict: true`; fix in the generator where needed. Decision: start with `strict: true` and relax to `noImplicitAny: false` only if the generated output cannot be made clean cheaply (see open question 3).
- The existing support files `cypress/support/e2e.js` and `commands.js` stay JS (not converted in this change). Because they are `.js`, `allowJs` is NOT enabled. They are not type-checked, only the `.ts` specs and `.d.ts` declarations are.

### 3.5 TypeScript version pin

Docs say Cypress 15.21.2 and 16.2.0 both support TS 5, 6 and 7. Recommendation: pin the conservative, widely used `typescript` 5.9.x (exact version, `npm view typescript@5.9 version` at implementation time), not 7.x. Reason: TS 7 is the new native compiler and its `tsc` behaviour/flags and `types` defaulting differ; it adds risk for no benefit here. The pin lives in one Java constant (`CypressTypeScriptScaffold.TYPESCRIPT_VERSION`) and the 4.5 test exercises it against the real Cypress version installed. `@types/node` is pinned the same way.

### 3.6 Type-check path

- Always available: `npm run typecheck` in the scripts folder (script from 3.3).
- Automatic: after `generateCypressE2ETest` writes the spec, it runs the type check and appends the result to the tool output ("Type check: OK" or the `tsc` diagnostics) so the AI can fix errors. It uses the same node/npm discovery as `FormSpecRunner` (`resolveNodeTools`, `runProcess`). If `node_modules/typescript` is not installed yet, the step is skipped with a one-line note ("Type check skipped: dependencies not installed yet, they are installed on first E2E run") rather than triggering a multi-minute install inside the generate call. Type errors do NOT fail generation, they are reported.
- Running specs (`testE2E` / `showAndTestE2E`) does not run `tsc` (Cypress only transpiles). Not changed.

A small reusable method on `FormSpecRunner` (servoy-eclipse), `String typeCheckE2E(Path scriptsDir)`, wraps the process call and returns `null` on success or the diagnostics text. Servoy-Copilot calls it.

### 3.7 `.cy.ts` and `.cy.js` coexistence

Read from `FormSpecRunner` (~lines 932-983), not tested: when the exact name does not match, the chain tries `<targetForm>.cy.js` before `<targetForm>.cy.ts` (both in the solution subdir and in the base dir); the recursive fallback takes the first match of either extension. So if both `foo.cy.js` and `foo.cy.ts` exist, `.cy.js` wins silently. Since the default is now `.cy.ts`, an old `.cy.js` can shadow a new `.cy.ts`.
Change: when both exist for the same base name, the generator warns in its output, and the runner prefers `.cy.ts` (swap the order at ~939/943 and ~954/958, plus a deterministic order in the recursive lookup at ~972). `CypressTestDiscoveryService` (~line 134) already keys on the base name with the suffix stripped, so duplicates need a plain-JUnit test to confirm they are listed once, with a defined winner. This change is small but affects behaviour, so it is flagged as open question 4 for confirmation. If the owner declines, only the warning is kept.

## 4. Implementation plan

Repo and order. Servoy-eclipse changes ship first because Servoy-Copilot depends on them (bundle dependency, no cross-repo test dependency).

1. **servoy-eclipse** — new `com.servoy.eclipse.cypress/src/com/servoy/eclipse/cypress/services/CypressTypeScriptScaffold.java`:
   - `TYPESCRIPT_VERSION`, `TYPES_NODE_VERSION` constants.
   - `ensureTypeScriptSupport(Path scriptsRoot)`: tsconfig, package.json create/merge, `.gitignore`, `cypress/support/index.d.ts` declarations (3.3, 3.4).
   - Package-private pure helpers for the JSON content so they can be unit tested.
   - Edit files through `eclipse-coder` tools (AGENTS.md). MANIFEST.MF needs no change unless a JSON library is not already imported. Write JSON by string building as `FormSpecRunner` does, to avoid a new dependency.
2. **servoy-eclipse** — `CypressSupportScaffold.java` / login scaffold: emit the `Chainable` declarations for `measureAtViewport`, `measureContainer` and `cy.login` (3.4).
3. **servoy-eclipse** — `FormSpecRunner.java`:
   - `doEnsureProjectCypressInstalled`: also trigger the package install when `node_modules/typescript` is missing and `package.json` lists `typescript`.
   - Add `typeCheckE2E(Path scriptsDir)` (3.6).
   - Prefer `.cy.ts` over `.cy.js` in the E2E resolution chain (3.7), subject to open question 4.
4. **Servoy-Copilot** — `ServoyTestingServer.java`:
   - Replace the inline file-name code (lines ~1277-1280) with `resolveE2EFileName(outputFileName, targetForm)`.
   - After `ensureMeasurementSupport(scriptsDir)` (~line 1354) call `CypressTypeScriptScaffold.ensureTypeScriptSupport(scriptsDir)`.
   - After writing the spec, call `typeCheckE2E` and append the result to the response; add the warning when a same-named `.cy.js` exists (3.6, 3.7).
   - Update the tool description (~lines 1202-1216): mention `tsconfig.json`/`typescript` scaffolding and the type check, and fix the `.cy.js` wording (coordinate with SVY-21525).
   - Review `generateCypressTestContent` output for strict-mode type errors (3.4).
5. **Tests**
   - servoy-eclipse `com.servoy.eclipse.cypress.tests`, package `com.servoy.eclipse.cypress.plainjunit` (JUnit 6, run with `eclipse-ide` `runJUnitTests`, `junitVersion: "6"`): `CypressTypeScriptScaffoldTest` on a temp dir:
     - clean dir produces `tsconfig.json` with `types` containing `cypress`, `package.json` with pinned `typescript` and the `typecheck` script, `.gitignore` entry, `index.d.ts`.
     - existing `package.json` with other fields keeps them and only gains the missing entries.
     - existing tsconfig containing `cypress` is not rewritten; one without it is.
     - second run changes nothing (idempotent).
   - servoy-eclipse plain test for the `.cy.ts`/`.cy.js` preference and discovery de-duplication (3.7), if confirmed.
   - Servoy-Copilot `ServoyTestingServerTest`: assert `generateCypressE2ETest` and `resolveE2EFileName` agree for default, `.js`, `.ts` and `.cy.js` names (no inline copy left).
   - **End-to-end test (the gap in SVY-21102's tests):** an `integrationpde` test (package `...integrationpde`, run with `eclipse-pde` `runJUnitPluginTests`, launcher `/com.servoy.eclipse.core.tests/PDEIntegrationTestsBase.launch`; in the Servoy-Copilot repo its own `PDEIntegrationTestsBaseCopy.launch` and `Copy`-suffixed base classes per AGENTS.md) that, in a clean workspace with no `jenkins-custom`: generates an E2E spec, runs `npm install` via the runner, asserts `tsc --noEmit` exits 0 with the pinned TypeScript, then runs the spec through `FormSpecRunner` and asserts it reaches a Cypress result (pass/fail of the assertions, not `TsConfigNotFoundError`/`TypeScriptNotFoundError`). Per AGENTS.md: no `Assume` skips, and assertions must pin one outcome. Run once with Cypress 15.21.2 (CI) and once with 16.2.0 (local) to verify the version matrix.
6. **Verify**: `getCompilationErrors` after each edit; Spotbugs top two severities must be clean in new code; commit subjects contain `SVY-21802` and end with ` [ai]`. Ask permission before every commit (AGENTS.md).

## 5. Acceptance criteria

- [ ] In a clean workspace, `generateCypressE2ETest` produces `<form>.cy.ts` and `testE2E` runs it without `TsConfigNotFoundError` or `TypeScriptNotFoundError`.
- [ ] `jenkins-custom/e2e-test-scripts/` gets `tsconfig.json` (`types` includes `cypress`), a `package.json` with pinned `typescript` and `@types/node`, and a `typecheck` script. Re-running changes nothing, and user edits to an existing `package.json`/`tsconfig.json` are kept.
- [ ] `npm run typecheck` (`tsc --noEmit`) passes on a freshly generated spec, including specs using `cy.login`, `measureAtViewport`, `measureContainer`.
- [ ] `generateCypressE2ETest` appends the type-check result (or an explicit "skipped" note) to its output, and type errors do not abort generation.
- [ ] `generateCypressE2ETest` uses `resolveE2EFileName`. No duplicate file-name logic remains.
- [ ] The default stays `.cy.ts`. Explicit `.cy.js` names still work.
- [ ] When `foo.cy.js` and `foo.cy.ts` both exist, the generator warns and the runner picks the documented winner (pending open question 4).
- [ ] The pinned TypeScript works with Cypress 15.21.2 and 16.2.0 (verified by the integration test).
- [ ] Plain-JUnit tests for the scaffold pass. The end-to-end test generates, type-checks and runs a spec in a clean workspace.
- [ ] Tool description updated to match the new behaviour.

## 6. Out of scope

- Switching the default to `.cy.js` or a workspace-dependent hybrid default (rejected in triage, Approaches 2 and 4).
- Converting existing `.cy.js` specs, `cypress.config.js`, or the support files to TypeScript.
- Form specs (`.spec.cy.js` / `.spec.cy.ts` in `cy-form/`, `FormSpecGenerator`). The new scaffold helper is reusable there but is not wired in.
- Running `tsc` as part of `testE2E` / `showAndTestE2E`.
- Changes to the `E2E-Tester` skill in `skill4servoy` (it already writes `.cy.ts`).
- Upgrading `DEFAULT_CYPRESS_VERSION` or moving to TypeScript 7.

## 7. Open questions

| Question | Owner | Status |
|---|---|---|
| Which TypeScript pin: conservative 5.9.x (recommended) or newer 6.x/7.x? Docs confirm 5, 6 and 7 for Cypress 15.19+ and 16, but I did not run Cypress against them. | Developer (to confirm) | Proposed 5.9.x; verify exact version with `npm view` and the 4.5 test |
| Is installing dependencies into `jenkins-custom/e2e-test-scripts` (new `package.json`, project-local install, `node_modules` there) acceptable instead of the internal `.metadata` install? It changes which install path runs. | Developer / Jenkins owner | Open |
| Can the generated spec content be made clean under `strict: true`, or should the tsconfig start with `noImplicitAny: false`? Not checked against `generateCypressTestContent`. | Developer | Open, decide while implementing 4.4 |
| Should the runner prefer `.cy.ts` over `.cy.js` when both exist? Today `.cy.js` wins (read, not tested). | Developer | Open |
| Does the Jenkins E2E job already run `npm install` in `e2e-test-scripts`, or does it rely on the internal install? Not checked, and it could clash with the new `package.json`. | Jenkins owner | Open |
| Merge overlap with SVY-21525 (tool description wording). | Developer | Open |
