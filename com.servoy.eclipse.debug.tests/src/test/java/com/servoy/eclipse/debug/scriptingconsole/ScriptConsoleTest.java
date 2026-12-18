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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.ui.IMemento;
import org.eclipse.ui.texteditor.ITextEditorActionDefinitionIds;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mozilla.javascript.Scriptable;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.ClientState;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.IDebugClient;
import com.servoy.j2db.persistence.IRootObject;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.scripting.GlobalScope;
import com.servoy.j2db.scripting.IExecutingEnviroment;
import com.servoy.j2db.scripting.ScopesScope;
import com.servoy.j2db.util.Pair;

class ScriptConsoleTest
{
	private static final String TEST_SCOPE = "____TEST_SCOPE____";

	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
	private final ServoyProject project = mock(ServoyProject.class);
	private final FlattenedSolution flattenedSolution = mock(FlattenedSolution.class);
	private final Solution solution = mock(Solution.class);

	@BeforeEach
	void setUp()
	{
		doReturn(project).when(model).getActiveProject();
		doReturn(flattenedSolution).when(project).getEditingFlattenedSolution();
		doReturn(solution).when(project).getSolution();
		doReturn("main").when(solution).getName();
		ServoyModelManager.setModelForTests(model);
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
	}

	private static IRootObject root(String name)
	{
		IRootObject root = mock(IRootObject.class);
		doReturn(name).when(root).getName();
		return root;
	}

	private void scopes(Object... nameAndRoot)
	{
		List<Pair<String, IRootObject>> scopes = new java.util.ArrayList<>();
		for (int i = 0; i < nameAndRoot.length; i += 2)
		{
			scopes.add(new Pair<>((String)nameAndRoot[i], (IRootObject)nameAndRoot[i + 1]));
		}
		doReturn(scopes).when(flattenedSolution).getScopes();
	}

	/** A loaded debug client that is a ClientState, whose global scope of this name has (or not) the console's test scope. */
	private static IDebugClient client(String scopeName, Scriptable testScope)
	{
		IDebugClient client = (IDebugClient)(Object)mock(ClientState.class, withSettings().extraInterfaces(IDebugClient.class));
		doReturn(Boolean.TRUE).when(client).isSolutionLoaded();
		IExecutingEnviroment engine = mock(IExecutingEnviroment.class);
		ScopesScope scopesScope = mock(ScopesScope.class);
		GlobalScope global = mock(GlobalScope.class);
		doReturn(engine).when(client).getScriptEngine();
		doReturn(scopesScope).when(engine).getScopesScope();
		doReturn(global).when(scopesScope).getGlobalScope(scopeName);
		doReturn(Boolean.valueOf(testScope != null)).when(global).has(TEST_SCOPE, global);
		doReturn(testScope).when(global).get(TEST_SCOPE, global);
		return client;
	}

	@Nested
	class GlobalScopes
	{
		@Test
		@DisplayName("the globals scope of the main solution is preferred over the first scope and over the globals of a module")
		void mainGlobals()
		{
			scopes("utils", root("main"), "globals", root("module"), "globals", root("main"));
			Pair<String, IRootObject> scope = ScriptConsole.getGlobalScope();
			assertAll(() -> assertEquals("globals", scope.getLeft()), () -> assertEquals("main", scope.getRight().getName()));
		}

		@Test
		@DisplayName("without globals of the main solution the globals of a module are used, else the first scope")
		void fallbacks()
		{
			scopes("utils", root("main"), "globals", root("module"));
			Pair<String, IRootObject> module = ScriptConsole.getGlobalScope();
			scopes("utils", root("main"), "other", root("main"));
			Pair<String, IRootObject> first = ScriptConsole.getGlobalScope();
			scopes();
			Pair<String, IRootObject> none = ScriptConsole.getGlobalScope();
			assertAll(() -> assertEquals("module", module.getRight().getName()), () -> assertEquals("utils", first.getLeft()), () -> assertNull(none));
		}

		@Test
		@DisplayName("without an active project there is no global scope")
		void noProject()
		{
			doReturn(null).when(model).getActiveProject();
			assertNull(ScriptConsole.getGlobalScope());
		}

		@Test
		@DisplayName("the console scope of a client is the test scope in its global scope; none for an unloaded client or when it may not be created")
		void scope()
		{
			scopes("globals", root("main"));
			Scriptable testScope = mock(Scriptable.class);
			IDebugClient withScope = client("globals", testScope);
			IDebugClient withoutScope = client("globals", null);
			IDebugClient notLoaded = client("globals", testScope);
			doReturn(Boolean.FALSE).when(notLoaded).isSolutionLoaded();
			doReturn(null).when(model).getActiveProject();
			IDebugClient defaultScope = client("globals", testScope);
			assertAll(() -> assertSame(testScope, ScriptConsole.getScope(withScope, false)), () -> assertNull(ScriptConsole.getScope(withoutScope, false)),
				() -> assertNull(ScriptConsole.getScope(notLoaded, true)),
				() -> assertSame(testScope, ScriptConsole.getScope(defaultScope, true), "without a project the scope named globals is used"));
		}
	}

	@Nested
	class Page
	{
		private ScriptConsolePageFixture fx;
		private final Color widgetBackground = mock(Color.class);
		private final Color listBackground = mock(Color.class);

		@BeforeEach
		void page()
		{
			fx = new ScriptConsolePageFixture();
			doReturn(widgetBackground).when(fx.viewer.display).getSystemColor(SWT.COLOR_WIDGET_BACKGROUND);
			doReturn(listBackground).when(fx.viewer.display).getSystemColor(SWT.COLOR_LIST_BACKGROUND);
		}

		@AfterEach
		void close()
		{
			fx.close();
		}

