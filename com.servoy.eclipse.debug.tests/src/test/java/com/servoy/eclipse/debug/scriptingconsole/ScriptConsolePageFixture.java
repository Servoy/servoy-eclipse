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

import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.ISelectionChangedListener;
import org.eclipse.jface.viewers.ListViewer;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.SubActionBars;
import org.eclipse.ui.console.ConsolePlugin;
import org.eclipse.ui.console.IConsoleManager;
import org.eclipse.ui.console.IConsoleView;
import org.eclipse.ui.console.actions.ClearOutputAction;
import org.eclipse.ui.handlers.IHandlerActivation;
import org.eclipse.ui.handlers.IHandlerService;
import org.eclipse.ui.part.IPageSite;
import org.eclipse.ui.part.MessagePage;
import org.eclipse.ui.part.PageBook;
import org.eclipse.ui.part.PageSite;
import org.eclipse.ui.texteditor.FindNextAction;
import org.eclipse.ui.texteditor.FindReplaceAction;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import com.servoy.j2db.IDebugClientHandler;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * The page of a {@link ScriptConsole} built on mocks: everything {@link ConsoleViewerFixture} mocks, plus the console plugin, the
 * workbench, the application server with its debug client handler, the page site with its handler service, and the SWT/JFace
 * parts of the page (sash form, composite, label, clients list, context menu) and the console page actions, whose construction
 * is intercepted. The clients list keeps the selection that is set on it. Jobs that the console schedules are recorded in
 * {@link #scheduled} instead of being scheduled. Close it after the test; it closes its static mocks first.
 */
final class ScriptConsolePageFixture implements AutoCloseable
{
	record Scheduled(Job job, long delay)
	{
	}

	final ConsoleViewerFixture viewer = new ConsoleViewerFixture();
	final List<Scheduled> scheduled = new ArrayList<>();
	final IConsoleManager consoleManager = mock(IConsoleManager.class);
	final IWorkbench workbench = mock(IWorkbench.class, RETURNS_DEEP_STUBS);
	final IApplicationServerSingleton applicationServer = mock(IApplicationServerSingleton.class);
	final IDebugClientHandler debugClients = mock(IDebugClientHandler.class);
	final IPageSite site = mock(IPageSite.class, RETURNS_DEEP_STUBS);
	final IHandlerService handlers = mock(IHandlerService.class);
	final IHandlerActivation activation = mock(IHandlerActivation.class);
	final IConsoleView view = mock(IConsoleView.class);
	final List<ISelectionChangedListener> listListeners = new ArrayList<>();
	ISelection listSelection = StructuredSelection.EMPTY;
	Object listInput;

	private final List<AutoCloseable> opened = new ArrayList<>();
	final MockedStatic<ConsolePlugin> consolePlugin;
	final MockedConstruction<SashForm> forms;
	final MockedConstruction<ListViewer> lists;
	final MockedConstruction<PageSite> pageSites;
	final MockedConstruction<PageBook> books;
	final Shell shell = mock(Shell.class);

	ScriptConsolePageFixture()
	{
		try
		{
			ConsolePlugin plugin = mock(ConsolePlugin.class);
			doReturn(consoleManager).when(plugin).getConsoleManager();
			consolePlugin = open(mockStatic(ConsolePlugin.class));
			consolePlugin.when(ConsolePlugin::getDefault).thenReturn(plugin);
			consolePlugin.when(ConsolePlugin::getStandardDisplay).thenReturn(viewer.display);
			MockedStatic<PlatformUI> platform = open(mockStatic(PlatformUI.class));
			platform.when(PlatformUI::getWorkbench).thenReturn(workbench);
			MockedStatic<ApplicationServerRegistry> registry = open(mockStatic(ApplicationServerRegistry.class));
			registry.when(ApplicationServerRegistry::get).thenReturn(applicationServer);
			forms = open(mockConstruction(SashForm.class, (form, context) -> doReturn(viewer.display).when(form).getDisplay()));
			open(mockConstruction(Composite.class));
			open(mockConstruction(Label.class));
			open(mockConstruction(Menu.class));
			open(mockConstruction(ClearOutputAction.class));
			open(mockConstruction(FindReplaceAction.class));
			open(mockConstruction(FindNextAction.class));
			pageSites = open(mockConstruction(PageSite.class, (pageSite, context) -> {
				doReturn(mock(SubActionBars.class, RETURNS_DEEP_STUBS)).when(pageSite).getActionBars();
				doReturn(handlers).when(pageSite).getService(IHandlerService.class);
				doReturn(shell).when(pageSite).getShell();
			}));
			books = open(mockConstruction(PageBook.class, (book, context) -> doReturn(viewer.display).when(book).getDisplay()));
			open(mockConstruction(MessagePage.class));
			lists = open(mockConstruction(ListViewer.class, (list, context) -> {
				doReturn(mock(org.eclipse.swt.widgets.List.class)).when(list).getList();
				doAnswer(invocation -> listListeners.add(invocation.getArgument(0))).when(list).addSelectionChangedListener(org.mockito.ArgumentMatchers.any());
				doAnswer(invocation -> listSelection).when(list).getSelection();
				doAnswer(invocation -> {
					listSelection = invocation.getArgument(0);
					return null;
				}).when(list).setSelection(org.mockito.ArgumentMatchers.any());
				doAnswer(invocation -> {
					listInput = invocation.getArgument(0);
					return null;
				}).when(list).setInput(org.mockito.ArgumentMatchers.any());
			}));
		}
		catch (RuntimeException | Error e)
		{
			close();
			throw e;
		}
		doReturn(debugClients).when(applicationServer).getDebugClientHandler();
		doReturn(List.of()).when(debugClients).getActiveDebugClients();
		doReturn(handlers).when(site).getService(IHandlerService.class);
		doReturn(activation).when(handlers).activateHandler(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any());
		doReturn(viewer.display).when(shell).getDisplay();
		doReturn(shell).when(site).getShell();
	}

	private <T extends AutoCloseable> T open(T mock)
	{
		opened.add(mock);
		return mock;
	}

	/** A script console whose jobs are recorded in {@link #scheduled}. */
	ScriptConsole console()
	{
		return new ScriptConsole()
		{
			@Override
			void schedule(Job job, long delay)
			{
				scheduled.add(new Scheduled(job, delay));
			}
		};
	}

	/** Creates the page of this console for the view, initializes it with the page site and creates its control. */
	ScriptConsole.ScriptConsolePage page(ScriptConsole console) throws Exception
	{
		ScriptConsole.ScriptConsolePage page = (ScriptConsole.ScriptConsolePage)console.createPage(view);
		page.init(site);
		page.createControl(viewer.parent);
		return page;
	}

	/** Selects this element in the clients list, as the user does. */
	void selectClient(Object client)
	{
		listSelection = client == null ? StructuredSelection.EMPTY : new StructuredSelection(client);
		for (ISelectionChangedListener listener : listListeners)
		{
			listener.selectionChanged(new org.eclipse.jface.viewers.SelectionChangedEvent(lists.constructed().get(0), listSelection));
		}
	}

	@Override
	public void close()
	{
		try
		{
			for (int i = opened.size() - 1; i >= 0; i--)
			{
				try
				{
					opened.get(i).close();
				}
				catch (Exception e)
				{
					throw new IllegalStateException(e);
				}
			}
		}
		finally
		{
			viewer.close();
		}
	}
}
