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

package com.servoy.eclipse.ngclient.ui;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Set;

import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.IPath;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sablo.specification.Package.DirPackageReader;

import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob.PackageCheckResult;
import com.servoy.eclipse.ngclient.ui.tests.utils.FakePackageCheckerEnvironment;
import com.servoy.eclipse.ngclient.ui.tests.utils.ProjectFiles;
import com.servoy.eclipse.ngclient.ui.tests.utils.PackageFixtures;

/**
 * SVY-21834 - PackageCheckerJob.checkPackage for a package that is a source
 * project in the workspace (DirPackageReader + .sourcepath): copy into
 * packages/, the DirectorySync, change detection, the tsconfig alias and the
 * fallbacks when the workspace has no (usable) project.
 */
class PackageCheckerJobDirPackageTest {
	private static final String PACKAGE = "@test/dir";
	private static final String ENTRY = "projects/dir";
	private static final String TSCONFIG = "{\"compilerOptions\":{\"paths\":{}}}";

	@TempDir
	File tmp;

	private File projectFolder;
	private File location;
	private File srcDir;
	private final FakePackageCheckerEnvironment env = new FakePackageCheckerEnvironment();

	@BeforeEach
	void createProjects() throws IOException {
		projectFolder = new File(tmp, "proj");
		assertTrue(projectFolder.mkdirs());
		ProjectFiles.write(projectFolder, "package.json", "{\"dependencies\":{}}");
		ProjectFiles.write(projectFolder, "tsconfig.json", TSCONFIG);
		location = new File(tmp, "ws/dirpkg");
		srcDir = new File(location, "src");
		ProjectFiles.write(location, "META-INF/MANIFEST.MF",
				"Manifest-Version: 1.0\r\nBundle-SymbolicName: dirpkg\r\nBundle-Version: 2.0.0\r\n\r\n");
		ProjectFiles.write(location, ".sourcepath", "{\"srcDir\":\"src\",\"apiFile\":\"public-api\"}");
		ProjectFiles.write(location, "src/package.json", "{\"name\":\"@test/dir\"}");
		ProjectFiles.write(location, "src/public-api.ts", "export {};");
		ProjectFiles.write(location, "src/node_modules/dep.js", "dep");
		env.containers = uri -> new IContainer[] { project(true) };
	}

	private static IPath path(File file) {
		IPath path = mock(IPath.class);
		doReturn(file).when(path).toFile();
		return path;
	}

	private IProject project(boolean withSourcePath) {
		IProject project = mock(IProject.class);
		doReturn("dirpkg").when(project).getName();
		doReturn(project).when(project).getProject();
		IFile sourcePath = mock(IFile.class);
		doReturn(Boolean.valueOf(withSourcePath)).when(sourcePath).exists();
		doReturn(path(new File(location, ".sourcepath"))).when(sourcePath).getLocation();
		doReturn(sourcePath).when(project).getFile(".sourcepath");
		IFolder src = mock(IFolder.class);
		doReturn(path(srcDir)).when(src).getLocation();
		IFile packageJson = mock(IFile.class);
		doReturn(path(new File(srcDir, "package.json"))).when(packageJson).getLocation();
		doReturn(packageJson).when(src).getFile("package.json");
		doReturn(src).when(project).getFolder("src");
		return project;
	}

	private PackageCheckResult check() {
		return new PackageCheckerJob("test", projectFolder, null, null, env).prepareTarballsAndCheckPackages(
				PackageFixtures.info(PackageFixtures.pkg("dirpkg", PACKAGE, ENTRY), new DirPackageReader(location)),
				env.console());
	}

	private File packageFolder() {
		return new File(new File(projectFolder, "packages"), PACKAGE);
	}

	private String installedDependency() {
		return "{\"" + PACKAGE + "\":\"file:../packages/" + PACKAGE + "\"}";
	}

	@Test
	void aWorkspaceSourcePackageIsCopiedSyncedAliasedAndInstalled() throws IOException {
		PackageCheckResult result = check();

		File folder = packageFolder();
		assertAll(() -> assertEquals(Set.of(folder.getCanonicalPath()), result.packageToInstall),
				() -> assertEquals(List.of(location.toURI()), env.lookedUpLocations),
				() -> assertEquals("export {};", ProjectFiles.read(folder, "public-api.ts")),
				() -> assertFalse(new File(folder, "node_modules").exists(), "node_modules is not copied"),
				() -> assertEquals(TSCONFIG, ProjectFiles.read(new File(projectFolder, "packages"), "tsconfig.json")),
				() -> assertEquals(List.of(srcDir + "->" + folder), env.syncRequests),
				() -> assertSame(env.createdSyncs.get(0), env.watchCreated.get(folder)),
				() -> assertTrue(new File(folder, ".timestamp").isFile()),
				() -> assertEquals(new File(folder, "public-api").getCanonicalPath(),
						new JSONObject(ProjectFiles.read(projectFolder, "tsconfig.json"))
								.getJSONObject("compilerOptions").getJSONObject("paths").getJSONArray(PACKAGE)
								.getString(0)),
				() -> assertTrue(
						env.consoleText()
								.contains("- package.json in " + folder + " did not exist; installing this package..."),
						env.consoleText()),
				() -> assertTrue(
						env.consoleText()
								.contains("- updated target folder " + folder + " from source package dir " + srcDir),
						env.consoleText()),
				() -> assertTrue(env.consoleText().contains("- source Package Project changed (dirpkg)"),
						env.consoleText()));
	}

