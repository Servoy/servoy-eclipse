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
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.commands.AddContainerCommand;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.DuplicateGhostsHandler;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.GhostHandler;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IChildWebObject;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.persistence.WebCustomType;

/**
 * {@link DuplicateGhostsHandler}: the form editor asks to duplicate the ghosts (the tabs of a tab panel) it shows. Each ghost that belongs to the
 * given parent becomes a copy of itself at the drop index, the copies are selected and the model is told; one undo removes the copies again. A
 * parent that is not found, a ghost that is not found or belongs to another parent, and a request with missing arguments change nothing. The
 * form, the tab panels and the tabs are real; the editor, the selection and the model lookup are mocks, and the repository delete is recorded.
 */
class DuplicateGhostsHandlerTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private Form form;
	private WebComponent panel;
	private WebComponent otherPanel;
	private WebCustomType first;
	private WebCustomType second;
	private WebCustomType foreign;
	private CommandStack stack;
	private ISelectionProvider selection;
	private DuplicateGhostsHandler handler;
	private final List<List<IPersist>> fired = new ArrayList<>();
	private final List<IPersist> deleted = new ArrayList<>();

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
		panel = form.createNewWebComponent("panel", DesignerTestSolution.TABPANEL);
		panel.setLocation(new Point(10, 10));
		otherPanel = form.createNewWebComponent("other", DesignerTestSolution.TABPANEL);
		otherPanel.setLocation(new Point(10, 100));
		first = AddContainerCommand.addCustomType(panel, "tabs", "one", -1, null);
		first.setProperty("text", "First");
		second = AddContainerCommand.addCustomType(panel, "tabs", "two", -1, null);
		second.setProperty("text", "Second");
		foreign = AddContainerCommand.addCustomType(otherPanel, "tabs", "three", -1, null);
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
		selection = mock(ISelectionProvider.class);
		handler = new DuplicateGhostsHandler(editor, selection)
		{
			@Override
			protected void runInUIThread(Runnable runnable)
			{
				runnable.run();
			}

			@Override
			protected void firePersistsChanged(List<IPersist> persists)
			{
				fired.add(new ArrayList<>(persists));
			}

			@Override
			protected void deleteObject(IPersist persist) throws RepositoryException
			{
				deleted.add(persist);
			}
		};
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
	}

	private String ghost(WebComponent parent, WebCustomType tab)
	{
		return GhostHandler.getGhostPersistIdentifier(parent, tab).toJSONString();
	}

	private JSONObject request(WebComponent parent, int dropIndex, String... ghosts)
	{
		JSONArray uuids = new JSONArray();
		for (String ghost : ghosts)
			uuids.put(ghost);
		return new JSONObject().put("uuids", uuids).put("parentUuid", parent.getUUID().toString()).put("dropIndex", dropIndex);
	}

	private IChildWebObject[] tabs(WebComponent of)
	{
		return (IChildWebObject[])of.getProperty("tabs");
	}

	@Test
	@DisplayName("a ghost is copied at the drop index with its properties, the copy is selected and the model is told; one undo removes the copy")
	void duplicatesGhost()
	{
		assertNull(handler.executeMethod("duplicateGhosts", request(panel, 1, ghost(panel, first))));

		IChildWebObject[] tabs = tabs(panel);
		WebCustomType copy = (WebCustomType)tabs[1];
		ArgumentCaptor<ISelection> selected = ArgumentCaptor.forClass(ISelection.class);
		verify(selection).setSelection(selected.capture());
		boolean canUndo = stack.canUndo();
		List<IPersist> notified = fired.get(0);
		int notifications = fired.size();
		stack.undo();

		assertAll(() -> assertEquals(3, tabs.length), () -> assertSame(first, tabs[0]), () -> assertNotSame(first, copy),
			() -> assertEquals("First", copy.getProperty("text")), () -> assertSame(second, tabs[2]), () -> assertEquals(1, notifications),
			() -> assertTrue(notified.contains(copy)), () -> assertTrue(notified.contains(panel)), () -> assertEquals(1, selected.getValue().isEmpty() ? 0 : 1),
			() -> assertTrue(canUndo), () -> assertEquals(List.of(copy), deleted), () -> assertEquals(2, fired.size()));
	}

	@Test
	@DisplayName("several ghosts are copied one after the other from the drop index on")
	void duplicatesSeveral()
	{
		handler.executeMethod("duplicateGhosts", request(panel, 0, ghost(panel, first), ghost(panel, second)));

		IChildWebObject[] tabs = tabs(panel);
		assertAll(() -> assertEquals(4, tabs.length), () -> assertEquals("First", tabs[0].getProperty("text")),
			() -> assertEquals("Second", tabs[1].getProperty("text")), () -> assertSame(first, tabs[2]), () -> assertSame(second, tabs[3]),
			() -> assertEquals(3, fired.get(0).size()));
	}

	@Test
	@DisplayName("a ghost of another parent, an unknown ghost and an unknown parent are skipped and change nothing")
	void skipped()
	{
		handler.executeMethod("duplicateGhosts", request(panel, 0, ghost(otherPanel, foreign)));
		handler.executeMethod("duplicateGhosts", request(panel, 0, "{\"not\":\"a ghost\"}"));
		JSONObject unknownParent = request(panel, 0, ghost(panel, first)).put("parentUuid", com.servoy.j2db.util.UUID.randomUUID().toString());
		handler.executeMethod("duplicateGhosts", unknownParent);

		assertAll(() -> assertEquals(2, tabs(panel).length), () -> assertEquals(1, tabs(otherPanel).length), () -> assertTrue(fired.isEmpty()),
			() -> assertTrue(deleted.isEmpty()),
			() -> assertSame(first, tabs(panel)[0]), () -> assertSame(second, tabs(panel)[1]));
		verify(selection, never()).setSelection(any());
	}

	@Test
	@DisplayName("a request without its arguments is ignored")
	void missingArguments()
	{
		handler.executeMethod("duplicateGhosts", new JSONObject());

		assertAll(() -> assertEquals(2, tabs(panel).length), () -> assertTrue(fired.isEmpty()));
	}
}
