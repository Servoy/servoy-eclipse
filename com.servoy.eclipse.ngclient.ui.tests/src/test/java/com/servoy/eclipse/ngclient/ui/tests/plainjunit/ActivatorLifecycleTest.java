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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.notNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.core.runtime.Platform;
import org.eclipse.ui.console.ConsolePlugin;
import org.eclipse.ui.console.IConsoleManager;
import org.eclipse.ui.console.IOConsole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.osgi.framework.Bundle;
import org.osgi.framework.Version;

import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.EclipseIOConsole;
import com.servoy.eclipse.ngclient.ui.IConsole;
import com.servoy.eclipse.ngclient.ui.tests.utils.StartedActivator;

/**
 * SVY-21834 - the start of the Activator, its accessors, the console and the
 * default suppliers that tests normally replace.
 */
class ActivatorLifecycleTest {
	@TempDir
	Path root;

	private Path stateDir;
	private StartedActivator started;

	@BeforeEach
	void setUp() throws Exception {
		stateDir = Files.createDirectory(root.resolve("state"));
	}

	@AfterEach
	void tearDown() {
		if (started != null)
			started.close();
	}

	private StartedActivator start(String targetFolder) throws Exception {
		started = new StartedActivator(stateDir, targetFolder);
		return started;
	}

	@Test
	void withoutAConfiguredTargetFolderTheTargetFolderLivesInTheStateLocation() throws Exception {
		start(null);

		assertAll(() -> assertSame(started.activator, Activator.getInstance()),
				() -> assertEquals(new File(stateDir.toFile(), "target"), started.activator.getMainTargetFolder()));
	}

	@Test
	void aConfiguredTargetFolderIsUsedAsItsNormalizedCanonicalFile() throws Exception {
		start(root.resolve("custom").resolve("..").resolve("ng").toString());

		assertEquals(root.resolve("ng").toFile().getCanonicalFile(), started.activator.getMainTargetFolder());
	}

	@Test
	void startRegistersTheWarExportAndPrecompressHooksOnTheModelPlugin() throws Exception {
		start(null);

		assertAll(() -> verify(started.modelActivator).setNG2WarExporter(notNull()),
				() -> verify(started.modelActivator).setWarPrecompressor(notNull()));
	}

	@Test
	void theActiveSolutionFolderIsASubFolderOfTheTargetFolderAndClearsWithNull() throws Exception {
		start(null);
		assertNull(started.activator.getSolutionProjectFolder(), "no solution is active after the start");

		started.activator.setActiveSolution("mysol");
		File active = started.activator.getSolutionProjectFolder();
		started.activator.setActiveSolution(null);

		assertAll(() -> assertEquals(new File(started.activator.getMainTargetFolder(), "mysol"), active),
				() -> assertNull(started.activator.getSolutionProjectFolder()));
	}

	@Test
	void stopKeepsTheStartedStateOfTheActivator() throws Exception {
		start(null);
		started.activator.setActiveSolution("mysol");

		started.activator.stop(null);

		assertAll(() -> assertSame(started.activator, Activator.getInstance()),
				() -> assertEquals(new File(started.activator.getMainTargetFolder(), "mysol"),
						started.activator.getSolutionProjectFolder()));
	}

	@Test
	void aSetConsoleIsReturnedWithoutCreatingAnEclipseConsole() throws Exception {
		start(null);
		IConsole console = mock(IConsole.class);

		started.activator.setConsole(console);

		assertSame(console, started.activator.getConsole());
	}

