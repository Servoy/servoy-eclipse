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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.util.Set;

import org.eclipse.core.runtime.ILog;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob;
import com.servoy.eclipse.ngclient.ui.tests.utils.FakePackageCheckerEnvironment;
import com.servoy.eclipse.ngclient.ui.tests.utils.ProjectFiles;

/**
 * SVY-21834 - PackageCheckerJob.applyRootOverrides (the root package.json
 * dependency versions as npm overrides of the solution) and the unreadable
 * package.json paths of dedupAgainstRootNodeModules.
 */
class PackageCheckerJobRootOverridesTest {
	private static final String OVERRIDES_MESSAGE = "- npm mode: added the root package.json dependency versions as overrides to the solution package.json";

	@TempDir
	File tmp;

	private File projectFolder;
	private final FakePackageCheckerEnvironment env = new FakePackageCheckerEnvironment();

	@BeforeEach
	void createProject() {
		projectFolder = new File(tmp, "proj");
		assertTrue(projectFolder.mkdirs());
	}

	private JSONObject overrides() throws IOException {
		return new JSONObject(ProjectFiles.read(projectFolder, "package.json")).getJSONObject("overrides");
	}

	@Test
	void withoutARootPackageJsonNothingIsChanged() throws IOException {
		ProjectFiles.write(projectFolder, "package.json", "{\"name\":\"sol\"}");

		PackageCheckerJob.applyRootOverrides(projectFolder, env.console());

		assertEquals("{\"name\":\"sol\"}", ProjectFiles.read(projectFolder, "package.json"));
		assertEquals("", env.consoleText());
	}

	@Test
	void withoutASolutionPackageJsonNothingIsCreated() throws IOException {
		ProjectFiles.write(tmp, "package.json", "{\"dependencies\":{\"a\":\"1.0.0\"}}");

		PackageCheckerJob.applyRootOverrides(projectFolder, env.console());

		assertFalse(new File(projectFolder, "package.json").exists());
	}

	@Test
	void aRootWithoutDependenciesLeavesTheSolutionPackageJsonAlone() throws IOException {
		ProjectFiles.write(tmp, "package.json", "{\"name\":\"root\"}");
		ProjectFiles.write(projectFolder, "package.json", "{\"name\":\"sol\"}");

		PackageCheckerJob.applyRootOverrides(projectFolder, env.console());

		assertEquals("{\"name\":\"sol\"}", ProjectFiles.read(projectFolder, "package.json"));
		assertEquals("", env.consoleText());
	}

	@Test
	void onlyPlainVersionsOfDependenciesTheSolutionDoesNotDeclareBecomeOverrides() throws IOException {
		ProjectFiles.write(tmp, "package.json", "{\"dependencies\":{\"a\":\"1.0.0\",\"b\":\"file:../b\",\"c\":\"\","
				+ "\"d\":\"2.0.0\",\"e\":\"3.0.0\"}}");
		ProjectFiles.write(projectFolder, "package.json",
				"{\"dependencies\":{\"d\":\"9.9.9\"},\"overrides\":{\"e\":\"3.0.0\",\"f\":\"4.0.0\"}}");

		PackageCheckerJob.applyRootOverrides(projectFolder, env.console());

		JSONObject overrides = overrides();
		assertEquals(Set.of("a", "e", "f"), overrides.keySet(), "file: / empty / own dependencies are not overridden");
		assertEquals("1.0.0", overrides.getString("a"));
		assertEquals("9.9.9", new JSONObject(ProjectFiles.read(projectFolder, "package.json"))
				.getJSONObject("dependencies").getString("d"));
		assertTrue(env.consoleText().contains(OVERRIDES_MESSAGE), env.consoleText());
	}

	@Test
	void overridesThatAlreadyMatchTheRootAreNotWrittenAgain() throws IOException {
		ProjectFiles.write(tmp, "package.json", "{\"dependencies\":{\"a\":\"1.0.0\"}}");
		ProjectFiles.write(projectFolder, "package.json", "{\"name\":\"sol\"}");
		PackageCheckerJob.applyRootOverrides(projectFolder, env.console());
		String afterFirst = ProjectFiles.read(projectFolder, "package.json");

		PackageCheckerJob.applyRootOverrides(projectFolder, env.console());

		assertEquals(afterFirst, ProjectFiles.read(projectFolder, "package.json"));
		assertEquals(OVERRIDES_MESSAGE + "\n", env.consoleText(), "only the first call reported a change");
	}

