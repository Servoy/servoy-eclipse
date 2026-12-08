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

package com.servoy.eclipse.ngclient.ui.tests.plainjunit.packagechecker;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sablo.specification.Package.ZipPackageReader;

import com.servoy.eclipse.ngclient.ui.DirectorySync;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob.PackageCheckResult;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob.SpecInfo;
import com.servoy.eclipse.ngclient.ui.tests.utils.FakePackageCheckerEnvironment;
import com.servoy.eclipse.ngclient.ui.tests.utils.ProjectFiles;
import com.servoy.eclipse.ngclient.ui.tests.utils.SpecMocks;

/**
 * SVY-21834 - PackageCheckerJob.checkPackage (reached through
 * prepareTarballsAndCheckPackages): the four default source packages (tsconfig
 * alias) and the zip packages (extraction, change detection, switching back
 * from a workspace project).
 */
class PackageCheckerJobCheckPackageTest {
	private static final String DEFAULT_PACKAGE = "@servoy/servoydefault";
	private static final String DEFAULT_ENTRY = "projects/servoydefault";
	private static final String ZIP_PACKAGE = "@test/zip";
	private static final String ZIP_ENTRY = "projects/zip";
	private static final String PLAIN_TSCONFIG = "{\"compilerOptions\":{\"paths\":{}}}";
	private static final String[] ZIP_CONTENT = { "projects/zip/package.json", "{\"name\":\"@test/zip\"}",
			"projects/zip/src/a.ts", "export const a = 1;" };

	@TempDir
	File tmp;

	private File projectFolder;
	private final FakePackageCheckerEnvironment env = new FakePackageCheckerEnvironment();

	@BeforeEach
	void createProject() throws IOException {
		projectFolder = new File(tmp, "proj");
		assertTrue(projectFolder.mkdirs());
		dependencies("{}");
	}

	private void dependencies(String json) throws IOException {
		ProjectFiles.write(projectFolder, "package.json", "{\"dependencies\":" + json + "}");
	}

	private PackageCheckResult check(SpecInfo info) {
		return new PackageCheckerJob("test", projectFolder, null, null, env).prepareTarballsAndCheckPackages(info,
				env.console());
	}

	private JSONObject paths() throws IOException {
		return new JSONObject(ProjectFiles.read(projectFolder, "tsconfig.json")).getJSONObject("compilerOptions")
				.getJSONObject("paths");
	}

	private SpecInfo defaultPackage() {
		return PackageFixtures.info(PackageFixtures.pkg("servoydefault", DEFAULT_PACKAGE, DEFAULT_ENTRY),
				SpecMocks.reader("servoydefault", "1.0"));
	}

	private File defaultPackageFolder() {
		return new File(projectFolder, DEFAULT_ENTRY);
	}

	private File zip(String... entries) throws IOException {
		return PackageFixtures.zip(new File(tmp, "zips"), "zippkg.zip", "zippkg", "3.0.0", entries);
	}

	private SpecInfo zipInfo(File zip) {
		return PackageFixtures.info(PackageFixtures.pkg("zippkg", ZIP_PACKAGE, ZIP_ENTRY),
				new ZipPackageReader(zip, "zippkg.zip"));
	}

	private File zipPackageFolder() {
		return new File(new File(projectFolder, "packages"), ZIP_PACKAGE);
	}

	private String zipEntryPath() throws IOException {
		return new File(zipPackageFolder(), ZIP_ENTRY).getCanonicalPath();
	}

	@Test
	void anEnabledDefaultPackageGetsATsconfigAliasAndIsInstalledFromItsDirectoryInNpmMode() throws IOException {
		ProjectFiles.write(projectFolder, "tsconfig.json", PLAIN_TSCONFIG);
		List<String> asked = new ArrayList<>();
		env.defaultPackageEnabled = name -> asked.add(name);

		PackageCheckResult result = check(defaultPackage());

		assertAll(() -> assertEquals(Set.of(defaultPackageFolder().getCanonicalPath()), result.packageToInstall),
				() -> assertEquals(List.of(DEFAULT_PACKAGE), asked),
				() -> assertEquals(new File(defaultPackageFolder(), "src/public-api").getCanonicalPath(),
						paths().getJSONArray(DEFAULT_PACKAGE).getString(0)));
	}

