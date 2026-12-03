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

package com.servoy.eclipse.designer.webpackage.tests.plainjunit.endpoint;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.webpackage.endpoint.InstallWebPackageHandler;
import com.servoy.eclipse.designer.webpackage.tests.plainjunit.utils.PackageIndexServer;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.j2db.FlattenedSolution;

/**
 * {@link InstallWebPackageHandler}: installing a web package downloads the zip of the chosen release (served from localhost) and puts it in the
 * ng packages folder of the solution, as &lt;name&gt;.zip, replacing the zip it was installed as before. The model and the workspace folder are
 * mocks.
 */
class InstallWebPackageHandlerTest
{
	private PackageIndexServer server;
	private MockedStatic<ServoyModelFinder> finderStatic;
	private IFolder folder;
	private final Map<String, IFile> files = new HashMap<>();
	private final Map<String, byte[]> created = new HashMap<>();

	@BeforeEach
	void setUp() throws Exception
	{
		server = new PackageIndexServer();
		folder = mock(IFolder.class);
		when(Boolean.valueOf(folder.exists())).thenReturn(Boolean.TRUE);
		when(folder.getFile(org.mockito.ArgumentMatchers.anyString())).thenAnswer(invocation -> files.computeIfAbsent(invocation.getArgument(0), this::file));
		IProject project = mock(IProject.class);
		when(project.getFolder(SolutionSerializer.NG_PACKAGES_DIR_NAME)).thenReturn(folder);
		ServoyProject servoyProject = mock(ServoyProject.class);
		when(servoyProject.getProject()).thenReturn(project);
		FlattenedSolution flattened = mock(FlattenedSolution.class);
		when(flattened.getName()).thenReturn("main");
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("main")).thenReturn(servoyProject);
		when(model.getServoyProject("module")).thenReturn(servoyProject);
		when(model.getFlattenedSolution()).thenReturn(flattened);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
		server.close();
	}

	private IFile file(String name)
	{
		IFile file = mock(IFile.class);
		try
		{
			doAnswer(invocation -> {
				try (InputStream in = invocation.getArgument(0))
				{
					created.put(name, in.readAllBytes());
				}
				return null;
			}).when(file).create(any(InputStream.class), anyInt(), any());
		}
		catch (Exception e)
		{
			throw new IllegalStateException(e);
		}
		return file;
	}

	private JSONObject release(String version) throws Exception
	{
		String path = "/grid-" + version + ".zip";
		server.serve(path, PackageIndexServer.zip("META-INF/MANIFEST.MF", "Bundle-Version: " + version));
		return new JSONObject().put("version", version).put("url", server.url(path));
	}

	private JSONObject grid(String selected) throws Exception
	{
		JSONArray releases = new JSONArray().put(release("2.0.0")).put(release("1.0.0"));
		JSONObject pck = new JSONObject().put("name", "grid").put("packageType", "Web-Component").put("releases", releases);
		if (selected != null) pck.put("selected", selected);
		return pck;
	}

	@Test
	@DisplayName("the chosen release is downloaded and stored as <name>.zip in the ng packages folder of the active solution")
	void installsChosenRelease() throws Exception
	{
		Object answer = new InstallWebPackageHandler().executeMethod(new JSONObject().put("method", "install").put("package", grid("1.0.0")));

		assertAll(() -> assertNull(answer), () -> assertEquals(List.of("/grid-1.0.0.zip"), server.requested()),
			() -> assertArrayEquals(PackageIndexServer.zip("META-INF/MANIFEST.MF", "Bundle-Version: 1.0.0"), created.get("grid.zip")));
	}

	@Test
	@DisplayName("without a chosen version the newest release is installed, in the solution the package belongs to, replacing the old zip")
	void newestReplacesOld() throws Exception
	{
		IFile old = file("grid-0.5.zip");
		when(Boolean.valueOf(old.exists())).thenReturn(Boolean.TRUE);
		files.put("grid-0.5.zip", old);
		IFile previous = file("grid.zip");
		when(Boolean.valueOf(previous.exists())).thenReturn(Boolean.TRUE);
		files.put("grid.zip", previous);
		JSONObject pck = grid(null).put("installedResource", "grid-0.5.zip").put("activeSolution", "module");

		InstallWebPackageHandler.importPackage(pck, null);

		assertAll(() -> assertEquals(List.of("/grid-2.0.0.zip"), server.requested()), () -> verify(old).delete(anyBoolean(), any()),
			() -> verify(previous).delete(anyBoolean(), any()),
			() -> assertArrayEquals(PackageIndexServer.zip("META-INF/MANIFEST.MF", "Bundle-Version: 2.0.0"), created.get("grid.zip")));
	}
}
