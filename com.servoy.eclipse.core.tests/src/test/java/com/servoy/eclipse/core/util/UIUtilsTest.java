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
package com.servoy.eclipse.core.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

/**
 * The UI helpers of UIUtils: running on the UI thread, the confirmation and message helpers, finding the active shell and asking
 * yes/yes to all/no/no to all. The display, the message dialogs and the workbench are mocks; a mocked display runs what it is given at once.
 */
class UIUtilsTest
{
	private final Display display = mock(Display.class);
	private final Shell shell = mock(Shell.class);
	private MockedStatic<Display> displays;
	private MockedStatic<MessageDialog> messageDialogs;
	private MockedStatic<PlatformUI> platform;
	private final List<String> ranOn = new ArrayList<>();

	@BeforeEach
	void setUp()
	{
		doAnswer(invocation -> {
			ranOn.add("sync");
			invocation.<Runnable> getArgument(0).run();
			return null;
		}).when(display).syncExec(any());
		doAnswer(invocation -> {
			ranOn.add("async");
			invocation.<Runnable> getArgument(0).run();
			return null;
		}).when(display).asyncExec(any());
		displays = mockStatic(Display.class);
		displays.when(Display::getDefault).thenReturn(display);
		messageDialogs = mockStatic(MessageDialog.class);
		platform = mockStatic(PlatformUI.class, RETURNS_DEEP_STUBS);
	}

	@AfterEach
	void tearDown()
	{
		platform.close();
		messageDialogs.close();
		displays.close();
	}

	private void onTheUIThread()
	{
		displays.when(Display::getCurrent).thenReturn(display);
	}

	@Test
	void onTheUIThreadARunnableRunsAtOnce()
	{
		onTheUIThread();
		AtomicInteger runs = new AtomicInteger();

		UIUtils.runInUI(runs::incrementAndGet, false);
		UIUtils.runInUI(runs::incrementAndGet, true);

		assertEquals(2, runs.get());
		assertTrue(ranOn.isEmpty(), ranOn.toString());
	}

	@Test
	void fromAnotherThreadARunnableRunsSyncOnlyWhenForced()
	{
		AtomicInteger runs = new AtomicInteger();

		UIUtils.runInUI(runs::incrementAndGet, true);
		UIUtils.runInUI(runs::incrementAndGet, false);

		assertEquals(2, runs.get());
		assertEquals(List.of("sync", "async"), ranOn);
	}

	@Test
	void aCallableGivesItsResultOrItsExceptionOnTheUIThread() throws Exception
	{
		assertEquals("from the ui thread", UIUtils.runInUI(() -> "from the ui thread"));
		assertEquals(List.of("sync"), ranOn);

		IOException failure = new IOException("disk gone");
		assertSame(failure, assertThrows(IOException.class, () -> UIUtils.runInUI(() -> {
			throw failure;
		})));

		onTheUIThread();
		assertEquals("at once", UIUtils.runInUI(() -> "at once"));
		assertEquals(2, ranOn.size(), "no sync on the ui thread");
	}

	@Test
	void theConfirmationAndQuestionHelpersGiveTheAnswerOfTheDialog()
	{
		messageDialogs.when(() -> MessageDialog.openConfirm(shell, "Delete", "Delete orders?")).thenReturn(Boolean.TRUE);
		messageDialogs.when(() -> MessageDialog.openQuestion(shell, "Save", "Save orders?")).thenReturn(Boolean.FALSE);

		assertTrue(UIUtils.askConfirmation(shell, "Delete", "Delete orders?"));
		assertFalse(UIUtils.askQuestion(shell, "Save", "Save orders?"));
		UIUtils.showInformation(shell, "Done", "Orders saved");

		messageDialogs.verify(() -> MessageDialog.openInformation(shell, "Done", "Orders saved"));
		assertEquals(List.of("sync", "sync", "sync"), ranOn);
	}

	@Test
	void warningsAndErrorsAreShownOnTheActiveShell()
	{
		onTheUIThread();
		when(display.getActiveShell()).thenReturn(shell);

		UIUtils.reportWarning("Careful", "The table is missing");
		UIUtils.reportError("Failed", "The table cannot be read");

		messageDialogs.verify(() -> MessageDialog.openWarning(shell, "Careful", "The table is missing"));
		messageDialogs.verify(() -> MessageDialog.openError(shell, "Failed", "The table cannot be read"));
	}

