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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.concurrent.Callable;

import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.ui.part.IPage;
import org.eclipse.ui.views.contentoutline.ContentOutline;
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
import com.servoy.eclipse.designer.editor.VisualFormEditor;
import com.servoy.eclipse.designer.editor.rfb.EditorServiceHandler;
import com.servoy.eclipse.designer.editor.rfb.RfbSelectionListener;
import com.servoy.eclipse.designer.editor.rfb.RfbVisualFormEditorDesignPage;
import com.servoy.eclipse.designer.outline.FormOutlinePage;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.designer.util.DesignerUtil;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.VariantsHandler;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;

/**
 * {@link EditorServiceHandler}: the handlers of the form editor page that work on the design page. Zoom in goes into the layout container around the
 * selected persist (and does nothing without a single selection or such a container), the hide inherited toggle flips the part property of the page and
 * refreshes the outline when it shows the form, and the variants of a category come from the variants handler of the editing solution. The form and
 * components are real; the editor, the page, the outline and the model lookup are mocks, and the UI thread is the calling thread.
 */
class EditorServiceHandlerActionsTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private MockedStatic<DesignerUtil> designerStatic;
	private Form form;
	private WebComponent button;
	private LayoutContainer row;
	private BaseVisualFormEditor editor;
	private RfbVisualFormEditorDesignPage page;
	private ISelectionProvider selection;
	private FlattenedSolution flattened;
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
		Solution solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		form.setResponsiveLayout(true);
		row = form.createNewLayoutContainer();
		row.setPackageName(DesignerTestSolution.PACKAGE);
		row.setSpecName(DesignerTestSolution.ROW);
		button = row.createNewWebComponent("b1", DesignerTestSolution.BUTTON);
		flattened = mock(FlattenedSolution.class);
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		ServoyProject active = mock(ServoyProject.class);
		when(active.getEditingFlattenedSolution()).thenReturn(flattened);
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		when(model.getActiveProject()).thenReturn(active);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		designerStatic = Mockito.mockStatic(DesignerUtil.class, Mockito.CALLS_REAL_METHODS);
		editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		page = mock(RfbVisualFormEditorDesignPage.class);
		when(editor.getGraphicaleditor()).thenReturn(page);
		selection = mock(ISelectionProvider.class);
		handler = new EditorServiceHandler(editor, selection, mock(RfbSelectionListener.class), null)
		{
			@Override
			protected Object runInUI(Callable<Object> callable) throws Exception
			{
				return callable.call();
			}
		};
	}

	@AfterEach
	void tearDown()
	{
		designerStatic.close();
		finderStatic.close();
	}

	@Test
	@DisplayName("zoom in goes into the layout container of the single selected persist, also when the persist is the container itself")
	void zoomIn()
	{
		when(selection.getSelection()).thenReturn(new StructuredSelection(PersistContext.create(button, form)));
		handler.executeMethod("zoomIn", new JSONObject());
		when(selection.getSelection()).thenReturn(new StructuredSelection(PersistContext.create(row, form)));
		handler.executeMethod("zoomIn", new JSONObject());

		verify(page, Mockito.times(2)).zoomIn(row);
	}

	@Test
	@DisplayName("zoom in does nothing without a selection, or when the selected persist has no layout container around it")
	void zoomInNothing() throws Exception
	{
		when(selection.getSelection()).thenReturn(StructuredSelection.EMPTY);
		handler.executeMethod("zoomIn", new JSONObject());
		WebComponent onForm = form.createNewWebComponent("loose", DesignerTestSolution.BUTTON);
		when(selection.getSelection()).thenReturn(new StructuredSelection(PersistContext.create(onForm, form)));
		handler.executeMethod("zoomIn", new JSONObject());

		verify(page, never()).zoomIn(Mockito.any());
	}

	@Test
	@DisplayName("toggling hide inherited flips the part property of the page and refreshes the outline when it shows the form")
	void toggleHideInherited()
	{
		when(page.getPartProperty(VisualFormEditor.PROPERTY_HIDE_INHERITED)).thenReturn("false");
		FormOutlinePage outlinePage = mock(FormOutlinePage.class);
		ContentOutline outline = mock(ContentOutline.class);
		when(outline.getCurrentPage()).thenReturn(outlinePage);
		designerStatic.when(DesignerUtil::getContentOutline).thenReturn(outline);

		Object result = handler.executeMethod("toggleHideInherited", new JSONObject());

		assertNull(result);
		verify(page).setPartProperty(VisualFormEditor.PROPERTY_HIDE_INHERITED, "true");
		verify(outlinePage).refresh();
	}

	@Test
	@DisplayName("toggling hide inherited with another outline page, or without an outline, only flips the property")
	void toggleHideInheritedOtherOutline()
	{
		when(page.getPartProperty(VisualFormEditor.PROPERTY_HIDE_INHERITED)).thenReturn("true");
		ContentOutline outline = mock(ContentOutline.class);
		IPage otherPage = mock(IPage.class);
		when(outline.getCurrentPage()).thenReturn(otherPage);
		designerStatic.when(DesignerUtil::getContentOutline).thenReturn(outline);
		handler.executeMethod("toggleHideInherited", new JSONObject());
		designerStatic.when(DesignerUtil::getContentOutline).thenReturn(null);
		handler.executeMethod("toggleHideInherited", new JSONObject());

		verify(page, Mockito.times(2)).setPartProperty(VisualFormEditor.PROPERTY_HIDE_INHERITED, "false");
	}

	@Test
	@DisplayName("the variants of a category are the ones of the variants handler of the editing solution")
	void variantsForCategory() throws Exception
	{
		VariantsHandler variants = mock(VariantsHandler.class);
		JSONArray expected = new JSONArray().put("primary").put("secondary");
		when(variants.getVariantsForCategory("button")).thenReturn(expected);
		when(flattened.getVariantsHandler()).thenReturn(variants);

		Object result = handler.executeMethod("getVariantsForCategory", new JSONObject().put("variantCategory", "button"));

		assertAll(() -> assertSame(expected, result), () -> assertEquals(2, ((JSONArray)result).length()));
	}
}
