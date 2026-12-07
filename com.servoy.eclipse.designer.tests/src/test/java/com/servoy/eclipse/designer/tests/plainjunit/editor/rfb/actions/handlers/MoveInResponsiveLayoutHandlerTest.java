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

import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.ChangeParentCommand;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.MoveInResponsiveLayoutHandler;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.ISupportFormElements;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.PersistIdentifier;

/**
 * {@link MoveInResponsiveLayoutHandler}: what the form editor sends after the user dragged elements of a responsive form to another container
 * or to another place. The parent is the container of the drop target (the form when there is none), the elements are put before the right
 * sibling, an element that is alone in its parent and dropped on that parent stays, and inherited elements keep their parent and are only
 * refreshed. The form and its containers are real; the model lookup and the editor are mocks.
 */
class MoveInResponsiveLayoutHandlerTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private Solution solution;
	private Form form;
	private CommandStack stack;
	private MoveInResponsiveLayoutHandler handler;
	private final List<List<IPersist>> refreshed = new ArrayList<>();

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
		stack = new CommandStack();
		BaseVisualFormEditor editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		when(editor.getCommandStack()).thenReturn(stack);
		handler = new MoveInResponsiveLayoutHandler(editor)
		{
			@Override
			protected void runInUIThread(Runnable runnable)
			{
				runnable.run();
			}

			@Override
			protected void firePersistsChanged(List<IPersist> persists)
			{
				refreshed.add(new ArrayList<>(persists));
			}

			@Override
			protected ChangeParentCommand createChangeParentCommand(IPersist persist, ISupportFormElements parent, IPersist rightSibling)
			{
				return new ChangeParentCommand(persist, parent, rightSibling, form, false)
				{
					@Override
					protected void firePersistsChanged(List<IPersist> changes)
					{
					}
				};
			}
		};
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
	}

	private LayoutContainer container(Object parent, int position) throws Exception
	{
		LayoutContainer container = parent instanceof Form f ? f.createNewLayoutContainer() : ((LayoutContainer)parent).createNewLayoutContainer();
		container.setLocation(new Point(position, position));
		return container;
	}

	private static String id(IPersist persist)
	{
		return PersistIdentifier.fromPersist(persist).toJSONString();
	}

	private JSONObject drop(IPersist persist, IPersist target, IPersist rightSibling)
	{
		JSONObject properties = new JSONObject();
		if (target != null) properties.put("dropTargetUUID", id(target));
		if (rightSibling != null) properties.put("rightSibling", id(rightSibling));
		return new JSONObject().put("components", new JSONArray().put(new JSONObject().put(id(persist), properties)));
	}

	private static List<IPersist> children(LayoutContainer parent)
	{
		List<IPersist> children = new ArrayList<>();
		parent.getAllObjects().forEachRemaining(children::add);
		children.sort((a, b) -> ((LayoutContainer)a).getLocation().x - ((LayoutContainer)b).getLocation().x);
		return children;
	}

	@Test
	@DisplayName("an element dropped on a container is moved into it, in one command on the stack; one undo moves it back")
	void intoContainer() throws Exception
	{
		LayoutContainer row = container(form, 1);
		LayoutContainer other = container(form, 2);

		assertNull(handler.executeMethod("moveInResponsiveLayout", drop(other, row, null)));
		boolean canUndo = stack.canUndo();
		LayoutContainer movedParent = (LayoutContainer)other.getParent();
		stack.undo();

		assertAll(() -> assertTrue(canUndo), () -> assertSame(row, movedParent), () -> assertSame(form, other.getParent()), () -> assertTrue(refreshed.isEmpty()));
	}

	@Test
	@DisplayName("a drop without a target puts the element on the form, before the right sibling")
	void toFormBeforeSibling() throws Exception
	{
		LayoutContainer row = container(form, 1);
		LayoutContainer first = container(form, 2);
		LayoutContainer inner = container(row, 1);

		handler.executeMethod("moveInResponsiveLayout", drop(inner, null, first));

		List<IPersist> onForm = new ArrayList<>();
		form.getAllObjects().forEachRemaining(onForm::add);
		onForm.sort((a, b) -> ((LayoutContainer)a).getLocation().x - ((LayoutContainer)b).getLocation().x);
		assertAll(() -> assertSame(form, inner.getParent()), () -> assertEquals(List.of(row, inner, first), onForm), () -> assertTrue(children(row).isEmpty()));
	}

	@Test
	@DisplayName("an element that is alone in its parent and dropped on that parent is left alone")
	void aloneInParent() throws Exception
	{
		LayoutContainer row = container(form, 1);
		LayoutContainer only = container(row, 1);

		handler.executeMethod("moveInResponsiveLayout", drop(only, row, null));

		assertAll(() -> assertFalse(stack.canUndo()), () -> assertSame(row, only.getParent()));
	}

	@Test
	@DisplayName("an element dropped before its sibling in the same parent changes the order there")
	void reorderInParent() throws Exception
	{
		LayoutContainer row = container(form, 1);
		LayoutContainer a = container(row, 1);
		LayoutContainer b = container(row, 2);

		handler.executeMethod("moveInResponsiveLayout", drop(b, row, a));

		assertAll(() -> assertTrue(stack.canUndo()), () -> assertEquals(List.of(b, a), children(row)));
	}

	@Test
	@DisplayName("an unknown identifier changes nothing")
	void unknown() throws Exception
	{
		LayoutContainer row = container(form, 1);
		JSONObject args = new JSONObject().put("components", new JSONArray().put(
			new JSONObject().put(PersistIdentifier.fromSimpleUUID(com.servoy.j2db.util.UUID.randomUUID()).toJSONString(), new JSONObject())));

		handler.executeMethod("moveInResponsiveLayout", args);

		assertAll(() -> assertFalse(stack.canUndo()), () -> assertSame(form, row.getParent()));
	}
}
