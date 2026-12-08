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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.IExtensionRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;

import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.ngpackages.BaseNGPackageManager;
import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.IRunNPMCommand;
import com.servoy.eclipse.ngclient.ui.NoOpNPMCommand;
import com.servoy.eclipse.ngclient.ui.RunNPMCommand;
import com.servoy.eclipse.ngclient.ui.RunPNPMCommand;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener;
import com.servoy.eclipse.ngclient.ui.tests.utils.TestArchives;
import com.servoy.eclipse.ngclient.ui.tests.utils.StartedActivator;

/**
 * SVY-21834 - Activator#extractNode (configured runtime / extraction job), the
 * node ready latch with the packages listener registration, createNPMCommand
 * and the switch of the node extraction guard.
 */
@Timeout(60)
class ActivatorExtractNodeTest {
	@TempDir
	Path root;

	private StartedActivator started;
	private IExtensionRegistry registry;
	private final AtomicInteger registryReads = new AtomicInteger();

	@BeforeEach
	void setUp() throws Exception {
		started = new StartedActivator(Files.createDirectory(root.resolve("state")), null);
		registry = mock(IExtensionRegistry.class);
		when(registry.getConfigurationElementsFor("com.servoy.eclipse.ngclient.ui", "nodejs"))
				.thenReturn(new IConfigurationElement[0]);
		Activator.extensionRegistrySupplier = () -> {
			registryReads.incrementAndGet();
			return registry;
		};
		started.allowExtraction();
	}

	@AfterEach
	void tearDown() {
		started.close();
	}

	private File node() {
		return root.resolve("tools/node.exe").toFile();
	}

	private File npm() {
		return root.resolve("tools/npm-cli.js").toFile();
	}

	private File pnpm() {
		return root.resolve("tools/pnpm.exe").toFile();
	}

	private void configureNodeAndNpm() {
		started.setProperty("servoy.nodePath", node().getPath());
		started.setProperty("servoy.npmPath", npm().getPath());
	}

	private void extractAndWait() {
		started.activator.extractNode();
		assertTrue(started.activator.waitForNodeExtraction(20, TimeUnit.SECONDS), "the node extraction did not finish");
	}

	private BaseNGPackageManager modelWithPackageManager() {
		IServoyModel model = mock(IServoyModel.class);
		BaseNGPackageManager manager = mock(BaseNGPackageManager.class);
		when(model.getNGPackageManager()).thenReturn(manager);
		started.finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		return manager;
	}

	@Test
	void whileTheGuardIsOnNothingIsExtractedOrConfigured() {
		started.disableExtraction();
		configureNodeAndNpm();

		started.activator.extractNode();

		assertAll(() -> assertNull(started.activator.getNodePath()),
				() -> assertFalse(started.activator.waitForNodeExtraction(50, TimeUnit.MILLISECONDS)),
				() -> assertEquals(0, registryReads.get()));
	}

	@Test
	void aConfiguredNodeAndNpmAreUsedWithoutAnExtractionJob() {
		configureNodeAndNpm();

		extractAndWait();

		assertAll(() -> assertEquals(node(), started.activator.getNodePath()),
				() -> assertEquals(npm(), started.activator.getNpmPath()),
				() -> assertNull(started.activator.getPnpmPath()),
				() -> assertEquals(0, registryReads.get(), "the extension registry must not be read"),
				() -> verify(started.log).info(contains("Using the configured node")));
	}

	@Test
	void aConfiguredPnpmIsUsedTogetherWithTheConfiguredNodeAndNpm() {
		configureNodeAndNpm();
		started.setProperty("servoy.pnpmPath", pnpm().getPath());

		extractAndWait();

		assertEquals(pnpm(), started.activator.getPnpmPath());
	}

	@Test
	void aSecondExtractNodeAfterTheRuntimeIsReadyDoesNothing() {
		configureNodeAndNpm();
		extractAndWait();
		started.setProperty("servoy.nodePath", root.resolve("other/node.exe").toString());

		started.activator.extractNode();

		assertEquals(node(), started.activator.getNodePath());
	}

	@Test
	void withoutAConfiguredNpmTheBundledRuntimeIsLookedUpInTheNodejsExtension() {
		started.setProperty("servoy.nodePath", node().getPath());

		extractAndWait();

		assertAll(() -> assertEquals(1, registryReads.get()), () -> assertNull(started.activator.getNodePath()),
				() -> assertNull(started.activator.getNpmPath()), () -> assertNull(started.activator.getPnpmPath()));
	}

	@Test
	void theExtractionJobHandsAConfiguredPnpmEvenWhenNoRuntimeIsBundled() {
		started.setProperty("servoy.pnpmPath", pnpm().getPath());

		extractAndWait();

		assertAll(() -> assertNull(started.activator.getNodePath()),
				() -> assertEquals(pnpm(), started.activator.getPnpmPath()));
	}

