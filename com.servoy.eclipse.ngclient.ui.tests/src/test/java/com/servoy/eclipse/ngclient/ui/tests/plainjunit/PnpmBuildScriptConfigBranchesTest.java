package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.function.BooleanSupplier;

import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.PnpmBuildScriptConfig;
import com.servoy.eclipse.ngclient.ui.tests.utils.TestConsole;

class PnpmBuildScriptConfigBranchesTest {
	@TempDir
	Path root;

	private File projectFolder;
	private BooleanSupplier originalPnpmMode;

	@BeforeEach
	void setUp() throws Exception {
		originalPnpmMode = Activator.pnpmModeSupplier;
		Activator.pnpmModeSupplier = () -> true;
		projectFolder = Files.createDirectory(root.resolve("target-solution")).toFile();
	}

	@AfterEach
	void tearDown() {
		Activator.pnpmModeSupplier = originalPnpmMode;
	}

	private File modulesYaml() throws Exception {
		File nodeModules = new File(projectFolder, "node_modules");
		Files.createDirectories(nodeModules.toPath());
		return new File(nodeModules, PnpmBuildScriptConfig.MODULES_YAML_NAME);
	}

	@Nested
	class Discovery {
		@Test
		void ignoredBuildsOfTheInstalledTreeAreReportedAndLogged() throws Exception {
			Files.writeString(modulesYaml().toPath(), "ignoredBuilds: [\"esbuild@0.28.1\", \"lmdb@3.5.6\"]\n");
			TestConsole console = new TestConsole();

			Set<String> found = PnpmBuildScriptConfig.discoverPendingBuildScripts(projectFolder, null, console);

			assertAll(() -> assertEquals(Set.of("esbuild@0.28.1", "lmdb@3.5.6"), found),
					() -> assertTrue(console.text().contains("pending build scripts: [esbuild@0.28.1, lmdb@3.5.6]"),
							console.text()));
		}

		@Test
		void nodeModulesWithoutModulesYamlYieldsNothingAndWarns() throws Exception {
			Files.createDirectories(new File(projectFolder, "node_modules").toPath());
			TestConsole console = new TestConsole();

			Set<String> found = PnpmBuildScriptConfig.discoverPendingBuildScripts(projectFolder, null, console);

			assertAll(() -> assertTrue(found.isEmpty()),
					() -> assertTrue(
							console.text().contains("WARNING - node_modules present but .modules.yaml is missing"),
							console.text()));
		}

		@Test
		void withoutNodeModulesNothingIsPendingAndNoWarningIsWritten() {
			TestConsole console = new TestConsole();

			Set<String> found = PnpmBuildScriptConfig.discoverPendingBuildScripts(projectFolder, null, console);

			assertAll(() -> assertTrue(found.isEmpty()), () -> assertFalse(console.text().contains("WARNING")));
		}

		@Test
		void outsidePnpmModeNothingIsDiscovered() throws Exception {
			Files.writeString(modulesYaml().toPath(), "ignoredBuilds: [\"esbuild@0.28.1\"]\n");
			Activator.pnpmModeSupplier = () -> false;

			assertTrue(PnpmBuildScriptConfig.discoverPendingBuildScripts(projectFolder, null, null).isEmpty());
		}

		@Test
		void nullProjectFolderDiscoversNothing() {
			assertTrue(PnpmBuildScriptConfig.discoverPendingBuildScripts(null, null, null).isEmpty());
		}
	}

	@Nested
	class ModulesStateReadable {
		@Test
		void nullFolderAndFolderWithoutNodeModulesAreDeterminate() {
			assertAll(() -> assertTrue(PnpmBuildScriptConfig.isModulesStateReadable(null)),
					() -> assertTrue(PnpmBuildScriptConfig.isModulesStateReadable(projectFolder)));
		}

		@Test
		void nodeModulesWithoutModulesYamlIsIndeterminate() throws Exception {
			Files.createDirectories(new File(projectFolder, "node_modules").toPath());
			assertFalse(PnpmBuildScriptConfig.isModulesStateReadable(projectFolder));
		}

		@Test
		void nodeModulesWithModulesYamlIsDeterminate() throws Exception {
			Files.writeString(modulesYaml().toPath(), "{}");
			assertTrue(PnpmBuildScriptConfig.isModulesStateReadable(projectFolder));
		}
	}

	@Nested
	class LockfileSeedAndCommitBack {
		private File webPackages;
		private IFolder webPackagesFolder;
		private IProject project;

