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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.ui.IEditorSite;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebObjectSpecification;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.commands.AddContainerCommand;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.AbstractContainer;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IChildWebObject;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;

/**
 * {@link AddContainerCommand#execute}: the add command of the form editor menu. It takes the selection of the outline or of the editor, asks
 * for a spec or a template when the request has no parameters (or only the template parameter), and puts one command on the stack of the editor
 * that creates a layout container, a custom type or a web component under the selected element. The form, specs and persists are real; the
 * editor, its stack, the dialogs and the UI work after the change are test overrides, and the model is replaced through
 * {@link ServoyModelManager#setModelForTests}.
 */
class AddContainerCommandExecuteTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();
	private static final String PREFIX = "com.servoy.eclipse.designer.editor.rfb.menu.";

	private MockedStatic<ServoyModelFinder> finderStatic;
	private IDeveloperServoyModel model;
	private Solution solution;
	private Form form;
	private WebComponent panel;
	private CommandStack stack;
	private BaseVisualFormEditor editor;
	private ISelectionProvider selectionProvider;
	private PersistContext outlineSelection;
	private Object chosen;
	private int templateDialogs;
	private List<WebObjectSpecification> offeredSpecs;
	private final List<IPersist> deleted = new ArrayList<>();
	private final List<Object> afterCreated = new ArrayList<>();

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
		panel = form.createNewWebComponent("panel", DesignerTestSolution.TABPANEL);
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		model = mock(IDeveloperServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		when(model.getNameValidator()).thenReturn(VALIDATOR);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		ServoyModelManager.setModelForTests(model);
		stack = new CommandStack();
		editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		when(editor.getCommandStack()).thenReturn(stack);
		IEditorSite site = mock(IEditorSite.class);
		selectionProvider = mock(ISelectionProvider.class);
		when(site.getSelectionProvider()).thenReturn(selectionProvider);
		when(editor.getSite()).thenReturn(site);
		when(selectionProvider.getSelection()).thenReturn(new StructuredSelection(PersistContext.create(form, form)));
		outlineSelection = null;
		chosen = null;
		templateDialogs = 0;
		offeredSpecs = null;
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
		finderStatic.close();
	}

	private AddContainerCommand command(BaseVisualFormEditor activeEditor)
	{
		return new AddContainerCommand()
		{
			@Override
			protected BaseVisualFormEditor getActiveEditor()
			{
				return activeEditor;
			}

			@Override
			protected PersistContext getOutlineSelection()
			{
				return outlineSelection;
			}

			@Override
			protected Object selectTemplate(BaseVisualFormEditor forEditor, AbstractContainer container)
			{
				templateDialogs++;
				return chosen;
			}

			@Override
			protected Object selectSpec(BaseVisualFormEditor forEditor, List<WebObjectSpecification> specs)
			{
				offeredSpecs = specs;
				return chosen;
			}

			@Override
			protected void deleteObject(IPersist persist) throws RepositoryException
			{
				deleted.add(persist);
			}

			@Override
			protected void afterCreated(BaseVisualFormEditor forEditor, ISelectionProvider provider, boolean fullRefreshNeeded, IStructuredSelection newSelection,
				IPersist finalPersist)
			{
				afterCreated.add(fullRefreshNeeded);
				afterCreated.add(newSelection);
				afterCreated.add(finalPersist);
			}
		};
	}

	private static ExecutionEvent event(String... keyValues)
	{
		Map<String, String> parameters = new HashMap<>();
		for (int i = 0; i < keyValues.length; i += 2)
			parameters.put(keyValues[i], keyValues[i + 1]);
		return new ExecutionEvent(null, parameters, null, null);
	}

	private static List<IPersist> children(AbstractContainer container)
	{
		List<IPersist> list = new ArrayList<>();
		container.getAllObjects().forEachRemaining(list::add);
		return list;
	}

	@Test
	@DisplayName("with a spec in the request a layout container with the config is created under the selected form, and the model and the UI are told")
	void addsLayoutContainer() throws Exception
	{
		assertNull(command(editor).execute(
			event(PREFIX + "add.spec", "row", PREFIX + "add.package", "pack", PREFIX + "add.config", "{\"class\":\"fluid\"}")));

		List<IPersist> inForm = children(form);
		LayoutContainer container = (LayoutContainer)inForm.stream().filter(LayoutContainer.class::isInstance).findFirst().get();
		assertAll(() -> assertTrue(stack.canUndo()), () -> assertEquals("row", container.getSpecName()), () -> assertEquals("pack", container.getPackageName()),
			() -> assertEquals("fluid", container.getAttribute("class")), () -> assertEquals(container, afterCreated.get(2)),
			() -> assertEquals(false, afterCreated.get(0)), () -> assertTrue(afterCreated.get(1) instanceof IStructuredSelection));
		verify(model).firePersistsChanged(anyBoolean(), any());
	}

	@Test
	@DisplayName("undo of the add command deletes the created element and tells the model again")
	void undoDeletes() throws Exception
	{
		command(editor).execute(event(PREFIX + "add.spec", "row", PREFIX + "add.package", "pack", PREFIX + "add.config", "{\"class\":\"fluid\"}"));
		IPersist created = (IPersist)afterCreated.get(2);

		stack.undo();

		assertEquals(List.of(created), deleted);
		verify(model, org.mockito.Mockito.times(2)).firePersistsChanged(anyBoolean(), any());
	}

	@Test
	@DisplayName("with the custom type property in the request a custom type is added to the selected component")
	void addsCustomType() throws Exception
	{
		outlineSelection = PersistContext.create(panel, form);

		command(editor).execute(event(PREFIX + "customtype.property", "tabs"));

		IChildWebObject[] tabs = (IChildWebObject[])panel.getProperty("tabs");
		assertAll(() -> assertEquals(1, tabs.length), () -> assertEquals(tabs[0], afterCreated.get(2)));
	}

	@Test
	@DisplayName("without parameters the user chooses a spec, and a web component of it is created in the container with the initial values and the next location")
	void addsWebComponentOfChosenSpec() throws Exception
	{
		chosen = WebComponentSpecProvider.getSpecProviderState().getWebObjectSpecification(DesignerTestSolution.BUTTON);
		WebComponent existing = (WebComponent)children(form).get(0);
		existing.setLocation(new java.awt.Point(4, 4));

		command(editor).execute(event());

		WebComponent created = (WebComponent)afterCreated.get(2);
		assertAll(() -> assertEquals(DesignerTestSolution.BUTTON, created.getTypeName()), () -> assertEquals("button", created.getName()),
			() -> assertEquals(new java.awt.Point(5, 5), created.getLocation()), () -> assertEquals("Button", created.getProperty("text")),
			() -> assertEquals(form, created.getParent()));
	}

	@Test
	@DisplayName("a second web component of the same spec gets a numbered name")
	void numbersNames() throws Exception
	{
		chosen = WebComponentSpecProvider.getSpecProviderState().getWebObjectSpecification(DesignerTestSolution.BUTTON);

		command(editor).execute(event());
		command(editor).execute(event());

		WebComponent second = (WebComponent)afterCreated.get(5);
		assertEquals("button_1", second.getName());
	}

	@Test
	@DisplayName("the specs offered are the ones that are not deprecated and not of the default package, sorted by their label")
	void offersSortedSpecs() throws Exception
	{
		chosen = null;

		command(editor).execute(event());

		List<String> names = offeredSpecs.stream().map(WebObjectSpecification::getName).toList();
		assertAll(() -> assertEquals(names.stream().sorted().toList(), names, "sorted by name"), () -> assertEquals(DesignerTestSolution.BUTTON, names.get(0)),
			() -> assertTrue(names.containsAll(List.of(DesignerTestSolution.BUTTON, DesignerTestSolution.LIST, DesignerTestSolution.TABLE, DesignerTestSolution.TABPANEL,
				DesignerTestSolution.FORMCOMPONENT))));
	}

	@Test
	@DisplayName("when the user cancels the spec dialog or the template dialog nothing is added")
	void cancelled() throws Exception
	{
		chosen = null;
		outlineSelection = PersistContext.create(form, form);

		command(editor).execute(event());
		command(editor).execute(event(PREFIX + "add.template", "*"));

		assertAll(() -> assertFalse(stack.canUndo()), () -> assertEquals(1, templateDialogs), () -> assertTrue(afterCreated.isEmpty()));
		verify(model, never()).firePersistsChanged(anyBoolean(), any());
	}

	@Test
	@DisplayName("without an active editor or without a selection nothing happens")
	void nothingToDo() throws Exception
	{
		when(selectionProvider.getSelection()).thenReturn(StructuredSelection.EMPTY);

		assertNull(command(null).execute(event()));
		assertNull(command(editor).execute(event()));

		assertAll(() -> assertFalse(stack.canUndo()), () -> assertTrue(afterCreated.isEmpty()), () -> assertEquals(0, templateDialogs));
	}

	@Test
	@DisplayName("a container added in a container that the form inherits goes into an override of that container in the form, and the form is refreshed fully")
	void addsInInheritedContainer() throws Exception
	{
		Form base = solution.createNewForm(VALIDATOR, null, "base", null, false, new Dimension(300, 200));
		base.setResponsiveLayout(true);
		LayoutContainer row = base.createNewLayoutContainer();
		row.setPackageName(DesignerTestSolution.PACKAGE);
		row.setSpecName(DesignerTestSolution.ROW);
		LayoutContainer existing = row.createNewLayoutContainer();
		existing.setPackageName(DesignerTestSolution.PACKAGE);
		existing.setSpecName(DesignerTestSolution.COLUMN);
		form.setExtendsID(base.getUUID().toString());
		outlineSelection = PersistContext.create(row, form);

		command(editor).execute(event(PREFIX + "add.spec", DesignerTestSolution.COLUMN, PREFIX + "add.package", DesignerTestSolution.PACKAGE, PREFIX + "add.config",
			"{\"class\":\"col\"}"));

		LayoutContainer created = (LayoutContainer)afterCreated.get(2);
		LayoutContainer override = (LayoutContainer)created.getParent();
		assertAll(() -> assertTrue(override != row, "the container goes into an override, not into the container of the base form"),
			() -> assertEquals(row.getUUID().toString(), override.getExtendsID()), () -> assertEquals(form, override.getParent()),
			() -> assertEquals(List.of(existing), children(row).stream().filter(p -> p != created).toList()),
			() -> assertEquals(true, afterCreated.get(0), "a full refresh, the override has more than one child"));
	}
}
