# Spec: SVY-21854 — Wrong order after dnd from palette of a row and column

## 1. Goal
When a "row & column" is dropped from the palette at the bottom of a responsive form that extends another form (or into a container that is inherited from a super form), the new row must get an ordering counter above all existing rows, including the inherited ones. Today it gets counter 1 and sorts above the inherited rows. The same must hold for the Outline "add" menu and the "add template" path.

## 2. Background

### 2.1 Reported problem
Responsive form `resp1` has `container1` with two rows with counters `3,3` and `4,4`. A child form of `resp1` has no own children. Dropping a row & column at the bottom of the child form and saving puts the new row above the inherited rows. The ticket proposes no fix (Minor, fix version 2027.3, component Developer).

### 2.2 Root cause (from `docs/SVY-21854-triage.md`, authoritative)
`AddContainerCommand.computeNextLayoutContainerIndex(IPersist)` (`com.servoy.eclipse.designer/src/com/servoy/eclipse/designer/editor/commands/AddContainerCommand.java`, ~line 569) computes max+1 over the parent's OWN children only. `AbstractBase.getAllObjects()` / `getAllObjectsAsList()` do not follow `extendsID`, so for a child form with no own children the result is 1 (`maxLocation` stays 0). The user confirmed by debugging that the flattened form / `FlattenedSolution` must be used.

Same defect (own-children-only counting):
- `AddContainerCommand` CSS-position branch of the same method: `((LayoutContainer)parent).getAllObjectsAsList().size()`.
- `AddContainerCommand` "add template" path (~line 199): `parentPersist.getAllObjectsAsList().size()`.

Callers of `computeNextLayoutContainerIndex`:
- `CreateComponentCommand` ~line 596 (palette bottom drop), parent is `parentSupportingElements`, the `form` field is the edited form.
- `AddContainerCommand` ~line 194 (Outline add), parent is `persistContext.getPersist()`.
- `AddContainerCommandComputeNextIndexTest` (existing unit test).

Not affected: `CreateComponentCommand.getLocationAndShiftSiblings` and the other flattened usages already use the flattened persist.

### 2.3 Pattern to follow
```java
PersistHelper.getFlattenedPersist(ModelUtils.getEditingFlattenedSolution(form), form, parent).getAllObjects();
```
`PersistHelper.getFlattenedPersist(FlattenedSolution, Form, ISupportChilds)` maps a `Form` to its `FlattenedForm`, and a `LayoutContainer` / `CSSPositionLayoutContainer` to `FlattenedLayoutContainer` / `FlattenedCSSPositionLayoutContainer` built on the flattened form of the given context form. It returns the persist itself if already flattened. `FlattenedLayoutContainer` extends `LayoutContainer`, so the existing `instanceof ISupportFormElements` and `LayoutContainer` casts still hold.

### 2.4 Git history
`computeNextLayoutContainerIndex` history: SVY-9134, SVY-8816, SVY-17291, SVY-19787, and `e22c704b6` (SVY-21386, 2026-09-23, only made it `public static`). SVY-21386 made the palette bottom-drop use this helper (before, a raw pixel coordinate was stored), which exposed the bug on extended forms. The Outline path always had the limitation. `docs/SVY-21386-*.md` and its test do not cover inheritance.

The user confirmed at runtime that reverting `e22c704b6` makes SVY-21854 disappear (and reintroduces SVY-21386). So the helper must stay and be fixed, not reverted: this spec keeps the SVY-21386 behaviour and makes it count inherited children.

## 3. Design

### 3.1 Approved approach (Approach 1)
Make the helper work on the flattened parent, with the edited `Form` as context.

New API in `AddContainerCommand`:
```java
public static int computeNextLayoutContainerIndex(Form form, IPersist parent)
{
	return computeNextLayoutContainerIndex(ModelUtils.getEditingFlattenedSolution(form), form, parent);
}

// seam for unit tests: no ServoyModel needed
static int computeNextLayoutContainerIndex(FlattenedSolution flattenedSolution, Form form, IPersist parent)
```
Rationale for the seam: `ModelUtils.getEditingFlattenedSolution` needs `ServoyModelFinder` / a `ServoyProject`, which do not exist in a plain unit test. The package-private overload takes the `FlattenedSolution` directly (tests use `DesignerTestSolution.flattened(solution)`). Package-private is allowed since the test sits in the same package in the fragment.