	@Test
	void theConsoleIsCreatedOnceRegisteredWithTheConsoleManagerAndShown() throws Exception {
		start(null);
		URL image = Files.writeString(root.resolve("npmconsole.png"), "png").toUri().toURL();
		doReturn(image).when(started.bundle).getEntry("/images/npmconsole.png");
		ConsolePlugin plugin = mock(ConsolePlugin.class);
		IConsoleManager manager = mock(IConsoleManager.class);
		when(plugin.getConsoleManager()).thenReturn(manager);

		try (MockedStatic<ConsolePlugin> consolePlugin = mockStatic(ConsolePlugin.class);
				MockedConstruction<EclipseIOConsole> construction = mockConstruction(EclipseIOConsole.class)) {
			consolePlugin.when(ConsolePlugin::getDefault).thenReturn(plugin);

			IConsole first = started.activator.getConsole();
			IConsole second = started.activator.getConsole();

			assertAll(() -> assertSame(first, second), () -> assertEquals(1, construction.constructed().size()),
					() -> assertSame(construction.constructed().get(0), first),
					() -> verify(manager)
							.addConsoles(argThat((org.eclipse.ui.console.IConsole[] consoles) -> consoles.length == 1
									&& consoles[0] == first)),
					() -> verify(manager).showConsoleView((IOConsole) first));
		}
	}

	@Test
	void theDefaultStateLocationSupplierReadsTheStateLocationOfTheStartedPlugin() throws Exception {
		start(null);

		assertEquals(stateDir.toFile(), Activator.stateLocationDirSupplier.get());
	}

	@Test
	void theDefaultExtractionLogIsTheLogOfTheStartedPlugin() throws Exception {
		start(null);

		assertSame(started.log, Activator.extractionLogSupplier.get());
	}

	@Test
	void theDefaultBundleLookupsReadTheResourceAndTheVersionOfThePlatformBundle() throws Exception {
		Bundle bundle = mock(Bundle.class);
		URL archive = root.resolve("a.zip").toUri().toURL();
		when(bundle.getResource("a.zip")).thenReturn(archive);
		when(bundle.getVersion()).thenReturn(new Version(1, 2, 3));
		try (MockedStatic<Platform> platform = mockStatic(Platform.class)) {
			platform.when(() -> Platform.getBundle("my.plugin")).thenReturn(bundle);

			assertAll(() -> assertSame(archive, Activator.bundleResourceLookup.apply("my.plugin", "a.zip")),
					() -> assertEquals("1.2.3", Activator.bundleVersionLookup.apply("my.plugin")));
		}
	}

	@Test
	void pnpmModeIsOffWithoutAStartedPlugin() {
		assertFalse(Activator.isPnpmMode());
	}

	@ParameterizedTest
	@CsvSource(value = { "pnpm,true", "PnPm,true", "npm,false", "yarn,false" })
	void pnpmModeFollowsTheJsRuntimeProperty(String jsRuntime, boolean expected) throws Exception {
		start(null);
		started.setProperty("servoy.jsRuntime", jsRuntime);

		assertEquals(expected, Activator.isPnpmMode());
	}

	@Test
	void pnpmModeIsOffWithoutTheJsRuntimeProperty() throws Exception {
		start(null);

		assertFalse(Activator.isPnpmMode());
	}

	@Test
	void anUnreadablePnpmMarkerIsLoggedOnTheStartedPluginAndYieldsNoToken() throws Exception {
		start(null);
		File marker = Files.createDirectory(root.resolve(".pnpmgenerated")).toFile();

		assertNull(Activator.readPnpmMarkerToken(marker));

		verify(started.log).error(contains("Error reading pnpm marker"), any(Throwable.class));
	}

	@Test
	void anUnreadablePnpmMarkerWithoutAStartedPluginYieldsNoToken() throws Exception {
		File marker = Files.createDirectory(root.resolve(".pnpmgenerated")).toFile();

		assertNull(Activator.readPnpmMarkerToken(marker));
	}

	@Test
	void theStoredPnpmMarkerTokenIsReadWithTheStartedPlugin() throws Exception {
		start(null);
		Path marker = Files.writeString(root.resolve(".pnpmgenerated"), "  9.1.2\n");

		assertEquals("9.1.2", Activator.readPnpmMarkerToken(marker.toFile()));
	}
}
