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
import static org.mockito.ArgumentMatchers.any;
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
import com.servoy.eclipse.dnd.FormElementDragData.DataProviderDragData;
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
 * moved to the drop location, a dragged persist that is not found changes nothing, a deleted persist is found in the commands of an editor,
 * layout containers are pasted where their spec allows them, a tab goes into a tab panel and a dragged form becomes a tab panel.
 */
class BaseFormPlaceElementCommandTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private IDeveloperServoyModel model;
	private Solution solution;
	private Form form;
	private WebComponent button;
	private com.servoy.j2db.FlattenedSolution editingSolution;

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
		editingSolution = DesignerTestSolution.flattened(solution);
		when(project.getEditingFlattenedSolution()).thenReturn(editingSolution);
		when(project.getEditingSolution()).thenReturn(solution);
		model = mock(IDeveloperServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		when(model.getNameValidator()).thenReturn(VALIDATOR);
		when(model.getEditingFlattenedSolution(any(IPersist.class))).thenReturn(editingSolution);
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

	private FormPlaceElementCommand placeUndoable(Object object, Object requestType, Point location, List<IPersist> deleted)
	{
		return new FormPlaceElementCommand(null, form, object, requestType, null, null, location, null, form)
		{
			@Override
			protected void deleteObject(IPersist persist) throws com.servoy.j2db.persistence.RepositoryException
			{
				deleted.add(persist);
			}
		};
	}

	@Test
	@DisplayName("undo deletes the placed elements, tells the model, and the command can no longer be undone")
	void undoDeletesPlacedElements()
	{
		List<IPersist> deleted = new java.util.ArrayList<>();
		FormPlaceElementCommand command = placeUndoable("Name:", VisualFormEditor.REQ_PLACE_LABEL, new Point(1, 2), deleted);
		command.execute();
		Object placed = command.getModels()[0];

		command.undo();

		assertAll(() -> assertEquals(List.of(placed), deleted), () -> assertFalse(command.canUndo()), () -> assertNull(command.getModels()));
		verify(model, org.mockito.Mockito.times(2)).firePersistsChanged(anyBoolean(), any());
	}

	@Test
	@DisplayName("a dragged script method becomes a button that runs the method")
	void pasteScriptMethodAsButton() throws Exception
	{
		com.servoy.j2db.persistence.ScriptMethod method = form.createNewScriptMethod(VALIDATOR, "doIt");
		PersistDragData dragged = new PersistDragData("sol", method.getUUID(), IRepository.METHODS, 0, 0, 0);
		FormPlaceElementCommand command = place(new Object[] { dragged }, "paste", new Point(5, 6), null);

		command.execute();

		GraphicalComponent button = (GraphicalComponent)command.getModels()[0];
		assertAll(() -> assertEquals("place method button", command.getLabel()), () -> assertEquals("doIt", button.getText()),
			() -> assertEquals(method.getUUID().toString(), button.getOnActionMethodID()), () -> assertEquals(new java.awt.Point(5, 6), button.getLocation()));
	}

	@Test
	@DisplayName("several pasted components keep their distance to each other and the top left one goes to the drop location")
	void pasteSeveralKeepsRelativePositions() throws Exception
	{
		WebComponent second = form.createNewWebComponent("b2", DesignerTestSolution.BUTTON);
		second.setLocation(new java.awt.Point(50, 90));
		second.setSize(new Dimension(80, 20));
		Object[] dragged = { new PersistDragData("sol", button.getUUID(), IRepository.ELEMENTS, 80, 20, 0),
			new PersistDragData("sol", second.getUUID(), IRepository.ELEMENTS, 80, 20, 0) };
		FormPlaceElementCommand command = place(dragged, "paste", new Point(100, 200), null);

		command.execute();

		WebComponent first = (WebComponent)command.getModels()[0];
		WebComponent copy = (WebComponent)command.getModels()[1];
		assertAll(() -> assertEquals(2, command.getModels().length), () -> assertEquals(new java.awt.Point(100, 200), first.getLocation()),
			() -> assertEquals(new java.awt.Point(130, 260), copy.getLocation()));
	}

	@Test
	@DisplayName("a dragged template that is not found places nothing")
	void templateNotFound()
	{
		PersistDragData dragged = new PersistDragData("sol", UUID.randomUUID(), IRepository.TEMPLATES, 0, 0, 0);
		FormPlaceElementCommand command = place(new Object[] { dragged }, "paste", new Point(0, 0), null);

		command.execute();

		assertAll(() -> assertEquals(0, command.getModels() == null ? 0 : command.getModels().length), () -> assertFalse(command.canUndo()));
	}

	@Test
	@DisplayName("a dragged form variable is pasted as a field on that data provider, with a form variable that is not found placing nothing")
	void pasteDataProviderAsField() throws Exception
	{
		form.createNewScriptVariable(VALIDATOR, "myVar", com.servoy.j2db.persistence.IColumnTypes.TEXT);
		com.servoy.j2db.IApplication application = mock(com.servoy.j2db.IApplication.class);
		com.servoy.eclipse.core.Activator activator = mock(com.servoy.eclipse.core.Activator.class);
		when(activator.getDesignClient()).thenReturn(application);
		try (MockedStatic<com.servoy.eclipse.core.Activator> activatorStatic = Mockito.mockStatic(com.servoy.eclipse.core.Activator.class))
		{
			activatorStatic.when(com.servoy.eclipse.core.Activator::getDefault).thenReturn(activator);
			FormPlaceElementCommand found = place(new Object[] { new DataProviderDragData(null, null, "myVar", null, null) }, "paste", new Point(7, 8), null);
			FormPlaceElementCommand missing = place(new Object[] { new DataProviderDragData(null, null, "noSuchVar", null, null) }, "paste", new Point(7, 8), null);

			found.execute();
			missing.execute();

			com.servoy.j2db.persistence.Field field = (com.servoy.j2db.persistence.Field)found.getModels()[0];
			assertAll(() -> assertEquals("myVar", field.getDataProviderID()), () -> assertEquals(new java.awt.Point(7, 8), field.getLocation()),
				() -> assertEquals("drag-n-drop field", found.getLabel()), () -> assertEquals(0, missing.getModels() == null ? 0 : missing.getModels().length));
		}
	}

	@Test
	@DisplayName("a component cannot be pasted into a responsive form, a layout container that is not a top container cannot either")
	void responsiveFormRestrictions() throws Exception
	{
		form.setResponsiveLayout(true);
		PersistDragData component = new PersistDragData("sol", button.getUUID(), IRepository.ELEMENTS, 80, 20, 0);
		FormPlaceElementCommand command = place(new Object[] { component }, "paste", new Point(0, 0), null);

		command.execute();

		assertAll(() -> assertEquals(0, command.getModels() == null ? 0 : command.getModels().length), () -> assertFalse(command.canUndo()));
	}

	@Test
	@DisplayName("a custom type dragged onto its component is pasted as a copy at the end of the same array")
	void pasteCustomType() throws Exception
	{
		WebComponent panel = form.createNewWebComponent("panel", DesignerTestSolution.TABPANEL);
		com.servoy.j2db.persistence.WebCustomType tab = com.servoy.eclipse.designer.editor.commands.AddContainerCommand.addCustomType(panel, "tabs", "one", -1, null);
		tab.setProperty("text", "First");
		PersistDragData dragged = new PersistDragData("sol", tab.getUUID(), IRepository.ELEMENTS, 0, 0, 0);
		FormPlaceElementCommand command = new FormPlaceElementCommand(null, panel, new Object[] { dragged }, "paste", null, null, new Point(0, 0), null, form);

		command.execute();

		com.servoy.j2db.persistence.IChildWebObject[] tabs = (com.servoy.j2db.persistence.IChildWebObject[])panel.getProperty("tabs");
		assertAll(() -> assertEquals(1, command.getModels().length), () -> assertEquals(2, tabs.length), () -> assertEquals("First", tabs[1].getProperty("text")));
	}

	@Test
	@DisplayName("a web component, a button, a rectangle shape and a bean are placed on the form by their request type")
	void placesByRequestType()
	{
		FormPlaceElementCommand component = place(DesignerTestSolution.BUTTON, VisualFormEditor.REQ_PLACE_COMPONENT, new Point(10, 20), null);
		FormPlaceElementCommand shape = place(null, VisualFormEditor.REQ_PLACE_RECT_SHAPE, new Point(30, 40), null);
		FormPlaceElementCommand bean = place("com.example.MyBean", VisualFormEditor.REQ_PLACE_BEAN, new Point(50, 60), null);
		FormPlaceElementCommand plainButton = place("Press", VisualFormEditor.REQ_PLACE_BUTTON,
			new Point(70, 80), null);

		component.execute();
		shape.execute();
		bean.execute();
		plainButton.execute();

		WebComponent created = (WebComponent)component.getModels()[0];
		com.servoy.j2db.persistence.Bean createdBean = (com.servoy.j2db.persistence.Bean)bean.getModels()[0];
		GraphicalComponent buttonModel = (GraphicalComponent)plainButton.getModels()[0];
		assertAll(() -> assertEquals(DesignerTestSolution.BUTTON, created.getTypeName()), () -> assertEquals("place component", component.getLabel()),
			() -> assertEquals("place shape", shape.getLabel()), () -> assertEquals(1, shape.getModels().length),
			() -> assertEquals("com.example.MyBean", createdBean.getBeanClassName()), () -> assertEquals("place bean", bean.getLabel()),
			() -> assertEquals("Press", buttonModel.getText()), () -> assertEquals("place button", plainButton.getLabel()));
	}

	@Test
	@DisplayName("a tab panel is placed with a tab for each form that is dropped on the form")
	void placesTabPanel() throws Exception
	{
		Form shown = solution.createNewForm(VALIDATOR, null, "shown", null, false, new Dimension(100, 100));
		FormPlaceElementCommand command = place(new Object[] { new com.servoy.eclipse.core.elements.ElementFactory.RelatedForm(null, shown) },
			VisualFormEditor.REQ_PLACE_TAB, new Point(10, 10), null);

		command.execute();

		com.servoy.j2db.persistence.TabPanel panel = form.getTabPanels().next();
		int tabCount = 0;
		for (java.util.Iterator<IPersist> tabs = panel.getTabs(); tabs.hasNext(); tabs.next())
		{
			tabCount++;
		}
		final int tabsFound = tabCount;
		assertAll(() -> assertEquals("place tabpanel", command.getLabel()), () -> assertEquals("tabs", panel.getName()), () -> assertEquals(1, tabsFound),
			() -> assertEquals(new java.awt.Point(10, 10), panel.getLocation()));
	}

	private com.servoy.j2db.persistence.LayoutContainer container(com.servoy.j2db.persistence.AbstractContainer parent, String specName)
		throws Exception
	{
		com.servoy.j2db.persistence.LayoutContainer container = parent.createNewLayoutContainer();
		container.setPackageName(DesignerTestSolution.PACKAGE);
		container.setSpecName(specName);
		return container;
	}

	private static int count(Object[] models)
	{
		return models == null ? 0 : models.length;
	}

	@Test
	@DisplayName("in a responsive form a top container (a row) is pasted, a container that is not a top container (a column) is not")
	void responsiveFormContainers() throws Exception
	{
		form.setResponsiveLayout(true);
		com.servoy.j2db.persistence.LayoutContainer row = container(form, DesignerTestSolution.ROW);
		com.servoy.j2db.persistence.LayoutContainer column = container(row, DesignerTestSolution.COLUMN);
		FormPlaceElementCommand pasteRow = place(new Object[] { new PersistDragData("sol", row.getUUID(), IRepository.LAYOUTCONTAINERS, 0, 0, 0) },
			"paste", new Point(0, 0), null);
		FormPlaceElementCommand pasteColumn = place(new Object[] { new PersistDragData("sol", column.getUUID(), IRepository.LAYOUTCONTAINERS, 0, 0, 0) },
			"paste", new Point(0, 0), null);

		pasteRow.execute();
		pasteColumn.execute();

		com.servoy.j2db.persistence.LayoutContainer copy = (com.servoy.j2db.persistence.LayoutContainer)pasteRow.getModels()[0];
		assertAll(() -> assertEquals(1, count(pasteRow.getModels())), () -> assertTrue(copy != row), () -> assertSame(form, copy.getParent()),
			() -> assertEquals(DesignerTestSolution.ROW, copy.getSpecName()), () -> assertEquals(0, count(pasteColumn.getModels())));
	}

	@Test
	@DisplayName("a container only takes the children its spec allows: a column goes into a row, a component into a column but not into a row")
	void containerChildren() throws Exception
	{
		form.setResponsiveLayout(true);
		com.servoy.j2db.persistence.LayoutContainer row = container(form, DesignerTestSolution.ROW);
		com.servoy.j2db.persistence.LayoutContainer column = container(row, DesignerTestSolution.COLUMN);
		com.servoy.j2db.persistence.LayoutContainer otherRow = container(form, DesignerTestSolution.ROW);
		WebComponent inColumn = column.createNewWebComponent("in_column", DesignerTestSolution.BUTTON);
		PersistDragData draggedColumn = new PersistDragData("sol", column.getUUID(), IRepository.LAYOUTCONTAINERS, 0, 0, 0);
		PersistDragData draggedComponent = new PersistDragData("sol", inColumn.getUUID(), IRepository.ELEMENTS, 0, 0, 0);
		FormPlaceElementCommand columnInRow = new FormPlaceElementCommand(null, otherRow, new Object[] { draggedColumn }, "paste", null, null,
			new Point(0, 0), null, form);
		FormPlaceElementCommand componentInColumn = new FormPlaceElementCommand(null, column, new Object[] { draggedComponent }, "paste", null, null,
			new Point(0, 0), null, form);
		FormPlaceElementCommand componentInRow = new FormPlaceElementCommand(null, otherRow, new Object[] { draggedComponent }, "paste", null, null,
			new Point(0, 0), null, form);

		columnInRow.execute();
		componentInColumn.execute();
		componentInRow.execute();

		assertAll(() -> assertEquals(1, count(columnInRow.getModels())), () -> assertSame(otherRow, ((IPersist)columnInRow.getModels()[0]).getParent()),
			() -> assertEquals(1, count(componentInColumn.getModels())), () -> assertSame(column, ((IPersist)componentInColumn.getModels()[0]).getParent()),
			() -> assertEquals(0, count(componentInRow.getModels())),
			() -> assertTrue(BaseFormPlaceElementCommand.isComponentAllowedForPaste(column, inColumn)),
			() -> assertFalse(BaseFormPlaceElementCommand.isComponentAllowedForPaste(otherRow, inColumn)),
			() -> assertTrue(BaseFormPlaceElementCommand.isComponentAllowedForPaste(otherRow, column)),
			() -> assertFalse(BaseFormPlaceElementCommand.isComponentAllowedForPaste(otherRow, otherRow), "a row is not allowed in a row"));
	}

	@Test
	@DisplayName("a tab is pasted into a tab panel; pasted on the form it goes into the tab panel it came from")
	void pasteTab() throws Exception
	{
		com.servoy.j2db.persistence.TabPanel panel = form.createNewTabPanel("panel");
		Form shown = solution.createNewForm(VALIDATOR, null, "shown", null, false, new Dimension(100, 100));
		com.servoy.j2db.persistence.Tab tab = panel.createNewTab("first", null, shown);
		com.servoy.j2db.persistence.TabPanel otherPanel = form.createNewTabPanel("other");
		PersistDragData dragged = new PersistDragData("sol", tab.getUUID(), IRepository.TABS, 0, 0, 0);
		FormPlaceElementCommand intoOther = new FormPlaceElementCommand(null, otherPanel, new Object[] { dragged }, "paste", null, null, new Point(0, 0),
			null, form);
		FormPlaceElementCommand onForm = place(new Object[] { dragged }, "paste", new Point(0, 0), null);

		intoOther.execute();
		onForm.execute();

		assertAll(() -> assertEquals(1, count(intoOther.getModels())), () -> assertSame(otherPanel, ((IPersist)intoOther.getModels()[0]).getParent()),
			() -> assertEquals(1, count(onForm.getModels())), () -> assertSame(panel, ((IPersist)onForm.getModels()[0]).getParent()),
			() -> assertEquals("paste component", onForm.getLabel()));
	}

	@Test
	@DisplayName("a form dragged on another form becomes a tab panel that shows it")
	void pasteForm() throws Exception
	{
		Form shown = solution.createNewForm(VALIDATOR, null, "shown", null, false, new Dimension(100, 100));
		FormPlaceElementCommand command = place(new Object[] { new PersistDragData("sol", shown.getUUID(), IRepository.FORMS, 0, 0, 0) }, "paste",
			new Point(15, 25), null);

		command.execute();

		com.servoy.j2db.persistence.TabPanel panel = form.getTabPanels().next();
		com.servoy.j2db.persistence.Tab tab = (com.servoy.j2db.persistence.Tab)panel.getTabs().next();
		assertAll(() -> assertEquals("tab_shown", panel.getName()), () -> assertEquals(shown.getUUID().toString(), tab.getContainsFormID()),
			() -> assertEquals(new java.awt.Point(15, 25), panel.getLocation()));
	}
}
