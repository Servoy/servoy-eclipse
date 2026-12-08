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

package com.servoy.eclipse.designer.tests.plainjunit.editor.commands;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.List;

import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.handlers.HandlerUtil;
import org.eclipse.ui.views.contentoutline.ContentOutline;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.designer.actions.OpenFormInDesignerActionDelegateHandler;
import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.commands.ContentOutlineCommand;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.OpenScriptHandler;
import com.servoy.eclipse.designer.outline.FormOutlinePage;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.designer.util.DesignerUtil;
import com.servoy.eclipse.model.util.WebFormComponentChildType;
import com.servoy.eclipse.ui.node.SimpleUserNode;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.eclipse.ui.util.EditorUtil;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.FormElementGroup;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link ContentOutlineCommand} (the selection of the form outline that the outline commands work on), {@link OpenScriptHandler} (opens the script
 * editor of the form, or of another form when the call or the event names one) and {@link OpenFormInDesignerActionDelegateHandler} (opens the form that is
 * selected in the solution explorer, or the form of the active editor when nothing is selected). The forms are real; the workbench, the outline, the
 * editors that open and the model are mocks, and the ui thread runs what it gets at once.
 */
class OutlineAndOpenHandlersTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<DesignerUtil> designerStatic;
	private MockedStatic<PlatformUI> platformStatic;
	private MockedStatic<EditorUtil> editorUtilStatic;
	private MockedStatic<Display> displayStatic;
	private Solution solution;
	private Form form;
	private GraphicalComponent button;
	private ContentOutline outline;
	private FlattenedSolution flattened;

	private static class OutlineCommand extends ContentOutlineCommand
	{
		@Override
		public Object execute(ExecutionEvent event)
		{
			return null;
		}

		List<IPersist> selection()
		{
			return getSelection();
		}

		List<Object> mixed()
		{
			return getMixedSelection();
		}

		FormOutlinePage formOutline()
		{
			return getFormOutline();
		}

		BaseVisualFormEditor editor()
		{
			return getEditorPart();
		}
	}

	@BeforeEach
	void setUp() throws Exception
	{
		solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		button = form.createNewGraphicalComponent(new Point(0, 0));
		outline = mock(ContentOutline.class);
		designerStatic = Mockito.mockStatic(DesignerUtil.class);
		designerStatic.when(DesignerUtil::getContentOutline).thenReturn(outline);
		platformStatic = Mockito.mockStatic(PlatformUI.class, Mockito.RETURNS_DEEP_STUBS);
		editorUtilStatic = Mockito.mockStatic(EditorUtil.class);
		Display display = mock(Display.class);
		Mockito.doAnswer(i -> {
			i.<Runnable> getArgument(0).run();
			return null;
		}).when(display).asyncExec(any());
		displayStatic = Mockito.mockStatic(Display.class);
		displayStatic.when(Display::getDefault).thenReturn(display);
		flattened = mock(FlattenedSolution.class);
		IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
		when(model.getFlattenedSolution()).thenReturn(flattened);
		ServoyModelManager.setModelForTests(model);
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
		displayStatic.close();
		editorUtilStatic.close();
		platformStatic.close();
		designerStatic.close();
	}

	@Test
	@DisplayName("the selection are the persists of the outline selection: persist contexts and persists; form component children and others are skipped")
	void selection() throws Exception
	{
		WebFormComponentChildType child = mock(WebFormComponentChildType.class);
		when(outline.getSelection()).thenReturn(new StructuredSelection(List.of(PersistContext.create(button, form), form, child, "text")));

		List<IPersist> selection = new OutlineCommand().selection();

		assertEquals(List.of(button, form), selection);
	}

	@Test
	@DisplayName("the mixed selection also keeps the groups")
	void mixedSelection() throws Exception
	{
		FormElementGroup group = new FormElementGroup("group_1", DesignerTestSolution.flattened(solution), form);
		PersistContext context = PersistContext.create(button, form);
		when(outline.getSelection()).thenReturn(new StructuredSelection(List.of(context, group, "text")));

		assertEquals(List.of(context, group), new OutlineCommand().mixed());
	}

	@Test
	@DisplayName("without an outline the selection is empty and there is no form outline")
	void noOutline()
	{
		designerStatic.when(DesignerUtil::getContentOutline).thenReturn(null);
		OutlineCommand command = new OutlineCommand();

		assertAll(() -> assertTrue(command.selection().isEmpty()), () -> assertNull(command.formOutline()));
	}

	@Test
	@DisplayName("the form outline is the current page of the outline when it is one")
	void formOutline()
	{
		FormOutlinePage page = mock(FormOutlinePage.class);
		when(outline.getCurrentPage()).thenReturn(page);
		OutlineCommand command = new OutlineCommand();
		Object formOutline = command.formOutline();
		when(outline.getCurrentPage()).thenReturn(mock(org.eclipse.ui.part.IPage.class));

		assertAll(() -> assertSame(page, formOutline), () -> assertNull(command.formOutline()));
	}

	@Test
	@DisplayName("the editor part is the active editor when it is a form editor; none without a window, page or such an editor")
	void editorPart()
	{
		BaseVisualFormEditor editor = mock(BaseVisualFormEditor.class);
		IWorkbenchPage page = mock(IWorkbenchPage.class);
		IWorkbenchWindow window = mock(IWorkbenchWindow.class);
		when(window.getActivePage()).thenReturn(page);
		platformStatic.when(() -> PlatformUI.getWorkbench().getActiveWorkbenchWindow()).thenReturn(window);
		when(page.getActiveEditor()).thenReturn(editor);
		BaseVisualFormEditor found = new OutlineCommand().editor();
		when(page.getActiveEditor()).thenReturn(mock(org.eclipse.ui.IEditorPart.class));
		BaseVisualFormEditor notAFormEditor = new OutlineCommand().editor();
		when(window.getActivePage()).thenReturn(null);
		BaseVisualFormEditor noPage = new OutlineCommand().editor();
		platformStatic.when(() -> PlatformUI.getWorkbench().getActiveWorkbenchWindow()).thenReturn(null);

		assertAll(() -> assertSame(editor, found), () -> assertNull(notAFormEditor), () -> assertNull(noPage), () -> assertNull(new OutlineCommand().editor()));
	}

	@Test
	@DisplayName("the script editor call opens the script editor of the form of the editor, or of the form that the call names")
	void openScriptByCall() throws Exception
	{
		BaseVisualFormEditor editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		Form named = solution.createNewForm(VALIDATOR, null, "named", null, false, new Dimension(300, 200));
		when(flattened.getForm("named")).thenReturn(named);
		OpenScriptHandler handler = new OpenScriptHandler(editor);

		Object first = handler.executeMethod("openScript", null);
		Object second = handler.executeMethod("openScript", new JSONObject().put("f", "named"));

		assertAll(() -> assertNull(first), () -> assertNull(second));
		editorUtilStatic.verify(() -> EditorUtil.openScriptEditor(form, null, true));
		editorUtilStatic.verify(() -> EditorUtil.openScriptEditor(named, null, true));
	}

	@Test
	@DisplayName("the script editor command opens the form of the event parameter, or the form of the editor when it has no super form")
	void openScriptByEvent() throws Exception
	{
		BaseVisualFormEditor editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		Form named = solution.createNewForm(VALIDATOR, null, "named", null, false, new Dimension(300, 200));
		when(flattened.getForm("named")).thenReturn(named);
		OpenScriptHandler handler = new OpenScriptHandler(editor);
		ExecutionEvent withParameter = mock(ExecutionEvent.class);
		when(withParameter.getParameter(OpenScriptHandler.FORM_PARAMETER_NAME)).thenReturn("named");

		handler.execute(withParameter);
		handler.execute(mock(ExecutionEvent.class));

		editorUtilStatic.verify(() -> EditorUtil.openScriptEditor(named, null, true));
		editorUtilStatic.verify(() -> EditorUtil.openScriptEditor(form, null, true));
	}

	@Test
	@DisplayName("the open in designer command opens the form that is selected in the solution explorer")
	void openFormFromSelection() throws Exception
	{
		SimpleUserNode node = mock(SimpleUserNode.class);
		when(node.getRealObject()).thenReturn(form);
		IWorkbenchPage page = mock(IWorkbenchPage.class);
		when(page.getSelection()).thenReturn(new StructuredSelection(node));
		IWorkbenchWindow window = mock(IWorkbenchWindow.class);
		when(window.getActivePage()).thenReturn(page);
		ExecutionEvent event = mock(ExecutionEvent.class);
		try (MockedStatic<HandlerUtil> handlerUtil = Mockito.mockStatic(HandlerUtil.class))
		{
			handlerUtil.when(() -> HandlerUtil.getActiveWorkbenchWindow(event)).thenReturn(window);

			new OpenFormInDesignerActionDelegateHandler().execute(event);
		}

		editorUtilStatic.verify(() -> EditorUtil.openFormDesignEditor(form));
	}

	@Test
	@DisplayName("without a structured selection the form of the active editor is opened; a selection without a form opens nothing")
	void openFormFromEditor() throws Exception
	{
		IWorkbenchPage page = mock(IWorkbenchPage.class);
		when(page.getSelection()).thenReturn(mock(ISelection.class));
		org.eclipse.ui.IEditorPart editorPart = mock(org.eclipse.ui.IEditorPart.class);
		when(page.getActiveEditor()).thenReturn(editorPart);
		editorUtilStatic.when(() -> EditorUtil.getForm(editorPart)).thenReturn(form);
		IWorkbenchWindow window = mock(IWorkbenchWindow.class);
		when(window.getActivePage()).thenReturn(page);
		ExecutionEvent event = mock(ExecutionEvent.class);
		SimpleUserNode other = mock(SimpleUserNode.class);
		when(other.getRealObject()).thenReturn("not a form");
		IWorkbenchPage pageWithOther = mock(IWorkbenchPage.class);
		when(pageWithOther.getSelection()).thenReturn(new StructuredSelection(other));
		IWorkbenchWindow otherWindow = mock(IWorkbenchWindow.class);
		when(otherWindow.getActivePage()).thenReturn(pageWithOther);
		ExecutionEvent otherEvent = mock(ExecutionEvent.class);
		try (MockedStatic<HandlerUtil> handlerUtil = Mockito.mockStatic(HandlerUtil.class))
		{
			handlerUtil.when(() -> HandlerUtil.getActiveWorkbenchWindow(event)).thenReturn(window);
			handlerUtil.when(() -> HandlerUtil.getActiveWorkbenchWindow(otherEvent)).thenReturn(otherWindow);

			new OpenFormInDesignerActionDelegateHandler().execute(event);
			new OpenFormInDesignerActionDelegateHandler().execute(otherEvent);
		}

		editorUtilStatic.verify(() -> EditorUtil.openFormDesignEditor(form));
		editorUtilStatic.verify(() -> EditorUtil.openFormDesignEditor(any()), Mockito.times(1));
		editorUtilStatic.verify(() -> EditorUtil.openScriptEditor(any(), any(), Mockito.anyBoolean()), never());
	}
}
