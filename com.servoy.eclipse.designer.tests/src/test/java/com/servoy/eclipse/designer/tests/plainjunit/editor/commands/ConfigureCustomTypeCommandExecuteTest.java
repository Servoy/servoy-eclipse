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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.List;

import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.jface.viewers.StructuredSelection;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.commands.ConfigureCustomTypeCommand;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.designer.util.DesignerUtil;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.WebComponent;

/**
 * {@link ConfigureCustomTypeCommand}: which persist the menu command works on, and what executing it does when it cannot open a wizard. The persist is
 * the element that the outline has selected, or else the first selected element of the editor (a plain persist gets the form as its context), and there is
 * none without an editor or a selection. A property that is not on the component, one that is not an auto show property, one that is no custom array
 * and one whose type has no wizard properties open nothing. (The listing of the wizard properties has its own test; the dialogs are not run.) The
 * components and specs are real; the editor and the lookups of the designer are mocks.
 */
class ConfigureCustomTypeCommandExecuteTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<DesignerUtil> designerStatic;
	private Form form;
	private WebComponent table;
	private WebComponent button;
	private BaseVisualFormEditor editor;
	private ISelectionProvider selectionProvider;
	private CommandStack stack;
	private PersistContext outlineSelection;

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
		form = DesignerTestSolution.newSolution("sol").createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		table = form.createNewWebComponent("table1", DesignerTestSolution.TABLE);
		button = form.createNewWebComponent("b1", DesignerTestSolution.BUTTON);
		editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		stack = mock(CommandStack.class);
		when(editor.getCommandStack()).thenReturn(stack);
		selectionProvider = mock(ISelectionProvider.class);
		org.eclipse.ui.IEditorSite site = mock(org.eclipse.ui.IEditorSite.class);
		when(site.getSelectionProvider()).thenReturn(selectionProvider);
		when(editor.getSite()).thenReturn(site);
		outlineSelection = null;
		designerStatic = Mockito.mockStatic(DesignerUtil.class);
		designerStatic.when(DesignerUtil::getActiveEditor).thenReturn(editor);
		designerStatic.when(DesignerUtil::getContentOutlineSelection).thenAnswer(i -> outlineSelection);
	}

	@AfterEach
	void tearDown()
	{
		designerStatic.close();
	}

	private ExecutionEvent event(String property)
	{
		ExecutionEvent event = mock(ExecutionEvent.class);
		when(event.getParameter("com.servoy.eclipse.designer.editor.rfb.menu.config.type")).thenReturn(property);
		return event;
	}

	@Test
	@DisplayName("the outline selection wins; otherwise the first selected element of the editor, a plain persist in the context of the form")
	void persistContext()
	{
		ConfigureCustomTypeCommand command = new ConfigureCustomTypeCommand();
		when(selectionProvider.getSelection()).thenReturn(new StructuredSelection(List.of(button, table)));
		PersistContext fromEditor = command.getPersistContext();
		PersistContext context = PersistContext.create(table, form);
		when(selectionProvider.getSelection()).thenReturn(new StructuredSelection(context));
		PersistContext contextFromEditor = command.getPersistContext();
		outlineSelection = PersistContext.create(button, form);
		PersistContext fromOutline = command.getPersistContext();
		when(selectionProvider.getSelection()).thenReturn(StructuredSelection.EMPTY);
		outlineSelection = null;

		assertAll(() -> assertSame(button, fromEditor.getPersist()), () -> assertSame(form, fromEditor.getContext()), () -> assertSame(context, contextFromEditor),
			() -> assertSame(button, fromOutline.getPersist()), () -> assertNull(command.getPersistContext()));
	}

	@Test
	@DisplayName("without an active editor there is no persist context")
	void noEditor()
	{
		designerStatic.when(DesignerUtil::getActiveEditor).thenReturn(null);

		assertNull(new ConfigureCustomTypeCommand().getPersistContext());
	}

	@Test
	@DisplayName("a property that is not on the component, or that is not an autoshow property, opens nothing")
	void unknownOrNotMarked() throws Exception
	{
		outlineSelection = PersistContext.create(table, form);
		ConfigureCustomTypeCommand command = new ConfigureCustomTypeCommand();

		Object unknown = command.execute(event("doesNotExist"));
		Object notMarked = command.execute(event("visible"));

		assertAll(() -> assertNull(unknown), () -> assertNull(notMarked));
		verify(stack, never()).execute(Mockito.any());
	}

	@Test
	@DisplayName("a marked property that is no custom array, or whose type has no wizard properties, is only logged")
	void notConfigurable() throws Exception
	{
		outlineSelection = PersistContext.create(table, form);
		ConfigureCustomTypeCommand command = new ConfigureCustomTypeCommand();

		Object notAnArray = command.execute(event("foundset"));
		Object noWizardProperties = command.execute(event("columns"));

		assertAll(() -> assertNull(notAnArray), () -> assertNull(noWizardProperties));
		verify(stack, never()).execute(Mockito.any());
	}
}
