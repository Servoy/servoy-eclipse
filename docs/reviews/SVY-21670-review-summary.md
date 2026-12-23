# Review Summary - SVY-21670

**Risk: MODERATE.** The exception class, message and top stack frame now go out in the HTTP 500 body of the unauthenticated `/formtemplate` route (`FormTemplateHttpEndpoint.java:131`), and nobody has confirmed that the Developer's Tomcat listens only on loopback.

Issue: getFormLayout reports a timeout for a form that actually failed with an exception.

Scope reviewed:
- servoy-eclipse `136f013279` on `lts_2026` (also on `release` and `master`)
- Servoy-Copilot `c9eb9e5f` on `master`

Release target: MATCH. Both commits are in tags `2026.3.3` and `2026.12_RC1`. Servoy-Copilot has no `lts_*` branch. Jira still lists `2026.3.3 LTS` as unreleased although tag `2026.3.3` exists.

## Manual test plan

**Verifying the fix**
1. Break a form with a List Form Component: set `containedForm` to the string `"<form name>"` instead of `{"svy_form": "<UUID>"}`.
2. Call `getFormLayout` for that form. Expect "failed to load ... (this is not a timeout)", HTTP 500, the exception class and message, and a pointer to the Developer log.
3. Open `http://127.0.0.1:<port>/formtemplate/<form>.html`. The message is one line, at most about 500 characters.
4. Check that the Developer log still has the full stack trace.

**Regression checks**
1. `getFormLayout` on a healthy form: normal result, no extra request.
2. Force a real timeout on a healthy form: the old timeout message stays.
3. Request `/formtemplate/<non-existing form>.html`: HTTP 404 "Form not found".
4. Two concurrent `getFormLayout` calls with one broken form and a short `timeoutSeconds`: note whether the second reports "Another getFormLayout render is still in progress".
5. Check from another machine whether a failing `/formtemplate` URL is reachable.

The manual test plan was posted to the Jira issue (comment 236064).

## Possible improvements / follow-ups
- Confirm the Developer's Tomcat connector binds to loopback only. If not, limit the detail (drop the `at <frame>` part, or restrict to loopback callers).
- The agent-instruction change (read the server log) and the reviewer rule (no PASS when the log shows an exception) from the issue were not implemented. Confirm that closing the case on the tool change alone is intended.
- The probe runs inside the `renderLock`, so a queued `getFormLayout` call can wait up to about 7 s longer after a timeout.
- A second request after a slow render can see a different server state (solution edit, Angular build giving 503) and report "not a timeout".
- The extracted error text goes verbatim into the agent's context (at most 500 characters).
- No automated test covers `describeFailure` or the timeout wiring in `getFormLayout`.
- Javadoc of `describeFailure` says "HTTP status message", but the text ends up in the Tomcat error page body.
