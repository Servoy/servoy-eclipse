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

package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchService;
import java.util.Enumeration;
import java.util.List;
import java.util.Vector;

import org.eclipse.core.runtime.ILog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.osgi.framework.Bundle;

import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.ConsoleFactory;
import com.servoy.eclipse.ngclient.ui.IConsole;
import com.servoy.eclipse.ngclient.ui.IRunNPMCommand;
import com.servoy.eclipse.ngclient.ui.NodeFolderCreatorJob;
import com.servoy.eclipse.ngclient.ui.StringOutputStream;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * SVY-21834 - the default methods of NodeFolderCreatorJob.Environment delegate
 * to the Developer singletons (Activator, ApplicationServerRegistry, the
 * default file system); they are driven with static mocks of those singletons.
 */
class NodeFolderCreatorJobEnvironmentDefaultsTest {
	@TempDir
	Path root;

	private final NodeFolderCreatorJob.Environment env = new NodeFolderCreatorJob.Environment() {
	};
	private MockedStatic<Activator> activatorStatic;
	private Activator activator;
	private Bundle bundle;

	@BeforeEach
	void mockActivator() {
		activator = mock(Activator.class);
		bundle = mock(Bundle.class);
		when(activator.getBundle()).thenReturn(bundle);
		activatorStatic = mockStatic(Activator.class);
		activatorStatic.when(Activator::getInstance).thenReturn(activator);
	}

	@AfterEach
	void closeMocks() {
		activatorStatic.close();
	}

	@Test
	void openingTheConsoleDelegatesToTheConsoleFactory() {
		try (MockedConstruction<ConsoleFactory> factories = mockConstruction(ConsoleFactory.class)) {
			env.openConsole();

			assertAll(() -> assertEquals(1, factories.constructed().size()),
					() -> verify(factories.constructed().get(0)).openConsole());
		}
	}

	@Test
	void theConsoleIsTheOutputStreamOfTheActivatorConsole() {
		IConsole console = mock(IConsole.class);
		StringOutputStream out = mock(StringOutputStream.class);
		when(console.outputStream()).thenReturn(out);
		when(activator.getConsole()).thenReturn(console);

		assertSame(out, env.console());
	}

	@Test
	void theLogIsTheLogOfTheActivator() {
		ILog log = mock(ILog.class);
		when(activator.getLog()).thenReturn(log);

		assertSame(log, env.log());
	}

	@Test
	void pnpmModeIsTheStaticActivatorSetting() {
		activatorStatic.when(Activator::isPnpmMode).thenReturn(Boolean.TRUE);
		assertTrue(env.isPnpmMode());
		activatorStatic.when(Activator::isPnpmMode).thenReturn(Boolean.FALSE);
		assertFalse(env.isPnpmMode());
	}

	@Test
	void bundleEntriesAndTheBundleLocationComeFromTheBundleOfTheActivator() throws Exception {
		URL entry = root.resolve("package.json").toUri().toURL();
		when(bundle.getEntry("/node/package.json")).thenReturn(entry);
		when(bundle.getLocation()).thenReturn("reference:file:/plugins/x/");

		assertAll(() -> assertSame(entry, env.bundleEntry("/node/package.json")),
				() -> assertEquals("reference:file:/plugins/x/", env.bundleLocation()));
	}

	@Test
	void findEntriesPassesThePathPatternAndRecursionToTheBundle() throws Exception {
		Vector<URL> found = new Vector<>(List.of(root.resolve("a").toUri().toURL()));
		Enumeration<URL> entries = found.elements();
		when(bundle.findEntries("/node", "*", true)).thenReturn(entries);

		assertSame(entries, env.findEntries("/node", "*", true));
	}

	@Test
	void commandsAreCreatedByTheActivator() {
		IRunNPMCommand command = mock(IRunNPMCommand.class);
		File folder = root.toFile();
		when(activator.createNPMCommand(folder, List.of("install"))).thenReturn(command);

		assertSame(command, env.createCommand(folder, List.of("install")));
	}

	@Test
	void theServerDirectoryIsTheOneOfTheApplicationServer() {
		IApplicationServerSingleton server = mock(IApplicationServerSingleton.class);
		when(server.getServoyApplicationServerDirectory()).thenReturn("C:/servoy");
		try (MockedStatic<ApplicationServerRegistry> registry = mockStatic(ApplicationServerRegistry.class)) {
			registry.when(ApplicationServerRegistry::get).thenReturn(server);

			assertEquals("C:/servoy", env.serverDirectory());
		}
	}

	@Test
	void theWatchServiceIsARealOneOfTheDefaultFileSystem() throws Exception {
		try (WatchService service = env.newWatchService()) {
			assertNotNull(service);
			assertNotNull(root.register(service, StandardWatchEventKinds.ENTRY_CREATE),
					"the default file system must accept the service");
		}
	}

	@Test
	void deletingATreeRemovesTheFolderWithItsContent() throws Exception {
		Path dir = Files.createDirectories(root.resolve("tree/sub"));
		Files.writeString(dir.resolve("f.txt"), "x");

		env.deleteTree(root.resolve("tree"));

		assertFalse(Files.exists(root.resolve("tree")));
	}
}
