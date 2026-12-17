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
package com.servoy.eclipse.jsunit.tests.utils;

import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import org.eclipse.core.resources.IProject;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Solution;

/**
 * An active project "sol" (with an optional module "mod") behind mocked
 * {@link ServoyModelFinder} and {@link ServoyModelManager} models, so
 * {@link com.servoy.eclipse.model.test.TestTarget}s can be built and parsed.
 * Close it after the test.
 */
public class ActiveSolutionFixture implements AutoCloseable {
	public final Solution solution = mock(Solution.class);
	public final Solution module = mock(Solution.class);
	public final ServoyProject activeProject = mock(ServoyProject.class);
	public final FlattenedSolution editingFlattenedSolution = mock(FlattenedSolution.class);
	public final IServoyModel finderModel = mock(IServoyModel.class);
	public final IDeveloperServoyModel developerModel = mock(IDeveloperServoyModel.class);
	private final MockedStatic<ServoyModelFinder> finder;

	public ActiveSolutionFixture() {
		doReturn("sol").when(solution).getName();
		doReturn("mod").when(module).getName();
		doReturn(solution).when(activeProject).getSolution();
		IProject project = mock(IProject.class);
		doReturn("sol").when(project).getName();
		doReturn(project).when(activeProject).getProject();
		doReturn(solution).when(editingFlattenedSolution).getSolution();
		doReturn(new Solution[] { module }).when(editingFlattenedSolution).getModules();
		doReturn(editingFlattenedSolution).when(activeProject).getEditingFlattenedSolution();
		doReturn(activeProject).when(finderModel).getActiveProject();
		doReturn(activeProject).when(developerModel).getActiveProject();
		finder = mockStatic(ServoyModelFinder.class);
		finder.when(ServoyModelFinder::getServoyModel).thenReturn(finderModel);
		ServoyModelManager.setModelForTests(developerModel);
	}

	@Override
	public void close() {
		ServoyModelManager.setModelForTests(null);
		finder.close();
	}
}
