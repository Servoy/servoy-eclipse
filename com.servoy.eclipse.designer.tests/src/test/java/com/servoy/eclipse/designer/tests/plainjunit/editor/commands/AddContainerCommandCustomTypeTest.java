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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.awt.Dimension;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebObjectSpecification;

import com.servoy.eclipse.designer.editor.commands.AddContainerCommand;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IChildWebObject;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.persistence.WebCustomType;

/**
 * {@link AddContainerCommand#addCustomType}: adds a custom type (a tab, a column) to a property of a component. A new one goes to the end of the
 * array, or at the given index; its type name is the simple name of the type in the spec; it can copy the properties of a template. For a
 * nested object whose type the spec does not declare nothing is added. A copy gets a unique value for a property that the spec tags unique. The component and the spec are real.
 */
class AddContainerCommandCustomTypeTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private WebComponent panel;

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
		Form form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		panel = form.createNewWebComponent("panel", DesignerTestSolution.TABPANEL);
	}

	private IChildWebObject[] tabs()
	{
		return (IChildWebObject[])panel.getProperty("tabs");
	}

	@Test
	@DisplayName("a custom type goes to the end of the array, with the name and the type name of the spec type")
	void appended()
	{
		WebCustomType first = AddContainerCommand.addCustomType(panel, "tabs", "first", -1, null);
		WebCustomType second = AddContainerCommand.addCustomType(panel, "tabs", "second", -1, null);

		IChildWebObject[] tabs = tabs();
		assertAll(() -> assertEquals(2, tabs.length), () -> assertSame(first, tabs[0]), () -> assertSame(second, tabs[1]),
			() -> assertEquals("first", first.getName()), () -> assertEquals("tab", second.getTypeName()), () -> assertEquals(1, second.getIndex()));
	}

	@Test
	@DisplayName("a custom type with an index is put at that place")
	void atIndex()
	{
		AddContainerCommand.addCustomType(panel, "tabs", "a", -1, null);
		AddContainerCommand.addCustomType(panel, "tabs", "b", -1, null);

		WebCustomType inserted = AddContainerCommand.addCustomType(panel, "tabs", "c", 0, null);

		assertEquals(0, inserted.getIndex());
	}

	@Test
	@DisplayName("the properties of a template are copied to the new custom type")
	void fromTemplate()
	{
		WebCustomType template = AddContainerCommand.addCustomType(panel, "tabs", "template", -1, null);
		template.setProperty("text", "Copied text");

		WebCustomType copy = AddContainerCommand.addCustomType(panel, "tabs", "copy", -1, template);

		assertAll(() -> assertEquals("Copied text", copy.getProperty("text")), () -> assertNotSame(template, copy), () -> assertNotEquals(template.getUUID(), copy.getUUID()), () -> assertEquals(2, tabs().length));
	}

	@Test
	@DisplayName("a nested object whose type the spec does not declare gets nothing added")
	void unknownNestedType()
	{
		WebCustomType tab = AddContainerCommand.addCustomType(panel, "tabs", "tab", -1, null);
		tab.setTypeName("notDeclared");

		WebObjectSpecification spec = WebComponentSpecProvider.getSpecProviderState().getWebObjectSpecification(DesignerTestSolution.TABPANEL);

		assertNull(AddContainerCommand.addCustomType(spec, tab, "x", "n", -1, null));
	}

	@Test
	@DisplayName("a new column gets the initial value of its type; a copied column gets a unique id when its id is tagged unique, its other values as they are")
	void uniqueIdAndInitialValue() throws Exception
	{
		WebComponent grid = panel.getParent() instanceof Form form ? form.createNewWebComponent("grid", DesignerTestSolution.GRID) : null;
		WebCustomType first = AddContainerCommand.addCustomType(grid, "columns", "first", -1, null);
		first.setProperty("id", "name");
		first.setProperty("headerTitle", "Name");

		WebCustomType copy = AddContainerCommand.addCustomType(grid, "columns", "copy", -1, first);
		WebCustomType secondCopy = AddContainerCommand.addCustomType(grid, "columns", "copy2", -1, first);

		assertAll(() -> assertEquals("Header", AddContainerCommand.addCustomType(grid, "columns", "new", -1, null).getProperty("headerTitle")),
			() -> assertEquals("name_c", copy.getProperty("id")), () -> assertEquals("name_c_c", secondCopy.getProperty("id")),
			() -> assertEquals("Name", copy.getProperty("headerTitle")), () -> assertEquals("gridcolumn", copy.getTypeName()));
	}
}
