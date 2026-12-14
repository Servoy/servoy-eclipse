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
package com.servoy.eclipse.core.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.model.nature.ServoyProject;

/**
 * The job of a solution import that activates the imported solution: it activates the project, then schedules the next job of the import,
 * or, when there is none, deletes the temporary project and tells the waiting import that it is done. The test runs the body of the job
 * directly (it is protected, and the test is in the package of the job), without scheduling it.
 */
class WorkspaceImporterActivateSolutionJobTest
{
	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
	private final IProject imported = mock(IProject.class);
	private final ServoyProject servoyProject = mock(ServoyProject.class);

	@BeforeEach
	void setUp()
	{
		ServoyModelManager.setModelForTests(model);
		when(imported.getName()).thenReturn("crm");
		when(model.getServoyProject("crm")).thenReturn(servoyProject);
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
	}

	@Test
	void theSolutionIsActivatedAndTheNextJobIsScheduled() throws Exception
	{
		Job next = mock(Job.class);
		boolean[] finished = { true };
		IProject temporary = mock(IProject.class);

		IStatus status = new WorkspaceImporterActivateSolutionJob("Activating", imported, next, new Exception[1], finished, temporary)
			.run(mock(IProgressMonitor.class));

		assertSame(Status.OK_STATUS, status);
		verify(model).setActiveProject(servoyProject, false);
		verify(next).schedule();
		assertFalse(finished[0], "the import goes on with the next job");
		verify(temporary, never()).delete(anyBoolean(), anyBoolean(), any());
	}

	@Test
	void withoutANextJobTheTemporaryProjectIsDeletedAndTheImportIsDone() throws Exception
	{
		boolean[] finished = { false };
		IProject temporary = mock(IProject.class);
		boolean[] ranAfterActivation = { false };

		IStatus status = new WorkspaceImporterActivateSolutionJob("Activating", imported, null, new Exception[1], finished, temporary)
		{
			@Override
			protected void runCodeAfterActivation()
			{
				ranAfterActivation[0] = true;
			}
		}.run(mock(IProgressMonitor.class));

		assertSame(Status.OK_STATUS, status);
		assertTrue(ranAfterActivation[0]);
		verify(temporary).delete(true, true, null);
		assertTrue(finished[0]);
	}

	@Test
	void aFailingActivationIsKeptForTheImportAndEndsIt() throws Exception
	{
		IllegalStateException failure = new IllegalStateException("cannot activate");
		doThrow(failure).when(model).setActiveProject(servoyProject, false);
		Exception[] exception = new Exception[1];
		boolean[] finished = { false };
		Job next = mock(Job.class);

		IStatus status = new WorkspaceImporterActivateSolutionJob("Activating", imported, next, exception, finished, null)
			.run(mock(IProgressMonitor.class));

		assertEquals(IStatus.ERROR, status.getSeverity());
		assertEquals("cannot activate", status.getMessage());
		assertSame(failure, exception[0]);
		assertTrue(finished[0]);
		verify(next, never()).schedule();
	}

	@Test
	void aTemporaryProjectThatCannotBeDeletedGivesItsStatus() throws Exception
	{
		IProject temporary = mock(IProject.class);
		CoreException locked = new CoreException(Status.error("locked"));
		doThrow(locked).when(temporary).delete(true, true, null);

		IStatus status = new WorkspaceImporterActivateSolutionJob("Activating", imported, null, null, null, temporary)
			.run(mock(IProgressMonitor.class));

		assertSame(locked.getStatus(), status);
	}

	@Test
	void aJobNeedsTheProjectToActivate()
	{
		assertThrows(RuntimeException.class, () -> new WorkspaceImporterActivateSolutionJob("Activating", null, null, null, null, null));
	}
}
