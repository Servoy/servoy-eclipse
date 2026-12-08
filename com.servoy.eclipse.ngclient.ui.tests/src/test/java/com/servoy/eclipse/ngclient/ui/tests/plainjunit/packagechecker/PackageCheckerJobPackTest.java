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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.runtime.IStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sablo.specification.Package.ZipPackageReader;

import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob.PackageCheckResult;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob.SpecInfo;
import com.servoy.eclipse.ngclient.ui.tests.utils.FakePackageCheckerEnvironment;
import com.servoy.eclipse.ngclient.ui.tests.utils.ProjectFiles;
import com.servoy.eclipse.ngclient.ui.tests.utils.SpecMocks;

/**
 * SVY-21834 - PackageCheckerJob.packPackage / contentHash in pnpm mode
 * (SVY-21502: content hash tarball name in .tarballs/, reuse for a developer,
 * re-pack for a frozen WAR export, stale tarball cleanup, pack failures).
 */
class PackageCheckerJobPackTest {
	private static final String PACKAGE = "@test/zip";
	private static final String ENTRY = "projects/zip";
	private static final String SPECIFIER = "\\.tarballs/test-zip-[0-9a-f]{12}\\.tgz";

	@TempDir
	File tmp;

	private File projectFolder;
	private File zip;
	private final FakePackageCheckerEnvironment env = new FakePackageCheckerEnvironment();

	@BeforeEach
	void createProject() throws IOException {
		projectFolder = new File(tmp, "proj");
		assertTrue(projectFolder.mkdirs());
		ProjectFiles.write(projectFolder, "package.json", "{\"dependencies\":{}}");
		env.pnpmMode = true;
		env.onCommand = PackageFixtures.packer(PACKAGE, "3.0.0", "test-zip-3.0.0.tgz");
		zip = zipWith("export const a = 1;\n");
	}

	private File zipWith(String source) throws IOException {
		return PackageFixtures.zip(new File(tmp, "zips"), "zippkg.zip", "zippkg", "3.0.0", ENTRY + "/package.json",
				"{\"name\":\"@test/zip\"}", ENTRY + "/src/a.ts", source);
	}

	private PackageCheckResult check(File folder, FakePackageCheckerEnvironment environment, boolean war) {
		SpecInfo info = PackageFixtures.info(PackageFixtures.pkg("zippkg", PACKAGE, ENTRY),
				new ZipPackageReader(zip, "zippkg.zip"));
		return new PackageCheckerJob("test", folder, war ? SpecMocks.war("dev", Set.of(), Set.of(), Set.of()) : null,
				null, environment).prepareTarballsAndCheckPackages(info, environment.console());
	}

	private PackageCheckResult check() {
		return check(projectFolder, env, false);
	}

	private File tarballs() {
		return new File(projectFolder, ".tarballs");
	}

	private File packageEntry() {
		return new File(new File(new File(projectFolder, "packages"), PACKAGE), ENTRY);
	}

	private String only(PackageCheckResult result) {
		assertEquals(1, result.packageToInstall.size(), result.packageToInstall.toString());
		return result.packageToInstall.iterator().next();
	}

	@Test
	void theExtractedPackageIsPackedIntoATarballNamedByItsContentHash() throws IOException {
		PackageCheckResult result = check();

		String specifier = only(result);
		File tarball = new File(projectFolder, specifier);
		assertAll(() -> assertTrue(specifier.matches(SPECIFIER), specifier),
				() -> assertTrue(tarball.isFile(), "the tarball is in .tarballs/"),
				() -> assertEquals(List.of("pack", "--pack-destination", tarballs().getCanonicalPath()),
						env.commands.get(0).args),
				() -> assertEquals(packageEntry().getCanonicalFile(), env.commands.get(0).folder.getCanonicalFile()),
				() -> assertEquals(1, env.commands.size()),
				() -> assertEquals(List.of(tarball.getName()), List.of(tarballs().list((d, n) -> n.endsWith(".tgz")))),
				() -> assertFalse(env.consoleClosed, "the pack command never closes the shared console"));
	}