	@Test
	void aDefaultPackageThatIsAlreadyInstalledIsOnlyAliased() throws IOException {
		ProjectFiles.write(projectFolder, "tsconfig.json", PLAIN_TSCONFIG);
		dependencies("{\"" + DEFAULT_PACKAGE + "\":\"file:../" + DEFAULT_ENTRY + "\"}");

		PackageCheckResult result = check(defaultPackage());

		assertAll(() -> assertTrue(result.packageToInstall.isEmpty(), result.packageToInstall.toString()),
				() -> assertTrue(paths().has(DEFAULT_PACKAGE)));
	}

	@Test
	void inPnpmModeADefaultPackageIsAliasedButNeverPackedOrInstalled() throws IOException {
		env.pnpmMode = true;
		ProjectFiles.write(projectFolder, "tsconfig.json", PLAIN_TSCONFIG);

		PackageCheckResult result = check(defaultPackage());

		assertAll(() -> assertTrue(result.packageToInstall.isEmpty(), result.packageToInstall.toString()),
				() -> assertTrue(paths().has(DEFAULT_PACKAGE)),
				() -> assertTrue(env.commands.isEmpty(), env.commandLines().toString()));
	}

	@Test
	void aDisabledDefaultPackageIsNeitherAliasedNorInstalled() throws IOException {
		ProjectFiles.write(projectFolder, "tsconfig.json", PLAIN_TSCONFIG);
		List<String> asked = new ArrayList<>();
		env.defaultPackageEnabled = name -> {
			asked.add(name);
			return false;
		};

		PackageCheckResult result = check(defaultPackage());

		assertAll(() -> assertTrue(result.packageToInstall.isEmpty(), result.packageToInstall.toString()),
				() -> assertEquals(List.of(DEFAULT_PACKAGE), asked),
				() -> assertEquals(PLAIN_TSCONFIG, ProjectFiles.read(projectFolder, "tsconfig.json")));
	}

	@Test
	void anExistingTsconfigAliasLeavesTheFileUntouched() throws IOException {
		String tsconfig = "{\"compilerOptions\":{\"paths\":{\"" + DEFAULT_PACKAGE + "\":[\"somewhere\"]}}}";
		ProjectFiles.write(projectFolder, "tsconfig.json", tsconfig);

		check(defaultPackage());

		assertEquals(tsconfig, ProjectFiles.read(projectFolder, "tsconfig.json"),
				"an existing alias is not rewritten (the rewrite would reformat the file)");
	}

	@Test
	void aDefaultPackageWithoutReadableTsconfigIsReportedAndLogged() {
		check(defaultPackage());

		assertTrue(env.consoleText().contains("Exception while checking package '" + DEFAULT_PACKAGE + "': "),
				env.consoleText());
		verify(env.log).error(eq("Exception while checking package '" + DEFAULT_PACKAGE + "': "), any(Throwable.class));
	}

	@Test
	void aZipPackageIsExtractedAndInstalledFromItsEntryPointInNpmMode() throws IOException {
		File zip = zip(ZIP_CONTENT);

		PackageCheckResult result = check(zipInfo(zip));

		assertAll(() -> assertEquals(Set.of(zipEntryPath()), result.packageToInstall),
				() -> assertEquals("{\"name\":\"@test/zip\"}",
						ProjectFiles.read(zipPackageFolder(), ZIP_ENTRY + "/package.json")),
				() -> assertEquals(Long.toString(zip.lastModified()),
						ProjectFiles.read(zipPackageFolder(), ".timestamp")));
	}

	@Test
	void anUnchangedZipThatIsInstalledIsNotExtractedOrInstalledAgain() throws IOException {
		File zip = zip(ZIP_CONTENT);
		check(zipInfo(zip));
		ProjectFiles.write(zipPackageFolder(), "stale.txt", "x");
		dependencies("{\"" + ZIP_PACKAGE + "\":\"file:../packages/" + ZIP_PACKAGE + "/" + ZIP_ENTRY + "\"}");

		PackageCheckResult result = check(zipInfo(zip));

		assertAll(() -> assertTrue(result.packageToInstall.isEmpty(), result.packageToInstall.toString()),
				() -> assertTrue(new File(zipPackageFolder(), "stale.txt").exists(), "not extracted again"));
	}

