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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.editor.commands.FormElementGroupDeleteCommand;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.FormElementGroup;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.StaticContentSpecLoader;
import com.servoy.j2db.persistence.WebComponent;

/**
 * {@link FormElementGroupDeleteCommand}: removes a group by clearing the group id of each of its elements, the elements themselves stay. It can
 * only run for a non empty list of groups; the group id is cleared through the property source of the element, which a plain test replaces by
 * a recorder. The form, the group and its elements are real.
 */
class FormElementGroupDeleteCommandTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private Form form;
	private WebComponent a;
	private WebComponent b;
	private WebComponent outside;
	private FormElementGroup group;
	private final List<String> changes = new ArrayList<>();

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
		a = form.createNewWebComponent("a", DesignerTestSolution.BUTTON);
		b = form.createNewWebComponent("b", DesignerTestSolution.BUTTON);
		outside = form.createNewWebComponent("c", DesignerTestSolution.BUTTON);
		a.setGroupID("group_1");
		b.setGroupID("group_1");
		FlattenedSolution flattened = DesignerTestSolution.flattened(solution);
		group = new FormElementGroup("group_1", flattened, form);
	}

	private FormElementGroupDeleteCommand delete(List<FormElementGroup> groups)
	{
		return new FormElementGroupDeleteCommand(groups, null)
		{
			@Override
			protected void setElementProperty(IPersist element, String propertyName, Object propertyValue, IPersist context)
			{
				changes.add(((WebComponent)element).getName() + " " + propertyName + "=" + propertyValue + " in " + ((Form)context).getName());
			}
		};
	}

	@Test
	@DisplayName("the command can run only for a non empty list of groups")
	void canExecute()
	{
		assertAll(() -> assertTrue(delete(List.of(group)).canExecute()), () -> assertFalse(delete(List.of()).canExecute()),
			() -> assertFalse(delete(null).canExecute()));
	}

	@Test
	@DisplayName("every element of the group gets its group id cleared, in the form of the group; elements outside the group and null groups are left alone")
	void clearsGroupIds()
	{
		List<FormElementGroup> groups = new ArrayList<>();
		groups.add(null);
		groups.add(group);

		delete(groups).execute();

		assertAll(() -> assertEquals(2, changes.size(), changes.toString()),
			() -> assertTrue(changes.contains("a " + StaticContentSpecLoader.PROPERTY_GROUPID.getPropertyName() + "=null in f1")),
			() -> assertTrue(changes.contains("b " + StaticContentSpecLoader.PROPERTY_GROUPID.getPropertyName() + "=null in f1")),
			() -> assertFalse(changes.stream().anyMatch(change -> change.startsWith("c "))));
	}

	@Test
	@DisplayName("redo does the same again")
	void redo()
	{
		FormElementGroupDeleteCommand command = delete(List.of(group));

		command.execute();
		command.redo();

		assertEquals(4, changes.size());
	}
}