	private void bundleNodeAndPnpm() throws Exception {
		Path nodeZip = Files.write(root.resolve("node.zip"),
				TestArchives.zip("node-v1/node.exe", "node", "node-v1/npm/cli.js", "npm"));
		Path pnpmZip = Files.write(root.resolve("pnpm.zip"), TestArchives.zip("pnpm.exe", "pnpm"));
		IConfigurationElement element = mock(IConfigurationElement.class);
		when(element.getNamespaceIdentifier()).thenReturn("my.node.plugin");
		when(element.getAttribute("nodePath")).thenReturn("node-v1/node.exe");
		when(element.getAttribute("npmPath")).thenReturn("node-v1/npm/cli.js");
		when(element.getAttribute("archive")).thenReturn("node.zip");
		when(element.getAttribute("pnpmPath")).thenReturn("pnpm.exe");
		when(element.getAttribute("pnpmArchive")).thenReturn("pnpm.zip");
		when(element.getAttribute("pnpmVersion")).thenReturn("3.4.5");
		when(registry.getConfigurationElementsFor("com.servoy.eclipse.ngclient.ui", "nodejs"))
				.thenReturn(new IConfigurationElement[] { element });
		Activator.bundleResourceLookup = (pluginId, archive) -> {
			try {
				return (archive.equals("node.zip") ? nodeZip : pnpmZip).toUri().toURL();
			} catch (java.net.MalformedURLException e) {
				throw new IllegalStateException(e);
			}
		};
	}

	@Test
	void theExtractionJobExtractsTheBundledNodeAndNpmAndInPnpmModeAlsoPnpm() throws Exception {
		bundleNodeAndPnpm();
		Activator.pnpmModeSupplier = () -> true;
		File stateDir = root.resolve("state").toFile();

		extractAndWait();

		assertAll(() -> assertEquals(new File(stateDir, "node-v1/node.exe"), started.activator.getNodePath()),
				() -> assertEquals(new File(stateDir, "node-v1/npm/cli.js"), started.activator.getNpmPath()),
				() -> assertEquals(new File(stateDir, "pnpm-3.4.5/pnpm.exe"), started.activator.getPnpmPath()),
				() -> assertEquals("pnpm", Files.readString(started.activator.getPnpmPath().toPath())));
	}

	@Test
	void theExtractionJobDoesNotExtractPnpmInNpmMode() throws Exception {
		bundleNodeAndPnpm();
		File stateDir = root.resolve("state").toFile();

		extractAndWait();

		assertAll(() -> assertEquals(new File(stateDir, "node-v1/node.exe"), started.activator.getNodePath()),
				() -> assertNull(started.activator.getPnpmPath()),
				() -> assertFalse(new File(stateDir, "pnpm-3.4.5").exists()));
	}

