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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.ArrayList;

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
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.PersistIdentifier;

/**
 * {@link CreateComponentCommand} for layout containers: dropping a layout spec from the palette on a responsive form or on another container.
 * The container gets the spec and package name, an ordering counter as location (the next one after its siblings, or the slot of the right
 * sibling, or on an absolute form the pixel location of the drop), and the attributes and children of the config of the spec. The form, the layout specs and the persists are real.
 */
class CreateComponentCommandLayoutTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private static java.nio.file.Path stateDir;
	private MockedStatic<com.servoy.eclipse.ui.Activator> activatorStatic;
	private MockedStatic<ServoyModelFinder> finderStatic;
	private Form form;

	@BeforeAll
	static void loadSpecs() throws Exception
	{
		stateDir = java.nio.file.Files.createTempDirectory("designer-state");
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
		com.servoy.j2db.FlattenedSolution flattened = DesignerTestSolution.flattened(solution);
		when(project.getEditingFlattenedSolution()).thenReturn(flattened);
		com.servoy.eclipse.core.IDeveloperServoyModel model = mock(com.servoy.eclipse.core.IDeveloperServoyModel.class);
		when(model.getNameValidator()).thenReturn(VALIDATOR);
		com.servoy.eclipse.core.ServoyModelManager.setModelForTests(model);
		when(model.getServoyProject("sol")).thenReturn(project);
		// the palette counters of the commonly used components live in the state location of the ui plugin
		com.servoy.eclipse.ui.Activator activator = mock(com.servoy.eclipse.ui.Activator.class);
		when(activator.getStateLocation()).thenReturn(new org.eclipse.core.runtime.Path(stateDir.toString()));
		activatorStatic = Mockito.mockStatic(com.servoy.eclipse.ui.Activator.class);
		activatorStatic.when(com.servoy.eclipse.ui.Activator::getDefault).thenReturn(activator);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
	}

	@AfterEach
	void tearDown()
	{
		com.servoy.eclipse.core.ServoyModelManager.setModelForTests(null);
		finderStatic.close();
		activatorStatic.close();
	}

	private CreateComponentOptions drop(String name, JSONObject extra)
	{
		JSONObject json = extra == null ? new JSONObject() : extra;
		json.put("name", name).put("packageName", DesignerTestSolution.PACKAGE).put("x", 0).put("y", 0);
		return CreateComponentOptions.fromJson(json);
	}

	private IPersist[] create(CreateComponentOptions options) throws Exception
	{
		return CreateComponentCommand.createComponent(form, options, new ArrayList<>());
	}

	@Test
	@DisplayName("a layout spec dropped on a responsive form becomes a layout container of that spec and package, the first one at 1")
	void firstContainer() throws Exception
	{
		IPersist[] created = create(drop(DesignerTestSolution.ROW, null));

		LayoutContainer row = (LayoutContainer)created[0];
		assertAll(() -> assertEquals(1, created.length), () -> assertEquals(DesignerTestSolution.ROW, row.getSpecName()),
			() -> assertEquals(DesignerTestSolution.PACKAGE, row.getPackageName()), () -> assertEquals(new Point(1, 1), row.getLocation()),
			() -> assertSame(form, row.getParent()));
	}

	@Test
	@DisplayName("the next container goes after the last one with the next ordering counter")
	void nextContainer() throws Exception
	{
		create(drop(DesignerTestSolution.ROW, null));
		create(drop(DesignerTestSolution.ROW, null));

		LayoutContainer third = (LayoutContainer)create(drop(DesignerTestSolution.ROW, null))[0];

		assertEquals(new Point(3, 3), third.getLocation());
	}

	@Test
	@DisplayName("a container dropped before a right sibling takes the slot of that sibling and the siblings move one on")
	void beforeRightSibling() throws Exception
	{
		LayoutContainer first = (LayoutContainer)create(drop(DesignerTestSolution.ROW, null))[0];
		LayoutContainer second = (LayoutContainer)create(drop(DesignerTestSolution.ROW, null))[0];
		JSONObject extra = new JSONObject().put("rightSibling", PersistIdentifier.fromSimpleUUID(second.getUUID()).toJSONString());

		LayoutContainer inserted = (LayoutContainer)create(drop(DesignerTestSolution.ROW, extra))[0];

		assertTrue(first.getLocation().x < inserted.getLocation().x, first.getLocation() + " " + inserted.getLocation());
		assertTrue(inserted.getLocation().x < second.getLocation().x, inserted.getLocation() + " " + second.getLocation());
	}

	@Test
	@DisplayName("a layout spec dropped on a container is created inside that container")
	void insideContainer() throws Exception
	{
		LayoutContainer row = (LayoutContainer)create(drop(DesignerTestSolution.ROW, null))[0];
		JSONObject extra = new JSONObject().put("dropTargetUUID", PersistIdentifier.fromSimpleUUID(row.getUUID()).toJSONString());

		LayoutContainer column = (LayoutContainer)create(drop(DesignerTestSolution.COLUMN, extra))[0];

		assertAll(() -> assertSame(row, column.getParent()), () -> assertEquals(DesignerTestSolution.COLUMN, column.getSpecName()),
			() -> assertEquals(new Point(1, 1), column.getLocation()));
	}

	@Test
	@DisplayName("a spec of a package that is not loaded creates nothing")
	void unknownPackage() throws Exception
	{
		CreateComponentOptions options = CreateComponentOptions.fromJson(new JSONObject().put("name", "row").put("packageName", "other").put("x", 0).put("y", 0));

		assertAll(() -> assertEquals(null, create(options)), () -> assertNotNull(form));
	}

	@Test
	@DisplayName("a composite layout makes the container of its layout name with the attributes of its config, and the children of the config in it")
	void compositeConfig() throws Exception
	{
		IPersist[] created = create(drop(DesignerTestSolution.COMPOSITE, null));

		LayoutContainer row = (LayoutContainer)created[0];
		LayoutContainer column = (LayoutContainer)created[1];
		WebComponent button = (WebComponent)created[2];
		assertAll(() -> assertEquals(3, created.length), () -> assertEquals(DesignerTestSolution.ROW, row.getSpecName()),
			() -> assertEquals("row", row.getAttribute("class")), () -> assertSame(row, column.getParent()),
			() -> assertEquals(DesignerTestSolution.COLUMN, column.getSpecName()), () -> assertEquals("col", column.getAttribute("class")),
			() -> assertEquals(new Point(1, 1), column.getLocation()), () -> assertSame(row, button.getParent()),
			() -> assertEquals(DesignerTestSolution.BUTTON, button.getTypeName()), () -> assertEquals("Button", button.getProperty("text")));
	}

	@Test
	@DisplayName("on an absolute form a layout container keeps the pixel location of the drop")
	void absoluteFormKeepsTheDropLocation() throws Exception
	{
		form.setResponsiveLayout(false);
		JSONObject json = new JSONObject().put("name", DesignerTestSolution.ROW).put("packageName", DesignerTestSolution.PACKAGE).put("x", 40).put("y", 70);

		LayoutContainer row = (LayoutContainer)create(CreateComponentOptions.fromJson(json))[0];

		assertEquals(new Point(40, 70), row.getLocation());
	}
}
