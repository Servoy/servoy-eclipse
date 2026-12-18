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
package com.servoy.eclipse.debug.scriptingconsole;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.net.URL;

import org.eclipse.core.runtime.FileLocator;
import org.eclipse.core.runtime.IPath;
import org.eclipse.jface.action.Separator;
import org.eclipse.jface.dialogs.IDialogSettings;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.ui.IMemento;
import org.eclipse.ui.IPageService;
import org.eclipse.ui.IPerspectiveListener;
import org.eclipse.ui.IViewSite;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.IWorkbenchPartReference;
import org.eclipse.ui.XMLMemento;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.osgi.framework.Bundle;

import com.servoy.eclipse.debug.Activator;

class ScriptingConsoleTest
{
	private ScriptConsolePageFixture fx;
	private MockedStatic<Activator> activator;
	private final IDialogSettings settings = mock(IDialogSettings.class);
	private final Activator plugin = mock(Activator.class);

	@BeforeEach
	void setUp()
	{
		fx = new ScriptConsolePageFixture();
		try
		{
			activator = mockStatic(Activator.class);
		}
		catch (RuntimeException | Error e)
		{
			fx.close();
			throw e;
		}
		activator.when(Activator::getDefault).thenReturn(plugin);
		doReturn(settings).when(plugin).getDialogSettings();
	}

	@AfterEach
	void tearDown()
	{
		try
		{
			activator.close();
		}
		finally
		{
			fx.close();
		}
	}

	/** A memento with this command history, as the console saves it. */
	private static String persisted(String history) throws Exception
	{
		XMLMemento memento = XMLMemento.createWriteRoot(ScriptingConsole.SCRIPTINGCONSOLE_SETTING);
		memento.putString("HISTORY", history);
		java.io.StringWriter writer = new java.io.StringWriter();
		memento.save(writer);
		return writer.toString();
	}

	@Nested
	class View
	{
		private final IViewSite site = mock(IViewSite.class, RETURNS_DEEP_STUBS);
		private final IPageService pages = mock(IPageService.class);
		private ScriptingConsole view;

		@BeforeEach
		void view()
		{
			doReturn(pages).when(site).getService(IPageService.class);
			view = new ScriptingConsole();
		}

		private IPerspectiveListener perspectiveListener()
		{
			ArgumentCaptor<IPerspectiveListener> listener = ArgumentCaptor.forClass(IPerspectiveListener.class);
			verify(pages).addPerspectiveListener(listener.capture());
			return listener.getValue();
		}

		@Test
		@DisplayName("the view shows a script console page with the history persisted in the dialog settings")
		void restoresPersistedHistory() throws Exception
		{
			doReturn(persisted("one\n")).when(settings).get(ScriptingConsole.SCRIPTINGCONSOLE_SETTING);
			view.init(site, null);
			view.createPartControl(fx.viewer.parent);
			IMemento saved = mock(IMemento.class);
			view.saveState(saved);

			assertInstanceOf(ScriptConsole.class, view.getConsole());
			verify(saved).putString("HISTORY", "one\n\n");
			verify(site.getActionBars().getToolBarManager()).add(any(Separator.class));
		}

		@Test
		@DisplayName("a memento given to init is used; unreadable persisted settings are ignored")
		void givenMementoAndUnreadableSettings() throws Exception
		{
			IMemento given = mock(IMemento.class);
			doReturn("two\n").when(given).getString("HISTORY");
			view.init(site, given);
			view.createPartControl(fx.viewer.parent);
			IMemento saved = mock(IMemento.class);
			view.saveState(saved);

			ScriptingConsole other = new ScriptingConsole();
			doReturn("not xml").when(settings).get(ScriptingConsole.SCRIPTINGCONSOLE_SETTING);
			other.init(site, null);
			other.createPartControl(fx.viewer.parent);
			IMemento otherSaved = mock(IMemento.class);
			other.saveState(otherSaved);

			verify(saved).putString("HISTORY", "two\n\n");
			verify(otherSaved).putString("HISTORY", "\n");
		}

