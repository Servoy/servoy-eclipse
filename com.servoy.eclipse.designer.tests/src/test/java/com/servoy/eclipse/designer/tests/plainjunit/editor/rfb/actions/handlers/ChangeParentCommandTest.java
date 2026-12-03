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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.commands.AddContainerCommand;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.ChangeParentCommand;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IChildWebObject;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.ISupportChilds;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.persistence.WebCustomType;

/**
 * {@link ChangeParentCommand}: dragging an element of a responsive form to another container, or to another place in its own container. The
 * element moves to the new parent, the elements of that parent are numbered again in their new order (location 1,1 / 2,2 / ...), the custom
 * types of a component are reordered in their array, and undo puts everything back. Moving an element of a super form or into its own child is
 * refused. The form and its elements are real; only the model lookup is a mock and the persist changes are collected.
 */
class ChangeParentCommandTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private Solution solution;
	private Form form;
	private final List<List<IPersist>> fired = new ArrayList<>();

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

	private ChangeParentCommand move(IPersist child, ISupportChilds newParent, IPersist target, boolean after)
	{
		return move(child, newParent, target, form, after);
	}

	private ChangeParentCommand move(IPersist child, ISupportChilds newParent, IPersist target, Form onForm, boolean after)
	{
		return new ChangeParentCommand(child, newParent, target, onForm, after)
		{
			@Override
			protected void firePersistsChanged(List<IPersist> changes)
			{
				fired.add(new ArrayList<>(changes));
			}
		};
	}

	private LayoutContainer container(ISupportChilds parent, int position) throws Exception
	{
		LayoutContainer container = parent instanceof Form f ? f.createNewLayoutContainer() : ((LayoutContainer)parent).createNewLayoutContainer();
		container.setLocation(new Point(position, position));
		return container;
	}

	private static List<IPersist> children(ISupportChilds parent)
	{
		List<IPersist> children = new ArrayList<>();
		parent.getAllObjects().forEachRemaining(children::add);
		children.sort((a, b) -> ((LayoutContainer)a).getLocation().x - ((LayoutContainer)b).getLocation().x);
		return children;
	}

	@Test
	@DisplayName("moving a container into another one adds it at the end there and numbers the children of the new parent; undo moves it back")
	void toOtherParent() throws Exception
	{
		LayoutContainer row = container(form, 1);
		LayoutContainer column = container(row, 1);
		LayoutContainer other = container(form, 2);
		LayoutContainer moved = container(form, 3);
		ChangeParentCommand command = move(moved, row, null, false);

		assertTrue(command.canExecute());
		command.execute();
		List<IPersist> inRow = children(row);
		Point movedInRow = moved.getLocation();
		command.undo();

		assertAll(() -> assertEquals(List.of(column, moved), inRow), () -> assertEquals(new Point(2, 2), movedInRow),
			() -> assertSame(form, moved.getParent()), () -> assertEquals(List.of(row, other, moved), children(form)),
			() -> assertTrue(fired.get(0).contains(moved), fired.toString()), () -> assertEquals(2, fired.size()));
	}

	@Test
	@DisplayName("moving within the same container puts the element before or after the target, and undo restores the old order")
	void sameParentOrder() throws Exception
	{
		LayoutContainer first = container(form, 1);
		LayoutContainer second = container(form, 2);
		LayoutContainer third = container(form, 3);

		ChangeParentCommand before = move(third, null, first, false);
		before.execute();
		List<IPersist> thirdFirst = children(form);
		Point thirdAfterMove = third.getLocation();
		before.undo();
		List<IPersist> restored = children(form);
		move(first, form, second, true).execute();

		assertAll(() -> assertEquals(List.of(third, first, second), thirdFirst), () -> assertEquals(new Point(1, 1), thirdAfterMove),
			() -> assertEquals(List.of(first, second, third), restored), () -> assertEquals(List.of(second, first, third), children(form)));
	}

	@Test
	@DisplayName("a target that is not in the new parent puts the element at the end")
	void unknownTarget() throws Exception
	{
		LayoutContainer first = container(form, 1);
		LayoutContainer second = container(form, 2);
		LayoutContainer elsewhere = container(first, 1);

		move(first, null, elsewhere, false).execute();

		assertEquals(List.of(second, first), children(form));
	}

	@Test
	@DisplayName("a container cannot be moved into its own child, nor can an element of a super form get another parent")
	void refused() throws Exception
	{
		LayoutContainer outer = container(form, 1);
		LayoutContainer inner = container(outer, 1);
		Form subForm = solution.createNewForm(VALIDATOR, null, "sub", null, false, new Dimension(300, 200));
		subForm.setExtendsForm(form);
		LayoutContainer target = container(subForm, 1);

		assertAll(() -> assertFalse(move(outer, inner, null, false).canExecute()), () -> assertTrue(move(inner, form, null, false).canExecute()),
			() -> assertFalse(move(outer, target, null, subForm, false).canExecute()), () -> assertTrue(move(outer, null, null, subForm, false).canExecute()));
	}

	@Test
	@DisplayName("a custom type of a component is moved to its new place in the array of its property")
	void customTypeOrder() throws Exception
	{
		WebComponent panel = form.createNewWebComponent("panel1", DesignerTestSolution.TABPANEL);
		WebCustomType first = AddContainerCommand.addCustomType(panel, "tabs", null, -1, null);
		WebCustomType second = AddContainerCommand.addCustomType(panel, "tabs", null, -1, null);
		WebCustomType third = AddContainerCommand.addCustomType(panel, "tabs", null, -1, null);

		move(third, null, first, false).execute();

		IChildWebObject[] tabs = (IChildWebObject[])panel.getProperty("tabs");
		assertAll(() -> assertEquals(3, tabs.length), () -> assertSame(third, tabs[0]), () -> assertSame(first, tabs[1]), () -> assertSame(second, tabs[2]));
	}
}
