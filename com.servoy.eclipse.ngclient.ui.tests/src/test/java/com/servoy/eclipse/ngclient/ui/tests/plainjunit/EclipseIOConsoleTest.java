package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;

import org.eclipse.ui.console.ConsolePlugin;
import org.eclipse.ui.console.IConsoleManager;
import org.eclipse.ui.console.IOConsoleOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.ngclient.ui.EclipseIOConsole;
import com.servoy.eclipse.ngclient.ui.StringOutputStream;

class EclipseIOConsoleTest
{
	private static class RecordingConsole extends EclipseIOConsole
	{
		final IOConsoleOutputStream stream = mock(IOConsoleOutputStream.class);

		RecordingConsole()
		{
			super("Titanium NG Build Console", "ng2console", null);
		}

		@Override
		public IOConsoleOutputStream newOutputStream()
		{
			return stream;
		}
	}

	private MockedStatic<ConsolePlugin> consolePlugin;

	@BeforeEach
	void setUp()
	{
		ConsolePlugin plugin = mock(ConsolePlugin.class);
		when(plugin.getConsoleManager()).thenReturn(mock(IConsoleManager.class));
		consolePlugin = mockStatic(ConsolePlugin.class);
		consolePlugin.when(ConsolePlugin::getDefault).thenReturn(plugin);
	}

	@AfterEach
	void tearDown()
	{
		consolePlugin.close();
	}

	@Test
	void constructorPassesNameAndTypeToTheConsole()
	{
		RecordingConsole console = new RecordingConsole();
		assertEquals("Titanium NG Build Console", console.getName());
		assertEquals("ng2console", console.getType());
	}

	@Test
	void writeIsForwardedToTheConsoleStream() throws IOException
	{
		RecordingConsole console = new RecordingConsole();
		StringOutputStream out = console.outputStream();
		out.write("hello");
		verify(console.stream).write((CharSequence)"hello");
	}

	@Test
	void closeIsForwardedToTheConsoleStream() throws IOException
	{
		RecordingConsole console = new RecordingConsole();
		console.outputStream().close();
		verify(console.stream).close();
	}
}