	@Test
	void aZipThatChangedIsExtractedAgainAndInstalledEvenWhenItWasInstalled() throws IOException {
		File zip = zip(ZIP_CONTENT);
		check(zipInfo(zip));
		ProjectFiles.write(zipPackageFolder(), "stale.txt", "x");
		dependencies("{\"" + ZIP_PACKAGE + "\":\"file:../packages/" + ZIP_PACKAGE + "/" + ZIP_ENTRY + "\"}");
		assertTrue(zip.setLastModified(zip.lastModified() + 5000));

		PackageCheckResult result = check(zipInfo(zip));

		assertAll(() -> assertEquals(Set.of(zipEntryPath()), result.packageToInstall),
				() -> assertFalse(new File(zipPackageFolder(), "stale.txt").exists(), "replaced by the new extraction"),
				() -> assertEquals(Long.toString(zip.lastModified()),
						ProjectFiles.read(zipPackageFolder(), ".timestamp")));
	}

	@Test
	void anUnreadableTimestampMakesTheZipBeExtractedAgain() throws IOException {
		File zip = zip(ZIP_CONTENT);
		check(zipInfo(zip));
		ProjectFiles.write(zipPackageFolder(), "stale.txt", "x");
		ProjectFiles.write(zipPackageFolder(), ".timestamp", "not a number");

		PackageCheckResult result = check(zipInfo(zip));

		assertAll(() -> assertEquals(Set.of(zipEntryPath()), result.packageToInstall),
				() -> assertFalse(new File(zipPackageFolder(), "stale.txt").exists()),
				() -> assertEquals(Long.toString(zip.lastModified()),
						ProjectFiles.read(zipPackageFolder(), ".timestamp")));
	}

	@Test
	void aZipWithoutTheEntryPointFallsBackToTheManifestVersion() throws IOException {
		File zip = zip("other.txt", "x");

		PackageCheckResult result = check(zipInfo(zip));

		assertEquals(Set.of(ZIP_PACKAGE + "@3.0.0"), result.packageToInstall);
	}

	@Test
	void aZipThatCannotBeExtractedIsReportedAndLogged() {
		File missing = new File(tmp, "missing.zip");

		PackageCheckResult result = check(zipInfo(missing));

		assertAll(() -> assertTrue(result.packageToInstall.isEmpty(), result.packageToInstall.toString()),
				() -> assertTrue(env.consoleText().contains("Exception while checking package '" + ZIP_PACKAGE + "': "),
						env.consoleText()));
		verify(env.log).error(eq("Exception while checking package '" + ZIP_PACKAGE + "': "), any(Throwable.class));
	}

	@Test
	void switchingBackFromAProjectToTheZipRemovesTheSyncTheFolderAndTheAlias() throws IOException {
		File zip = zip(ZIP_CONTENT);
		File folder = zipPackageFolder();
		ProjectFiles.write(folder, "stale.txt", "x");
		DirectorySync sync = mock(DirectorySync.class);
		env.watchCreated.put(folder, sync);
		ProjectFiles.write(projectFolder, "tsconfig.json",
				"{\"compilerOptions\":{\"paths\":{\"" + ZIP_PACKAGE + "\":[\"x\"],\"other\":[\"y\"]}}}");

		PackageCheckResult result = check(zipInfo(zip));

		verify(sync).destroy();
		assertAll(() -> assertTrue(env.watchCreated.isEmpty()),
				() -> assertFalse(new File(folder, "stale.txt").exists()), () -> assertFalse(paths().has(ZIP_PACKAGE)),
				() -> assertTrue(paths().has("other")),
				() -> assertEquals(Set.of(zipEntryPath()), result.packageToInstall));
	}

	@Test
	void switchingBackWithoutAnAliasLeavesTheTsconfigUntouched() throws IOException {
		File zip = zip(ZIP_CONTENT);
		env.watchCreated.put(zipPackageFolder(), mock(DirectorySync.class));
		ProjectFiles.write(projectFolder, "tsconfig.json", PLAIN_TSCONFIG);

		check(zipInfo(zip));

		assertEquals(PLAIN_TSCONFIG, ProjectFiles.read(projectFolder, "tsconfig.json"));
	}

	@Test
	void switchingBackWithoutATsconfigIsReportedAndLogged() throws IOException {
		File zip = zip(ZIP_CONTENT);
		env.watchCreated.put(zipPackageFolder(), mock(DirectorySync.class));

		check(zipInfo(zip));

		assertTrue(env.consoleText().contains("Exception while checking package '" + ZIP_PACKAGE + "': "),
				env.consoleText());
		verify(env.log).error(eq("Exception while checking package '" + ZIP_PACKAGE + "': "), any(Throwable.class));
	}
}
