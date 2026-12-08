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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.Set;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.sablo.websocket.WebsocketSessionKey;

import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.rfb.DesignerWebsocketSession;
import com.servoy.eclipse.designer.editor.rfb.RfbVisualFormEditorDesignPage;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;

/**
 * {@link DesignerWebsocketSession} with layout containers and groups: what the form editor gets after a change of a container (the container with its
 * attributes and style classes, its children, and the parent and order of each), of a group member (the group id of the component), and of a container
 * that was deleted. The solution, form, containers, components and specs are real; the model lookup and the editor are mocks.
 */
class DesignerWebsocketSessionLayoutTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private Solution solution;
	private FlattenedSolution flattened;
	private Form form;
	private BaseVisualFormEditor editor;
	private RfbVisualFormEditorDesignPage page;

	@BeforeAll
	static void loadSpecs()
	{
		DesignerTestSolution.loadComponentSpecs();
		DesignerTestSolution.loadServiceSpecs();
	}

	@AfterAll
	static void unloadSpecs()
	{
		DesignerTestSolution.unloadServiceSpecs();
		DesignerTestSolution.unloadComponentSpecs();
	}

	@BeforeEach
	void setUp() throws Exception
	{
		solution = DesignerTestSolution.newSolution("sol");
		DesignerTestSolution.installApplicationServer(solution);
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(400, 300));
		form.setNavigatorID(Form.NAVIGATOR_NONE);
		editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		page = mock(RfbVisualFormEditorDesignPage.class);
		when(editor.getGraphicaleditor()).thenReturn(page);
	}

	@AfterEach
	void tearDown()
	{
		if (finderStatic != null) finderStatic.close();
		DesignerTestSolution.uninstallApplicationServer();
	}

	private DesignerWebsocketSession session() throws Exception
	{
		flattened = DesignerTestSolution.flattenedLikeClient(solution);
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(flattened);
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		when(model.getFlattenedSolution()).thenReturn(flattened);
		if (finderStatic != null) finderStatic.close();
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		return new DesignerWebsocketSession(new WebsocketSessionKey("http-session", 1), editor);
	}

	private LayoutContainer container(com.servoy.j2db.persistence.ISupportChilds parent, String spec, String cssClasses) throws Exception
	{
		LayoutContainer container = parent instanceof Form f ? f.createNewLayoutContainer() : ((LayoutContainer)parent).createNewLayoutContainer();
		container.setPackageName(DesignerTestSolution.PACKAGE);
		container.setSpecName(spec);
		container.setTagType("div");
		container.setCssClasses(cssClasses);
		return container;
	}

	private WebComponent button(com.servoy.j2db.persistence.ISupportChilds parent, String name, int x) throws Exception
	{
		WebComponent button = parent instanceof Form f ? f.createNewWebComponent(name, DesignerTestSolution.BUTTON)
			: ((LayoutContainer)parent).createNewWebComponent(name, DesignerTestSolution.BUTTON);
		button.setLocation(new Point(x, 0));
		return button;
	}

	private static String id(IPersist persist)
	{
		return persist.getUUID().toString();
	}

	@Test
	@DisplayName("a changed layout container is sent with its uuid, in the list of containers, and with the container json for the browser editor")
	void changedContainer() throws Exception
	{
		form.setResponsiveLayout(true);
		LayoutContainer row = container(form, DesignerTestSolution.ROW, "my-row");
		DesignerWebsocketSession session = session();

		JSONObject json = new JSONObject(session.getComponentsJSON(flattened, Set.of(row)));

		JSONObject sent = json.getJSONArray("containers").getJSONObject(0);
		assertAll(() -> assertEquals(1, json.getJSONArray("containers").length()), () -> assertEquals(id(row), sent.getString("uuid")),
			() -> assertEquals(1, json.getJSONArray("ng2containers").length()), () -> assertTrue(json.getJSONObject("childParentMap").has(id(row))),
			() -> assertTrue(json.getJSONObject("childParentMap").getJSONObject(id(row)).isNull("uuid")));
	}

	@Test
	@DisplayName("the components in a changed container are sent with it, and each one has its container as parent")
	void containerWithComponents() throws Exception
	{
		form.setResponsiveLayout(true);
		LayoutContainer row = container(form, DesignerTestSolution.ROW, "my-row");
		LayoutContainer column = container(row, DesignerTestSolution.COLUMN, "my-column");
		WebComponent inside = button(column, "b1", 1);
		DesignerWebsocketSession session = session();

		JSONObject json = new JSONObject(session.getComponentsJSON(flattened, Set.of(row)));

		JSONObject map = json.getJSONObject("childParentMap");
		assertAll(() -> assertEquals(2, json.getJSONArray("containers").length()), () -> assertEquals(Set.of(id(inside)), json.getJSONObject("components").keySet()),
			() -> assertEquals(id(row), map.getJSONObject(id(column)).getString("uuid")), () -> assertEquals(id(column), map.getJSONObject(id(inside)).getString("uuid")),
			() -> assertEquals(inside.getLocation().x, map.getJSONObject(id(inside)).getInt("location")));
	}

	@Test
	@DisplayName("a container that is no longer on its parent is listed as deleted")
	void deletedContainer() throws Exception
	{
		form.setResponsiveLayout(true);
		LayoutContainer row = container(form, DesignerTestSolution.ROW, "my-row");
		container(form, DesignerTestSolution.ROW, "other");
		DesignerWebsocketSession session = session();
		form.removeChild(row);

		JSONObject json = new JSONObject(session.getComponentsJSON(flattened, Set.of(row)));

		assertAll(() -> assertEquals(id(row), json.getJSONArray("deletedContainers").getString(0)), () -> assertFalse(json.has("containers")));
	}

	@Test
	@DisplayName("a component in a group is sent with the group id as attribute")
	void groupAttribute() throws Exception
	{
		WebComponent grouped = button(form, "b1", 10);
		grouped.setGroupID("group_1");
		DesignerWebsocketSession session = session();

		JSONObject json = new JSONObject(session.getComponentsJSON(flattened, Set.of(grouped)));

		assertEquals("group_1", json.getJSONObject("compAttributes").getJSONObject(id(grouped)).getString("group-id"));
	}

	@Test
	@DisplayName("the component spec is sent to the client the first time a component of that spec is sent, and again after a refresh of the browser window")
	void specsSentOnce() throws Exception
	{
		WebComponent b1 = button(form, "b1", 10);
		DesignerWebsocketSession session = session();

		JSONObject first = new JSONObject(session.getComponentsJSON(flattened, Set.of(b1)));
		session.getComponentsJSON(flattened, Set.of(b1));
		session.handleBrowserWindowRefresh();
		JSONObject afterRefresh = new JSONObject(session.getComponentsJSON(flattened, Set.of(b1)));

		assertAll(() -> assertTrue(first.has("components")), () -> assertTrue(afterRefresh.has("components")));
	}
}