	@Test
	void theHashIsTheSameForTheSameContentInAnotherFolderAndDiffersForOtherContent() throws IOException {
		String first = only(check());
		File otherFolder = new File(tmp, "other");
		ProjectFiles.write(otherFolder, "package.json", "{\"dependencies\":{}}");
		FakePackageCheckerEnvironment otherEnv = new FakePackageCheckerEnvironment();
		otherEnv.pnpmMode = true;
		otherEnv.onCommand = env.onCommand;
		String same = only(check(otherFolder, otherEnv, false));

		zip = zipWith("export const a = 2;\n");
		File changedFolder = new File(tmp, "changed");
		ProjectFiles.write(changedFolder, "package.json", "{\"dependencies\":{}}");
		FakePackageCheckerEnvironment changedEnv = new FakePackageCheckerEnvironment();
		changedEnv.pnpmMode = true;
		changedEnv.onCommand = env.onCommand;
		String changed = only(check(changedFolder, changedEnv, false));

		assertEquals(first, same, "not mtime based: the same content gives the same name");
		assertNotEquals(first, changed, "other content gives another name");
	}

	@Test
	void lineEndingsAreNormalizedInTheHash() throws IOException {
		String lf = only(check());
		zip = zipWith("export const a = 1;\r\n");
		File crlfFolder = new File(tmp, "crlf");
		ProjectFiles.write(crlfFolder, "package.json", "{\"dependencies\":{}}");
		FakePackageCheckerEnvironment crlfEnv = new FakePackageCheckerEnvironment();
		crlfEnv.pnpmMode = true;
		crlfEnv.onCommand = env.onCommand;

		assertEquals(lf, only(check(crlfFolder, crlfEnv, false)));
	}

	@Test
	void aDeveloperReusesATarballOfTheSameContentAndIgnoresNodeModulesAndTimestamp() throws IOException {
		String first = only(check());
		ProjectFiles.write(packageEntry(), "node_modules/dep/index.js", "dep");
		ProjectFiles.write(packageEntry(), ".timestamp", "123");

		String second = only(check());

		assertAll(() -> assertEquals(first, second), () -> assertEquals(1, env.commands.size(), "not packed again"));
	}

	@Test
	void aFrozenWarExportAlwaysPacksAgain() throws IOException {
		String first = only(check(projectFolder, env, true));

		String second = only(check(projectFolder, env, true));

		assertAll(() -> assertEquals(first, second), () -> assertEquals(2, env.commands.size()),
				() -> assertTrue(new File(projectFolder, second).isFile()));
	}

	@Test
	void staleTarballsOfThePackageAreRemovedAndOthersAreKept() throws IOException {
		ProjectFiles.write(tarballs(), "test-zip-old.tgz", "old");
		ProjectFiles.write(tarballs(), "other-pkg-1.tgz", "other");

		String specifier = only(check());

		assertEquals(Set.of(new File(projectFolder, specifier).getName(), "other-pkg-1.tgz"),
				Set.of(tarballs().list()));
	}

	@Test
	void anInstalledPackageWhoseTarballStillExistsIsNotInstalledAgain() throws IOException {
		String specifier = only(check());
		ProjectFiles.write(projectFolder, "package.json",
				"{\"dependencies\":{\"" + PACKAGE + "\":\"file:" + specifier + "\"}}");

		PackageCheckResult result = check();

		assertAll(() -> assertTrue(result.packageToInstall.isEmpty(), result.packageToInstall.toString()),
				() -> assertEquals(1, env.commands.size()));
	}

	@Test
	void anInstalledPackageWhoseTarballIsGoneIsPackedAndInstalledAgain() throws IOException {
		String specifier = only(check());
		ProjectFiles.write(projectFolder, "package.json",
				"{\"dependencies\":{\"" + PACKAGE + "\":\"file:" + specifier + "\"}}");
		Files.delete(new File(projectFolder, specifier).toPath());

		PackageCheckResult result = check();

		assertAll(() -> assertEquals(Set.of(specifier), result.packageToInstall),
				() -> assertTrue(new File(projectFolder, specifier).isFile()),
				() -> assertEquals(2, env.commands.size()));
	}

