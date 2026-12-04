# Triage Report — SVY-21802
**Subject:** MCP: generateCypressE2ETest defaults to .cy.ts (SVY-21102), but nothing provides tsconfig.json or TypeScript, so the first E2E run fails with TsConfigNotFoundError [AI]
**Verdict:** PROCEED

## Reported problem
`generateCypressE2ETest` writes `<targetForm>.cy.ts` by default. Nothing scaffolds a `tsconfig.json` or installs TypeScript, so the first `testE2E` / `showAndTestE2E` run in a fresh workspace fails with `TsConfigNotFoundError` or `TypeScriptNotFoundError` before any test runs. There is also a second issue: `resolveE2EFileName` is public static but `generateCypressE2ETest` repeats its logic inline.

## Root-cause assessment
Both claims are confirmed by reading the code. The code lives in the **Servoy-Copilot** repo, not in servoy-eclipse. The file is `bundles/com.servoy.eclipse.developer.mcp/src/com/servoy/eclipse/developer/mcp/servers/ServoyTestingServer.java`.
- `generateCypressE2ETest` (line ~1217) builds the file name inline at lines ~1277-1280. That logic defaults to `targetForm + ".cy.ts"` and forces a `.cy.ts` suffix when the name has no `.cy.js`/`.cy.ts` suffix.
- `resolveE2EFileName` (line ~1384) is a character-for-character copy of that logic. It is only called from tests (`ServoyTestingServerTest`, lines ~926-960 and ~1473). The two copies can drift, as the ticket says.
- The scaffold step (line ~1305-1311) writes only `cypress.config.js` and `cypress/support/`. A grep for `tsconfig`, `typescript` and `package.json` in the class finds nothing, so no tsconfig or TypeScript is provided.
- The reader and runner side already handles both `.cy.js` and `.cy.ts`: `FormSpecRunner`, `CypressTestDiscoveryService`, `CypressTestResultsView` and `listE2ETests`. Only the generator default and the missing scaffolding are at fault.

I did not run Cypress. The `TsConfigNotFoundError` / `TypeScriptNotFoundError` behaviour comes from the ticket and from my knowledge of Cypress. I did not reproduce it.

## Ticket premise check
- The problem is real and sits in the Servoy-Copilot MCP server code. It is not in servoy-eclipse code. No `.cy.ts` generator exists in this repo.
- The ticket says SVY-21102 "required `*.cy.ts` in its acceptance criteria". The SVY-21102 spec (`Servoy-Copilot/docs/SVY-21102-cypress-e2e-ting-selectors.spec.md`, "Gap A") makes `.cy.ts` the default deliberately. The reason given is that the `E2E-Tester` agent skill (`skill4servoy/.opencode/agents/E2E-Tester.md`) writes only `.cy.ts`, and the Java default `.cy.js` mismatched it. So `.cy.ts` is a real design requirement, not only wording. This answers the ticket's first open question.
- The ticket's own preferred fix, switching to `.cy.js`, would bring back the mismatch with the E2E-Tester skill that Gap A fixed. It would also need a skill change, which the ticket does not mention.
- User context (authoritative): TypeScript is preferred if the generator can use a TypeScript compiler to check the types. That settles the ticket's "decision" point in favour of keeping `.cy.ts`, and it adds a requirement: the generated output must be type-checkable.
- Caveat on type checking: Cypress does not type-check specs when it runs them. It transpiles only. Type checking needs TypeScript installed, a `tsconfig.json` with `types: ["cypress"]`, and a separate `tsc --noEmit` run. The generator would have to trigger that run, for example as a post-generation validation step or an npm script. The generated content is currently plain JavaScript with no types, so a check would pass trivially unless the generator emits typed code.
- I could not verify which TypeScript versions work with Cypress 15.21.2 (CI) and 16.2.0 (local). This is the ticket's third open question and needs a quick check against the Cypress docs and release notes before pinning.

## Approaches considered
1. **No code change needed.** Not viable. The first E2E run fails in a fresh workspace.
2. **Switch the default to `.cy.js`** (the ticket's own pick).
   - Pros: no dependency, smallest change.
   - Cons: contradicts SVY-21102 and the E2E-Tester skill (which writes `.cy.ts`), and needs a skill change. It also gives up the type checking the user prefers.
3. **Keep `.cy.ts` and scaffold TypeScript support** (recommended, matches the user context).
   - Write a minimal `tsconfig.json` in `jenkins-custom/e2e-test-scripts/cypress/` (or its parent) if missing, with `types: ["cypress"]`, `noEmit` and `include` for the e2e/support folders.
   - Add `typescript` to the devDependencies of the scripts folder's `package.json`, pinned to a version confirmed against Cypress 15.21.2 and 16.2.0.
   - Optionally add a `tsc --noEmit` validation step or script so the generated specs are checked.
   - Make `generateCypressE2ETest` call `resolveE2EFileName`.
   - Pros: it keeps the SVY-21102 design and gives the user type checking.
   - Cons: more scaffolding, one more dependency, and a version matrix to verify. Needs an npm install in the scripts folder if one is not already run (not checked how that folder is installed today).
4. **Hybrid: default `.cy.ts` only when TypeScript and a tsconfig are detected, otherwise `.cy.js`.**
   - Pros: it never fails on first run.
   - Cons: the default becomes workspace-dependent and the E2E-Tester skill can no longer assume `.cy.ts`.

## Recommendation
PROCEED with approach 3, as the user context prefers TypeScript when the generator can type check.
- Always make `generateCypressE2ETest` call `resolveE2EFileName` and remove the inline copy.
- Scaffold `tsconfig.json` and the TypeScript devDependency when missing, the same way `cypress.config.js` is scaffolded (including a staleness check like SVY-21619).
- Add the `tsc --noEmit` check as the type-check path.
- Add a test that generates a spec in a clean workspace and actually runs it (and type-checks it). The existing SVY-21102 tests did not do this.
- Before implementing:
  - Confirm the compatible TypeScript range for Cypress 15.21.2 and 16.2.0 (TypeScript 7 is only confirmed for Cypress 16 per the ticket).
  - Decide the behaviour when `foo.cy.ts` and `foo.cy.js` both exist for one form. Discovery resolves by name, so check which one `FormSpecRunner` picks (lines ~932-972 of `FormSpecRunner.java` prefer `.cy.ts` in the exact-match chain, but this was not tested).
- The change lands in the Servoy-Copilot repo. Cross-check the `servoy-eclipse` `FormSpecRunner` and `CypressTestDiscoveryService` only for the `.ts`/`.js` coexistence question.

## Git history findings
- `git log -S"resolveE2EFileName"` in servoy-eclipse returns only unrelated commits. The code was never in this repo.
- The `.cy.ts` default and `resolveE2EFileName` came from SVY-21102. Its spec is in `Servoy-Copilot/docs/SVY-21102-cypress-e2e-ting-selectors.spec.md`: section 3.1 says "Default E2E file extension changed to `.cy.ts` (Gap A)" and Gap B added `cy.ts` to the specPattern. I did not run git blame in the Servoy-Copilot repo for a precise commit hash.
- Linked issues: SVY-21102 (caused by), SVY-21525 (tool description says `.cy.js` but the runner also resolves `.cy.ts`), SVY-21619 and SVY-21665 (relates). SVY-21525 is in review, so the description fix may overlap with the description change here.