		@Test
		@DisplayName("hiding the view stores its state in the dialog settings; other perspective changes and other parts do not")
		void hideStoresState() throws Exception
		{
			view.init(site, null);
			view.createPartControl(fx.viewer.parent);
			IWorkbenchPartReference self = mock(IWorkbenchPartReference.class);
			doReturn(view).when(self).getPart(false);
			IWorkbenchPartReference other = mock(IWorkbenchPartReference.class);
			IPerspectiveListener listener = perspectiveListener();

			((org.eclipse.ui.IPerspectiveListener3)listener).perspectiveChanged(mock(IWorkbenchPage.class), null, other, IWorkbenchPage.CHANGE_VIEW_HIDE);
			((org.eclipse.ui.IPerspectiveListener2)listener).perspectiveChanged(mock(IWorkbenchPage.class), null, self, IWorkbenchPage.CHANGE_VIEW_SHOW);
			verify(settings, never()).put(anyString(), anyString());
			((org.eclipse.ui.IPerspectiveListener2)listener).perspectiveChanged(mock(IWorkbenchPage.class), null, self, IWorkbenchPage.CHANGE_VIEW_HIDE);

			ArgumentCaptor<String> stored = ArgumentCaptor.forClass(String.class);
			verify(settings).put(eq(ScriptingConsole.SCRIPTINGCONSOLE_SETTING), stored.capture());
			assertEquals("\n", XMLMemento.createReadRoot(new java.io.StringReader(stored.getValue())).getString("HISTORY"));
		}

		@Test
		@DisplayName("focus goes to the command line; only console parts get a page; the view is pinned without scroll lock or word wrap")
		void focusAndFlags() throws Exception
		{
			view.init(site, null);
			view.createPartControl(fx.viewer.parent);
			view.setFocus();
			view.display(null);
			view.setPinned(false);
			view.pin(null);
			view.warnOfContentChange(null);
			view.setScrollLock(true);
			view.setAutoScrollLock(true);
			view.setWordWrap(true);

			verify(fx.viewer.widget()).setFocus();
			assertAll(() -> assertTrue(view.isImportant(new ConsoleWorkbenchPart(view.getConsole(), site))),
				() -> assertFalse(view.isImportant(mock(IWorkbenchPart.class))), () -> assertTrue(view.isPinned()),
				() -> assertFalse(view.getScrollLock()), () -> assertFalse(view.getAutoScrollLock()), () -> assertFalse(view.getWordWrap()),
				() -> assertNull(view.getBootstrapPart()));
		}
	}

	@Nested
	class Factory
	{
		private final ScriptingConsoleFactory factory = new ScriptingConsoleFactory();

		@Test
		@DisplayName("a created console has the persisted history; unreadable settings give an empty one")
		void create() throws Exception
		{
			doReturn(persisted("three\n")).when(settings).get(ScriptingConsole.SCRIPTINGCONSOLE_SETTING);
			ScriptConsole console = (ScriptConsole)factory.create();
			fx.page(console);
			IMemento saved = mock(IMemento.class);
			console.saveState(saved);

			doReturn("not xml").when(settings).get(ScriptingConsole.SCRIPTINGCONSOLE_SETTING);
			ScriptConsole fresh = (ScriptConsole)factory.create();
			fx.page(fresh);
			IMemento freshSaved = mock(IMemento.class);
			fresh.saveState(freshSaved);

			verify(saved).putString("HISTORY", "three\n\n");
			verify(freshSaved).putString("HISTORY", "\n");
			assertAll(() -> assertTrue(factory.isEnabled()), () -> assertEquals("Command Console", factory.getLabel()));
		}

		@Test
		@DisplayName("disposing a created console stores its state in the dialog settings")
		void disposeStores() throws Exception
		{
			ScriptConsole console = (ScriptConsole)factory.create();
			fx.page(console);
			console.dispose();
			ArgumentCaptor<String> stored = ArgumentCaptor.forClass(String.class);
			verify(settings).put(eq(ScriptingConsole.SCRIPTINGCONSOLE_SETTING), stored.capture());
			assertEquals("\n", XMLMemento.createReadRoot(new java.io.StringReader(stored.getValue())).getString("HISTORY"));
		}

		@Test
		@DisplayName("the image is the interactive console icon of the plugin")
		void image() throws Exception
		{
			Bundle bundle = mock(Bundle.class);
			doReturn(bundle).when(plugin).getBundle();
			URL url = new URL("file:/icons/interactive_console.png");
			ImageDescriptor image;
			try (MockedStatic<FileLocator> locator = mockStatic(FileLocator.class))
			{
				locator.when(() -> FileLocator.find(eq(bundle), any(IPath.class), eq(null))).thenReturn(url);
				image = factory.getImageDescriptor();
				locator.verify(() -> FileLocator.find(bundle, new org.eclipse.core.runtime.Path("/icons/interactive_console.png"), null));
			}
			assertEquals(ImageDescriptor.createFromURL(url), image);
		}
	}

}
