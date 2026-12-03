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

package com.servoy.eclipse.designer.tests.plainjunit.editor.rfb.actions.handlers;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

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
import org.sablo.specification.WebComponentSpecProvider;

import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.commands.AddContainerCommand;
import com.servoy.eclipse.designer.editor.rfb.RfbVisualFormEditorDesignPage;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.GhostHandler;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.Part;
import com.servoy.j2db.persistence.Portal;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.TabPanel;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.persistence.WebCustomType;

/**
 * {@link GhostHandler}: the ghosts the form editor draws for what has no place of its own on the form: elements outside an absolute form,
 * groups, the parts and the form itself, the tabs of a tab panel, the columns of a portal and the custom type children of a web component
 * (one ghost container per droppable property). The form, its elements and the component specs are real; only the model lookup and the editor
 * are mocks.
 */
@SuppressWarnings("deprecation") // the parts of an absolute form are what GhostHandler draws ghosts for
class GhostHandlerTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private Solution solution;
	private Form form;
	private BaseVisualFormEditor editor;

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
		form.setNavigatorID(Form.NAVIGATOR_NONE);
		editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		RfbVisualFormEditorDesignPage page = mock(RfbVisualFormEditorDesignPage.class);
		when(editor.getGraphicaleditor()).thenReturn(page);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
	}

	private JSONArray ghosts() throws Exception
	{
		FlattenedSolution flattened = DesignerTestSolution.flattened(solution);
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(flattened);
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		when(model.getActiveProject()).thenReturn(project);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		return ((JSONObject)new GhostHandler(editor).executeMethod("getGhostComponents", new JSONObject())).getJSONArray("ghostContainers");
	}

	private static JSONObject container(JSONArray containers, String uuid)
	{
		for (int i = 0; i < containers.length(); i++)
		{
			JSONObject container = containers.getJSONObject(i);
			if (uuid.equals(container.optString("uuid"))) return container;
		}
		return null;
	}

	private static List<String> texts(JSONObject container)
	{
		List<String> texts = new ArrayList<>();
		JSONArray ghosts = container.getJSONArray("ghosts");
		for (int i = 0; i < ghosts.length(); i++)
		{
			texts.add(ghosts.getJSONObject(i).optString("text"));
		}
		return texts;
	}

	private static List<String> types(JSONObject container)
	{
		List<String> types = new ArrayList<>();
		JSONArray ghosts = container.getJSONArray("ghosts");
		for (int i = 0; i < ghosts.length(); i++)
		{
			types.add(ghosts.getJSONObject(i).getString("type"));
		}
		return types;
	}

	@Test
	@DisplayName("an absolute form with parts gets a ghost per part, in order and linked to its neighbours, and one for the form itself")
	void parts() throws Exception
	{
		Part header = form.createNewPart(Part.HEADER, 40);
		Part body = form.createNewPart(Part.BODY, 200);

		JSONArray containers = ghosts();

		JSONObject parts = containers.getJSONObject(0);
		JSONArray ghosts = parts.getJSONArray("ghosts");
		assertAll(() -> assertEquals(1, containers.length()),
			() -> assertEquals(List.of(GhostHandler.GHOST_TYPE_PART, GhostHandler.GHOST_TYPE_PART, GhostHandler.GHOST_TYPE_FORM), types(parts)),
			() -> assertEquals(List.of(Part.getDisplayName(Part.HEADER), Part.getDisplayName(Part.BODY), ""), texts(parts)),
			() -> assertEquals(body.getUUID().toString(), ghosts.getJSONObject(0).getString("partnext")),
			() -> assertEquals(header.getUUID().toString(), ghosts.getJSONObject(1).getString("partprev")),
			() -> assertEquals(200, ghosts.getJSONObject(1).getJSONObject("location").getInt("y")),
			() -> assertEquals(form.getUUID().toString(), ghosts.getJSONObject(2).getString("uuid")),
			() -> assertEquals(300, ghosts.getJSONObject(2).getJSONObject("size").getInt("width")));
	}

	@Test
	@DisplayName("a responsive form, or a form without parts, has no part ghosts")
	void noParts() throws Exception
	{
		assertEquals(0, ghosts().length());
		form.createNewPart(Part.BODY, 200);
		form.setResponsiveLayout(true);
		assertEquals(0, ghosts().length());
	}

	@Test
	@DisplayName("elements outside the form are ghosts named after the element, and a group is one ghost with its bounds")
	void outsideElementsAndGroups() throws Exception
	{
		form.createNewPart(Part.BODY, 200);
		GraphicalComponent far = form.createNewGraphicalComponent(new Point(10, 500));
		far.setName("farLabel");
		GraphicalComponent wide = form.createNewGraphicalComponent(new Point(400, 10));
		wide.setText("Wide text");
		GraphicalComponent first = form.createNewGraphicalComponent(new Point(20, 20));
		first.setSize(new Dimension(50, 20));
		first.setGroupID("g1");
		GraphicalComponent second = form.createNewGraphicalComponent(new Point(100, 60));
		second.setSize(new Dimension(40, 30));
		second.setGroupID("g1");
		GraphicalComponent inside = form.createNewGraphicalComponent(new Point(10, 10));
		inside.setName("inside");

		JSONObject outside = ghosts().getJSONObject(0);

		JSONObject group = outside.getJSONArray("ghosts").getJSONObject(2);
		assertAll(() -> assertEquals(List.of(GhostHandler.GHOST_TYPE_COMPONENT, GhostHandler.GHOST_TYPE_COMPONENT, GhostHandler.GHOST_TYPE_GROUP),
			types(outside)), () -> assertEquals(List.of("farLabel", "Wide text", ""), texts(outside)),
			() -> assertEquals("g1", group.getString("uuid")), () -> assertEquals(20, group.getJSONObject("location").getInt("x")),
			() -> assertEquals(120, group.getJSONObject("size").getInt("width")), () -> assertEquals(70, group.getJSONObject("size").getInt("height")));
	}

	@Test
	@DisplayName("the tabs of a tab panel are ghosts captioned by their text, else tabs[index]")
	void legacyTabPanel() throws Exception
	{
		Form other = solution.createNewForm(VALIDATOR, null, "other", null, false, new Dimension(100, 100));
		TabPanel tabs = form.createNewTabPanel("tabs1");
		tabs.setSize(new Dimension(200, 150));
		tabs.createNewTab("Orders", null, other);
		tabs.createNewTab(" ", null, other);

		JSONObject container = container(ghosts(), tabs.getUUID().toString());

		assertAll(() -> assertNotNull(container), () -> assertEquals(List.of("Orders", "tabs[1]"), texts(container)),
			() -> assertEquals(List.of(GhostHandler.GHOST_TYPE_CONFIGURATION, GhostHandler.GHOST_TYPE_CONFIGURATION), types(container)),
			() -> assertEquals(80, container.getJSONArray("ghosts").getJSONObject(1).getJSONObject("location").getInt("x")),
			() -> assertEquals(200, container.getJSONObject("parentCompBounds").getInt("width")));
	}

	@Test
	@DisplayName("the columns of a portal are ghosts named after the column, else its data provider, else col<index>")
	void portal() throws Exception
	{
		Portal portal = form.createNewPortal("portal1", new Point(0, 0));
		Field named = portal.createNewField(new Point(5, 5));
		named.setName("nameColumn");
		Field bound = portal.createNewField(new Point(90, 5));
		bound.setDataProviderID("order_id");
		portal.createNewField(new Point(180, 5));

		JSONObject container = container(ghosts(), portal.getUUID().toString());

		assertAll(() -> assertEquals(List.of("nameColumn", "order_id", "col2"), texts(container)),
			() -> assertEquals(90, container.getJSONArray("ghosts").getJSONObject(1).getJSONObject("location").getInt("x")));
	}

	@Test
	@DisplayName("a web component gets a ghost container per droppable property, with a ghost per custom type, captioned by its text")
	void webComponentCustomTypes() throws Exception
	{
		// responsive: no part ghosts and no 'outside the form' ghosts, only the ones of the components
		form.setResponsiveLayout(true);
		WebComponent panel = form.createNewWebComponent("panel1", DesignerTestSolution.TABPANEL);
		panel.setLocation(new Point(30, 40));
		panel.setSize(new Dimension(250, 120));
		WebCustomType firstTab = AddContainerCommand.addCustomType(
			WebComponentSpecProvider.getSpecProviderState().getWebObjectSpecification(DesignerTestSolution.TABPANEL), panel, "tabs", null, -1, null);
		firstTab.setProperty("text", "First");
		AddContainerCommand.addCustomType(panel, "tabs", null, -1, null);
		form.createNewWebComponent("button1", DesignerTestSolution.BUTTON);

		JSONObject container = container(ghosts(), panel.getUUID().toString());

		JSONArray ghosts = container.getJSONArray("ghosts");
		assertAll(() -> assertEquals("tabs", container.getString("propertyName")), () -> assertTrue(container.getBoolean("isArray")),
			() -> assertEquals(1, container.getInt("totalGhostContainersOfComp")), () -> assertEquals("", container.getString("class")),
			() -> assertEquals(30, container.getJSONObject("parentCompBounds").getInt("left")),
			() -> assertEquals(List.of("First", "tabs[1]"), texts(container)),
			() -> assertEquals(GhostHandler.getGhostPersistIdentifier(panel, firstTab).toJSONString(), ghosts.getJSONObject(0).getString("uuid")),
			() -> assertEquals(80, ghosts.getJSONObject(1).getJSONObject("location").getInt("x")),
			() -> assertEquals(1, ghosts().length()));
	}

	@Test
	@DisplayName("a web component without droppable properties gets no ghost container")
	void noDroppableProperties() throws Exception
	{
		form.setResponsiveLayout(true);
		form.createNewWebComponent("button1", DesignerTestSolution.BUTTON);

		JSONArray containers = ghosts();
		assertEquals(0, containers.length(), containers.toString());
	}
}
