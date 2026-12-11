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
package com.servoy.eclipse.core.nature;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Toggling a project nature: adding it adds the natures it needs, removing it removes it together with those natures and
 * keeps the others.
 */
class ToggleNatureHandlerTest
{
	private static final String SOLUTION = "com.servoy.eclipse.core.ServoyProject";
	private static final String JAVASCRIPT = "org.eclipse.dltk.javascript.core.nature";
	private static final String GIT = "org.eclipse.egit.core.GitNature";

	private static String[] toggle(ToggleNatureHandler handler, String... natures) throws CoreException
	{
		IProject project = mock(IProject.class);
		IProjectDescription description = mock(IProjectDescription.class);
		when(project.getDescription()).thenReturn(description);
		when(description.getNatureIds()).thenReturn(natures);

		handler.toggleNature(project);

		ArgumentCaptor<String[]> newNatures = ArgumentCaptor.forClass(String[].class);
		verify(description).setNatureIds(newNatures.capture());
		verify(project).setDescription(description, null);
		return newNatures.getValue();
	}

	@Test
	void addingANatureAlsoAddsTheNaturesItNeeds() throws CoreException
	{
		ToggleNatureHandler handler = new ToggleNatureHandler(SOLUTION, new String[] { JAVASCRIPT });

		assertArrayEquals(new String[] { GIT, SOLUTION, JAVASCRIPT }, toggle(handler, GIT));
	}

	@Test
	void removingANatureAlsoRemovesTheNaturesItNeededAndKeepsTheOthers() throws CoreException
	{
		ToggleNatureHandler handler = new ToggleNatureHandler(SOLUTION, new String[] { JAVASCRIPT });

		assertArrayEquals(new String[] { GIT }, toggle(handler, SOLUTION, GIT, JAVASCRIPT));
	}

	@Test
	void aNatureWithoutOtherNaturesIsJustAddedOrRemoved() throws CoreException
	{
		ToggleNatureHandler handler = new ToggleNatureHandler(SOLUTION, null);

		assertArrayEquals(new String[] { JAVASCRIPT, SOLUTION }, toggle(handler, JAVASCRIPT));
		assertArrayEquals(new String[] { JAVASCRIPT }, toggle(handler, JAVASCRIPT, SOLUTION));
	}

	@Test
	void theServoyNatureHandlersToggleTheirOwnNatures() throws CoreException
	{
		assertArrayEquals(new String[] { "com.servoy.eclipse.core.ServoyProject", "org.eclipse.dltk.javascript.core.nature" },
			toggle(new ToggleServoySolutionNatureHandler()));
		assertArrayEquals(new String[] { com.servoy.eclipse.model.nature.ServoyResourcesProject.NATURE_ID }, toggle(new ToggleServoyResourcesNatureHandler()));
		assertArrayEquals(new String[] { com.servoy.eclipse.model.nature.ServoyNGPackageProject.NATURE_ID },
			toggle(new ToggleServoyNGPackageNatureHandler()));
	}

	@Test
	void aProjectWhoseDescriptionCannotBeReadIsLeftAlone() throws CoreException
	{
		IProject project = mock(IProject.class);
		when(project.getDescription()).thenThrow(new CoreException(new Status(IStatus.ERROR, "test", "closed")));

		new ToggleNatureHandler(SOLUTION, null).toggleNature(project);

		verify(project, never()).setDescription(any(IProjectDescription.class), isNull());
	}
}
