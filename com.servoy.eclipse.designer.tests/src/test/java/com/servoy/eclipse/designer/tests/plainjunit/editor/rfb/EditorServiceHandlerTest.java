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

package com.servoy.eclipse.designer.tests.plainjunit.editor.rfb;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.concurrent.Callable;

import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.jface.viewers.StructuredSelection;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.rfb.EditorServiceHandler;
import com.servoy.eclipse.designer.editor.rfb.RfbSelectionListener;
import com.servoy.eclipse.designer.editor.rfb.RfbVisualFormEditorDesignPage;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.util.PersistIdentifier;

/**
 * {@link EditorServiceHandler}: the entry point of the requests of the form editor page. It dispatches by method name to the configured handlers in
 * the UI thread, answers a few questions about the form itself (inherited form, the forms it extends, a property of a component), and gives the
 * handlers that work on the selection a single selected persist or the layout container around it. The form and the components are real; the
 * editor, the selection and the model lookup are mocks, and the UI thread is the calling thread.
 */
class EditorServiceHandlerTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private Solution solution;
	private Form form;
	private WebComponent button;
	private BaseVisualFormEditor editor;
	private EditorServiceHandler handler;

	@BeforeAll
	static void loadSpecs()
	{
		DesignerTestSolution.loadComponentSpecs();
	}

	@AfterAll
	static void unloadSpecs()
	{
		DesignerTestSolution.unloadComponentSpecs();
	}

	@BeforeEach
	void setUp() throws Exception
	{
		solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		button = form.createNewWebComponent("b1", DesignerTestSolution.BUTTON);
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		handler = handlerFor(editor);
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
	}

	private EditorServiceHandler handlerFor(BaseVisualFormEditor forEditor)
	{
		return new EditorServiceHandler(forEditor, mock(ISelectionProvider.class), mock(RfbSelectionListener.class), null)
		{
			@Override
			protected Object runInUI(Callable<Object> callable) throws Exception
			{
				return callable.call();
			}
		};
	}

	@Test
	@DisplayName("a form that extends no form is not inherited; one that extends a form is")
	void inheritedForm() throws Exception
	{
		Form child = solution.createNewForm(VALIDATOR, null, "child", null, false, new Dimension(100, 100));
		child.setExtendsID(form.getUUID().toString());
		BaseVisualFormEditor childEditor = mock(BaseVisualFormEditor.class);
		when(childEditor.getForm()).thenReturn(child);

		assertAll(() -> assertEquals(Boolean.FALSE, handler.executeMethod("getBooleanState", new JSONObject().put("isInheritedForm", true))),
			() -> assertEquals(Boolean.TRUE, handlerFor(childEditor).executeMethod("getBooleanState", new JSONObject().put("isInheritedForm", true))),
			() -> assertEquals(Boolean.FALSE, handler.executeMethod("getBooleanState", new JSONObject())),
			() -> assertEquals(Boolean.FALSE, handler.executeMethod("getBooleanState", null)));
	}

	@Test
	@DisplayName("the hide inherited state is the part property of the design page")
	void hideInherited()
	{
		RfbVisualFormEditorDesignPage page = mock(RfbVisualFormEditorDesignPage.class);
		when(page.getPartProperty(com.servoy.eclipse.designer.editor.VisualFormEditor.PROPERTY_HIDE_INHERITED)).thenReturn("true");
		when(editor.getGraphicaleditor()).thenReturn(page);

		assertEquals(Boolean.TRUE, handler.executeMethod("getBooleanState", new JSONObject().put("isHideInherited", true)));
	}

	@Test
	@DisplayName("the super forms of a form are its extended forms by name, the form itself first")
	void superForms() throws Exception
	{
		Form base = solution.createNewForm(VALIDATOR, null, "base", null, false, new Dimension(100, 100));
		form.setExtendsID(base.getUUID().toString());

		JSONArray superForms = (JSONArray)handler.executeMethod("getSuperForms", new JSONObject());

		assertEquals(2, superForms.length());
		assertAll(() -> assertEquals("f1", superForms.getString(0)), () -> assertEquals("base", superForms.getString(1)));
	}

	@Test
	@DisplayName("a property of a component is found by its identifier; an unknown identifier gives nothing")
	void componentProperty()
	{
		button.setProperty("text", "Hello");
		String id = PersistIdentifier.fromPersist(button).toJSONString();

		assertAll(() -> assertEquals("Hello", handler.executeMethod("getComponentPropertyWithTags", new JSONObject().put("svyId", id).put("propertyName", "text"))),
			() -> assertNull(handler.executeMethod("getComponentPropertyWithTags",
				new JSONObject().put("svyId", PersistIdentifier.fromSimpleUUID(com.servoy.j2db.util.UUID.randomUUID()).toJSONString()).put("propertyName", "text"))));
	}

	@Test
	@DisplayName("the inline edit mode takes the editor context away and gives it back")
	void inlineEdit()
	{
		handler.executeMethod("setInlineEditMode", new JSONObject().put("inlineEdit", true));
		handler.executeMethod("setInlineEditMode", new JSONObject().put("inlineEdit", false));
		handler.executeMethod("setInlineEditMode", new JSONObject());

		verify(editor, Mockito.times(1)).deactivateEditorContext();
		verify(editor, Mockito.times(1)).activateEditorContext();
	}

	@Test
	@DisplayName("a method that is not configured gives nothing, and the error is logged, not thrown")
	void unknownMethod()
	{
		assertNull(handler.executeMethod("noSuchMethod", new JSONObject()));
	}

	@Test
	@DisplayName("the selection gives its persist context only when exactly one is selected")
	void singleSelection()
	{
		PersistContext selected = PersistContext.create(button, form);
		ISelectionProvider one = mock(ISelectionProvider.class);
		when(one.getSelection()).thenReturn(new StructuredSelection(selected));
		ISelectionProvider two = mock(ISelectionProvider.class);
		when(two.getSelection()).thenReturn(new StructuredSelection(new Object[] { selected, selected }));
		ISelectionProvider notContext = mock(ISelectionProvider.class);
		when(notContext.getSelection()).thenReturn(new StructuredSelection(form));
		ISelectionProvider empty = mock(ISelectionProvider.class);
		when(empty.getSelection()).thenReturn(StructuredSelection.EMPTY);

		assertAll(() -> assertSame(selected, EditorServiceHandler.getSinglePersistContextSelection(one)),
			() -> assertNull(EditorServiceHandler.getSinglePersistContextSelection(two)),
			() -> assertNull(EditorServiceHandler.getSinglePersistContextSelection(notContext)),
			() -> assertNull(EditorServiceHandler.getSinglePersistContextSelection(empty)),
			() -> assertNull(EditorServiceHandler.getSinglePersistContextSelection(null)));
	}

	@Test
	@DisplayName("the layout container is the first one found walking up from the persist, the persist itself included")
	void layoutContainer() throws Exception
	{
		form.setResponsiveLayout(true);
		LayoutContainer outer = form.createNewLayoutContainer();
		LayoutContainer inner = outer.createNewLayoutContainer();
		WebComponent inside = inner.createNewWebComponent("c1", DesignerTestSolution.BUTTON);

		assertAll(() -> assertSame(inner, EditorServiceHandler.findLayoutContainer(inside)),
			() -> assertSame(outer, EditorServiceHandler.findLayoutContainer(outer)), () -> assertNull(EditorServiceHandler.findLayoutContainer(button)),
			() -> assertNull(EditorServiceHandler.findLayoutContainer(null)));
	}
}
