/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2026 Servoy BV

 This program is free software; you can redistribute it and/or modify it under
 the terms of the GNU Affero General Public License as published by the Free
 Software Foundation; either version 3 of the License, or (at your option) any
 later version.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License for more details.

 You should have received a copy of the GNU Affero General Public License along
 with this program; if not, see http://www.gnu.org/licenses or write to the Free
 Software Foundation,Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301
 */

package com.servoy.eclipse.designer.tests.plainjunit.editor.rfb.actions;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.List;

import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.PlatformUI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.commands.FormElementCopyCommand;
import com.servoy.eclipse.designer.editor.commands.FormElementDeleteCommand;
import com.servoy.eclipse.designer.editor.rfb.RfbVisualFormEditorDesignPage;
import com.servoy.eclipse.designer.editor.rfb.actions.CopyAction;
import com.servoy.eclipse.designer.editor.rfb.actions.CutAction;
import com.servoy.eclipse.designer.editor.rfb.actions.DeleteAction;
import com.servoy.eclipse.designer.editor.rfb.actions.FixedSelectAllAction;
import com.servoy.eclipse.designer.editor.rfb.actions.PasteAction;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.FormElementGroup;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * The delete, copy, cut, paste and select all actions of the form editor. Delete and copy make one command for the selected elements (a group
 * gives all its elements, a form itself is skipped, nothing to work on gives no command), and are enabled when there is such a command; cut is
 * enabled when both are. Paste is enabled when the designer is active and something is selected. Select all selects every element of the form,
 * or in a responsive form the children of the shown CSS position container only. The elements and the form are real; the part, the workbench and
 * the selection provider are mocks.
 */
