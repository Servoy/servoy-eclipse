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

import com.servoy.eclipse.designer.editor.commands.AddContainerCommand;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;

/**
 * {@link AddContainerCommand#addLayoutComponent}: adds a layout container of a spec to a form or another container of a responsive form. The
 * container gets the spec and package name and the index as its location; the config adds attributes, can rename the spec through
 * "layoutName" and creates components as children, numbered from one. Nothing is created for a parent that is not a persist container. The form
 * and containers are real; the model lookup is a mock.
 */
class AddContainerCommandLayoutComponentTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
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
		Solution solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		form.setResponsiveLayout(true);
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

	private static List<IPersist> children(LayoutContainer container)
	{
		List<IPersist> list = new ArrayList<>();
		container.getAllObjects().forEachRemaining(list::add);
		return list;
	}

	@Test
	@DisplayName("the container gets the spec and package name of the request and the index as its location, and is a child of the parent")
	void addsContainer()
	{
		LayoutContainer container = AddContainerCommand.addLayoutComponent(PersistContext.create(form, form), "row", "pack", new JSONObject(), 3);

		assertAll(() -> assertTrue(container != null), () -> assertEquals("row", container.getSpecName()), () -> assertEquals("pack", container.getPackageName()),
			() -> assertEquals(new Point(3, 3), container.getLocation()), () -> assertSame(form, container.getParent()),
			() -> assertEquals(1, form.getAllObjectsAsList().size()));
	}

	@Test
	@DisplayName("the attributes of the config are set on the container; layoutName changes the spec name")
	void attributesAndLayoutName()
	{
		JSONObject config = new JSONObject().put("class", "container-fluid").put("id", "main").put("layoutName", "grid");

		LayoutContainer container = AddContainerCommand.addLayoutComponent(PersistContext.create(form, form), "row", "pack", config, 1);

		assertAll(() -> assertEquals("container-fluid", container.getAttribute("class")), () -> assertEquals("main", container.getAttribute("id")),
			() -> assertEquals("grid", container.getSpecName()), () -> assertNull(container.getAttribute("layoutName")));
	}

	@Test
	@DisplayName("a config without attributes returns no container, as the code does today")
	void withoutConfigReturnsNull()
	{
		LayoutContainer container = AddContainerCommand.addLayoutComponent(PersistContext.create(form, form), "row", "pack", null, 1);

		assertAll(() -> assertNull(container), () -> assertEquals(1, form.getAllObjectsAsList().size()));
	}

	@Test
	@DisplayName("components in the children of the config are created in the container, numbered from one")
	void componentChildren()
	{
		JSONObject config = new JSONObject().put("children", new JSONArray().put(new JSONObject().put("componentName", DesignerTestSolution.BUTTON))
			.put(new JSONObject().put("componentName", DesignerTestSolution.TABPANEL)));

		LayoutContainer container = AddContainerCommand.addLayoutComponent(PersistContext.create(form, form), "row", "pack", config, 1);

		List<IPersist> inside = children(container);
		assertAll(() -> assertEquals(2, inside.size()), () -> assertEquals(DesignerTestSolution.BUTTON, ((WebComponent)inside.get(0)).getTypeName()),
			() -> assertEquals(new Point(1, 1), ((WebComponent)inside.get(0)).getLocation()), () -> assertEquals(new Point(2, 2), ((WebComponent)inside.get(1)).getLocation()));
	}

	@Test
	@DisplayName("without a parent nothing is created")
	void noParent()
	{
		assertNull(AddContainerCommand.addLayoutComponent(null, "row", "pack", new JSONObject(), 1));
	}
}
