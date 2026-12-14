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

package com.servoy.eclipse.model.mobile.exporter;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.rmi.RemoteException;
import java.util.Properties;

import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.model.MobileModelTestAccess;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.repository.EclipseRepository;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.ChangeHandler;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * The real solution of the mobile exporter tests: a new solution in a real {@link EclipseRepository}, with the model and the application
 * server installed as mocks. A small version of the repository fixture of com.servoy.eclipse.model.tests (copied on purpose, so this fragment does
 * not depend on that other test fragment), without the markers and the preferences, which these tests do not use. Close it in
 * {@code @AfterEach}: the model and the application server are static and shared by all tests in the JVM.
 */
final class MobileTestSolutions implements AutoCloseable
{
	private final IServoyModel model;
	private final EclipseRepository repository;
	private final MockedStatic<ResourcesPlugin> resourcesPlugin;

	MobileTestSolutions() throws CoreException
	{
		// the constructor of EclipseRepository asks for the workspace and its root, which do not exist without an OSGi runtime
		IWorkspace workspace = mock(IWorkspace.class);
		IWorkspaceRoot root = mock(IWorkspaceRoot.class);
		when(workspace.getRoot()).thenReturn(root);
		when(root.members()).thenReturn(new IResource[0]);
		resourcesPlugin = Mockito.mockStatic(ResourcesPlugin.class);
		resourcesPlugin.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);
		try
		{
			model = MobileModelTestAccess.installMockServoyModel();
			IApplicationServerSingleton applicationServer = MobileModelTestAccess.installMockApplicationServer();
			repository = new EclipseRepository(mock(IServerManagerInternal.class), new Properties());
			// updateNode writes through the developer repository of the application server
			when(applicationServer.getDeveloperRepository()).thenReturn(repository);
		}
		catch (RuntimeException e)
		{
			// a failing constructor is never closed by the test: do not leave the static mocks behind for the next test
			close();
			throw e;
		}
	}

	/** The mock that is the model of this fixture, for stubbing. */
	IServoyModel model()
	{
		return model;
	}

	/** A new, empty solution with a change handler (needed by the create-new methods). */
	Solution newSolution(String name) throws RepositoryException
	{
		Solution solution = (Solution)repository.createNewRootObject(name, IRepository.SOLUTIONS);
		solution.setChangeHandler(new ChangeHandler(repository));
		return solution;
	}

	/** A real {@link FlattenedSolution} that holds the solution (no modules). */
	static FlattenedSolution flattened(Solution solution) throws RemoteException
	{
		return new HoldingFlattenedSolution(solution);
	}

	@Override
	public void close()
	{
		MobileModelTestAccess.reset();
		resourcesPlugin.close();
	}

	/** {@code setSolutionAndModules} is protected in servoy_shared, so a subclass fills it without an active solution handler. */
	private static final class HoldingFlattenedSolution extends FlattenedSolution
	{
		HoldingFlattenedSolution(Solution solution) throws RemoteException
		{
			super();
			setSolutionAndModules(solution.getName(), new Solution[] { solution });
		}
	}
}