class DeleteCopyCutPasteSelectAllActionsTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private Solution solution;
	private Form form;
	private GraphicalComponent a;
	private GraphicalComponent b;
	private MockedStatic<PlatformUI> platformStatic;
	private MockedStatic<ServoyModelFinder> finderStatic;

	@BeforeEach
	void setUp() throws Exception
	{
		solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		a = form.createNewGraphicalComponent(new Point(0, 0));
		a.setName("a");
		b = form.createNewGraphicalComponent(new Point(10, 10));
		b.setName("b");
		platformStatic = Mockito.mockStatic(PlatformUI.class, Mockito.RETURNS_DEEP_STUBS);
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		when(project.getEditingSolution()).thenReturn(solution);
		when(project.getSolution()).thenReturn(solution);
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
		platformStatic.close();
	}

	private static ISelectionProvider provider(Object... selected)
	{
		ISelectionProvider provider = mock(ISelectionProvider.class);
		when(provider.getSelection()).thenReturn(new StructuredSelection(selected));
		return provider;
	}

	private PersistContext ctx(com.servoy.j2db.persistence.IPersist persist)
	{
		return PersistContext.create(persist, form);
	}

	@Test
	@DisplayName("delete makes a delete command for the selected elements, skips the form itself, and has none for an empty selection")
	void deleteCommand()
	{
		DeleteAction action = new DeleteAction(mock(IWorkbenchPart.class));

		assertAll(() -> assertNull(action.createDeleteCommand(List.of())), () -> assertNull(action.createDeleteCommand(List.of(ctx(form)))),
			() -> assertNull(action.createDeleteCommand(List.of(form))), () -> assertNull(action.createDeleteCommand(List.of("text"))),
			() -> assertInstanceOf(FormElementDeleteCommand.class, action.createDeleteCommand(List.of(ctx(a), ctx(b)))));
	}

	@Test
	@DisplayName("delete of a group deletes all its elements")
	void deleteGroup() throws Exception
	{
		a.setGroupID("group_1");
		b.setGroupID("group_1");
		FormElementGroup group = new FormElementGroup("group_1", DesignerTestSolution.flattened(solution), form);

		assertInstanceOf(FormElementDeleteCommand.class, new DeleteAction(mock(IWorkbenchPart.class)).createDeleteCommand(List.of(group)));
	}

	@Test
	@DisplayName("delete is enabled for selected elements and not for an empty selection")
	void deleteEnabled()
	{
		DeleteAction action = new DeleteAction(mock(IWorkbenchPart.class));
		action.setSelectionProvider(provider(ctx(a)));
		action.update();
		boolean withElement = action.isEnabled();
		action.setSelectionProvider(provider());
		action.update();

		assertAll(() -> assertTrue(withElement), () -> assertFalse(action.isEnabled()));
	}

	@Test
	@DisplayName("copy makes a copy command for elements, persist contexts and groups, skips the form, and has none for nothing")
	void copyCommand() throws Exception
	{
		a.setGroupID("group_1");
		FormElementGroup group = new FormElementGroup("group_1", DesignerTestSolution.flattened(solution), form);
		CopyAction action = new CopyAction(mock(IWorkbenchPart.class));

		assertAll(() -> assertNull(action.createCopyCommand(List.of())), () -> assertNull(action.createCopyCommand(List.of(form))),
			() -> assertNull(action.createCopyCommand(List.of("text"))), () -> assertInstanceOf(FormElementCopyCommand.class, action.createCopyCommand(List.of(a))),
			() -> assertInstanceOf(FormElementCopyCommand.class, action.createCopyCommand(List.of(ctx(b)))),
			() -> assertInstanceOf(FormElementCopyCommand.class, action.createCopyCommand(List.of(group))));
	}

	@Test
	@DisplayName("copy is enabled when something can be copied; cut only when it can be copied and deleted")
	void copyAndCutEnabled()
	{
		IWorkbenchPart part = mock(IWorkbenchPart.class);
		CopyAction copy = new CopyAction(part);
		CutAction cut = new CutAction(part);
		copy.setSelectionProvider(provider(ctx(a)));
		cut.setSelectionProvider(provider(ctx(a)));
		copy.update();
		cut.update();
		boolean copyEnabled = copy.isEnabled();
		boolean cutEnabled = cut.isEnabled();
		cut.setSelectionProvider(provider(ctx(form)));
		cut.update();

		assertAll(() -> assertTrue(copyEnabled), () -> assertTrue(cutEnabled), () -> assertFalse(cut.isEnabled()));
	}

	@Test
	@DisplayName("paste is enabled when the designer is active and something is selected")
	void pasteEnabled()
	{
		BaseVisualFormEditor editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		when(editor.isDesignerContextActive()).thenReturn(true);
		PasteAction paste = new PasteAction(null, provider(ctx(a)), editor, null);
		paste.setSelectionProvider(provider(ctx(a)));
		paste.update();
		boolean active = paste.isEnabled();
		paste.setSelectionProvider(provider());
		paste.update();
		boolean nothingSelected = paste.isEnabled();
		when(editor.isDesignerContextActive()).thenReturn(false);
		paste.setSelectionProvider(provider(ctx(a)));
		paste.update();

		assertAll(() -> assertTrue(active), () -> assertFalse(nothingSelected), () -> assertFalse(paste.isEnabled()));
	}

	@Test
	@DisplayName("select all selects every element of a form that is not responsive, as persist contexts")
	void selectAll()
	{
		BaseVisualFormEditor editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		when(editor.isDesignerContextActive()).thenReturn(true);
		ISelectionProvider provider = provider(ctx(a));

		FixedSelectAllAction action = new FixedSelectAllAction(editor, provider);
		action.run();

		ArgumentCaptor<ISelection> captured = ArgumentCaptor.forClass(ISelection.class);
		verify(provider).setSelection(captured.capture());
		List< ? > selected = ((IStructuredSelection)captured.getValue()).toList();
		assertAll(() -> assertEquals(2, selected.size()), () -> assertTrue(selected.stream().allMatch(o -> o instanceof PersistContext)),
			() -> assertTrue(action.isHandled()), () -> assertEquals("&Select All", action.getText()));
	}

	@Test
	@DisplayName("select all in a responsive form selects the children of the shown CSS position container; any other container selects nothing")
	void selectAllResponsive() throws Exception
	{
		Form responsive = solution.createNewForm(VALIDATOR, null, "r1", null, false, new Dimension(300, 200));
		responsive.setResponsiveLayout(true);
		LayoutContainer container = responsive.createNewLayoutContainer();
		container.setSpecName("csspositioncontainer");
		GraphicalComponent child = container.createNewGraphicalComponent(new Point(1, 1));
		BaseVisualFormEditor editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(responsive);
		RfbVisualFormEditorDesignPage page = mock(RfbVisualFormEditorDesignPage.class);
		when(editor.getGraphicaleditor()).thenReturn(page);
		when(page.getShowedContainer()).thenReturn(container);
		ISelectionProvider provider = provider();

		new FixedSelectAllAction(editor, provider).run();
		container.setSpecName("row");
		ISelectionProvider other = provider();
		new FixedSelectAllAction(editor, other).run();

		ArgumentCaptor<ISelection> captured = ArgumentCaptor.forClass(ISelection.class);
		verify(provider).setSelection(captured.capture());
		assertAll(() -> assertEquals(1, ((IStructuredSelection)captured.getValue()).size()),
			() -> assertEquals(child, ((PersistContext)((IStructuredSelection)captured.getValue()).getFirstElement()).getPersist()));
		verify(other, never()).setSelection(any());
		assertNotNull(page);
	}
}
