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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.Scriptable;

import com.servoy.j2db.IDebugClient;

/**
 * The command is evaluated by Rhino in a real standard scope; the scope of the client is replaced through
 * {@link ScriptConsole#getScope(IDebugClient, boolean)} because building it needs a running client with a loaded solution.
 */
class CommandHandlerTest
{
	private IActiveClientProvider provider;
	private IDebugClient client;
	private StringBuilder script;
	private MockedStatic<ScriptConsole> console;
	private Scriptable scope;

	@BeforeEach
	void setUp()
	{
		provider = mock(IActiveClientProvider.class);
		client = mock(IDebugClient.class);
		script = new StringBuilder();
		doReturn(script).when(provider).getSelectedClientScript();
		doAnswer(invocation -> {
			((Runnable)invocation.getArgument(0)).run();
			return null;
		}).when(client).invokeAndWait(any(Runnable.class));
		Context cx = Context.enter();
		try
		{
			scope = cx.initStandardObjects();
		}
		finally
		{
			Context.exit();
		}
		console = mockStatic(ScriptConsole.class);
		console.when(() -> ScriptConsole.getScope(eq(client), eq(true))).thenReturn(scope);
	}

	@AfterEach
	void tearDown()
	{
		console.close();
	}

	@Test
	@DisplayName("without a selected client nothing is evaluated")
	void noClient() throws Exception
	{
		assertNull(new CommandHandler(provider).handleCommand("1 + 1"));
	}

	@Test
	@DisplayName("the command is evaluated in the client's scope and added to the client's script")
	void evaluates() throws Exception
	{
		doReturn(client).when(provider).getSelectedClient();
		CommandHandler handler = new CommandHandler(provider);

		IScriptExecResult defined = handler.handleCommand("var answer = 40 + 2");
		IScriptExecResult result = handler.handleCommand("answer");

		assertAll(() -> assertNull(defined.getOutput(), "undefined has no output"), () -> assertFalse(result.isError()),
			() -> assertEquals("42", result.getOutput()), () -> assertEquals("var answer = 40 + 2\nanswer\n", script.toString()));
	}

	@Test
	@DisplayName("a wrapped Java value is unwrapped")
	void unwrapsJava() throws Exception
	{
		doReturn(client).when(provider).getSelectedClient();
		Context.enter();
		try
		{
			scope.put("text", scope, Context.javaToJS(new StringBuilder("abc"), scope));
		}
		finally
		{
			Context.exit();
		}

		assertEquals("abc", new CommandHandler(provider).handleCommand("text").getOutput());
	}

	@Test
	@DisplayName("a script error is an error result and is not added to the client's script")
	void error() throws Exception
	{
		doReturn(client).when(provider).getSelectedClient();

		IScriptExecResult result = new CommandHandler(provider).handleCommand("notDefined.x");

		assertAll(() -> assertTrue(result.isError()), () -> assertTrue(result.getOutput().contains("notDefined"), result.getOutput()),
			() -> assertEquals("", script.toString()));
	}
}
