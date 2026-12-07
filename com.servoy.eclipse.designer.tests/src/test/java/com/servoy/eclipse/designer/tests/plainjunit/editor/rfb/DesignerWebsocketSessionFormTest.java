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
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
import com.servoy.j2db.persistence.Part;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.persistence.WebCustomType;

/**
 * {@link DesignerWebsocketSession} with a real form: what the form editor gets for the form (properties, components with their spec names, style
 * sheets, parts) and what it gets after a change (the changed components, the deleted ones, the parts, the parent and order of each, and whether
 * the ghosts must be rendered again). The solution, form, components and specs are real; the model lookup and the editor are mocks.
 */
class DesignerWebsocketSessionFormTest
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

	/** the model lookup over the current state of the solution; call after the form is built */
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

	private WebComponent button(String name, int x, int y) throws Exception
	{
		WebComponent button = form.createNewWebComponent(name, DesignerTestSolution.BUTTON);
		button.setLocation(new Point(x, y));
		button.setSize(new Dimension(80, 20));
		return button;
	}

	/** the key of a component in the data the editor gets: its design id, which is its uuid */
	private static String id(IPersist persist)
	{
		return persist.getUUID().toString();
	}

	@Test
	@DisplayName("the data of a form holds its properties, the components by their id with their spec, the style sheets and the parts")
	void formData() throws Exception
	{
		WebComponent b1 = button("b1", 10, 10);
		WebComponent b2 = button("b2", 10, 40);
		form.createNewPart(Part.BODY, 300);
		DesignerWebsocketSession session = session();

		JSONObject data = new JSONObject((String)session.executeMethod("getData", new JSONObject()));

		assertAll(() -> assertNotNull(data.getJSONObject("formProperties")), () -> assertTrue(data.isNull("parentUuid")),
			() -> assertEquals(Set.of(id(b1), id(b2)), data.getJSONObject("components").keySet()),
			() -> assertEquals(DesignerTestSolution.BUTTON, data.getJSONObject("componentSpecNames").getString(id(b1))),
			() -> assertEquals(0, data.getJSONObject("solutionProperties").getJSONArray("styleSheets").length()),
			() -> assertTrue(data.getJSONObject("parts").has("bodyStyle"), data.getJSONObject("parts").toString()));
	}

	@Test
	@DisplayName("the changed component is sent with its parent, location and form index; in an absolute form the location is -1")
	void changedComponent() throws Exception
	{
		form.createNewPart(Part.BODY, 300);
		WebComponent changed = button("b1", 10, 10);
		button("b2", 10, 40);
		DesignerWebsocketSession session = session();

		JSONObject json = new JSONObject(session.getComponentsJSON(flattened, Set.of(changed)));

		JSONObject parent = json.getJSONObject("childParentMap").getJSONObject(id(changed));
		assertAll(() -> assertEquals(Set.of(id(changed)), json.getJSONObject("components").keySet()),
			() -> assertEquals(DesignerTestSolution.BUTTON, json.getJSONObject("componentSpecNames").getString(id(changed))),
			() -> assertTrue(parent.isNull("uuid")), () -> assertEquals(-1, parent.getInt("location")), () -> assertEquals(changed.getFormIndex(), parent.getInt("formIndex")),
			() -> assertFalse(json.has("renderGhosts")), () -> assertFalse(json.has("deleted")));
	}

	@Test
	@DisplayName("in a responsive form the location of a changed component is its order among the siblings")
	void responsiveLocation() throws Exception
	{
		form.setResponsiveLayout(true);
		WebComponent changed = button("b1", 4, 4);
		DesignerWebsocketSession session = session();

		JSONObject json = new JSONObject(session.getComponentsJSON(flattened, Set.of(changed)));

		assertEquals(4, json.getJSONObject("childParentMap").getJSONObject(id(changed)).getInt("location"));
	}

	@Test
	@DisplayName("a component that is no longer on its parent is listed as deleted")
	void deletedComponent() throws Exception
	{
		WebComponent gone = button("b1", 10, 10);
		button("b2", 10, 40);
		DesignerWebsocketSession session = session();
		form.removeChild(gone);

		JSONObject json = new JSONObject(session.getComponentsJSON(flattened, Set.of(gone)));

		assertAll(() -> assertEquals(1, json.getJSONArray("deleted").length()), () -> assertFalse(json.has("components")));
	}

	@Test
	@DisplayName("a changed part is sent with its style")
	void changedPart() throws Exception
	{
		Part body = form.createNewPart(Part.BODY, 300);
		DesignerWebsocketSession session = session();

		JSONObject json = new JSONObject(session.getComponentsJSON(flattened, Set.of(body)));

		assertTrue(json.getJSONObject("parts").has("bodyStyle"), json.toString());
	}

	private WebCustomType tab(WebComponent panel)
	{
		WebCustomType tab = WebCustomType.createNewInstance(panel,
			panel.getPropertyDescription().getProperty("tabs").getType() instanceof org.sablo.specification.property.ICustomType< ? > custom
				? custom.getCustomJSONTypeDefinition() : null,
			"tabs", 0);
		tab.setTypeName("tab");
		return tab;
	}

	@Test
	@DisplayName("a component outside the form asks to render the ghosts again; so does a component with custom types")
	void ghosts() throws Exception
	{
		form.createNewPart(Part.BODY, 300);
		WebComponent outside = button("far", 1000, 10);
		WebComponent panel = form.createNewWebComponent("panel", DesignerTestSolution.TABPANEL);
		panel.setLocation(new Point(10, 10));
		panel.setSize(new Dimension(100, 100));
		tab(panel);
		DesignerWebsocketSession session = session();

		JSONObject far = new JSONObject(session.getComponentsJSON(flattened, Set.of(outside)));
		JSONObject withTypes = new JSONObject(session.getComponentsJSON(flattened, Set.of(panel)));

		assertAll(() -> assertTrue(far.getBoolean("renderGhosts")), () -> assertTrue(withTypes.getBoolean("renderGhosts")));
	}

	@Test
	@DisplayName("the template of a component is found by its id and holds its html; an unknown id asks to render the ghosts again")
	void template() throws Exception
	{
		WebComponent b1 = button("b1", 10, 10);
		DesignerWebsocketSession session = session();

		JSONObject json = new JSONObject((String)session.executeMethod("getTemplate", new JSONObject().put("name", id(b1))));
		JSONObject unknown = new JSONObject((String)session.executeMethod("getTemplate", new JSONObject().put("name", "unknown")));

		assertAll(() -> assertTrue(json.getString("template").contains("b1"), json.toString()), () -> assertFalse(json.has("renderGhosts")),
			() -> assertTrue(unknown.getBoolean("renderGhosts")));
	}

	@Test
	@DisplayName("a change of a child of a component sends the component of the child once and asks to render the ghosts again")
	void childOfComponent() throws Exception
	{
		WebComponent panel = form.createNewWebComponent("panel", DesignerTestSolution.TABPANEL);
		panel.setLocation(new Point(10, 10));
		panel.setSize(new Dimension(100, 100));
		WebCustomType tab = tab(panel);
		DesignerWebsocketSession session = session();

		JSONObject json = new JSONObject(session.getComponentsJSON(flattened, Set.of(tab, panel)));

		assertAll(() -> assertEquals(Set.of(id(panel)), json.getJSONObject("components").keySet()), () -> assertTrue(json.getBoolean("renderGhosts")));
	}
}
