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
package com.servoy.eclipse.core.repository;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.IFileEditorInput;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import com.servoy.j2db.persistence.ITable;

/**
 * What the developer does in the situations the model plugin does not expect: it asks before overwriting a .dbi file of a table with
 * problems, reports a missing repository or i18n files that cannot be written, and asks before writing over a script file that is open
 * with changes. The display runs what it is given at once; the dialogs and the workbench are mocks.
 */
class UnexpectedSituationHandlerTest
{
	private final Shell shell = mock(Shell.class);
	private final Display display = mock(Display.class);
	private MockedStatic<Display> displays;
	private MockedStatic<MessageDialog> messageDialogs;
	private MockedStatic<PlatformUI> platform;
	private final UnexpectedSituationHandler handler = new UnexpectedSituationHandler();

	@BeforeEach
	void setUp()
	{
		when(display.getActiveShell()).thenReturn(shell);
		doAnswer(invocation -> {
			invocation.<Runnable> getArgument(0).run();
			return null;
		}).when(display).syncExec(any());
		doAnswer(invocation -> {
			invocation.<Runnable> getArgument(0).run();
			return null;
		}).when(display).asyncExec(any());
		displays = mockStatic(Display.class);
		displays.when(Display::getDefault).thenReturn(display);
		displays.when(Display::getCurrent).thenReturn(display);
		messageDialogs = mockStatic(MessageDialog.class);
		platform = mockStatic(PlatformUI.class);
	}

	@AfterEach
	void tearDown()
	{
		platform.close();
		messageDialogs.close();
		displays.close();
	}

	@Test
	void aDbiFileOfATableWithProblemsIsOnlyWrittenWhenTheUserSaysYes()
	{
		ITable table = mock(ITable.class);
		when(table.getName()).thenReturn("orders");
		when(table.getServerName()).thenReturn("crm");
		ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
		messageDialogs.when(() -> MessageDialog.openQuestion(eq(shell), eq("Unexpected database information file write"), message.capture()))
			.thenReturn(Boolean.TRUE, Boolean.FALSE);

		assertTrue(handler.allowUnexpectedDBIWrite(table));
		displays.when(Display::getCurrent).thenReturn(null);
		assertFalse(handler.allowUnexpectedDBIWrite(table), "asked on the ui thread from another thread");

		assertTrue(message.getValue().contains("for table 'orders' of server 'crm'"), message.getValue());
		// once to ask the question, once more inside it to find the active shell
		verify(display, org.mockito.Mockito.times(2)).syncExec(any());
	}

	@Test
	void aMissingRepositoryAndI18nFilesThatCannotBeWrittenAreReported()
	{
		handler.cannotFindRepository();
		handler.cannotWriteI18NFiles(new IllegalStateException("disk full"));

		messageDialogs.verify(() -> MessageDialog.openError(shell, "Repository error", "Cannot find Servoy Eclipse repository."));
		messageDialogs.verify(() -> MessageDialog.openError(shell, "Error", "Cannot write project I18N files.\ndisk full"));
	}

	private IEditorPart openEditorOf(IFile file, boolean dirty)
	{
		IWorkbench workbench = mock(IWorkbench.class);
		IWorkbenchWindow window = mock(IWorkbenchWindow.class);
		IWorkbenchPage page = mock(IWorkbenchPage.class);
		IEditorReference reference = mock(IEditorReference.class, RETURNS_DEEP_STUBS);
		IFileEditorInput input = mock(IFileEditorInput.class);
		IEditorPart editor = mock(IEditorPart.class);
		when(input.getFile()).thenReturn(file);
		try
		{
			when(reference.getEditorInput()).thenReturn(input);
		}
		catch (Exception e)
		{
			throw new IllegalStateException(e);
		}
		when(reference.getEditor(false)).thenReturn(editor);
		when(Boolean.valueOf(editor.isDirty())).thenReturn(Boolean.valueOf(dirty));
		when(page.getEditorReferences()).thenReturn(new IEditorReference[] { reference });
		IWorkbenchWindow withoutPage = mock(IWorkbenchWindow.class);
		when(window.getActivePage()).thenReturn(page);
		when(workbench.getWorkbenchWindows()).thenReturn(new IWorkbenchWindow[] { withoutPage, window });
		platform.when(PlatformUI::getWorkbench).thenReturn(workbench);
		return editor;
	}

	private static String written(IFile file) throws Exception
	{
		ArgumentCaptor<InputStream> contents = ArgumentCaptor.forClass(InputStream.class);
		verify(file).setContents(contents.capture(), eq(IResource.FORCE), any());
		return new String(contents.getValue().readAllBytes(), StandardCharsets.UTF_8);
	}

	@Test
	void aScriptFileThatIsNotOpenWithChangesIsWritten() throws Exception
	{
		IFile file = mock(IFile.class);
		openEditorOf(file, false);

		handler.writeOverExistingScriptFile(file, "function onShow() {}");

		assertTrue(written(file).equals("function onShow() {}"));
		messageDialogs.verify(() -> MessageDialog.openQuestion(any(), anyString(), anyString()), never());
	}

	@Test
	void aScriptFileWithAChangedEditorIsOnlyWrittenWhenTheUserSaysYes() throws Exception
	{
		IFile file = mock(IFile.class);
		openEditorOf(file, true);
		messageDialogs.when(() -> MessageDialog.openQuestion(eq(shell), eq("Saving script changes with dirty editor"), anyString()))
			.thenReturn(Boolean.FALSE);

		handler.writeOverExistingScriptFile(file, "function onShow() {}");

		verify(file, never()).setContents(any(InputStream.class), anyInt(), any());

		messageDialogs.when(() -> MessageDialog.openQuestion(eq(shell), eq("Saving script changes with dirty editor"), anyString()))
			.thenReturn(Boolean.TRUE);
		handler.writeOverExistingScriptFile(file, "function onHide() {}");

		assertTrue(written(file).equals("function onHide() {}"));
	}

	@Test
	void anEditorOfAnotherFileDoesNotStopTheWrite() throws Exception
	{
		IFile file = mock(IFile.class);
		openEditorOf(mock(IFile.class), true);

		handler.writeOverExistingScriptFile(file, "var counter = 0;");

		assertTrue(written(file).equals("var counter = 0;"));
	}
}