	@Test
	void theActiveShellIsAskedOnTheUIThread()
	{
		when(display.getActiveShell()).thenReturn(shell);

		assertSame(shell, UIUtils.getActiveShell());
		assertEquals(List.of("sync"), ranOn, "the active shell can only be asked on the ui thread");
	}

	@Test
	void withoutAnActiveShellTheShellOfTheWorkbenchWindowIsUsed()
	{
		onTheUIThread();
		IWorkbenchWindow window = mock(IWorkbenchWindow.class);
		when(window.getShell()).thenReturn(shell);
		platform.when(() -> PlatformUI.getWorkbench().getActiveWorkbenchWindow()).thenReturn(window);

		assertSame(shell, UIUtils.getActiveShell());
	}

	@Test
	void withoutAWorkbenchWindowTheTopVisibleShellIsUsed()
	{
		onTheUIThread();
		platform.when(() -> PlatformUI.getWorkbench().getActiveWorkbenchWindow()).thenReturn(null);
		Shell hidden = mock(Shell.class);
		Shell child = mock(Shell.class);
		when(Boolean.valueOf(shell.isVisible())).thenReturn(Boolean.TRUE);
		when(Boolean.valueOf(child.isVisible())).thenReturn(Boolean.TRUE);
		when(child.getParent()).thenReturn(shell);
		when(display.getShells()).thenReturn(new Shell[] { shell, hidden, child });

		assertSame(shell, UIUtils.getActiveShell(), "the visible top level shell, not the hidden one or a child");

		when(display.getShells()).thenReturn(new Shell[] { hidden });
		assertNull(UIUtils.getActiveShell());
	}

	private MockedConstruction<MessageDialog> answers(int... choices)
	{
		AtomicInteger asked = new AtomicInteger();
		return mockConstruction(MessageDialog.class,
			(dialog, context) -> when(Integer.valueOf(dialog.open())).thenAnswer(invocation -> Integer.valueOf(choices[asked.getAndIncrement()])));
	}

	@Test
	void yesAndNoAreAskedEachTime()
	{
		onTheUIThread();
		try (MockedConstruction<MessageDialog> dialogs = answers(0, 2, 0))
		{
			UIUtils.YesYesToAllNoNoToAllAsker asker = new UIUtils.YesYesToAllNoNoToAllAsker(shell, "Overwrite");
			asker.setMessage("Overwrite orders.frm?");

			assertTrue(asker.userSaidYes());
			assertFalse(asker.userSaidYes());
			assertTrue(asker.userSaidYes());
			assertEquals(3, dialogs.constructed().size());
			dialogs.constructed().forEach(dialog -> verify(dialog).setBlockOnOpen(true));
		}
	}

	@Test
	void yesToAllAndNoToAllAreNotAskedAgain()
	{
		try (MockedConstruction<MessageDialog> dialogs = answers(1))
		{
			UIUtils.YesYesToAllNoNoToAllAsker asker = new UIUtils.YesYesToAllNoNoToAllAsker(shell, "Overwrite");

			assertTrue(asker.userSaidYes());
			assertTrue(asker.userSaidYes());
			assertEquals(1, dialogs.constructed().size());
			assertEquals(List.of("sync"), ranOn, "asked on the ui thread from another thread");
		}
		onTheUIThread();
		try (MockedConstruction<MessageDialog> dialogs = answers(3))
		{
			UIUtils.YesYesToAllNoNoToAllAsker asker = new UIUtils.YesYesToAllNoNoToAllAsker(shell, "Overwrite");

			assertFalse(asker.userSaidYes());
			assertFalse(asker.userSaidYes());
			assertEquals(1, dialogs.constructed().size());
		}
	}

	@Test
	void replaceLastOnlyReplacesTheLastOccurrence()
	{
		assertEquals("orders_to_lines.lines_x", UIUtils.replaceLast("orders_to_lines.lines_to", "to", "x"));
		assertEquals("orders", UIUtils.replaceLast("orders", "to", "x"));
	}

	@Test
	void bothTheEclipseAndTheServoyDarkThemeAreDark()
	{
		assertTrue(UIUtils.isDarkTheme(UIUtils.ECLIPSE_DARK_THEME_ID));
		assertTrue(UIUtils.isDarkTheme(UIUtils.SERVOY_DARK_THEME_ID));
		assertFalse(UIUtils.isDarkTheme("org.eclipse.e4.ui.css.theme.e4_default"));
		assertFalse(UIUtils.isDarkTheme(null));
	}
}