Body of the overload:
1. Compute `flattenedParent`: if `flattenedSolution != null && form != null && parent instanceof ISupportChilds`, use `PersistHelper.getFlattenedPersist(flattenedSolution, form, (ISupportChilds)parent)`; otherwise fall back to `parent` itself (keeps old behaviour when no editing flattened solution is available, e.g. a form not in the model).
2. CSS-position branch: keep the decision on the ORIGINAL `parent.getAncestor(IRepository.CSSPOS_LAYOUTCONTAINERS) != null`, then return `((LayoutContainer)flattenedParent).getAllObjectsAsList().size()`. Verified during implementation and code review: the flattened wrappers load the hierarchy children (inherited plus own) in `fill()`, so `getAllObjectsAsList()` includes the inherited children and no `getAllObjects()` fallback is needed.
3. Normal branch: iterate `((ISupportFormElements)flattenedParent).getAllObjects()` and take max of x/y over `ISupportBounds` children, return `max + 1` (unchanged logic).

Remove the old single-argument `computeNextLayoutContainerIndex(IPersist)` (only two production callers and one test), so no caller can silently keep the own-children-only behaviour.

### 3.2 Callers
- `CreateComponentCommand` ~line 596: `AddContainerCommand.computeNextLayoutContainerIndex(form, parentSupportingElements)`, `form` being the edited form field. The code around it (SVY-21386 three-way decision: right sibling / responsive or CSS-position bottom drop / absolute layout, and `new Point(index, index)`) stays unchanged.
- `AddContainerCommand` ~line 194 (Outline add): pass `activeEditor.getForm()` (already used a few lines above at `showDataproviderDialog`) with `persistContext.getPersist()`. It must be the edited form, not the form that owns an inherited persist, because an inherited parent is flattened against the edited form's `extendsMap`.
- Template path ~line 199: `int x = parentPersist.getAllObjectsAsList().size();` becomes the child count of the flattened parent (same count semantics as today, `x + 1` is passed to `ElementFactory.applyTemplate`), through a private helper `countFlattenedChildren(FlattenedSolution, Form, AbstractContainer)` that wraps `parentPersist` with the same null fallback and returns `getAllObjectsAsList().size()`. Do not switch the template path to max+1; that would change its existing semantics and is out of scope.

### 3.3 Unchanged behaviour
- Non-responsive (absolute layout) drops keep `args.getLocation()`.
- Right-sibling drops (`getLocationAndShiftSiblings`) unchanged.
- Own-children-only forms (no `extendsID`) give the same result as before, since the flattened form of such a form contains the same children.

### 3.4 Alternatives rejected
- **Revert SVY-21386:** removes SVY-21854 for the ticket's data but reintroduces SVY-21386 (a bottom-dropped row stores a raw pixel coordinate that can be below the siblings' counters and sorts above them after reload). The Outline path would stay broken on extended forms.
- **Make the palette bottom drop use `getLocationAndShiftSiblings` instead:** its no-right-sibling branch uses the last child in `XY_PERSIST_COMPARATOR` order plus 1, not the max of x/y, and it does not fix the Outline or template paths. It is not combined with the chosen approach either: two rules for the same decision could return different counters for the same parent.

## 4. Implementation plan
1. `AddContainerCommand`: add `computeNextLayoutContainerIndex(Form, IPersist)` and the package-private `computeNextLayoutContainerIndex(FlattenedSolution, Form, IPersist)`; remove the old one-argument method; apply flattened parent to both branches. Add imports (`PersistHelper`, `ModelUtils`, `FlattenedSolution`, `ISupportChilds`) as needed.
2. `AddContainerCommand` Outline add (~194): pass the edited form.
3. `AddContainerCommand` template path (~199): count children of the flattened parent.
4. `CreateComponentCommand` (~596): pass `form`.
5. Adapt `AddContainerCommandComputeNextIndexTest` (`com.servoy.eclipse.designer.tests`, package `com.servoy.eclipse.designer.editor.commands`): all existing calls go to the package-private overload with `DesignerTestSolution.flattened(solution)`; `newForm()` must keep a handle on the solution. Update the class Javadoc `{@link}` to the new signature. Existing expected values (401, 11, 1, 2, 0) must stay unchanged.
6. Add new tests in the same class (new `@Nested` class `InheritedChildren`), using `DesignerTestSolution.newSolution`, `createNewForm`, `setExtendsID`, `createNewLayoutContainer`, `DesignerTestSolution.flattened`. Use names that are not Servoy/JS keywords. Create the flattened solution AFTER the persists are set up. The in-memory flattened solution does not fill `Form.extendsForm`, so call `setExtendsForm(base)` next to `setExtendsID(...)` (as `ChangeParentCommandTest` does); without it the override and CSS-position tests see no inherited children.
7. Run: `eclipse-ide runJUnitTests`, `projectName=com.servoy.eclipse.designer.tests`, `packageName=com.servoy.eclipse.designer.editor.commands`, `junitVersion="6"`. Then `getCompilationErrors`, organize imports, format.

