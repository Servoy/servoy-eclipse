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
package com.servoy.eclipse.debug.tests.utils;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.Path;
import org.eclipse.dltk.core.IModelElement;
import org.eclipse.dltk.javascript.typeinfo.ITypeInfoContext;
import org.eclipse.dltk.javascript.typeinfo.model.Type;
import org.eclipse.dltk.javascript.typeinfo.model.TypeInfoModelFactory;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.SolutionMetaData;

/**
 * An active solution "sol" behind mocked {@link ServoyModelFinder} and {@link ServoyModelManager} models, with a JavaScript
 * file of that solution (its project relative path given to {@link #file(String)}) and a mocked {@link ITypeInfoContext}
 * for it. {@link ServoyLog} is mocked so logged errors can be verified, and the Servoy UI icons are not loaded (they are
 * null without a workbench). Close it after the test; it closes its static mocks first.
 */
public class ScriptContextFixture implements AutoCloseable
{
	public static final String SOLUTION = "sol";

	public final Solution solution = mock(Solution.class);
	public final SolutionMetaData solutionMetaData = mock(SolutionMetaData.class);
	public final FlattenedSolution flattenedSolution = mock(FlattenedSolution.class);
	public final ServoyProject servoyProject = mock(ServoyProject.class);
	public final IProject project = mock(IProject.class);
	public final IServoyModel finderModel = mock(IServoyModel.class);
	public final IDeveloperServoyModel developerModel = mock(IDeveloperServoyModel.class);
	public final MockedStatic<ServoyModelFinder> finder;
	public final MockedStatic<ServoyLog> log;
	/** The UI plugin; its getDefault() is null unless a test stubs it. */
	public final MockedStatic<com.servoy.eclipse.ui.Activator> uiActivator;
	private final MockedStatic<com.servoy.eclipse.core.Activator> coreActivator;
	public final com.servoy.eclipse.core.Activator core = mock(com.servoy.eclipse.core.Activator.class);

	public IFile file;
	public IModelElement modelElement;
	public ITypeInfoContext context;

	public ScriptContextFixture()
	{
		DltkTypeInfoFixture.ensureLoaded();
		doReturn(SOLUTION).when(solution).getName();
		doReturn(SOLUTION).when(solutionMetaData).getName();
		doReturn(solution).when(flattenedSolution).getSolution();
		doReturn(solutionMetaData).when(flattenedSolution).getMainSolutionMetaData();
		doReturn(flattenedSolution).when(servoyProject).getEditingFlattenedSolution();
		doReturn(solution).when(servoyProject).getSolution();
		doReturn(project).when(servoyProject).getProject();
		doReturn(SOLUTION).when(project).getName();
		doReturn(Boolean.TRUE).when(finderModel).isSolutionActive(SOLUTION);
		doReturn(servoyProject).when(finderModel).getServoyProject(SOLUTION);
		doReturn(servoyProject).when(finderModel).getActiveProject();
		doReturn(servoyProject).when(developerModel).getServoyProject(SOLUTION);
		doReturn(servoyProject).when(developerModel).getActiveProject();
		try
		{
			finder = mockStatic(ServoyModelFinder.class);
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(finderModel);
			log = mockStatic(ServoyLog.class);
			uiActivator = mockStatic(com.servoy.eclipse.ui.Activator.class, CALLS_REAL_METHODS);
			uiActivator.when(() -> com.servoy.eclipse.ui.Activator.loadImageDescriptorFromBundle(anyString())).thenReturn(null);
			uiActivator.when(() -> com.servoy.eclipse.ui.Activator.getDefault()).thenReturn(null);
			coreActivator = mockStatic(com.servoy.eclipse.core.Activator.class);
			coreActivator.when(com.servoy.eclipse.core.Activator::getDefault).thenReturn(core);
		}
		catch (RuntimeException | Error e)
		{
			// a half-opened fixture must not leave static mocks registered for the next test of this thread
			closeOpened();
			throw e;
		}
		ServoyModelManager.setModelForTests(developerModel);
		file("globals.js");
	}

	/**
	 * Makes the context point at the file with this project relative path (for instance "forms/f1.js") of the solution project.
	 */
	public ScriptContextFixture file(String projectRelativePath)
	{
		file = mock(IFile.class);
		doReturn(Path.fromPortableString(projectRelativePath)).when(file).getProjectRelativePath();
		doReturn(projectRelativePath.substring(projectRelativePath.lastIndexOf('/') + 1)).when(file).getName();
		doReturn(project).when(file).getProject();
		doReturn(Boolean.TRUE).when(file).exists();
		modelElement = mock(IModelElement.class);
		doReturn(file).when(modelElement).getResource();
		context = mock(ITypeInfoContext.class);
		doReturn(modelElement).when(context).getModelElement();
		// like the TypeCreator behind the real context, every type name resolves to a type (an empty one here)
		doAnswer(invocation -> {
			Type type = TypeInfoModelFactory.eINSTANCE.createType();
			type.setName(invocation.getArgument(0));
			return type;
		}).when(context).getType(anyString());
		return this;
	}

	/** Makes the solution of the context's file not the active one, so no flattened solution is found for it. */
	public void deactivateSolution()
	{
		doReturn(Boolean.FALSE).when(finderModel).isSolutionActive(any());
	}

	@Override
	public void close()
	{
		closeOpened();
	}

	private void closeOpened()
	{
		try
		{
			if (coreActivator != null) coreActivator.close();
			if (uiActivator != null) uiActivator.close();
		}
		finally
		{
			try
			{
				if (log != null) log.close();
			}
			finally
			{
				if (finder != null) finder.close();
				ServoyModelManager.setModelForTests(null);
			}
		}
	}
}