	@Test
	void anExtractionThatAlreadyStartedIsNotStartedAgain() throws Exception {
		CountDownLatch inJob = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		Activator.extensionRegistrySupplier = () -> {
			registryReads.incrementAndGet();
			inJob.countDown();
			try {
				release.await(30, TimeUnit.SECONDS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			return registry;
		};

		started.activator.extractNode();
		assertTrue(inJob.await(20, TimeUnit.SECONDS), "the extraction job did not start");
		started.activator.extractNode();
		release.countDown();

		assertAll(() -> assertTrue(started.activator.waitForNodeExtraction(20, TimeUnit.SECONDS)),
				() -> assertEquals(1, registryReads.get(), "only one extraction job may run"));
	}

	@Test
	void theLoadedPackagesListenerIsRegisteredWhenAConfiguredNodeBecomesReady() {
		BaseNGPackageManager manager = modelWithPackageManager();
		configureNodeAndNpm();

		try (MockedConstruction<WebPackagesListener> listeners = mockConstruction(WebPackagesListener.class)) {
			extractAndWait();

			assertAll(() -> assertEquals(1, listeners.constructed().size()),
					() -> verify(manager).addLoadedNGPackagesListener(listeners.constructed().get(0)));
		}
	}

	@Test
	void noListenerIsRegisteredWithoutAServoyModel() {
		configureNodeAndNpm();

		try (MockedConstruction<WebPackagesListener> listeners = mockConstruction(WebPackagesListener.class)) {
			extractAndWait();

			assertTrue(listeners.constructed().isEmpty());
		}
	}

	@Test
	void noListenerIsRegisteredWithoutAnNGPackageManager() {
		IServoyModel model = mock(IServoyModel.class);
		started.finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		configureNodeAndNpm();

		try (MockedConstruction<WebPackagesListener> listeners = mockConstruction(WebPackagesListener.class)) {
			extractAndWait();

			assertTrue(listeners.constructed().isEmpty());
		}
	}

	@Test
	void noListenerIsRegisteredWhenNoNodeIsAvailable() {
		BaseNGPackageManager manager = modelWithPackageManager();

		extractAndWait();

		verify(manager, never()).addLoadedNGPackagesListener(any());
	}

	@Test
	void withoutNodeAvailableTheCommandIsANoOp() {
		extractAndWait();

		IRunNPMCommand command = started.activator.createNPMCommand(root.toFile(), List.of("install"));

		assertInstanceOf(NoOpNPMCommand.class, command);
	}

	@Test
	void inNpmModeTheCommandRunsNpmThroughNode() {
		configureNodeAndNpm();
		extractAndWait();

		try (MockedConstruction<RunNPMCommand> commands = mockConstruction(RunNPMCommand.class,
				(mock, context) -> assertEquals(List.of(node(), npm(), root.toFile(), List.of("install")),
						context.arguments()))) {
			IRunNPMCommand command = started.activator.createNPMCommand(root.toFile(), List.of("install"));

			assertAll(() -> assertEquals(1, commands.constructed().size()),
					() -> assertSame(commands.constructed().get(0), command));
		}
	}

	@Test
	void inPnpmModeTheCommandRunsThePnpmBinary() {
		configureNodeAndNpm();
		started.setProperty("servoy.pnpmPath", pnpm().getPath());
		Activator.pnpmModeSupplier = () -> true;
		extractAndWait();

		try (MockedConstruction<RunPNPMCommand> commands = mockConstruction(RunPNPMCommand.class,
				(mock, context) -> assertEquals(List.of(pnpm(), node(), root.toFile(), List.of("install")),
						context.arguments()))) {
			IRunNPMCommand command = started.activator.createNPMCommand(root.toFile(), List.of("install"));

			assertAll(() -> assertEquals(1, commands.constructed().size()),
					() -> assertSame(commands.constructed().get(0), command));
		}
	}

	@Test
	void inPnpmModeWithoutAPnpmBinaryTheCommandIsANoOpAndAWarningIsLogged() {
		configureNodeAndNpm();
		Activator.pnpmModeSupplier = () -> true;
		extractAndWait();

		IRunNPMCommand command = started.activator.createNPMCommand(root.toFile(), List.of("install"));

		assertAll(() -> assertInstanceOf(NoOpNPMCommand.class, command),
				() -> verify(started.log).warn(contains("servoy.jsRuntime=pnpm")));
	}

	@Test
	void anInterruptedWaitForTheNodeExtractionStillYieldsANoOpCommand() {
		Thread.currentThread().interrupt();
		IRunNPMCommand command;
		try {
			command = started.activator.createNPMCommand(root.toFile(), List.of("install"));
		} finally {
			Thread.interrupted();
		}

		assertInstanceOf(NoOpNPMCommand.class, command);
	}

	@Test
	void aTimedWaitReportsWhetherTheNodeBecameReady() {
		assertFalse(started.activator.waitForNodeExtraction(20, TimeUnit.MILLISECONDS), "nothing was extracted yet");

		configureNodeAndNpm();
		started.activator.extractNode();

		assertTrue(started.activator.waitForNodeExtraction(20, TimeUnit.SECONDS));
	}

	@Test
	void anInterruptedTimedWaitReportsNotReadyAndKeepsTheInterruptFlag() {
		Thread.currentThread().interrupt();
		boolean ready;
		boolean flagKept;
		try {
			ready = started.activator.waitForNodeExtraction(20, TimeUnit.SECONDS);
		} finally {
			flagKept = Thread.interrupted();
		}

		assertAll(() -> assertFalse(ready), () -> assertTrue(flagKept, "the interrupt flag must be restored"));
	}

	@Test
	void switchingTheGuardOffExtractsNodeAndWaitsForIt() {
		started.disableExtraction();
		configureNodeAndNpm();
		assertTrue(Activator.isNodeExtractionAndTitaniumBuildDisabled());

		Activator.setNodeExtractionAndTitaniumBuildDisabled(false);

		assertAll(() -> assertFalse(Activator.isNodeExtractionAndTitaniumBuildDisabled()),
				() -> assertEquals(node(), started.activator.getNodePath()),
				() -> assertEquals(npm(), started.activator.getNpmPath()));
	}

	@Test
	void settingTheGuardToItsCurrentValueExtractsNothing() {
		configureNodeAndNpm();

		Activator.setNodeExtractionAndTitaniumBuildDisabled(false);

		assertAll(() -> assertFalse(Activator.isNodeExtractionAndTitaniumBuildDisabled()),
				() -> assertNull(started.activator.getNodePath()));
	}

	@Test
	void switchingTheGuardOnDoesNotExtract() {
		configureNodeAndNpm();

		Activator.setNodeExtractionAndTitaniumBuildDisabled(true);

		assertAll(() -> assertTrue(Activator.isNodeExtractionAndTitaniumBuildDisabled()),
				() -> assertNull(started.activator.getNodePath()));
	}
}
