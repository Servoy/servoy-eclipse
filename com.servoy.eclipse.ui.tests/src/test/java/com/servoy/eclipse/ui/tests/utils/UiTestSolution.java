/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2027 Servoy BV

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

package com.servoy.eclipse.ui.tests.utils;

import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.rmi.RemoteException;
import java.util.Properties;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.builder.ServoyBuilder;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.EclipseRepository;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.ChangeHandler;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.IValidateName;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.UUID;

/**
 * A real Servoy solution in a real {@link EclipseRepository} (in memory: the workspace it would read is a mock) for the unit tests of com.servoy.eclipse.ui, made the active project of the mocked model of a
 * {@link UiTestFixture}: persists are created through the public create-new methods of {@link Solution} (their constructors are not
 * public), and the model answers for it the way the developer model does.
 * <ul>
 * <li>{@link ServoyProject}: a mock whose solution, editing solution and editing persists are the real ones, and whose flattened solutions
 * are a real {@link FlattenedSolution} over the solution</li>
 * <li>the model of the fixture: active project, {@code getServoyProject(name)}, flattened solution and modules answer for this solution;
 * {@link ServoyModelFinder#getServoyModel()} (used by ModelUtils) returns the same model</li>
 * <li>{@link ServoyBuilder#getSeverity}: every problem gets its default severity (the preferences it reads need OSGi)</li>
 * <li>{@link ApplicationServerRegistry}: a mocked application server with a mocked server manager ({@link #serverManager()}); without it
 * {@code ApplicationServerRegistry.get()} waits forever</li>
 * </ul>
 * Close it before the fixture.
 */
public final class UiTestSolution implements AutoCloseable
{
	private final Solution solution;
	private final FlattenedSolution flattenedSolution;
	private final ServoyProject project;
	private final IServerManagerInternal serverManager = mock(IServerManagerInternal.class);
	/** accepts every name; the model's name validator and the one to pass to the create-new methods */
	private final IValidateName nameValidator = mock(IValidateName.class);
	private final IApplicationServerSingleton applicationServer = mock(IApplicationServerSingleton.class);
	private final MockedStatic<ServoyModelFinder> modelFinder;
	private final MockedStatic<ResourcesPlugin> resourcesPlugin;
	private final EclipseRepository repository;
	private final MockedStatic<ServoyBuilder> builder;

	public UiTestSolution(UiTestFixture ui, String name) throws RepositoryException, RemoteException
	{
		// the constructor of EclipseRepository asks for the workspace, which does not exist without OSGi; the ui code casts the repository of
		// a solution to EclipseRepository, so an in-memory AbstractRepository is not enough
		IWorkspace workspace = mock(IWorkspace.class);
		IWorkspaceRoot root = mock(IWorkspaceRoot.class);
		doReturn(root).when(workspace).getRoot();
		try
		{
			doReturn(new IResource[0]).when(root).members();
		}
		catch (CoreException e)
		{
			throw new IllegalStateException(e);
		}
		resourcesPlugin = mockStatic(ResourcesPlugin.class);
		resourcesPlugin.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);
		// ModelUtils, the builder and the repository itself reach the model through ServoyModelFinder
		IDeveloperServoyModel model = ui.model();
		modelFinder = mockStatic(ServoyModelFinder.class);
		modelFinder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		repository = new EclipseRepository(serverManager, new Properties());
		solution = (Solution)repository.createNewRootObject(name, IRepository.SOLUTIONS, UUID.randomUUID());
		solution.setChangeHandler(new ChangeHandler(repository));
		flattenedSolution = new FlattenedSolution()
		{
			{
				setSolutionAndModules(solution.getName(), new Solution[] { solution });
			}
		};

		project = mock(ServoyProject.class);
		IProject eclipseProject = mock(IProject.class);
		doReturn(name).when(eclipseProject).getName();
		doReturn(eclipseProject).when(project).getProject();
		doReturn(solution).when(project).getSolution();
		doReturn(solution).when(project).getEditingSolution();
		doReturn(solution.getSolutionMetaData()).when(project).getSolutionMetaData();
		doReturn(flattenedSolution).when(project).getEditingFlattenedSolution();
		doReturn(flattenedSolution).when(project).getEditingFlattenedSolution(org.mockito.ArgumentMatchers.anyBoolean());
		doReturn(flattenedSolution).when(project).getFlattenedSolution();
		org.mockito.Mockito.doAnswer(invocation -> solution.getChild((UUID)invocation.getArgument(0))).when(project)
			.getEditingPersist(org.mockito.ArgumentMatchers.any(UUID.class));

		doReturn(project).when(model).getActiveProject();
		doReturn(project).when(model).getServoyProject(name);
		doReturn(new ServoyProject[] { project }).when(model).getModulesOfActiveProject();
		doReturn(flattenedSolution).when(model).getFlattenedSolution();
		doReturn(flattenedSolution).when(model).getEditingFlattenedSolution(org.mockito.ArgumentMatchers.any());
		doReturn(nameValidator).when(model).getNameValidator();


		// the builder reads the problem severities from the Eclipse preferences, which need the OSGi preferences service: every check gets
		// its default severity, as in a workspace without overrides
		builder = mockStatic(ServoyBuilder.class, org.mockito.Mockito.CALLS_REAL_METHODS);
		builder.when(() -> ServoyBuilder.getSeverity(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
			org.mockito.ArgumentMatchers.any(IPersist.class))).thenAnswer(invocation -> invocation.getArgument(1));
		builder.when(() -> ServoyBuilder.getSeverity(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
			org.mockito.ArgumentMatchers.any(IProject.class))).thenAnswer(invocation -> invocation.getArgument(1));

		doReturn(serverManager).when(applicationServer).getServerManager();
		doReturn(repository).when(applicationServer).getDeveloperRepository();
		ApplicationServerRegistry.destroy();
		ApplicationServerRegistry.setApplicationServerSingleton(applicationServer);
	}

	public EclipseRepository repository()
	{
		return repository;
	}

	public Solution solution()
	{
		return solution;
	}

	public FlattenedSolution flattenedSolution()
	{
		return flattenedSolution;
	}

	public ServoyProject project()
	{
		return project;
	}

	public IValidateName nameValidator()
	{
		return nameValidator;
	}

	public IServerManagerInternal serverManager()
	{
		return serverManager;
	}

	public IApplicationServerSingleton applicationServer()
	{
		return applicationServer;
	}

	@Override
	public void close()
	{
		builder.close();
		modelFinder.close();
		resourcesPlugin.close();
		ApplicationServerRegistry.destroy();
	}
}
