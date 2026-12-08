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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.rfb.actions.handlers.CreateComponentCommand;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.CreateComponentCommand.CreateComponentOptions;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.persistence.CSSPosition;
import com.servoy.j2db.persistence.CSSPositionUtils;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.util.PersistIdentifier;

/**
 * {@link CreateComponentCommand} for the cases that are not a plain drop on an absolute form: a drop on a css positioned form (the position comes from the
 * snapping data of the editor), the form component property of the drop (the component gets the size of the form that it shows), a component dropped
 * on a component that has no component property (it is dropped on the form), and a drop on a container. The solution, forms, components and specs are
 * real; the model lookup is a mock.
 */
class CreateComponentCommandDropTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private Solution solution;
	private Form form;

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
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(600, 400));
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
	}

	private IPersist single(JSONObject json) throws Exception
	{
		IPersist[] created = CreateComponentCommand.createComponent(form, CreateComponentOptions.fromJson(json), new ArrayList<>());
		assertNotNull(created);
		assertEquals(1, created.length);
		return created[0];
	}

	@Test
	@DisplayName("a web component dropped with a cssPos in the call gets the css position that the snapping computed")
	void cssPosition() throws Exception
	{
		form.setUseCssPosition(Boolean.TRUE);
		JSONObject json = new JSONObject().put("name", DesignerTestSolution.BUTTON).put("x", 30).put("y", 40).put("w", 90).put("h", 25).put("cssPos",
			new JSONObject());

		WebComponent button = assertInstanceOf(WebComponent.class, single(json));

		CSSPosition position = button.getCssPosition();
		assertAll(() -> assertNotNull(position), () -> assertEquals("40", position.top), () -> assertEquals("30", position.left),
			() -> assertEquals("90", position.width), () -> assertEquals("25", position.height));
	}

	@Test
	@DisplayName("a web component dropped without a size gets the default of 200 by 100, with a size the size of the drop")
	void sizes() throws Exception
	{
		WebComponent defaultSize = assertInstanceOf(WebComponent.class,
			single(new JSONObject().put("name", DesignerTestSolution.TABPANEL).put("x", 1).put("y", 2)));
		WebComponent withSize = assertInstanceOf(WebComponent.class,
			single(new JSONObject().put("name", DesignerTestSolution.TABPANEL).put("x", 1).put("y", 2).put("w", 150).put("h", 60)));

		assertAll(() -> assertEquals(new Dimension(200, 100), CSSPositionUtils.getSize(defaultSize)),
			() -> assertEquals(new Dimension(150, 60), CSSPositionUtils.getSize(withSize)));
	}

	@Test
	@DisplayName("a form component property of the drop sets the property and gives the component the size of the form that it shows")
	void formComponentSize() throws Exception
	{
		Form shown = solution.createNewForm(VALIDATOR, null, "shown", null, false, new Dimension(321, 123));
		shown.setFormComponent(Boolean.TRUE);
		JSONObject json = new JSONObject().put("name", DesignerTestSolution.FORMCOMPONENT).put("x", 5).put("y", 6).put("containedForm",
			new JSONObject().put("svy_form", shown.getUUID().toString()));

		WebComponent component = assertInstanceOf(WebComponent.class, single(json));

		assertAll(() -> assertEquals(new Dimension(321, 123), CSSPositionUtils.getSize(component)), () -> assertNotNull(component.getProperty("containedForm")));
	}

	@Test
	@DisplayName("a component dropped on a component without a component property is created on the form")
	void droppedOnComponentWithoutProperty() throws Exception
	{
		WebComponent target = form.createNewWebComponent("target", DesignerTestSolution.BUTTON);
		JSONObject json = new JSONObject().put("name", DesignerTestSolution.BUTTON).put("x", 5).put("y", 6).put("dropTargetUUID",
			PersistIdentifier.fromSimpleUUID(target.getUUID()).toJSONString());

		IPersist created = single(json);

		assertAll(() -> assertSame(form, created.getParent()), () -> assertEquals(2, form.getAllObjectsAsList().size()));
	}

	@Test
	@DisplayName("a layout container that the drop names as a target is the parent of a component dropped on it")
	void droppedOnContainer() throws Exception
	{
		form.setResponsiveLayout(true);
		LayoutContainer row = form.createNewLayoutContainer();
		row.setPackageName(DesignerTestSolution.PACKAGE);
		row.setSpecName(DesignerTestSolution.ROW);
		JSONObject json = new JSONObject().put("name", DesignerTestSolution.BUTTON).put("x", 0).put("y", 0).put("dropTargetUUID",
			PersistIdentifier.fromSimpleUUID(row.getUUID()).toJSONString());

		IPersist created = single(json);

		assertAll(() -> assertSame(row, created.getParent()), () -> assertTrue(created.getUUID() != null));
	}

	@Test
	@DisplayName("the options of a call have defaults for what is not in it, and keep what is")
	void options()
	{
		CreateComponentOptions empty = CreateComponentOptions.fromJson(new JSONObject());
		CreateComponentOptions full = CreateComponentOptions.fromJson(new JSONObject().put("name", "n").put("type", "tab").put("index", 3).put("x", 1).put("y", 2)
			.put("w", 3).put("h", 4).put("keepOldSelection", true).put("dropTargetIsSibling", true).put("text", "t").put("styleClass", "s").put("ghostPropertyName", "g")
			.put("packageName", "p").put("extra", "e"));
		List<Object> unused = new ArrayList<>();

		assertAll(() -> assertEquals(new Point(0, 0), empty.getLocation()), () -> assertEquals(new Dimension(0, 0), empty.getSize()),
			() -> assertEquals(false, empty.isKeepOldSelection()), () -> assertEquals(false, empty.hasOtherProperty("extra")),
			() -> assertEquals("n", full.getName()), () -> assertEquals("tab", full.getType()), () -> assertEquals(Integer.valueOf(3), full.getIndex()),
			() -> assertEquals(new Point(1, 2), full.getLocation()), () -> assertEquals(new Dimension(3, 4), full.getSize()),
			() -> assertTrue(full.isKeepOldSelection()), () -> assertTrue(full.isDropTargetIsSibling()), () -> assertEquals("t", full.getText()),
			() -> assertEquals("s", full.getStyleClass()), () -> assertEquals("g", full.getGhostPropertyName()), () -> assertEquals("p", full.getPackageName()),
			() -> assertEquals("e", full.getOtherProperty("extra")), () -> assertEquals(0, unused.size()));
	}
}
