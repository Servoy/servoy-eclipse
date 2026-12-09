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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.verify;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;

import org.json.JSONException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob.PackageCheckResult;
import com.servoy.eclipse.ngclient.ui.tests.utils.FakePackageCheckerEnvironment;
import com.servoy.eclipse.ngclient.ui.tests.utils.ProjectFiles;
import com.servoy.eclipse.ngclient.ui.tests.utils.SpecMocks;
import com.servoy.eclipse.ngclient.ui.tests.utils.PackageFixtures;

/**
 * SVY-21834 - the shipped tarballs of pnpm mode when the bundle entries that
 * describe them cannot be read: an unreadable version of the public package, an
 * unreadable list of component tarballs and a component tarball that cannot be
 * copied.
 */
class PackageCheckerJobShippedTarballErrorsTest {
	private static final String PUBLIC_VERSION_ENTRY = "/node/projects/servoy-public/package.json";
	private static final String COMPONENT_LIST_ENTRY = "/node/tarballs/component-tarballs.json";

	@TempDir
	File tmp;

	private File projectFolder;
	private File bundle;
	private final FakePackageCheckerEnvironment env = new FakePackageCheckerEnvironment();

	@BeforeEach
	void createProject() throws IOException {
		projectFolder = new File(tmp, "proj");
		bundle = new File(tmp, "bundle");
		ProjectFiles.write(projectFolder, "package.json", "{\"dependencies\":{}}");
		ProjectFiles.write(projectFolder, "tsconfig.json", "{\"compilerOptions\":{\"paths\":{}}}");
		env.pnpmMode = true;
	}

	private PackageCheckResult check() {
		return new PackageCheckerJob("test", projectFolder, null, null, env)
				.prepareTarballsAndCheckPackages(PackageFixtures.info(
						PackageFixtures.pkg("servoydefault", "@servoy/servoydefault", "projects/servoydefault"),
						SpecMocks.reader("servoydefault", "1.0")), env.console());
	}

	@Test
	void anUnreadablePublicVersionIsLoggedAndTheUnversionedTarballNameIsUsed() throws IOException {
		env.putBundleFile(bundle, PUBLIC_VERSION_ENTRY, "{ not json");
		env.putBundleFile(bundle, "/node/tarballs/servoy-public.tgz", "tarball-bytes");

		PackageCheckResult result = check();

		verify(env.log).error(eq("Error reading version for @servoy/public from " + PUBLIC_VERSION_ENTRY),
				any(JSONException.class));
		assertEquals(".tarballs/servoy-public.tgz",
				projectFolder.toPath().relativize(result.copiedPublicTarball.toPath()).toString().replace('\\', '/'));
		assertEquals("tarball-bytes", ProjectFiles.read(projectFolder, ".tarballs/servoy-public.tgz"));
	}

	@Test
	void anUnreadableListOfComponentTarballsIsLoggedAndNoTarballIsInstalled() throws IOException {
		env.putBundleFile(bundle, COMPONENT_LIST_ENTRY, "not json");

		PackageCheckResult result = check();

		verify(env.log).error(startsWith("Error reading the shipped component tarballs list "),
				any(JSONException.class));
		assertTrue(result.packageToInstall.isEmpty(), result.packageToInstall.toString());
	}

	@Test
	void aComponentTarballThatCannotBeCopiedIsReportedAndLogged() throws IOException {
		env.putBundleFile(bundle, COMPONENT_LIST_ENTRY, "[\"servoy-servoydefault-abc123.tgz\"]");
		env.bundleEntries.put("/node/tarballs/servoy-servoydefault-abc123.tgz",
				new URL(null, "test://tarball", new URLStreamHandler() {
					@Override
					protected URLConnection openConnection(URL u) throws IOException {
						throw new IOException("cannot open");
					}
				}));

		PackageCheckResult result = check();

		String message = "Exception while copying shipped tarball servoy-servoydefault-abc123.tgz into .tarballs/: ";
		verify(env.log).error(eq(message), any(IOException.class));
		assertTrue(env.consoleText().contains(message + "cannot open"), env.consoleText());
		assertTrue(result.packageToInstall.isEmpty(), "a tarball that was not copied is not installed");
	}
}
