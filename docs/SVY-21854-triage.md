# Triage Report — SVY-21854

**Subject:** Wrong order after dnd from palette of a row and column

**Verdict:** PROCEED

## Reported problem
On a responsive form editor, with the attached solution (`row_order.servoy`): create a child form of the existing form, drag a "row & column" from the palette to the bottom of that child form and save. The new row&column is placed above the existing (inherited) rows. The ticket proposes no solution. Priority Minor, fix version 2027.3, component Developer.

The attachment (`solution.xml`) has one responsive form `resp1` with `container1` (location 1,1) holding two rows with ordering counters (`content_id 414`) `3,3` and `4,4`. The reporter's child form has no children of its own.

## User-supplied evidence (verified)
1. The user debugged the case and pointed at `AddContainerCommand.computeNextLayoutContainerIndex(IPersist)` (`com.servoy.eclipse.designer/.../editor/commands/AddContainerCommand.java:569-592`): `getAllObjects()` returns an empty iterator, `maxLocation` stays 0, the new container gets index 1.
2. The user then clarified that this happens when the parent is in an **extended** form: the parent's own `getAllObjects()` is empty because the children live in the super form(s). The method must use the flattened form / `FlattenedSolution` to see inherited children.

Points 1 and 2 are **confirmed by code reading**.

**Runtime confirmation (user A/B test):** the user reverted the code to before SVY-21386 (`e22c704b6`) and tested the ticket scenario in Developer: the bug **does not reproduce** any more. So SVY-21386 is the change that exposed SVY-21854. The revert is not a fix, because it brings back SVY-21386 (see "Approaches considered").

## Root-cause assessment
`computeNextLayoutContainerIndex` computes max+1 over the persist's OWN children only, never over the flattened (inherited + own) children.

