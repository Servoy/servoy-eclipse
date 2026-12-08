package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.ILog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.tests.utils.TestArchives;

class ActivatorExtensionElementTest {
	private static final String PLUGIN = "com.servoy.nodejs.test";

	@TempDir
	Path root;

	private File stateDir;
	private ILog log;
	private final Map<String, URL> archives = new HashMap<>();
	private final List<String> lookups = new ArrayList<>();

	private Supplier<File> originalStateLocation;
	private BiFunction<String, String, URL> originalResourceLookup;
	private Function<String, String> originalVersionLookup;
	private Supplier<ILog> originalLogSupplier;
	private BooleanSupplier originalPnpmMode;

	@BeforeEach
	void setUp() throws IOException {
		originalStateLocation = Activator.stateLocationDirSupplier;
		originalResourceLookup = Activator.bundleResourceLookup;
		originalVersionLookup = Activator.bundleVersionLookup;
		originalLogSupplier = Activator.extractionLogSupplier;
		originalPnpmMode = Activator.pnpmModeSupplier;

		stateDir = Files.createDirectory(root.resolve("state")).toFile();
		log = mock(ILog.class);
		Activator.stateLocationDirSupplier = () -> stateDir;
		Activator.bundleResourceLookup = (pluginId, archive) -> {
			lookups.add(pluginId + ":" + archive);
			return archives.get(pluginId + ":" + archive);
		};
		Activator.bundleVersionLookup = pluginId -> "7.8.9";
		Activator.extractionLogSupplier = () -> log;
	}

	@AfterEach
	void tearDown() {
		Activator.stateLocationDirSupplier = originalStateLocation;
		Activator.bundleResourceLookup = originalResourceLookup;
		Activator.bundleVersionLookup = originalVersionLookup;
		Activator.extractionLogSupplier = originalLogSupplier;
		Activator.pnpmModeSupplier = originalPnpmMode;
	}

	private void register(String pluginId, String archive, byte[] zip) throws IOException {
		Path file = root.resolve(pluginId + "-" + archive);
		Files.write(file, zip);
		archives.put(pluginId + ":" + archive, file.toUri().toURL());
	}

	private IConfigurationElement element(String pluginId, String pnpmVersion, boolean withPnpm) {
		IConfigurationElement element = mock(IConfigurationElement.class);
		when(element.getNamespaceIdentifier()).thenReturn(pluginId);
		when(element.getAttribute("nodePath")).thenReturn("node-v1/node.exe");
		when(element.getAttribute("npmPath")).thenReturn("node-v1/npm/cli.js");
		when(element.getAttribute("archive")).thenReturn("node.zip");
		if (withPnpm) {
			when(element.getAttribute("pnpmPath")).thenReturn("pnpm.exe");
			when(element.getAttribute("pnpmArchive")).thenReturn("pnpm.zip");
			when(element.getAttribute("pnpmVersion")).thenReturn(pnpmVersion);
		}
		return element;
	}

	private void registerNodeAndPnpm(String pluginId, String pnpmContent) throws IOException {
		register(pluginId, "node.zip", TestArchives.zip("node-v1/node.exe", "node", "node-v1/npm/cli.js", "npm"));
		register(pluginId, "pnpm.zip", TestArchives.zip("pnpm.exe", pnpmContent));
	}

	@Test
	void nodeAndNpmAreExtractedFromTheFirstElementOnly() throws Exception {
		registerNodeAndPnpm(PLUGIN, "pnpm");
		IConfigurationElement first = element(PLUGIN, "1.0.0", true);
		IConfigurationElement second = element("other.plugin", "1.0.0", true);

		File[] selected = Activator.selectAndExtractRuntime(new IConfigurationElement[] { first, second }, false, null);

		assertAll(() -> assertEquals(new File(stateDir, "node-v1/node.exe"), selected[0]),
				() -> assertEquals("node", Files.readString(selected[0].toPath())),
				() -> assertEquals(new File(stateDir, "node-v1/npm/cli.js"), selected[1]),
				() -> assertEquals("npm", Files.readString(selected[1].toPath())),
				() -> assertNull(selected[2], "pnpm is only extracted in pnpm mode"),
				() -> assertTrue(new File(stateDir, ".fullygenerated").exists()),
				() -> assertFalse(lookups.stream().anyMatch(l -> l.startsWith("other.plugin")),
						"the second element must be ignored: " + lookups));
	}

	@Test
	void pnpmModeAlsoExtractsTheDeclaredPnpmIntoItsVersionDirectory() throws Exception {
		registerNodeAndPnpm(PLUGIN, "pnpm");

		File[] selected = Activator
				.selectAndExtractRuntime(new IConfigurationElement[] { element(PLUGIN, "12.5.1", true) }, true, null);

		assertAll(() -> assertEquals(new File(stateDir, "pnpm-12.5.1/pnpm.exe"), selected[2]),
				() -> assertEquals("pnpm", Files.readString(selected[2].toPath())),
				() -> assertEquals("12.5.1", Files.readString(new File(stateDir, ".pnpmgenerated").toPath())),
				() -> assertEquals("node", Files.readString(selected[0].toPath())));
	}

