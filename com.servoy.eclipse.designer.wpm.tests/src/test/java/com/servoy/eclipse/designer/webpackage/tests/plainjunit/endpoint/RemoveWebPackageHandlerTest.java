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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.webpackage.endpoint.RemoveWebPackageHandler;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.SolutionSerializer;

/**
 * {@link RemoveWebPackageHandler}: removing a package deletes its zip from the packages folder of the solution it was installed in, creating
 * the folder first when it is missing. The model and the workspace resources are mocks.
 */
class RemoveWebPackageHandlerTest
{
	private MockedStatic<ServoyModelFinder> finderStatic;
	private IFolder folder;

	@BeforeEach
	void setUp()
	{
		folder = mock(IFolder.class);
		IProject project = mock(IProject.class);
		when(project.getFolder(SolutionSerializer.NG_PACKAGES_DIR_NAME)).thenReturn(folder);
		ServoyProject servoyProject = mock(ServoyProject.class);
		when(servoyProject.getProject()).thenReturn(project);
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(servoyProject);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
	}

	private static JSONObject remove(JSONObject pck)
	{
		return new JSONObject().put("method", "remove").put("package", pck.put("activeSolution", "sol"));
	}

	private IFile file(String name, boolean exists)
	{
		IFile file = mock(IFile.class);
		when(Boolean.valueOf(file.exists())).thenReturn(Boolean.valueOf(exists));
		when(folder.getFile(name)).thenReturn(file);
		return file;
	}

	@Test
	@DisplayName("the zip named after the package is deleted from the existing packages folder")
	void deletesZip() throws Exception
	{
		when(Boolean.valueOf(folder.exists())).thenReturn(Boolean.TRUE);
		IFile zip = file("grid.zip", true);

		Object answer = new RemoveWebPackageHandler().executeMethod(remove(new JSONObject().put("name", "grid")));

		assertAll(() -> assertNull(answer), () -> verify(zip).delete(anyBoolean(), any()), () -> verify(folder, never()).create(anyBoolean(), anyBoolean(), any()));
	}

	@Test
	@DisplayName("the installed resource name wins over the package name, a missing folder is created, a missing file is not deleted")
	void installedResource() throws Exception
	{
		IFile renamed = file("grid-1.2.zip", false);
		IFile byName = file("grid.zip", true);

		new RemoveWebPackageHandler().executeMethod(remove(new JSONObject().put("name", "grid").put("installedResource", "grid-1.2.zip")));

		assertAll(() -> verify(folder).create(anyBoolean(), anyBoolean(), any()), () -> verify(renamed, never()).delete(anyBoolean(), any()),
			() -> verify(byName, never()).delete(anyBoolean(), any()));
	}
}