Evidence:
- `AbstractBase.getAllObjects()` is `getAllObjectsAsList().iterator()`, and `getAllObjectsAsList()` returns the own `allobjects` list, or an empty list when it is null (`servoy-client/servoy_shared/.../AbstractBase.java:623-631`). It does not follow `extendsID`. A child `Form` that only extends another form has no own children, so the iterator is empty.
- Palette path: `CreateComponentCommand.createComponent` starts with `parentSupportingElements = form;` (line 252). With a bottom drop (no right sibling, root of the form), the parent stays the child form. Lines 588-598 then call `AddContainerCommand.computeNextLayoutContainerIndex(parentSupportingElements)` and use `new Point(index, index)`. Result: index 1 on a form whose inherited rows have counters 1, 3, 4.
- The flattened form merges inherited and own children sorted by location (`FlattenedForm`, `FORM_INDEX_WITH_HIERARCHY_COMPARATOR` for the typed iterators), so the new row (1) sorts at or before the inherited rows. That matches "moved above the existing rows".
- Same defect for a container parent: if the drop target is an inherited `LayoutContainer` (overridden on the child form via `ElementUtil.getOverridePersist`, line 261), the override only holds the overridden children in its own list. The inherited children are only visible through the flattened wrapper `FlattenedLayoutContainer` (it builds its children from `PersistHelper.getHierarchyChildren` plus the form's `extendsMap`, `servoy_shared/.../FlattenedLayoutContainer.java:33-65`).

### Callers of `computeNextLayoutContainerIndex` and how they get the parent
- `CreateComponentCommand.java:596` (palette, bottom drop): `parentSupportingElements`, either the editing `form` or the override (`getOverridePersist`) of the drop target's nearest `ISupportFormElements` ancestor. The `form` field is available.
- `AddContainerCommand.java:194` (Outline "add" menu): `persistContext.getPersist()`; `PersistContext` also carries the context form (`activeEditor.getForm()` is also in scope in that class).

### Same defect elsewhere (own-children-only index/order computation)
- `AddContainerCommand.java:573`: CSS-position branch of the same method: `((LayoutContainer)parent).getAllObjectsAsList().size()` (own children only).
- `AddContainerCommand.java:199`: the "add template" path: `parentPersist.getAllObjectsAsList().size()` with `parentPersist` the override persist, so a template added into an inherited container/child form also gets `x+1 = 1`.
- `CreateComponentCommand.java:850-928` (`getLocationAndShiftSiblings`, used for right-sibling drops and for web-component drops) is **not** affected: it already uses the flattened persist. Same for the other flattened usages (`BaseFormPlaceElementCommand:172`, `MoveInResponsiveLayoutHandler:147-148`, `ChangeParentCommand:116-149`, `MoveCommand:121`).

### Pattern to follow (flattened lookup already used for the same purpose)
`CreateComponentCommand.getLocationAndShiftSiblings` (lines 856-866):

```java
PersistHelper.getFlattenedPersist(ModelUtils.getEditingFlattenedSolution(form), form, parent).getAllObjects();
```

`PersistHelper.getFlattenedPersist(FlattenedSolution, Form parentForm, ISupportChilds persist)` (`servoy_shared/.../PersistHelper.java:1382-1406`) maps:
- a `Form` to `flattenedSolution.getFlattenedForm(form)` (a `FlattenedForm`, children include all inherited ones),
- a `CSSPositionLayoutContainer` to `FlattenedCSSPositionLayoutContainer` and any other `LayoutContainer` to `FlattenedLayoutContainer`, both built on the `FlattenedForm` of the given `parentForm`, so inherited children plus overrides are merged. It returns the persist itself if it is already flattened, and handles `WebComponent` too.

So a (possibly inherited) parent `LayoutContainer` maps to its flattened counterpart with this helper plus the edited `Form` as context. `FlattenedLayoutContainer` extends `LayoutContainer`, so the existing `instanceof ISupportFormElements` and `LayoutContainer` casts in the method still hold.

## Ticket premise check
The ticket proposes no fix. The problem is a real bug in this project's code (not user error, not third party). The scenario (child form + bottom drop) maps to exactly one root cause, so no reporter input is needed.

## Approaches considered
1. **Flattened-children index (recommended)**: change `computeNextLayoutContainerIndex` to take the edited `Form` as context, e.g. `computeNextLayoutContainerIndex(Form form, IPersist parent)`, wrap with `PersistHelper.getFlattenedPersist(ModelUtils.getEditingFlattenedSolution(form), form, (ISupportChilds)parent)` and compute both branches on the flattened result (CSS-position branch: `getAllObjectsAsList().size()` of the flattened container; normal branch: max of x/y over `ISupportBounds` children). Update both callers (`CreateComponentCommand:596` passes `form`; `AddContainerCommand:194` passes `persistContext.getContext()`/`activeEditor.getForm()`), and also fix the template path (`AddContainerCommand:199`) the same way. Pros: follows the existing pattern in `getLocationAndShiftSiblings`; keeps the SVY-21386 fix; fixes palette and outline paths and the container-in-extended-form case; small. Cons: the helper gets a new parameter (public static, only two callers plus the existing unit test, which must be adapted); needs an editing `FlattenedSolution` in tests (existing designer test solution helpers or Mockito can provide it).
2. **Reuse `getLocationAndShiftSiblings` for the no-right-sibling case in the palette path**: it already uses the flattened children and takes last+1 (lines 917-923). Pros: no new logic. Cons: uses the location of the last child after sorting with `PositionComparator.XY_PERSIST_COMPARATOR` (not max of x/y), reverses part of the SVY-21386 decision, and leaves the Outline path and the template path broken. Not combined with approach 1: two rules for the same decision could return different counters for the same parent.
3. **Revert SVY-21386** (`e22c704b6`): rejected. The user verified that the revert makes SVY-21854 disappear, but it reintroduces SVY-21386: the palette bottom drop stores the raw pixel coordinate again, which is not guaranteed to exceed the siblings' counters, so a bottom-dropped row can sort above its siblings after reload. SVY-21854 then only looks fixed because the pixel value happens to be larger than the inherited counters in the ticket's solution. The Outline path, which never counted inherited children, also stays unfixed (found by code reading, not reproduced).
4. **No code change**: rejected. The bug is reproducible from the ticket steps and the cause is confirmed in code and by the user's revert test.

## Recommendation
**PROCEED with approach 1.** It stays the recommendation after the user's revert test: it keeps the SVY-21386 behaviour (a bottom drop gets a counter above all siblings) and counts the inherited children as well, so both tickets stay fixed.
- Fix `computeNextLayoutContainerIndex` (both branches) to work on the flattened parent; update callers `CreateComponentCommand:596` and `AddContainerCommand:194`; fix `AddContainerCommand:199` (template path) the same way.
- Tests in `com.servoy.eclipse.designer.tests`, package `com.servoy.eclipse.designer.editor.commands` (next to `AddContainerCommandComputeNextIndexTest`, which has no inheritance case today): parent form with rows at counters 3 and 4, child form (`extendsID`) with no own children, expected index 5 (fails with 1 today); a container variant (inherited container overridden on the child form); the CSS-position branch variant. Use the fragment's in-memory solution helper (`DesignerTestSolution`) rather than `new` on persists.
- Risk/side checks: confirm that `FlattenedSolution.getFlattenedForm` for the editing solution reflects the in-memory persists just created (the palette code calls it right before in `getLocationAndShiftSiblings`, so it does); keep non-responsive (absolute layout) drops unchanged, since that branch keeps `args.getLocation()`.

## Git history findings
- `computeNextLayoutContainerIndex` history: `a9ec95086` (SVY-9134, 2015), `703998336` (SVY-8816, 2016), `2458f5577`/`ba873209b` (SVY-17291, 2022), `ce7e403ee` (SVY-19787, 2025), `e22c704b6` (SVY-21386, 2026-09-23). The last one only changed `private` to `public static`; the own-children-only body is unchanged.
- `e22c704b6` (SVY-21386) is the change that exposed the bug in the palette path: before it, the palette stored the raw pixel drop coordinate for a no-right-sibling drop; after it, it uses this helper, which returns 1 on an extended form with no own children. The Outline path always had the same limitation. **Confirmed at runtime by the user's revert test** (see above). The SVY-21386 test and spec/triage (`AddContainerCommandComputeNextIndexTest`, `docs/SVY-21386-*.md`) do not mention form inheritance (grep for `extend`/`inherit` found nothing).
- `AbstractBase.getAllObjects()` returning only own children is by design; no change proposed there.
- Dependency / target-platform changes: none relevant.
- Not verified in Developer: the fix itself (palette drop, Outline add and template path on an extended form). Resolved during implementation: the Outline and template paths use `activeEditor.getForm()`, the edited form, as flattening context.
