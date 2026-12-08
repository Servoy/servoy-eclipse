package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.eclipse.ui.console.ConsolePlugin;
import org.eclipse.ui.console.IConsoleManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.ConsoleFactory;
import com.servoy.eclipse.ngclient.ui.EclipseIOConsole;
import com.servoy.eclipse.ngclient.ui.IConsole;

class ConsoleFactoryTest {
	private MockedStatic<Activator> activator;
	private MockedStatic<ConsolePlugin> consolePlugin;
	private Activator instance;
	private IConsoleManager manager;

	@BeforeEach
	void setUp() {
		activator = Mockito.mockStatic(Activator.class);
		consolePlugin = Mockito.mockStatic(ConsolePlugin.class);
		instance = mock(Activator.class);
		manager = mock(IConsoleManager.class);
		ConsolePlugin plugin = mock(ConsolePlugin.class);
		when(plugin.getConsoleManager()).thenReturn(manager);
		activator.when(Activator::getInstance).thenReturn(instance);
		consolePlugin.when(ConsolePlugin::getDefault).thenReturn(plugin);
	}

	@AfterEach
	void tearDown() {
		consolePlugin.close();
		activator.close();
	}

	@Test
	void openConsoleShowsTheBuildConsoleInTheConsoleView() {
		EclipseIOConsole console = mock(EclipseIOConsole.class);
		when(instance.getConsole()).thenReturn(console);

		new ConsoleFactory().openConsole();

		verify(manager).showConsoleView(console);
	}

	@Test
	void openConsoleDoesNothingForAConsoleThatIsNotAnIOConsole() {
		when(instance.getConsole()).thenReturn(mock(IConsole.class));

		new ConsoleFactory().openConsole();

		verifyNoInteractions(manager);
	}

	@Test
	void openTiNGBuildConsoleShowsTheBuildConsoleInTheConsoleView() {
		EclipseIOConsole console = mock(EclipseIOConsole.class);
		when(instance.getConsole()).thenReturn(console);

		ConsoleFactory.openTiNGBuildConsole();

		verify(manager).showConsoleView(console);
	}

	@Test
	void openTiNGBuildConsoleDoesNothingForAConsoleThatIsNotAnIOConsole() {
		when(instance.getConsole()).thenReturn(mock(IConsole.class));

		ConsoleFactory.openTiNGBuildConsole();

		verifyNoInteractions(manager);
	}
}
