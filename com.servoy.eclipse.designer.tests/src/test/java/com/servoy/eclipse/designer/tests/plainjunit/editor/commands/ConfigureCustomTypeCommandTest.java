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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;
import java.util.HashSet;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.editor.commands.ConfigureCustomTypeCommand;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;

/**
 * {@link ConfigureCustomTypeCommand}: the "configure" action of the form editor opens the wizard of a component for its property that is tagged
 * as an auto show wizard. It is enabled only when the selected component has exactly one such property; the properties are found in the spec of
 * the component, and there are none for anything that is not a component. The component and the specs are real; the selection is given by the
 * test instead of the active editor.
 */
class ConfigureCustomTypeCommandTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private Form form;
	private PersistContext selected;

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
		selected = null;
	}

	private ConfigureCustomTypeCommand command()
	{
		return new ConfigureCustomTypeCommand()
		{
			@Override
			public PersistContext getPersistContext()
			{
				return selected;
			}
		};
	}

	private void select(String spec) throws Exception
	{
		WebComponent component = form.createNewWebComponent("c", spec);
		selected = PersistContext.create(component, form);
	}

	@Test
	@DisplayName("a component lists its auto show wizard properties; one with two of them is not enabled")
	void severalProperties() throws Exception
	{
		select(DesignerTestSolution.TABLE);

		ConfigureCustomTypeCommand command = command();

		assertAll(() -> assertEquals(new HashSet<>(java.util.List.of("columns", "foundset")), new HashSet<>(command.getWizardProperties())),
			() -> assertFalse(command.isEnabled()));
	}

	@Test
	@DisplayName("a component with exactly one auto show wizard property is enabled")
	void oneProperty() throws Exception
	{
		select(DesignerTestSolution.LIST);

		ConfigureCustomTypeCommand command = command();

		assertAll(() -> assertEquals(java.util.List.of("rows"), command.getWizardProperties()), () -> assertTrue(command.isEnabled()));
	}

	@Test
	@DisplayName("a component without an auto show wizard property is not enabled")
	void noProperty() throws Exception
	{
		select(DesignerTestSolution.BUTTON);

		ConfigureCustomTypeCommand command = command();

		assertAll(() -> assertEquals(java.util.List.of(), command.getWizardProperties()), () -> assertFalse(command.isEnabled()));
	}

	@Test
	@DisplayName("with no selection, or a selected persist that is not a component, there are no wizard properties and nothing is enabled")
	void nothingSelected()
	{
		ConfigureCustomTypeCommand none = command();
		selected = PersistContext.create(form, form);
		ConfigureCustomTypeCommand notComponent = command();

		selected = null;
		assertAll(() -> assertNull(none.getWizardProperties()), () -> assertFalse(none.isEnabled()));
		selected = PersistContext.create(form, form);
		assertAll(() -> assertNull(notComponent.getWizardProperties()), () -> assertFalse(notComponent.isEnabled()));
	}
}