		/** The editable state the command line widget was given last. */
		private boolean editable()
		{
			ArgumentCaptor<Boolean> values = ArgumentCaptor.forClass(Boolean.class);
			verify(fx.viewer.widget(), atLeastOnce()).setEditable(values.capture());
			return values.getValue().booleanValue();
		}

		@Test
		@DisplayName("without debug clients the command line is read only, gray, and the clients job is scheduled after 20 s")
		void noClients() throws Exception
		{
			ScriptConsole console = fx.console();
			ScriptConsole.ScriptConsolePage page = fx.page(console);

			assertAll(() -> assertSame(fx.forms.constructed().get(0), page.getControl()), () -> assertEquals(1, fx.scheduled.size()),
				() -> assertEquals(20000L, fx.scheduled.get(0).delay()), () -> assertSame(page.testClientsJob, fx.scheduled.get(0).job()),
				() -> assertEquals(0, ((Object[])fx.listInput).length), () -> assertTrue(page.testClientsJob.isSystem()),
				() -> assertSame(fx.viewer.widget(), console.getTextWidget()));
			verify(fx.viewer.widget()).setBackground(widgetBackground);
			assertFalse(editable());
			verify(fx.handlers).activateHandler(org.mockito.ArgumentMatchers.eq(ITextEditorActionDefinitionIds.CONTENT_ASSIST_PROPOSALS), any());
			verify(fx.forms.constructed().get(0)).setWeights(new int[] { 20, 80 });
		}

		@Test
		@DisplayName("the first active client is selected; selecting a client makes the command line editable and white, no client read only and gray")
		void selectClient() throws Exception
		{
			IDebugClient client = client("globals", null);
			doReturn(List.of(client)).when(fx.debugClients).getActiveDebugClients();
			ScriptConsole console = fx.console();
			fx.page(console);
			assertEquals(new StructuredSelection(client), fx.listSelection);

			fx.selectClient(client);
			boolean editableWithClient = editable();
			verify(fx.viewer.widget()).setBackground(listBackground);
			fx.selectClient("not a client");
			assertAll(() -> assertTrue(editableWithClient), () -> assertFalse(editable()));
			verify(fx.viewer.widget()).setBackground(widgetBackground);
		}

		@Test
		@DisplayName("in the dark theme the background is left alone when a client is selected")
		void darkTheme() throws Exception
		{
			fx.viewer.ui.when(() -> com.servoy.eclipse.core.util.UIUtils.isDarkThemeSelected(false)).thenReturn(Boolean.TRUE);
			IDebugClient client = client("globals", null);
			fx.page(fx.console());
			fx.selectClient(client);
			assertTrue(editable());
			verify(fx.viewer.widget(), never()).setBackground(listBackground);
		}

		@Test
		@DisplayName("clearing the console clears the viewer; the history is saved and the restored one is used for a new page")
		void clearAndState() throws Exception
		{
			ScriptConsole console = fx.console();
			IMemento none = mock(IMemento.class);
			console.saveState(none);
			IMemento restored = mock(IMemento.class);
			doReturn("one\n").when(restored).getString("HISTORY");
			console.restoreState(restored);
			fx.page(console);
			fx.viewer.runAsync();
			console.getDocument().replace(console.getDocument().getLength(), 0, "abc");
			console.clearConsole();
			IMemento saved = mock(IMemento.class);
			console.saveState(saved);

			assertEquals("=>", console.getDocument().get());
			verify(none, never()).putString(any(), any());
			verify(saved).putString("HISTORY", "one\n\n");
		}

		@Test
		@DisplayName("disposing the page deactivates the content assist handler")
		void dispose() throws Exception
		{
			ScriptConsole.ScriptConsolePage page = fx.page(fx.console());
			page.dispose();
			verify(fx.handlers).deactivateHandler(fx.activation);
		}

		@Test
		@DisplayName("the clients job shows changed clients later, keeps the scripts of clients that are still there and schedules itself again")
		void clientsJob() throws Exception
		{
			Scriptable kept = mock(Scriptable.class);
			Scriptable gone = mock(Scriptable.class);
			IDebugClient client = client("globals", kept);
			ScriptConsole.ScriptConsolePage page = fx.page(fx.console());
			StringBuilder keptScript = new StringBuilder("var a = 1;");
			page.previousScripts.put(kept, keptScript);
			page.previousScripts.put(gone, new StringBuilder("var b = 2;"));
			doReturn(List.of(client)).when(fx.debugClients).getActiveDebugClients();
			fx.viewer.async.clear();

			page.testClientsJob.run(mock(IProgressMonitor.class));
			fx.viewer.runAsync();

			assertAll(() -> assertEquals(Map.of(kept, keptScript), page.previousScripts), () -> assertEquals(List.of(client), List.of((Object[])fx.listInput)),
				() -> assertEquals(new StructuredSelection(client), fx.listSelection, "the first client is selected when nothing is"),
				() -> assertEquals(2, fx.scheduled.size()), () -> assertEquals(10000L, fx.scheduled.get(1).delay()));
		}

		@Test
		@DisplayName("unchanged clients are not shown again; a cancelled job does not schedule itself again")
		void unchangedAndCancelled() throws Exception
		{
			ScriptConsole.ScriptConsolePage page = fx.page(fx.console());
			page.testClientsJob.run(mock(IProgressMonitor.class));
			fx.viewer.async.clear();
			page.testClientsJob.run(mock(IProgressMonitor.class));
			boolean shownAgain = !fx.viewer.async.isEmpty();
			page.testClientsJob.canceling();
			page.testClientsJob.run(mock(IProgressMonitor.class));
			assertAll(() -> assertFalse(shownAgain), () -> assertEquals(3, fx.scheduled.size(), "the first schedule and one per uncancelled run"));
		}
	}
}
