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
package com.servoy.eclipse.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.runtime.IProgressMonitor;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.servoy.eclipse.core.tests.utils.CoreTestSolution;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.j2db.persistence.Solution;

/**
 * The updating nature of a solution project: whether a project needs the update of its file layout, and that configuring
 * the nature always removes it again. The update itself works on the files of a workspace and is not tested here.
 */
class ServoyUpdatingProjectTest
{
	private static final String OTHER = "org.eclipse.dltk.javascript.core.nature";

	private static IProject solutionProject(Integer fileVersion) throws Exception
	{
		IProject project = mock(IProject.class);
		when(Boolean.valueOf(project.hasNature(ServoyProject.NATURE_ID))).thenReturn(Boolean.TRUE);
		ServoyProject servoyProject = mock(ServoyProject.class);
		when(project.getNature(ServoyProject.NATURE_ID)).thenReturn(servoyProject);
		if (fileVersion != null)
		{
			Solution solution = CoreTestSolution.newSolution("crm");
			solution.getSolutionMetaData().setFileVersion(fileVersion.intValue());
			when(servoyProject.getSolution()).thenReturn(solution);
		}
		IProjectDescription description = mock(IProjectDescription.class);
		when(description.getNatureIds()).thenReturn(new String[] { ServoyProject.NATURE_ID, ServoyUpdatingProject.NATURE_ID, OTHER });
		when(project.getDescription()).thenReturn(description);
		return project;
	}

	@Test
	void onlyASolutionInTheFileLayoutBefore38NeedsTheUpdate() throws Exception
	{
		assertTrue(ServoyUpdatingProject.needUpdate(solutionProject(Integer.valueOf(SolutionSerializer.VERSION_38 - 1))));
		assertFalse(ServoyUpdatingProject.needUpdate(solutionProject(Integer.valueOf(SolutionSerializer.VERSION_38))));
		assertFalse(ServoyUpdatingProject.needUpdate(solutionProject(null)), "a project whose solution is not loaded");
		IProject notASolution = mock(IProject.class);
		assertFalse(ServoyUpdatingProject.needUpdate(notASolution));
	}

	@Test
	void configuringACurrentSolutionOnlyRemovesTheUpdatingNature() throws Exception
	{
		IProject project = solutionProject(Integer.valueOf(SolutionSerializer.VERSION_38));
		ServoyUpdatingProject nature = new ServoyUpdatingProject();
		nature.setProject(project);

		nature.configure();

		assertSame(project, nature.getProject());
		IProjectDescription description = project.getDescription();
		ArgumentCaptor<String[]> natures = ArgumentCaptor.forClass(String[].class);
		verify(description).setNatureIds(natures.capture());
		assertArrayEquals(new String[] { ServoyProject.NATURE_ID, OTHER }, natures.getValue());
		verify(project).setDescription(description, null);
		verify(project, never()).refreshLocal(anyInt(), org.mockito.ArgumentMatchers.<IProgressMonitor> any());
	}

	@Test
	void theUpdatingNatureIsAlsoRemovedWhenTheSolutionIsNotLoaded() throws Exception
	{
		IProject project = solutionProject(null);
		ServoyUpdatingProject nature = new ServoyUpdatingProject();
		nature.setProject(project);

		nature.configure();

		verify(project).setDescription(project.getDescription(), null);
	}
}
