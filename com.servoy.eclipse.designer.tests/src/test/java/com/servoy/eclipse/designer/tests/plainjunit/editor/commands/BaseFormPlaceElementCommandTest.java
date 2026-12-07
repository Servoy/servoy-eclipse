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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.Collection;
import java.util.List;

import org.eclipse.swt.graphics.Point;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.designer.editor.VisualFormEditor;
import com.servoy.eclipse.designer.editor.commands.BaseFormPlaceElementCommand;
import com.servoy.eclipse.designer.editor.commands.FormElementDeleteCommand;
import com.servoy.eclipse.designer.editor.commands.FormPlaceElementCommand;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.dnd.FormElementDragData.PersistDragData;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.commands.CompoundCommand;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.util.UUID;

/**
 * {@link BaseFormPlaceElementCommand} through {@link FormPlaceElementCommand}: placing a label on a form and pasting a dragged component. The developer
 * model is replaced with {@link ServoyModelManager#setModelForTests}, so the commands run on a real solution, form and elements without a
 * workspace: the new element is created at the next location, resized to the requested size, the model is told about the change, a paste is
 * moved to the drop location, a dragged persist that is not found changes nothing, and a deleted persist is found in the commands of an editor.
 */
class BaseFormPlaceElementCommandTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private IDeveloperServoyModel model;
	private Solution solution;
	private Form form;
	private WebComponent button;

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
		button = form.createNewWebComponent("b1", DesignerTestSolution.BUTTON);
		button.setLocation(new java.awt.Point(20, 30));
		button.setSize(new Dimension(80, 20));
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		when(project.getEditingSolution()).thenReturn(solution);
		model = mock(IDeveloperServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		when(model.getNameValidator()).thenReturn(VALIDATOR);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		ServoyModelManager.setModelForTests(model);
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
		finderStatic.close();
	}

	private FormPlaceElementCommand place(Object object, Object requestType, Point location, Dimension size)
	{
		return new FormPlaceElementCommand(null, form, object, requestType, null, null, location, size, form);
	}

	@SuppressWarnings("unchecked")
	private List<IPersist> notified()
	{
		ArgumentCaptor<Collection<IPersist>> changes = ArgumentCaptor.forClass(Collection.class);
		verify(model).firePersistsChanged(anyBoolean(), changes.capture());
		return List.copyOf(changes.getValue());
	}

	@Test
	@DisplayName("a label is placed at the location with its text, the model is told, and the command can be undone")
	void placeLabel()
	{
		FormPlaceElementCommand command = place("Name:", VisualFormEditor.REQ_PLACE_LABEL, new Point(40, 50), null);

		command.execute();

		GraphicalComponent label = (GraphicalComponent)command.getModels()[0];
		assertAll(() -> assertEquals(1, command.getModels().length), () -> assertEquals("Name:", label.getText()),
			() -> assertEquals(new java.awt.Point(40, 50), label.getLocation()), () -> assertEquals("place label", command.getLabel()),
			() -> assertTrue(command.canUndo()), () -> assertTrue(notified().contains(label)), () -> assertSame(form, label.getParent()));
	}

	@Test
	@DisplayName("a label placed with a size is resized to it")
	void placeWithSize()
	{
		FormPlaceElementCommand command = place("Name:", VisualFormEditor.REQ_PLACE_LABEL, new Point(40, 50), new Dimension(200, 40));

		command.execute();

		GraphicalComponent label = (GraphicalComponent)command.getModels()[0];
		assertEquals(new Dimension(200, 40), label.getSize());
	}

	@Test
	@DisplayName("a command that is not supported places nothing and cannot be undone")
	void unsupported()
	{
		FormPlaceElementCommand command = place(Integer.valueOf(5), "unknown request", new Point(0, 0), null);

		command.execute();

		assertAll(() -> assertNull(command.getModels()), () -> assertFalse(command.canUndo()));
	}

	@Test
	@DisplayName("a dragged component is pasted as a copy at the drop location and the model is told")
	void pasteComponent()
	{
		PersistDragData dragged = new PersistDragData("sol", button.getUUID(), IRepository.ELEMENTS, 80, 20, 0);
		FormPlaceElementCommand command = place(new Object[] { dragged }, "paste", new Point(100, 120), null);

		command.execute();

		assertAll(() -> assertEquals(1, command.getModels().length), () -> assertNotNull(command.getModels()[0]),
			() -> assertTrue(command.getModels()[0] instanceof WebComponent), () -> assertTrue(command.getModels()[0] != button),
			() -> assertEquals("paste component", command.getLabel()), () -> assertTrue(notified().contains(command.getModels()[0])));
	}

	@Test
	@DisplayName("a dragged persist of an unknown project or an unknown uuid is not pasted")
	void pasteNotFound()
	{
		PersistDragData unknownProject = new PersistDragData("other", button.getUUID(), IRepository.ELEMENTS, 80, 20, 0);
		FormPlaceElementCommand command = place(new Object[] { unknownProject }, "paste", new Point(0, 0), null);

		command.execute();

		assertAll(() -> assertEquals(0, command.getModels() == null ? 0 : command.getModels().length), () -> assertFalse(command.canUndo()));
	}

	@Test
	@DisplayName("a component can be pasted into anything that is not a layout container")
	void componentAllowed()
	{
		assertAll(() -> assertTrue(BaseFormPlaceElementCommand.isComponentAllowedForPaste(form, button)),
			() -> assertTrue(BaseFormPlaceElementCommand.isComponentAllowedForPaste("not a persist", button)));
	}

	@Test
	@DisplayName("a deleted persist is found in the commands of an editor, also inside a compound command, by its uuid or the uuid of a child")
	void findsDeletedPersist()
	{
		FormElementDeleteCommand delete = new FormElementDeleteCommand(button);
		CompoundCommand compound = new CompoundCommand();
		compound.add(delete);

		assertAll(() -> assertSame(button, BaseFormPlaceElementCommand.findDeletedPersist(new Object[] { delete }, button.getUUID())),
			() -> assertSame(button, BaseFormPlaceElementCommand.findDeletedPersist(new Object[] { compound }, button.getUUID())),
			() -> assertNull(BaseFormPlaceElementCommand.findDeletedPersist(new Object[] { delete }, UUID.randomUUID())),
			() -> assertNull(BaseFormPlaceElementCommand.findDeletedPersist(new Object[0], button.getUUID())));
	}
}
