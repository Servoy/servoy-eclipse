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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.List;

import org.eclipse.core.commands.Command;
import org.eclipse.core.commands.ParameterizedCommand;
import org.eclipse.jface.bindings.Binding;
import org.eclipse.jface.bindings.keys.KeySequence;
import org.eclipse.jface.bindings.keys.KeyStroke;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.swt.SWT;
import org.eclipse.ui.IEditorSite;
import org.eclipse.ui.internal.WorkbenchPage;
import org.eclipse.ui.keys.IBindingService;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.commands.FormElementDeleteCommand;
import com.servoy.eclipse.designer.editor.rfb.ChromiumVisualFormEditorDesignPage;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.KeyPressedHandler;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;

/**
 * {@link KeyPressedHandler}: a key pressed in the browser of the form editor. With the chromium browser the key is turned into a key sequence
 * (the editor keys such as delete, F4, F5 and the arrows get their SWT codes) and the command bound to it is run when it is enabled, a perfect
 * match first, then an enabled one of the conflicting bindings; F5 also refreshes the editor. Without it the handler itself deletes the selected
 * elements (not the form, not inherited ones), saves with ctrl+s or all with ctrl+shift+s. The editor, its site and the bindings are mocks; the
 * form and its elements are real.
 */
class KeyPressedHandlerTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private Solution solution;
	private Form form;
	private WebComponent button;
	private BaseVisualFormEditor editor;
	private IBindingService bindings;
	private WorkbenchPage page;
	private CommandStack stack;
	private ISelectionProvider selectionProvider;
	private boolean chromium;
	private KeyPressedHandler handler;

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
		editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		IEditorSite site = mock(IEditorSite.class);
		bindings = mock(IBindingService.class);
		page = mock(WorkbenchPage.class);
		when(site.getService(IBindingService.class)).thenReturn(bindings);
		when(site.getPage()).thenReturn(page);
		when(editor.getSite()).thenReturn(site);
		stack = mock(CommandStack.class);
		when(editor.getCommandStack()).thenReturn(stack);
		selectionProvider = mock(ISelectionProvider.class);
		handler = new KeyPressedHandler(editor, selectionProvider)
		{
			@Override
			protected boolean useChromiumBrowser()
			{
				return chromium;
			}

			@Override
			protected void runInUIThread(Runnable runnable)
			{
				runnable.run();
			}
		};
	}

	private JSONObject key(int code)
	{
		return new JSONObject().put("keyCode", code);
	}

	private Binding boundTo(boolean enabled, ParameterizedCommand[] commandOut)
	{
		Binding binding = mock(Binding.class);
		ParameterizedCommand parameterized = mock(ParameterizedCommand.class);
		Command command = mock(Command.class);
		when(command.isEnabled()).thenReturn(enabled);
		when(parameterized.getCommand()).thenReturn(command);
		when(binding.getParameterizedCommand()).thenReturn(parameterized);
		commandOut[0] = parameterized;
		return binding;
	}

	private void select(Object... selected)
	{
		when(selectionProvider.getSelection()).thenReturn(new StructuredSelection(selected));
	}

	@Test
	@DisplayName("with chromium the delete key without ctrl becomes the SWT delete key and the enabled perfect match is run")
	void chromiumPerfectMatch() throws Exception
	{
		chromium = true;
		ParameterizedCommand[] bound = new ParameterizedCommand[1];
		Binding perfect = boundTo(true, bound);
		when(bindings.getPerfectMatch(any())).thenReturn(perfect);

		assertNull(handler.executeMethod("keyPressed", key(46)));

		ArgumentCaptor<KeySequence> sequence = ArgumentCaptor.forClass(KeySequence.class);
		verify(bindings).getPerfectMatch(sequence.capture());
		assertEquals(KeySequence.getInstance(KeyStroke.getInstance(0, SWT.DEL)), sequence.getValue());
		verify(bound[0]).executeWithChecks(null, null);
	}

	@Test
	@DisplayName("modifiers and the arrow, F4 keys are turned into their SWT key strokes")
	void chromiumKeyStrokes()
	{
		chromium = true;

		handler.executeMethod("keyPressed", key(37).put("ctrl", true));
		handler.executeMethod("keyPressed", key(38).put("shift", true).put("alt", true));
		handler.executeMethod("keyPressed", key(115));
		handler.executeMethod("keyPressed", key(40).put("meta", true));
		handler.executeMethod("keyPressed", key(39));

		ArgumentCaptor<KeySequence> sequences = ArgumentCaptor.forClass(KeySequence.class);
		verify(bindings, org.mockito.Mockito.times(5)).getPerfectMatch(sequences.capture());
		assertAll(() -> assertEquals(KeySequence.getInstance(KeyStroke.getInstance(SWT.CTRL, SWT.ARROW_LEFT)), sequences.getAllValues().get(0)),
			() -> assertEquals(KeySequence.getInstance(KeyStroke.getInstance(SWT.ALT | SWT.SHIFT, SWT.ARROW_UP)), sequences.getAllValues().get(1)),
			() -> assertEquals(KeySequence.getInstance(KeyStroke.getInstance(0, SWT.F4)), sequences.getAllValues().get(2)),
			() -> assertEquals(KeySequence.getInstance(KeyStroke.getInstance(SWT.COMMAND, SWT.ARROW_DOWN)), sequences.getAllValues().get(3)),
			() -> assertEquals(KeySequence.getInstance(KeyStroke.getInstance(0, SWT.ARROW_RIGHT)), sequences.getAllValues().get(4)));
	}

	@Test
	@DisplayName("without a perfect match an enabled one of the conflicting bindings is run; a disabled one is not")
	void chromiumConflicts() throws Exception
	{
		chromium = true;
		ParameterizedCommand[] enabled = new ParameterizedCommand[1];
		ParameterizedCommand[] disabled = new ParameterizedCommand[1];
		Binding enabledBinding = boundTo(true, enabled);
		Binding disabledBinding = boundTo(false, disabled);
		when(bindings.getConflictsFor(any())).thenReturn(List.of(disabledBinding, enabledBinding));

		handler.executeMethod("keyPressed", key(65).put("ctrl", true));

		verify(enabled[0]).executeWithChecks(null, null);
		verify(disabled[0], never()).executeWithChecks(any(), any());
	}

	@Test
	@DisplayName("a disabled perfect match is not run")
	void chromiumDisabled() throws Exception
	{
		chromium = true;
		ParameterizedCommand[] bound = new ParameterizedCommand[1];
		Binding perfect = boundTo(false, bound);
		when(bindings.getPerfectMatch(any())).thenReturn(perfect);

		handler.executeMethod("keyPressed", key(65).put("ctrl", true));

		verify(bound[0], never()).executeWithChecks(any(), any());
	}

	@Test
	@DisplayName("F5 refreshes the chromium design page of the editor")
	void chromiumRefresh()
	{
		chromium = true;
		ChromiumVisualFormEditorDesignPage design = mock(ChromiumVisualFormEditorDesignPage.class);
		when(editor.getGraphicaleditor()).thenReturn(design);

		handler.executeMethod("keyPressed", key(116));

		verify(design).refresh();
	}

	@Test
	@DisplayName("without chromium the delete key deletes the selected elements in one command and selects the form")
	void deleteSelected()
	{
		select(PersistContext.create(button, form));

		handler.executeMethod("keyPressed", key(46));

		ArgumentCaptor<com.servoy.eclipse.ui.commands.Command> command = ArgumentCaptor.forClass(com.servoy.eclipse.ui.commands.Command.class);
		verify(stack).execute(command.capture());
		ArgumentCaptor<ISelection> selection = ArgumentCaptor.forClass(ISelection.class);
		verify(selectionProvider).setSelection(selection.capture());
		assertAll(() -> assertInstanceOf(FormElementDeleteCommand.class, command.getValue()),
			() -> assertEquals(List.of(button), List.of(((FormElementDeleteCommand)command.getValue()).getPersists())),
			() -> assertEquals(form, ((IStructuredSelection)selection.getValue()).getFirstElement()));
	}

	@Test
	@DisplayName("the delete key does nothing for the form itself, for an empty selection and for an inherited element")
	void deleteNothing() throws Exception
	{
		Form base = solution.createNewForm(VALIDATOR, null, "base", null, false, new Dimension(100, 100));
		WebComponent inherited = base.createNewWebComponent("fromBase", DesignerTestSolution.BUTTON);
		form.setExtendsID(base.getUUID().toString());

		select(form);
		handler.executeMethod("keyPressed", key(46));
		select();
		handler.executeMethod("keyPressed", key(46));
		select(inherited);
		handler.executeMethod("keyPressed", key(46));

		verify(stack, never()).execute(any());
	}

	@Test
	@DisplayName("ctrl+s saves the editor, ctrl+shift+s saves all editors, s alone saves nothing")
	void save()
	{
		handler.executeMethod("keyPressed", key(83).put("ctrl", true));
		handler.executeMethod("keyPressed", key(83).put("ctrl", true).put("shift", true));
		handler.executeMethod("keyPressed", key(83));

		verify(page).saveEditor(editor, false);
		verify(page).saveAllEditors(false, false, true);
		verify(page, org.mockito.Mockito.times(1)).saveEditor(any(), anyBoolean());
		verify(page, org.mockito.Mockito.times(1)).saveAllEditors(anyBoolean(), anyBoolean(), eq(true));
	}
}