		@BeforeEach
		void setUpProject() throws Exception {
			webPackages = root.resolve("solution/" + SolutionSerializer.NG_PACKAGES_DIR_NAME).toFile();
			IPath location = mock(IPath.class);
			when(location.toFile()).thenReturn(webPackages);
			webPackagesFolder = mock(IFolder.class);
			when(webPackagesFolder.getLocation()).thenReturn(location);
			project = mock(IProject.class);
			when(project.getFolder(SolutionSerializer.NG_PACKAGES_DIR_NAME)).thenReturn(webPackagesFolder);
		}

		@Test
		void seedCopiesTheCommittedPackageJsonAndLockfileAsAPair() throws Exception {
			Files.createDirectories(webPackages.toPath());
			Files.writeString(new File(webPackages, "pnpm-lock.yaml").toPath(), "lock");
			Files.writeString(new File(webPackages, "package.json").toPath(), "pkg");
			TestConsole console = new TestConsole();

			PnpmBuildScriptConfig.seedLockfileFromCommitted(project, projectFolder, console);

			assertAll(() -> assertEquals("lock", Files.readString(new File(projectFolder, "pnpm-lock.yaml").toPath())),
					() -> assertEquals("pkg", Files.readString(new File(projectFolder, "package.json").toPath())),
					() -> assertTrue(console.text().contains("seeded package.json + pnpm-lock.yaml"), console.text()));
		}

		@Test
		void seedWithoutACommittedPackageJsonOnlyCopiesTheLockfile() throws Exception {
			Files.createDirectories(webPackages.toPath());
			Files.writeString(new File(webPackages, "pnpm-lock.yaml").toPath(), "lock");

			PnpmBuildScriptConfig.seedLockfileFromCommitted(project, projectFolder, null);

			assertAll(() -> assertTrue(new File(projectFolder, "pnpm-lock.yaml").exists()),
					() -> assertFalse(new File(projectFolder, "package.json").exists()));
		}

		@Test
		void seedWithoutACommittedLockfileIsANoOp() throws Exception {
			Files.createDirectories(webPackages.toPath());
			Files.writeString(new File(webPackages, "package.json").toPath(), "pkg");

			PnpmBuildScriptConfig.seedLockfileFromCommitted(project, projectFolder, null);

			assertFalse(new File(projectFolder, "package.json").exists(),
					"package.json is only seeded together with the lockfile");
		}

		@Test
		void seedOutsidePnpmModeOrWithoutProjectIsANoOp() throws Exception {
			Files.createDirectories(webPackages.toPath());
			Files.writeString(new File(webPackages, "pnpm-lock.yaml").toPath(), "lock");

			Activator.pnpmModeSupplier = () -> false;
			PnpmBuildScriptConfig.seedLockfileFromCommitted(project, projectFolder, null);
			Activator.pnpmModeSupplier = () -> true;
			PnpmBuildScriptConfig.seedLockfileFromCommitted(null, projectFolder, null);
			PnpmBuildScriptConfig.seedLockfileFromCommitted(project, null, null);

			assertFalse(new File(projectFolder, "pnpm-lock.yaml").exists());
		}

		@Test
		void commitBackCopiesTheGeneratedPairIntoTheCreatedWebPackagesFolderAndRefreshesIt() throws Exception {
			Files.writeString(new File(projectFolder, "pnpm-lock.yaml").toPath(), "generated-lock");
			Files.writeString(new File(projectFolder, "package.json").toPath(), "generated-pkg");
			when(webPackagesFolder.exists()).thenReturn(false);
			when(project.getFolder(SolutionSerializer.NG_PACKAGES_DIR_NAME)).thenReturn(webPackagesFolder);
			TestConsole console = new TestConsole();

			PnpmBuildScriptConfig.commitLockfileBack(project, projectFolder, console);

			assertAll(
					() -> assertEquals("generated-lock",
							Files.readString(new File(webPackages, "pnpm-lock.yaml").toPath())),
					() -> assertEquals("generated-pkg",
							Files.readString(new File(webPackages, "package.json").toPath())),
					() -> assertTrue(console.text().contains("committed package.json + pnpm-lock.yaml back"),
							console.text()),
					() -> verify(webPackagesFolder).refreshLocal(eq(IResource.DEPTH_ONE), any()));
		}

		@Test
		void commitBackWithoutAGeneratedLockfileOrOutsidePnpmModeDoesNothing() throws Exception {
			PnpmBuildScriptConfig.commitLockfileBack(project, projectFolder, null);
			Files.writeString(new File(projectFolder, "pnpm-lock.yaml").toPath(), "generated-lock");
			Activator.pnpmModeSupplier = () -> false;
			PnpmBuildScriptConfig.commitLockfileBack(project, projectFolder, null);

			assertAll(() -> assertFalse(webPackages.exists()),
					() -> verify(webPackagesFolder, never()).refreshLocal(eq(IResource.DEPTH_ONE), any()));
		}
	}
}
