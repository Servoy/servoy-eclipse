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
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.verify;

import java.io.File;
import java.io.IOException;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob.SpecInfo;
import com.servoy.eclipse.ngclient.ui.tests.utils.FakePackageCheckerEnvironment;
import com.servoy.eclipse.ngclient.ui.tests.utils.GeneratedProject;
import com.servoy.eclipse.ngclient.ui.tests.utils.ProjectFiles;

/**
 * SVY-21834 - PackageCheckerJob.updateAngularJsonAssets with an asset object
 * that is not valid JSON.
 */
class PackageCheckerJobInvalidAssetTest {
	@TempDir
	File projectFolder;

	private final FakePackageCheckerEnvironment env = new FakePackageCheckerEnvironment();

	@Test
	void anAssetObjectThatIsNotValidJsonIsReportedAndLoggedAndTheOthersAreStillAdded() throws IOException {
		GeneratedProject.create(projectFolder, false, "{}");
		SpecInfo info = new SpecInfo();
		info.assetsToAdd.add("{not json}");
		info.assetsToAdd.add("plain.png");

		boolean changed = new PackageCheckerJob("test", projectFolder, null, null, env).updateAngularJsonAssets(info,
				env.console());

		JSONObject angular = new JSONObject(ProjectFiles.read(projectFolder, "angular.json"));
		String assets = angular.getJSONObject("projects").getJSONObject("ngclient2").getJSONObject("architect")
				.getJSONObject("build").getJSONObject("options").getJSONArray("assets").toString();
		assertTrue(changed);
		assertTrue(assets.contains("plain.png"), assets);
		assertFalse(assets.contains("not json"), assets);
		assertTrue(env.consoleText().contains("Can't add asset object to angular.json: {not json}: "),
				env.consoleText());
		verify(env.log).error(startsWith("Can't add asset object to angular.json: {not json}"),
				any(JSONException.class));
		assertEquals(1, env.consoleText().split("Can't add asset object").length - 1);
	}
}
