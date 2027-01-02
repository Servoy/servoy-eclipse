/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2027 Servoy BV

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

package com.servoy.eclipse.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.core.commands.Command;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StackLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.browser.IWebBrowser;
import org.eclipse.ui.browser.IWorkbenchBrowserSupport;
import org.eclipse.ui.commands.ICommandService;
import org.eclipse.ui.handlers.IHandlerService;
import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.eclipse.notification.mylyn.ScalingHyperlink;
import com.servoy.eclipse.notification.tests.utils.SwtTestSupport;
import com.servoy.eclipse.notification.tests.utils.TestNotification;

/**
 * {@link NotificationPopUpUI} (and its base {@code AbstractNotificationPopup}) on a real SWT display. Only what comes from OSGi and the
 * workbench is mocked: the plugin icons, the browser support and the command/handler services.
 */
public class NotificationPopUpUITest
{
	private MockedStatic<AbstractUIPlugin> icons;
	private MockedStatic<PlatformUI> platformUI;
	private MockedStatic<ServoyLog> log;
	private final IWorkbench workbench = mock(IWorkbench.class);
	private final AtomicInteger closeCalls = new AtomicInteger();
	private NotificationPopUpUI popup;

	@BeforeEach
	void mockWorkbench()
	{
		SwtTestSupport.display();
		icons = Mockito.mockStatic(AbstractUIPlugin.class);
		icons.when(() -> AbstractUIPlugin.imageDescriptorFromPlugin(anyString(), anyString())).thenReturn(SwtTestSupport.imageDescriptor());
		platformUI = Mockito.mockStatic(PlatformUI.class);
		platformUI.when(PlatformUI::getWorkbench).thenReturn(workbench);
		log = Mockito.mockStatic(ServoyLog.class);
	}

	@AfterEach
	void closePopup()
	{
		// close every popup, also one that was never opened: an unclosed popup keeps its colors referenced in the shared JFace resources
		if (popup != null && (popup.getShell() == null || !popup.getShell().isDisposed())) popup.close();
		SwtTestSupport.disposeAllShells();
		icons.close();
		platformUI.close();
		log.close();
	}

	private Shell open(String title, boolean escapeHtml, TestNotification... notifications)
	{
		popup = new NotificationPopUpUI(title, escapeHtml, SwtTestSupport.display(), new ArrayList<>(Arrays.asList(notifications)),
			closeCalls::incrementAndGet);
		popup.setDelayClose(0);
		assertEquals(Window.OK, popup.open());
		SwtTestSupport.pump();
		return popup.getShell();
	}

	private static TestNotification[] numbered(int count)
	{
		TestNotification[] result = new TestNotification[count];
		for (int i = 0; i < count; i++)
			result[i] = TestNotification.link("item " + (i + 1), null, "http://example.com/" + (i + 1));
		return result;
	}

	private static List<String> labelTexts(Shell shell)
	{
		return SwtTestSupport.findAll(shell, Label.class).stream().map(Label::getText).toList();
	}

	private static ScalingHyperlink link(Composite parent, String text)
	{
		return SwtTestSupport.findAll(parent, ScalingHyperlink.class).stream().filter(l -> text.equals(l.getText())).findFirst()
			.orElseThrow(() -> new AssertionError("no link " + text));
	}

	private static void activate(ScalingHyperlink link)
	{
		// AbstractHyperlink activates on Enter (a mouse click needs real coordinates inside the link)
		Event enter = new Event();
		enter.character = '\r';
		link.notifyListeners(SWT.KeyDown, enter);
		SwtTestSupport.pump();
	}

	private static StackLayout stackLayout(Shell shell)
	{
		return SwtTestSupport.findAll(shell, Composite.class).stream().filter(c -> c.getLayout() instanceof StackLayout)
			.map(c -> (StackLayout)c.getLayout()).findFirst().orElseThrow();
	}

	private static List<String> linksOf(Control page)
	{
		return SwtTestSupport.findAll((Composite)page, ScalingHyperlink.class).stream().map(ScalingHyperlink::getText).toList();
	}

	@Test
	void showsTheTitleAndEveryNotificationWithItsDescription()
	{
		Shell shell = open("My title", false, TestNotification.link("first", "first text", "http://example.com/1"),
			TestNotification.link("second", null, "http://example.com/2"), TestNotification.link("third", "   ", "http://example.com/3"));

		assertTrue(shell.isVisible());
		assertEquals("My title", labelTexts(shell).get(1));
		assertEquals(List.of("first", "second", "third"), linksOf(shell));
		// a null or blank description gets no label: 3 title area labels (image, title, close button) + 1 description
		assertEquals(List.of("", "My title", "", "first text"), labelTexts(shell));
	}

	@Test
	void defaultTitleIsServoyNotification()
	{
		popup = new NotificationPopUpUI(SwtTestSupport.display(), new ArrayList<>(List.of(numbered(1))), null);
		popup.setDelayClose(0);
		popup.open();

		assertEquals("Servoy notification", labelTexts(popup.getShell()).get(1));
	}

	@Test
	void htmlDescriptionIsStrippedWhenRequested()
	{
		Shell shell = open("t", true, TestNotification.link("a", "<p>plain <b>text</b></p>", "http://example.com/a"));

		// each tag (run) becomes one space, so the space before <b> and the tag's space stay side by side
		assertEquals("plain  text", labelTexts(shell).get(3));
	}