	@Test
	void aPackageInstalledFromAnOtherTarballIsInstalledAgain() throws IOException {
		ProjectFiles.write(projectFolder, "package.json",
				"{\"dependencies\":{\"" + PACKAGE + "\":\"file:.tarballs/test-zip-000000000000.tgz\"}}");

		PackageCheckResult result = check();

		assertTrue(only(result).matches(SPECIFIER));
	}

	@Test
	void aPackCommandThatFailsIsReportedAndRecordedAsPackFailure() {
		env.exitCode = args -> Integer.valueOf(1);

		PackageCheckResult result = check();

		assertAll(() -> assertTrue(result.packageToInstall.isEmpty(), result.packageToInstall.toString()),
				() -> assertTrue(
						env.consoleText().contains("- ERROR: 'pnpm pack' for " + PACKAGE + " returned EXIT_CODE 1"),
						env.consoleText()));
	}

	@Test
	void aPackCommandThatProducesNoTarballIsReported() {
		env.onCommand = command -> {
		};

		PackageCheckResult result = check();

		assertAll(() -> assertTrue(result.packageToInstall.isEmpty(), result.packageToInstall.toString()),
				() -> assertTrue(
						env.consoleText().contains("- ERROR: 'pnpm pack' for " + PACKAGE + " produced no .tgz file"),
						env.consoleText()));
	}

	@Test
	void aPackCommandThatThrowsIsReportedAndLogged() {
		env.failure = args -> new IOException("boom");

		PackageCheckResult result = check();

		String message = "Exception while packing package '" + PACKAGE + "' into a tarball: ";
		assertTrue(result.packageToInstall.isEmpty(), result.packageToInstall.toString());
		assertTrue(env.consoleText().contains(message + "boom"), env.consoleText());
		verify(env.log).error(eq(message), any(IOException.class));
	}

	@Test
	void aPackFailureAbortsTheJobWithAWarningBeforeAnythingIsGenerated() throws Exception {
		assertFalse(Activator.isNodeExtractionAndTitaniumBuildDisabled(), "the job body is switched off");
		File node = Files.createFile(new File(tmp, "node").toPath()).toFile();
		File pnpm = Files.createFile(new File(tmp, "pnpm").toPath()).toFile();
		env.node = node;
		env.pnpm = pnpm;
		env.putBundleFile(new File(tmp, "bundle"), "/node/projects/servoy-public/package.json",
				"{\"version\":\"1.2.3\"}");
		env.putBundleFile(new File(tmp, "bundle"), "/node/tarballs/servoy-public-1.2.3.tgz", "tarball-bytes");
		env.exitCode = args -> Integer.valueOf(1);
		ZipPackageReader reader = new ZipPackageReader(zip, "zippkg.zip");
		env.componentState = SpecMocks.state(Map.of("zippkg", PackageFixtures.pkg("zippkg", PACKAGE, ENTRY)), Map.of(),
				List.of(), List.of(reader));
		com.servoy.eclipse.ngclient.ui.tests.utils.GeneratedProject.create(projectFolder, false,
				"{\"dependencies\":{}}");
		PackageCheckerJob job = new PackageCheckerJob("test", projectFolder, null, null, env);

		job.schedule();
		job.join();

		IStatus status = job.getResult();
		assertAll(() -> assertEquals(IStatus.WARNING, status.getSeverity()),
				() -> assertEquals(WebPackagesListener.packFailuresMessage(List.of(PACKAGE)), status.getMessage()),
				() -> assertTrue(env.consoleText()
						.contains("\r\nERROR: " + WebPackagesListener.packFailuresMessage(List.of(PACKAGE)) + "\r\n"),
						env.consoleText()),
				() -> assertEquals(List.of("pack --pack-destination " + tarballs().getCanonicalPath()),
						env.commandLines()),
				() -> assertTrue(env.consoleClosed));
	}
}