	@Test
	void aChangedRootVersionReplacesTheOldOverride() throws IOException {
		ProjectFiles.write(tmp, "package.json", "{\"dependencies\":{\"a\":\"2.0.0\"}}");
		ProjectFiles.write(projectFolder, "package.json", "{\"overrides\":{\"a\":\"1.0.0\"}}");

		PackageCheckerJob.applyRootOverrides(projectFolder, env.console());

		assertEquals("2.0.0", overrides().getString("a"));
	}

	@Test
	void anUnreadableRootPackageJsonIsReportedAndLoggedWithoutChangingTheSolution() throws IOException {
		ProjectFiles.write(tmp, "package.json", "{ not json");
		ProjectFiles.write(projectFolder, "package.json", "{\"name\":\"sol\"}");
		ILog log = mock(ILog.class);
		Activator activator = mock(Activator.class);
		when(activator.getLog()).thenReturn(log);
		try (MockedStatic<Activator> activatorStatic = mockStatic(Activator.class)) {
			activatorStatic.when(Activator::getInstance).thenReturn(activator);

			PackageCheckerJob.applyRootOverrides(projectFolder, env.console());

			verify(log).error(eq("Exception while adding the root overrides to the solution package.json: "),
					any(JSONException.class));
		}

		assertEquals("{\"name\":\"sol\"}", ProjectFiles.read(projectFolder, "package.json"));
		assertTrue(
				env.consoleText().contains("Exception while adding the root overrides to the solution package.json: "),
				env.consoleText());
	}

	// ---- dedupAgainstRootNodeModules with package.json files that cannot be used

	private void installedVersions(String projectPackageJson, String rootPackageJson) throws IOException {
		ProjectFiles.write(projectFolder, "node_modules/a/index.js", "x");
		if (projectPackageJson != null)
			ProjectFiles.write(projectFolder, "node_modules/a/package.json", projectPackageJson);
		ProjectFiles.write(tmp, "node_modules/a/index.js", "x");
		if (rootPackageJson != null)
			ProjectFiles.write(tmp, "node_modules/a/package.json", rootPackageJson);
	}

	private boolean solutionCopyExists() {
		return new File(projectFolder, "node_modules/a").exists();
	}

	@Test
	void aRootPackageJsonWithoutDependenciesDoesNotMakeEveryPackageADirectDependency() throws IOException {
		installedVersions("{\"version\":\"1.0.0\"}", "{\"version\":\"2.0.0\"}");
		ProjectFiles.write(tmp, "package.json", "{\"name\":\"root\"}");

		PackageCheckerJob.dedupAgainstRootNodeModules(projectFolder, env.console());

		assertTrue(solutionCopyExists());
	}

	@Test
	void anUnreadableRootPackageJsonMeansNoDirectDependencies() throws IOException {
		installedVersions("{\"version\":\"1.0.0\"}", "{\"version\":\"2.0.0\"}");
		ProjectFiles.write(tmp, "package.json", "{ not json");

		PackageCheckerJob.dedupAgainstRootNodeModules(projectFolder, env.console());

		assertTrue(solutionCopyExists());
	}

	@Test
	void aSolutionPackageWithAnUnreadableVersionIsKept() throws IOException {
		installedVersions("{ not json", "{\"version\":\"1.0.0\"}");

		PackageCheckerJob.dedupAgainstRootNodeModules(projectFolder, env.console());

		assertTrue(solutionCopyExists());
	}

	@Test
	void aRootPackageWithoutPackageJsonIsNeverTheSameVersion() throws IOException {
		installedVersions("{\"version\":\"1.0.0\"}", null);

		PackageCheckerJob.dedupAgainstRootNodeModules(projectFolder, env.console());

		assertTrue(solutionCopyExists());
	}

	@Test
	void aRootPackageJsonWithoutAVersionIsNeverTheSameVersion() throws IOException {
		installedVersions("{\"name\":\"a\"}", "{\"name\":\"a\"}");

		PackageCheckerJob.dedupAgainstRootNodeModules(projectFolder, env.console());

		assertTrue(solutionCopyExists());
	}
}