	@Test
	void fourNotificationsFitOnOnePageWithoutNavigation()
	{
		Shell shell = open("t", false, numbered(4));

		assertEquals(List.of("item 1", "item 2", "item 3", "item 4"), linksOf(stackLayout(shell).topControl));
	}

	@Test
	void moreThanFourNotificationsArePagedWithNewerAndMoreLinks()
	{
		Shell shell = open("t", false, numbered(9));
		StackLayout pages = stackLayout(shell);
		Control first = pages.topControl;

		assertEquals(List.of("item 1", "item 2", "item 3", "item 4", "5 more >>"), linksOf(first));

		activate(link(shell, "5 more >>"));
		Control second = pages.topControl;
		assertEquals(List.of("item 5", "item 6", "item 7", "item 8", "<< 4 newer", "1 more >>"), linksOf(second));

		activate(link((Composite)second, "1 more >>"));
		assertEquals(List.of("item 9", "<< 8 newer"), linksOf(pages.topControl));

		activate(link((Composite)pages.topControl, "<< 8 newer"));
		assertSame(second, pages.topControl);

		activate(link((Composite)second, "<< 4 newer"));
		assertSame(first, pages.topControl);
	}

	@Test
	void clickingALinkOpensItInTheExternalBrowser() throws Exception
	{
		IWorkbenchBrowserSupport browserSupport = mock(IWorkbenchBrowserSupport.class);
		IWebBrowser browser = mock(IWebBrowser.class);
		doReturn(browserSupport).when(workbench).getBrowserSupport();
		doReturn(browser).when(browserSupport).getExternalBrowser();
		Shell shell = open("t", false, TestNotification.link("news", null, "http://example.com/news"));

		activate(link(shell, "news"));

		verify(browser).openURL(argThat((URL url) -> "http://example.com/news".equals(url.toString())));
	}

	@Test
	void clickingACommandNotificationExecutesTheCommand() throws Exception
	{
		ICommandService commandService = mock(ICommandService.class);
		IHandlerService handlerService = mock(IHandlerService.class);
		Command command = mock(Command.class);
		ExecutionEvent executionEvent = mock(ExecutionEvent.class);
		doReturn(commandService).when(workbench).getService(ICommandService.class);
		doReturn(handlerService).when(workbench).getService(IHandlerService.class);
		doReturn(command).when(commandService).getCommand("my.command");
		doReturn(executionEvent).when(handlerService).createExecutionEvent(Mockito.eq(command), any(Event.class));
		Shell shell = open("t", false, TestNotification.command("run it", "my.command"));

		activate(link(shell, "run it"));

		verify(command).executeWithChecks(executionEvent);
	}

	@Test
	void aFailingLinkIsLogged() throws Exception
	{
		IWorkbenchBrowserSupport browserSupport = mock(IWorkbenchBrowserSupport.class);
		RuntimeException failure = new RuntimeException("no browser");
		doReturn(browserSupport).when(workbench).getBrowserSupport();
		doThrow(failure).when(browserSupport).getExternalBrowser();
		Shell shell = open("t", false, TestNotification.link("news", null, "http://example.com/news"));

		activate(link(shell, "news"));

		log.verify(() -> ServoyLog.logError(failure));
	}

	@Test
	void closeButtonClosesThePopupAndCallsTheCallbackOnce()
	{
		Shell shell = open("t", false, numbered(1));
		Label closeButton = SwtTestSupport.findAll(shell, Label.class).get(2);

		closeButton.notifyListeners(SWT.MouseEnter, new Event());
		closeButton.notifyListeners(SWT.MouseExit, new Event());
		closeButton.notifyListeners(SWT.MouseUp, new Event());
		SwtTestSupport.pump();

		assertTrue(shell.isDisposed());
		assertEquals(1, closeCalls.get());
		assertEquals(Window.CANCEL, popup.getReturnCode());
	}

	@Test
	void popupClosesItselfAfterTheDelayWithAFadeOut()
	{
		popup = new NotificationPopUpUI("t", false, SwtTestSupport.display(), new ArrayList<>(List.of(numbered(1))), closeCalls::incrementAndGet);
		popup.setDelayClose(1);
		popup.open();

		SwtTestSupport.pumpUntil(() -> closeCalls.get() == 1, 15_000);

		assertTrue(popup.getShell() == null || popup.getShell().isDisposed());
	}

	@Test
	void fadingPopupFadesInAndThenClosesItself()
	{
		// the alpha of a real shell cannot be asserted: Linux/GTK without a compositor ignores it (AnimationUtilTest checks the alpha steps);
		// the close after the delay proves that the fade-in reached full opacity, its listener is what schedules the auto close
		popup = new NotificationPopUpUI("t", false, SwtTestSupport.display(), new ArrayList<>(List.of(numbered(1))), closeCalls::incrementAndGet);
		popup.setDelayClose(1);
		popup.setFadingEnabled(true);
		assertTrue(popup.isFadingEnabled());

		popup.open();
		SwtTestSupport.pumpUntil(() -> closeCalls.get() == 1, 15_000);

		assertTrue(popup.getShell() == null || popup.getShell().isDisposed());
	}

	@Test
	void defaultAutoCloseDelayIsEightSeconds()
	{
		popup = new NotificationPopUpUI(SwtTestSupport.display(), new ArrayList<>(), null);

		assertEquals(8000L, popup.getDelayClose());
		assertFalse(popup.isFadingEnabled());
	}
}
