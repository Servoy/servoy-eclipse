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
import java.util.UUID;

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
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;

/**
 * {@link DesignerWebsocketSession} with a form component component: a component with a property of the form component type that shows another form.
 * A change of the component sends the components of the form it shows (they are part of the data of the component), the id of the form component
 * component as updated, the template of the form component, and the components of the form component with their parent. A change of a child component
 * in the form it shows is sent through the form component component. The solution, forms, components and specs are real; the model lookup and the
 * editor are mocks.
 */
class DesignerWebsocketSessionFormComponentTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private Solution solution;
	private FlattenedSolution flattened;
	private Form form;
	private Form shown;
	private WebComponent inner;
	private WebComponent container;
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
		shown = solution.createNewForm(VALIDATOR, null, "shown", null, false, new Dimension(200, 100));
		shown.setFormComponent(Boolean.TRUE);
		inner = shown.createNewWebComponent("inner", DesignerTestSolution.BUTTON);
		inner.setLocation(new Point(5, 5));
		inner.setSize(new Dimension(80, 20));
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(400, 300));
		form.setNavigatorID(Form.NAVIGATOR_NONE);
		container = form.createNewWebComponent("fc1", DesignerTestSolution.FORMCOMPONENT);
		container.setLocation(new Point(10, 10));
		container.setSize(new Dimension(200, 100));
		container.setProperty("containedForm", new JSONObject().put("svy_form", shown.getUUID().toString()));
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

	private static String id(IPersist persist)
	{
		return persist.getUUID().toString();
	}

	@Test
	@DisplayName("a change of the form component component sends it as updated, and the components of the form it shows")
	void changedFormComponent() throws Exception
	{
		DesignerWebsocketSession session = session();

		JSONObject json = new JSONObject(session.getComponentsJSON(flattened, Set.of(container)));

		assertAll(() -> assertTrue(json.has("updatedFormComponentsDesignId"), json.toString()), () -> assertEquals(1, json.getJSONArray("updatedFormComponentsDesignId").length()),
			() -> assertEquals(1, json.getJSONArray("formComponentsComponents").length()), () -> assertTrue(json.getJSONObject("components").has(id(container))),
			() -> assertTrue(json.has("formComponentContainers")));
	}

	@Test
	@DisplayName("the data of the form has the form component component, and the template of the form it shows")
	void formData() throws Exception
	{
		DesignerWebsocketSession session = session();

		JSONObject data = new JSONObject((String)session.executeMethod("getData", new JSONObject()));

		assertAll(() -> assertTrue(data.getJSONObject("components").has(id(container)), data.toString()),
			() -> assertEquals(DesignerTestSolution.FORMCOMPONENT, data.getJSONObject("componentSpecNames").getString(id(container))));
	}

	@Test
	@DisplayName("a form component that shows a form that is not found is skipped")
	void unknownForm() throws Exception
	{
		container.setProperty("containedForm", new JSONObject().put("svy_form", com.servoy.j2db.util.UUID.randomUUID().toString()));
		DesignerWebsocketSession session = session();

		JSONObject json = new JSONObject(session.getComponentsJSON(flattened, Set.of(container)));

		assertAll(() -> assertFalse(json.has("updatedFormComponentsDesignId")), () -> assertFalse(json.has("formComponentsComponents")));
	}

	@Test
	@DisplayName("a form component that shows itself is not followed again")
	void recursiveFormComponent() throws Exception
	{
		WebComponent self = shown.createNewWebComponent("self", DesignerTestSolution.FORMCOMPONENT);
		self.setProperty("containedForm", new JSONObject().put("svy_form", shown.getUUID().toString()));
		DesignerWebsocketSession session = session();

		JSONObject json = new JSONObject(session.getComponentsJSON(flattened, Set.of(container)));

		assertTrue(json.has("updatedFormComponentsDesignId"), json.toString());
	}
}
