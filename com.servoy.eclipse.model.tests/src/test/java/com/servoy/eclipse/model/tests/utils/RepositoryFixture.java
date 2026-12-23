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

package com.servoy.eclipse.model.tests.utils;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.builder.ErrorKeeper;
import com.servoy.eclipse.model.repository.EclipseRepository;
import com.servoy.eclipse.model.repository.SolutionDeserializer;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.j2db.persistence.ChangeHandler;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.SolutionMetaData;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * A real {@link EclipseRepository} (mocked server manager, workspace and preferences) for plain unit tests that serialize and deserialize
 * whole solutions: create a solution, write it with {@link SolutionSerializer} into memory or a temp directory, and read it back with
 * {@link SolutionDeserializer}. Use in try-with-resources: it holds static mocks that are thread-local and must be closed.
 */
public final class RepositoryFixture implements AutoCloseable
{
	private final WorkspaceMarkers workspace = new WorkspaceMarkers();
	private final SeverityPreferences preferences = new SeverityPreferences();
	private final EclipseRepository repository;
	private final List<String> readErrors = new ArrayList<>();
	private final ErrorKeeper<File, String> errorKeeper = new ErrorKeeper<File, String>()
	{
		@Override
		public void addError(File badObject, String error)
		{
			readErrors.add(badObject.getName() + ": " + error);
		}

		@Override
		public void removeError(File badObject)
		{
			readErrors.removeIf(e -> e.startsWith(badObject.getName() + ": "));
		}
	};

	public RepositoryFixture()
	{
		ModelTestAccess.installMockServoyModel();
		IApplicationServerSingleton applicationServer = ModelTestAccess.installMockApplicationServer();
		repository = new EclipseRepository(mock(IServerManagerInternal.class), new Properties());
		// updateNode writes through the developer repository of the application server
		when(applicationServer.getDeveloperRepository()).thenReturn(repository);
	}

	/** Makes the script parser the ES6 one for the rest of this fixture, so let, const and destructuring declarations are read. */
	public RepositoryFixture useEs6Parser()
	{
		preferences.useEs6Parser();
		return this;
	}

	public EclipseRepository repository()
	{
		return repository;
	}

	/** The problems the deserializer reported while reading (file name: message), e.g. JS parse errors. */
	public List<String> readErrors()
	{
		return readErrors;
	}

	public WorkspaceMarkers workspace()
	{
		return workspace;
	}

	/** The instance preferences of this fixture, to set builder severities (ServoyBuilder.getSeverity). */
	public SeverityPreferences preferences()
	{
		return preferences;
	}

	/** A new, empty solution with a change handler (needed by the create-new methods). */
	public Solution newSolution(String name) throws RepositoryException
	{
		Solution solution = (Solution)repository.createNewRootObject(name, IRepository.SOLUTIONS);
		solution.setChangeHandler(new ChangeHandler(repository));
		return solution;
	}

	/** Writes the whole solution (all persists, recursive) into memory; keys are paths like <solution>/forms/<form>.frm. */
	public MemoryFileAccess write(Solution solution) throws RepositoryException
	{
		MemoryFileAccess files = new MemoryFileAccess();
		SolutionSerializer.writePersist(solution, files, repository, true, false, true);
		return files;
	}

	/** Copies the in-memory files below the given directory, so the solution folder is dir/<solution name>. */
	public static void copyTo(MemoryFileAccess files, Path dir) throws IOException
	{
		for (Map.Entry<String, String> entry : files.contents().entrySet())
		{
			Path target = dir.resolve(entry.getKey());
			Files.createDirectories(target.getParent());
			Files.writeString(target, entry.getValue());
		}
	}

	/** Writes the solution to the directory and reads it back with a new deserializer: a full round trip. */
	public Solution roundTrip(Solution solution, Path dir) throws IOException, RepositoryException
	{
		copyTo(write(solution), dir);
		return read(solution.getName(), (SolutionMetaData)solution.getRootObjectMetaData(), dir);
	}

	/** Reads the solution folder dir/<name> as the workspace would. */
	public Solution read(String name, SolutionMetaData metaData, Path dir) throws RepositoryException
	{
		return new SolutionDeserializer(repository, errorKeeper).readSolution(dir.resolve(name).toFile(), metaData, null, false);
	}

	@Override
	public void close()
	{
		ModelTestAccess.reset();
		preferences.close();
		workspace.close();
	}
}
