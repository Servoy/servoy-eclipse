# Review Summary — SVY-21486: NG client tries to look up ScriptMethod for events with uuid -1 (legacy NONE value)

**Risk: MODERATE.** `FormElement.getHandlers` no longer advertises form-level focus handlers for legacy "-1"/"0" ids unless a listener exists when the component JSON is generated, so a listener added later may never fire (verified in code, runtime effect not verified).

**Reviewed scope:** repo `servoy-client`, branch `lts_2026`, commits `2a741bebb0`, `8bbd6233c3`, `44b1c58d04` (author Johan Compagner).

## Release target
Fix Versions `2026.9.0` and `2026.3.2 LTS`: **MATCH**. Tags `2026.9.0` and `2026.3.2` in servoy-client both contain all three commits. They are also on `release` and `master`.

## Manual test plan
**Verifying the fix**
1. Use a solution whose .frm files have -1 (and one with 0) for a component's `onAction` and `onDataChange`. Open the form in the NG client and trigger those events.
2. The server log must have no "Couldn't find the ScriptMethod ... uuid: -1" warning.
3. The handler list in the component JSON sent over the websocket must not contain handlers whose value is -1, 0, "-1" or "0".

**Regression checks**
1. Events with a valid method id still run: `onAction`, `onDataChange`, focus gained/lost.
2. Legacy form with -1 form-level focus methods and a listener added in `onShow`: the listener must fire.
3. Same form, with an `onElementFocusGained` listener added later from a button, after the form has rendered. Check whether it fires and compare with a build from before `2a741bebb0`.
4. Repeat check 3 with a component-type or nested child element.
5. Load a form with a -1 focus method and no listener. There must be no `IllegalArgumentException: Unknown event onFocusGainedMethodID`.

The manual test plan was posted to the Jira case.

## Possible improvements / follow-ups
- Decide whether `getHandlers` should advertise the form-level focus handler for "-1"/"0" forms when a listener is added after the JSON was generated (`FormElement.java` ~700-745).
- The no-argument `getHandlers()` (application = null; used by `ComponentPropertyType` and `ComponentTypeSabloValue`) never advertises -1/0 form focus handlers. Unverified whether those children use them.
- The Jira description (only add form-level focus/dataChange ids when valid) differs from the final `ComponentFactory` behaviour, which always registers them. Align one with the other.
- `IExecutingEnviroment` and `EventType` imports in `ComponentFactory` are now unused.
- No tests cover `isValidMethodID`, `getHandlers` or `EventExecutor` with -1/0 values.
- Not verified: runtime behaviour, the Angular consumer, compilation, Spotbugs.
