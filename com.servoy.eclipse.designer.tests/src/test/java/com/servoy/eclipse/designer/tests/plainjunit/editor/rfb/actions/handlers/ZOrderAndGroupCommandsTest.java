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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.jface.viewers.StructuredSelection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.AbstractGroupCommand;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.ZOrderCalculator;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.ZOrderCalculator.OrderableElement;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.ZOrderCommand;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.ui.commands.Command;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.FormElementGroup;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link ZOrderCommand} and {@link AbstractGroupCommand} (group and ungroup): the form editor commands that change the form index of the selected
 * elements, and give them a group id. Each builds one compound command with one property change per element, which is recorded here instead of
 * going through a property source. Z order: the selection is the persists of the editor selection; nothing selected gives no command. Group: two
 * or more elements get a new group id (one id for all), a selected group gets its elements added and the group id kept, ungroup clears the id.
 * The elements and the form are real.
 */
class ZOrderAndGroupCommandsTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private Solution solution;
	private Form form;
	private GraphicalComponent a;
	private GraphicalComponent b;
	private GraphicalComponent c;
	private final List<String> changes = new ArrayList<>();
	private org.mockito.MockedStatic<com.servoy.eclipse.model.ServoyModelFinder> finderStatic;

	@BeforeEach
	void setUp() throws Exception
	{
		solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		a = form.createNewGraphicalComponent(new Point(0, 0));
		a.setName("a");
		a.setFormIndex(1);
		b = form.createNewGraphicalComponent(new Point(10, 10));
		b.setName("b");
		b.setFormIndex(2);
		c = form.createNewGraphicalComponent(new Point(20, 20));
		c.setName("c");
		c.setFormIndex(3);
		changes.clear();
		com.servoy.eclipse.model.nature.ServoyProject project = mock(com.servoy.eclipse.model.nature.ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		com.servoy.eclipse.model.extensions.IServoyModel model = mock(com.servoy.eclipse.model.extensions.IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = org.mockito.Mockito.mockStatic(com.servoy.eclipse.model.ServoyModelFinder.class);
		finderStatic.when(com.servoy.eclipse.model.ServoyModelFinder::getServoyModel).thenReturn(model);
	}

	@org.junit.jupiter.api.AfterEach
	void tearDown()
	{
		finderStatic.close();
	}

	private static ISelectionProvider selection(Object... selected)
	{
		ISelectionProvider provider = mock(ISelectionProvider.class);
		when(provider.getSelection()).thenReturn(new StructuredSelection(selected));
		return provider;
	}

	private Command recorder(String label, Object what)
	{
		return new Command(label)
		{
			@Override
			public void execute()
			{
				changes.add(label + " " + what);
			}
		};
	}

	private Command zOrder(String method, Object... selected)
	{
		BaseVisualFormEditor editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		return new ZOrderCommand(editor, selection(selected), method)
		{
			@Override
			protected Command createSetZIndexCommand(OrderableElement element, Form f)
			{
				return recorder("zindex", ((GraphicalComponent)element.getFormElement()).getName() + "=" + element.zIndex);
			}

			@Override
			public Command createCommand()
			{
				return super.createCommand();
			}
		}.createCommand();
	}

	private Command group(boolean group, Object... selected)
	{
		var command = new AbstractGroupCommand(group ? "group" : "ungroup")
		{
			@Override
			protected List< ? > getSelectedObjects()
			{
				return List.of(selected);
			}

			@Override
			protected Command createSetGroupCommand(IPersist element, String groupID)
			{
				return recorder("group", ((GraphicalComponent)element).getName() + "=" + (groupID == null ? null : groupID.startsWith("group_") ? groupID : "new"));
			}

			@Override
			public Command createCommand()
			{
				return super.createCommand();
			}
		};
		return command.createCommand();
	}

	private java.util.Map<String, Integer> indexesAfter()
	{
		java.util.Map<String, Integer> indexes = new java.util.HashMap<>(java.util.Map.of("a", a.getFormIndex(), "b", b.getFormIndex(), "c", c.getFormIndex()));
		for (String change : changes)
		{
			String[] parts = change.substring("zindex ".length()).split("=");
			indexes.put(parts[0], Integer.valueOf(parts[1]));
		}
		return indexes;
	}

	@Test
	@DisplayName("bring to front puts the selected element above all the others")
	void toFront()
	{
		zOrder(ZOrderCalculator.ID_Z_ORDER_BRING_TO_FRONT, PersistContext.create(a, form)).execute();

		java.util.Map<String, Integer> after = indexesAfter();
		assertAll(() -> assertTrue(after.get("a") > after.get("b"), after.toString()), () -> assertTrue(after.get("a") > after.get("c"), after.toString()));
	}

	@Test
	@DisplayName("send to back puts the selected element under all the others")
	void toBack()
	{
		zOrder(ZOrderCalculator.ID_Z_ORDER_SEND_TO_BACK, PersistContext.create(c, form)).execute();

		java.util.Map<String, Integer> after = indexesAfter();
		assertAll(() -> assertTrue(after.get("c") < after.get("a"), after.toString()), () -> assertTrue(after.get("c") < after.get("b"), after.toString()));
	}

	@Test
	@DisplayName("with nothing selected there is no z order command")
	void zOrderNothing()
	{
		Command command = zOrder(ZOrderCalculator.ID_Z_ORDER_BRING_TO_FRONT);

		assertNull(command);
	}

	@Test
	@DisplayName("grouping two elements gives both one new group id")
	void groupTwo()
	{
		Command command = group(true, PersistContext.create(a, form), PersistContext.create(b, form));

		command.execute();

		assertEquals(List.of("group a=new", "group b=new"), changes);
	}

	@Test
	@DisplayName("grouping one element alone changes nothing")
	void groupOne()
	{
		assertNull(group(true, PersistContext.create(a, form)));
	}

	@Test
	@DisplayName("ungrouping two selected elements clears the group id of both; one element alone changes nothing")
	void ungroup()
	{
		Command command = group(false, PersistContext.create(a, form), PersistContext.create(b, form));
		command.execute();

		assertAll(() -> assertEquals(List.of("group a=null", "group b=null"), changes), () -> assertNull(group(false, PersistContext.create(a, form))));
	}

	@Test
	@DisplayName("grouping a selected group with another element adds the element to the group and keeps the group id")
	void groupAddsToGroup() throws Exception
	{
		a.setGroupID("group_1");
		b.setGroupID("group_1");
		FormElementGroup existing = new FormElementGroup("group_1", DesignerTestSolution.flattened(solution), form);

		Command command = group(true, existing, PersistContext.create(c, form));
		command.execute();

		assertAll(() -> assertEquals(3, changes.size(), changes.toString()), () -> assertTrue(changes.contains("group c=group_1")),
			() -> assertTrue(changes.contains("group a=group_1")), () -> assertTrue(changes.contains("group b=group_1")));
	}

	@Test
	@DisplayName("ungrouping a selected group clears the id of all its elements")
	void ungroupGroup() throws Exception
	{
		a.setGroupID("group_1");
		b.setGroupID("group_1");
		FormElementGroup existing = new FormElementGroup("group_1", DesignerTestSolution.flattened(solution), form);

		group(false, existing).execute();

		assertEquals(2, changes.stream().filter(s -> s.endsWith("=null")).count(), changes.toString());
	}
}