	@Test
	void anUnchangedWorkspaceSourcePackageIsNeitherCopiedNorInstalledAgain() throws IOException {
		check();
		ProjectFiles.write(projectFolder, "package.json", "{\"dependencies\":" + installedDependency() + "}");

		PackageCheckResult result = check();

		assertAll(() -> assertTrue(result.packageToInstall.isEmpty(), result.packageToInstall.toString()),
				() -> assertEquals(1, env.createdSyncs.size(), "the existing sync is kept"));
	}

	@Test
	void aSourcePackageJsonThatIsNewerThanTheCopyIsInstalledAgain() throws IOException {
		check();
		ProjectFiles.write(projectFolder, "package.json", "{\"dependencies\":" + installedDependency() + "}");
		File copied = new File(packageFolder(), "package.json");
		assertTrue(new File(srcDir, "package.json").setLastModified(copied.lastModified() + 5000));

		PackageCheckResult result = check();

		assertAll(() -> assertEquals(Set.of(packageFolder().getCanonicalPath()), result.packageToInstall),
				() -> assertTrue(
						env.consoleText()
								.contains("- the source of the package.json in " + packageFolder() + " was modified"),
						env.consoleText()));
	}

	@Test
	void aMissingApiFileRecopiesTheSourceAndReplacesTheSync() throws IOException {
		check();
		ProjectFiles.write(projectFolder, "package.json", "{\"dependencies\":" + installedDependency() + "}");
		ProjectFiles.write(packageFolder(), "stale.txt", "x");
		assertTrue(new File(packageFolder(), "public-api.ts").delete());

		check();

		verify(env.createdSyncs.get(0)).destroy();
		assertAll(() -> assertEquals(2, env.createdSyncs.size()),
				() -> assertSame(env.createdSyncs.get(1), env.watchCreated.get(packageFolder())),
				() -> assertFalse(new File(packageFolder(), "stale.txt").exists(), "the old copy is replaced"),
				() -> assertTrue(new File(packageFolder(), "public-api.ts").isFile()));
	}

	@Test
	void aProjectWithoutSourcepathIsReportedAndNotCopied() {
		env.containers = uri -> new IContainer[] { project(false) };

		PackageCheckResult result = check();

		assertAll(() -> assertTrue(result.packageToInstall.isEmpty(), result.packageToInstall.toString()),
				() -> assertTrue(
						env.consoleText().contains(
								"should have a .sourcepath json file in the project root having 2 properties: srcDir"),
						env.consoleText()),
				() -> assertTrue(env.createdSyncs.isEmpty()), () -> assertFalse(packageFolder().exists()));
	}

	@Test
	void aPackageThatIsNotInTheWorkspaceFallsBackToTheManifestVersion() {
		env.containers = uri -> new IContainer[0];

		PackageCheckResult result = check();

		assertAll(() -> assertEquals(Set.of(PACKAGE + "@2.0.0"), result.packageToInstall),
				() -> assertTrue(env.createdSyncs.isEmpty()));
	}

	@Test
	void whenSeveralContainersMatchTheProjectIsUsed() throws IOException {
		IProject withoutSourcePath = project(false);
		IFolder folder = mock(IFolder.class);
		doReturn(withoutSourcePath).when(folder).getProject();
		IProject project = project(true);
		env.containers = uri -> new IContainer[] { folder, project };

		PackageCheckResult result = check();

		assertEquals(Set.of(packageFolder().getCanonicalPath()), result.packageToInstall);
	}

	@Test
	void whenSeveralContainersMatchWithoutAProjectTheProjectOfTheFirstIsUsed() throws IOException {
		IFolder first = mock(IFolder.class);
		doReturn(project(true)).when(first).getProject();
		IFolder second = mock(IFolder.class);
		doReturn(project(false)).when(second).getProject();
		env.containers = uri -> new IContainer[] { first, second };

		PackageCheckResult result = check();

		assertEquals(Set.of(packageFolder().getCanonicalPath()), result.packageToInstall);
	}

	@Test
	void aMissingRootTsconfigIsReportedAndLogged() throws IOException {
		assertTrue(new File(projectFolder, "tsconfig.json").delete());

		check();

		assertTrue(env.consoleText().contains("Exception while checking package '" + PACKAGE + "': "),
				env.consoleText());
		verify(env.log).error(eq("Exception while checking package '" + PACKAGE + "': "), any(Throwable.class));
	}

	@Test
	void inPnpmModeTheWorkspaceSourcePackageIsPackedFromItsCopy() throws IOException {
		env.pnpmMode = true;
		env.onCommand = PackageFixtures.packer(PACKAGE, "2.0.0", "test-dir-2.0.0.tgz");

		PackageCheckResult result = check();

		File tarballs = new File(projectFolder, ".tarballs");
		assertAll(() -> assertEquals(1, result.packageToInstall.size()),
				() -> assertTrue(
						result.packageToInstall.iterator().next().matches("\\.tarballs/test-dir-[0-9a-f]{12}\\.tgz"),
						result.packageToInstall.toString()),
				() -> assertEquals(new File(packageFolder().getCanonicalPath()), env.commands.get(0).folder),
				() -> assertEquals(List.of("pack", "--pack-destination", tarballs.getCanonicalPath()),
						env.commands.get(0).args));
	}
}