	@Test
	void pnpmModeWithoutADeclaredPnpmPathLeavesPnpmNull() throws Exception {
		registerNodeAndPnpm(PLUGIN, "pnpm");

		File[] selected = Activator
				.selectAndExtractRuntime(new IConfigurationElement[] { element(PLUGIN, null, false) }, true, null);

		assertAll(() -> assertNull(selected[2]), () -> assertFalse(new File(stateDir, ".pnpmgenerated").exists()),
				() -> assertEquals("node", Files.readString(selected[0].toPath())));
	}

	@Test
	void aConfiguredPnpmPathWinsOverTheBundledOne() throws Exception {
		registerNodeAndPnpm(PLUGIN, "pnpm");

		File[] selected = Activator.selectAndExtractRuntime(
				new IConfigurationElement[] { element(PLUGIN, "12.5.1", true) }, true, "C:/tools/pnpm.exe");

		assertAll(() -> assertEquals(new File("C:/tools/pnpm.exe"), selected[2]),
				() -> assertEquals("node", Files.readString(selected[0].toPath())));
	}

	@Test
	void secondRunSkipsNodeAndPnpmExtractionWhenMarkersAndFilesExist() throws Exception {
		registerNodeAndPnpm(PLUGIN, "pnpm");
		IConfigurationElement[] cf = { element(PLUGIN, "12.5.1", true) };
		Activator.selectAndExtractRuntime(cf, true, null);
		int lookupsAfterFirstRun = lookups.size();
		Files.writeString(new File(stateDir, "node-v1/node.exe").toPath(), "modified");

		File[] second = Activator.selectAndExtractRuntime(cf, true, null);

		assertAll(() -> assertEquals(lookupsAfterFirstRun, lookups.size(), "no archive is looked up again: " + lookups),
				() -> assertEquals("modified", Files.readString(second[0].toPath()), "not extracted again"),
				() -> assertEquals("pnpm", Files.readString(second[2].toPath())));
	}

	@Test
	void aNewPnpmVersionTokenReExtractsPnpmAndRemovesOnlyTheOldPnpmDirectory() throws Exception {
		registerNodeAndPnpm(PLUGIN, "old");
		Activator.selectAndExtractRuntime(new IConfigurationElement[] { element(PLUGIN, "12.5.1", true) }, true, null);
		register(PLUGIN, "pnpm.zip", TestArchives.zip("pnpm.exe", "new"));

		File[] selected = Activator
				.selectAndExtractRuntime(new IConfigurationElement[] { element(PLUGIN, "12.6.0", true) }, true, null);

		assertAll(() -> assertEquals(new File(stateDir, "pnpm-12.6.0/pnpm.exe"), selected[2]),
				() -> assertEquals("new", Files.readString(selected[2].toPath())),
				() -> assertFalse(new File(stateDir, "pnpm-12.5.1").exists(), "old pnpm dir is removed"),
				() -> assertTrue(new File(stateDir, "node-v1/node.exe").exists(), "node is untouched"),
				() -> assertEquals("12.6.0", Files.readString(new File(stateDir, ".pnpmgenerated").toPath())));
	}

	@Test
	void withoutAPnpmVersionAttributeTheBundleVersionIsTheToken() throws Exception {
		registerNodeAndPnpm(PLUGIN, "pnpm");

		File[] selected = Activator.selectAndExtractRuntime(new IConfigurationElement[] { element(PLUGIN, " ", true) },
				true, null);

		assertAll(() -> assertEquals(new File(stateDir, "pnpm-7.8.9/pnpm.exe"), selected[2]),
				() -> assertEquals("7.8.9", Files.readString(new File(stateDir, ".pnpmgenerated").toPath())));
	}

	@Test
	void missingPnpmArchiveLogsAndLeavesPnpmNullButKeepsNode() throws Exception {
		register(PLUGIN, "node.zip", TestArchives.zip("node-v1/node.exe", "node", "node-v1/npm/cli.js", "npm"));

		File[] selected = Activator
				.selectAndExtractRuntime(new IConfigurationElement[] { element(PLUGIN, "12.5.1", true) }, true, null);

		assertAll(() -> assertNull(selected[2]), () -> assertEquals("node", Files.readString(selected[0].toPath())),
				() -> verify(log).info(contains("couldn't extract pnpm from plugin " + PLUGIN)));
	}

	// KNOWN DEFECT: when the node archive cannot be resolved
	// extractPath(element...)
	// returns null and selectAndExtractRuntime calls node.setExecutable(true) on
	// it,
	// so the extraction job fails with a NullPointerException instead of continuing
	// without node. Pinned here, not fixed.
	@Test
	void missingNodeArchiveLogsAndCurrentlyEndsInANullPointerException() {
		IConfigurationElement[] cf = { element(PLUGIN, "12.5.1", true) };

		assertThrows(NullPointerException.class, () -> Activator.selectAndExtractRuntime(cf, false, null));

		verify(log).info(contains("couldn't create nodejs install from plugin " + PLUGIN + " and archive: node.zip"));
	}

	@Test
	void isPnpmModeFollowsTheModeSupplier() {
		Activator.pnpmModeSupplier = () -> true;
		assertTrue(Activator.isPnpmMode());
		Activator.pnpmModeSupplier = () -> false;
		assertFalse(Activator.isPnpmMode());
	}
}
