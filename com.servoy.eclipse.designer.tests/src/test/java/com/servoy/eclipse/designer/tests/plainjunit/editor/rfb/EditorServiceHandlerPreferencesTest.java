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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.concurrent.Callable;

import org.eclipse.jface.preference.PreferenceStore;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.Activator;
import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.rfb.EditorServiceHandler;
import com.servoy.eclipse.designer.editor.rfb.RfbSelectionListener;
import com.servoy.eclipse.designer.editor.rfb.RfbVisualFormEditorDesignPage;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link EditorServiceHandler}: the requests of the form editor page that are kept in the preferences of the designer: the fixed size and the zoom
 * level of a form (keyed by the uuid of the form), and the show options (data, wireframe, css, highlight, guides, i18n values), which have a
 * default when they were never set. A toggle of a show option is passed to the plugin and, for data and i18n values, refreshes the browser. The
 * preference store is an in memory one behind a mocked designer plugin; the editor and its design page are mocks.
 */
class EditorServiceHandlerPreferencesTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<Activator> activatorStatic;
	private Activator activator;
	private PreferenceStore store;
	private Form form;
	private RfbVisualFormEditorDesignPage page;
	private EditorServiceHandler handler;

	@BeforeEach
	void setUp() throws Exception
	{
		Solution solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		store = new PreferenceStore();
		activator = mock(Activator.class);
		when(activator.getPreferenceStore()).thenReturn(store);
		activatorStatic = Mockito.mockStatic(Activator.class);
		activatorStatic.when(Activator::getDefault).thenReturn(activator);
		BaseVisualFormEditor editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		page = mock(RfbVisualFormEditorDesignPage.class);
		when(editor.getGraphicaleditor()).thenReturn(page);
		handler = new EditorServiceHandler(editor, mock(ISelectionProvider.class), mock(RfbSelectionListener.class), null)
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
		activatorStatic.close();
	}

	private Object state(String key)
	{
		return handler.executeMethod("getBooleanState", new JSONObject().put(key, true));
	}

	@Test
	@DisplayName("the fixed size of a form is empty until it is set, then it is the width and height kept for the uuid of the form")
	void fixedSize()
	{
		JSONObject before = (JSONObject)handler.executeMethod("getFormFixedSize", new JSONObject());
		assertNull(handler.executeMethod("setFormFixedSize", new JSONObject().put("width", "800").put("height", "600")));
		JSONObject after = (JSONObject)handler.executeMethod("getFormFixedSize", new JSONObject());
		handler.executeMethod("setFormFixedSize", new JSONObject().put("width", "1024"));
		JSONObject widthChanged = (JSONObject)handler.executeMethod("getFormFixedSize", new JSONObject());
		handler.executeMethod("setFormFixedSize", null);

		assertAll(() -> assertEquals(0, before.length()), () -> assertEquals("800", after.getString("width")), () -> assertEquals("600", after.getString("height")),
			() -> assertEquals("1024", widthChanged.getString("width")), () -> assertEquals("600", widthChanged.getString("height")),
			() -> assertEquals("1024", store.getString(form.getUUID() + "_width")));
	}

	@Test
	@DisplayName("the zoom level is 3 until it is set, then it is the level kept for the form; without arguments it is always 3")
	void zoomLevel()
	{
		Object before = handler.executeMethod("getZoomLevel", new JSONObject());
		handler.executeMethod("setZoomLevel", new JSONObject().put("zoomLevel", 5));
		Object after = handler.executeMethod("getZoomLevel", new JSONObject());
		handler.executeMethod("setZoomLevel", new JSONObject().put("other", 1));
		handler.executeMethod("setZoomLevel", null);

		assertAll(() -> assertEquals(3, before), () -> assertEquals(5, after), () -> assertEquals(3, handler.executeMethod("getZoomLevel", null)),
			() -> assertEquals(5, store.getInt(form.getUUID() + "_zoomLevel")));
	}

	@Test
	@DisplayName("the show options have their default when never set: data, solution css, layouts css and highlight are on, wireframe, guides and i18n values off")
	void showDefaults()
	{
		assertAll(() -> assertEquals(Boolean.TRUE, state("showData")), () -> assertEquals(Boolean.FALSE, state("showWireframe")),
			() -> assertEquals(Boolean.TRUE, state("showSolutionLayoutsCss")), () -> assertEquals(Boolean.TRUE, state("showSolutionCss")),
			() -> assertEquals(Boolean.TRUE, state("showHighlight")), () -> assertEquals(Boolean.FALSE, state("showDynamicGuides")),
			() -> assertEquals(Boolean.FALSE, state(Activator.SHOW_I18N_VALUES_IN_ANGULAR_DESIGNER)));
	}

	@Test
	@DisplayName("a show option that was set is returned as it was set")
	void showStored()
	{
		store.putValue(Activator.SHOW_DATA_IN_ANGULAR_DESIGNER, "false");
		store.putValue(Activator.SHOW_WIREFRAME_IN_ANGULAR_DESIGNER, "true");
		store.putValue(Activator.SHOW_SOLUTION_LAYOUTS_CSS_IN_ANGULAR_DESIGNER, "false");
		store.putValue(Activator.SHOW_SOLUTION_CSS_IN_ANGULAR_DESIGNER, "false");
		store.putValue(Activator.SHOW_HIGHLIGHT_IN_ANGULAR_DESIGNER, "false");
		store.putValue(Activator.SHOW_DYNAMIC_GUIDES_IN_ANGULAR_DESIGNER, "true");
		store.putValue(Activator.SHOW_I18N_VALUES_IN_ANGULAR_DESIGNER, "true");

		assertAll(() -> assertEquals(Boolean.FALSE, state("showData")), () -> assertEquals(Boolean.TRUE, state("showWireframe")),
			() -> assertEquals(Boolean.FALSE, state("showSolutionLayoutsCss")), () -> assertEquals(Boolean.FALSE, state("showSolutionCss")),
			() -> assertEquals(Boolean.FALSE, state("showHighlight")), () -> assertEquals(Boolean.TRUE, state("showDynamicGuides")),
			() -> assertEquals(Boolean.TRUE, state(Activator.SHOW_I18N_VALUES_IN_ANGULAR_DESIGNER)));
	}

	@Test
	@DisplayName("toggling a show option passes it to the plugin and returns the value in the store, false when it was never set")
	void toggleShow()
	{
		Object unset = handler.executeMethod("toggleShow", new JSONObject().put("show", "someOption"));
		store.putValue("otherOption", "true");
		Object set = handler.executeMethod("toggleShow", new JSONObject().put("show", "otherOption"));
		Object none = handler.executeMethod("toggleShow", new JSONObject());

		assertAll(() -> assertEquals(Boolean.FALSE, unset), () -> assertEquals(Boolean.TRUE, set), () -> assertEquals(Boolean.FALSE, none));
		verify(activator).toggleShow("someOption");
		verify(activator).toggleShow("otherOption");
		verify(page, never()).refreshBrowserUrl(true);
	}

	@Test
	@DisplayName("toggling the i18n values and the data refreshes the browser; the others do not")
	void toggleRefreshes()
	{
		handler.executeMethod("toggleShow", new JSONObject().put("show", Activator.SHOW_I18N_VALUES_IN_ANGULAR_DESIGNER));
		verify(page).refreshBrowserUrl(true);

		handler.executeMethod("toggleShowData", new JSONObject());

		verify(activator).toggleShowData();
		verify(page, Mockito.times(2)).refreshBrowserUrl(true);
	}

	@Test
	@DisplayName("zoom out, request selection and reload go to the design page; the console log writes nothing back")
	void designPageCalls()
	{
		assertAll(() -> assertNull(handler.executeMethod("zoomOut", new JSONObject())), () -> assertNull(handler.executeMethod("requestSelection", new JSONObject())),
			() -> assertNull(handler.executeMethod("reload", new JSONObject())), () -> assertNull(handler.executeMethod("consoleLog", new JSONObject().put("message", "hi"))));
		verify(page).zoomOut();
		verify(page).requestSelection();
		verify(page).refreshBrowserUrl(true);
	}
}