## 5. Acceptance criteria
- [x] Child form with no own children extending a form with rows at counters 3 and 4: helper returns 5 (was 1).
- [x] Child form with own child at counter 2 and inherited rows 3 and 4: returns 5 (max over inherited plus own).
- [x] Inherited container (rows 3 and 4 inside `container1`) overridden on the child form, with the override persist as parent: returns 5, not 1 (and not based on only the overridden children).
- [x] CSS-position branch on an extended form: parent is a CSS-position container whose children are inherited; returns the flattened child count (inherited plus own), not the own count.
- [x] Forms without inheritance give the same values as before (existing tests green and unchanged in expected values).
- [x] When no editing `FlattenedSolution` is available (null), the helper falls back to the parent's own children without throwing.
- [ ] Palette bottom drop on the child form of the ticket attachment yields a counter above the inherited rows (manual check in Developer: new row is last after save).
- [ ] Palette bottom drop on a normal responsive form (no inheritance) still stays last after save and reload (SVY-21386 scenario, manual check in Developer).
- [ ] Outline "add" and "add template" on an extended form / inherited container place the new element after the inherited ones (manual check; no automated test for these two entry points).
- [x] No compile errors in `com.servoy.eclipse.designer` and `com.servoy.eclipse.designer.tests`.
- [ ] No new Spotbugs findings of the two highest severities in modified code (not run).
- [x] Unit tests are fail-first: with the old own-children-only body, 4 of the 7 new inheritance tests fail (`childFormWithoutOwnChildren`, `ownChildBelowInherited`, `overriddenInheritedContainer`, `cssPositionOverrideCountsInheritedChildren`). Determined by reading the code in the test review, not by executing the tests against the old body. The other 3 are guards (two null-fallback tests, `ownChildAboveInherited`) and pass either way.

## 6. Out of scope
- Changing `AbstractBase.getAllObjects()` semantics.
- Switching the right-sibling or web-component drop paths (already flattened).
- Switching the template path from child-count to max+1.
- Non-responsive (absolute layout) drop behaviour.
- Absolute form with a `CSSPositionLayoutContainer` holding a plain row: a column dropped into that row can still get the raw pixel location (same condition as `getLocationAndShiftSiblings`). Noted by the code review, not introduced by this change, not verified at runtime.
- Renumbering existing rows or fixing already-saved wrong orderings.
- A runtime reproduction of the fix in Developer (verification is manual, see section 5).

## 7. Open questions
| Question | Owner | Status |
|----------|-------|--------|
| In the Outline add path, is `activeEditor.getForm()` or `persistContext.getContext()` the right context form? | Implementer | resolved: `activeEditor.getForm()`, the edited form; used for the Outline add and the template path |
| Does `FlattenedCSSPositionLayoutContainer.getAllObjectsAsList()` include inherited children (vs only `getAllObjects()`)? | Implementer | resolved: yes, the flattened wrappers load the hierarchy children in `fill()`; covered by `cssPositionOverrideCountsInheritedChildren` |
| Does `FlattenedSolution.getFlattenedForm` in the unit-test flattened solution see forms created via `createNewForm` and `setExtendsID` set after creation? | Implementer | resolved: yes if the flattened solution is created after the setup and `setExtendsForm(base)` is called next to `setExtendsID`; the in-memory flattened solution does not fill `Form.extendsForm` |
| Does the fix behave correctly in Developer for the palette, Outline and template paths on an extended form, and for SVY-21386 on a normal responsive form? | User | open (manual check) |

## 8. Status
- Implemented: `AddContainerCommand`, `CreateComponentCommand`, `AddContainerCommandComputeNextIndexTest` (12 tests: 5 adapted existing, 7 new in `InheritedChildren`).
- IDE: 0 compile errors in both projects; the test class passes 12 of 12 and the `editor.commands` package 106 of 106.
- Code review and test review (re-run on the current tree): approved, no blocking findings.
- Not done: Maven/Tycho build of `com.servoy.eclipse.designer.tests` (JaCoCo 0.8.12 is not in the local repository offline; online the `-am` chain fails resolving `sablo`), Spotbugs, and the manual checks in section 5. Jenkins or a full checkout must confirm the build.
