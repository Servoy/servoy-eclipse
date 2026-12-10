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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.nature.ServoyResourcesProject;
import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IRootObject;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.IValidateName;

/**
 * The model that ServoyModelManager hands out while the flattened solution of the real model is still loading: it answers
 * as if no solution is active yet for the calls that would expose a half loaded solution, defers the build until the model
 * is loaded, and passes everything else to the real model.
 */
class DelegatingServoyModelTest
{
	private final ServoyModel real = mock(ServoyModel.class);
	private final ServoyProject project = mock(ServoyProject.class);
	private DelegatingServoyModel model;

	@BeforeEach
	void setUp()
	{
		model = new DelegatingServoyModel(real);
		when(real.getActiveProject()).thenReturn(project);
		when(real.getModulesOfActiveProject(false)).thenReturn(new ServoyProject[] { project });
		when(Boolean.valueOf(real.isProjectActive(project))).thenReturn(Boolean.FALSE);
	}

	@Test
	void whileLoadingThereIsNoActiveProjectAndNoModules()
	{
		when(Boolean.valueOf(real.isFlattenedSolutionLoaded())).thenReturn(Boolean.FALSE);

		assertNull(model.getActiveProject());
		assertEquals(0, model.getModulesOfActiveProject().length);
		assertEquals(0, model.getModulesOfActiveProject(true).length);
		verify(real, never()).getActiveProject();
	}

	@Test
	void whileLoadingEveryProjectCountsAsActiveSoNoEditorIsClosed()
	{
		when(Boolean.valueOf(real.isFlattenedSolutionLoaded())).thenReturn(Boolean.FALSE);

		assertTrue(model.isProjectActive(project));
		verify(real, never()).isProjectActive(project);
	}

	@Test
	void onceLoadedTheRealModelAnswers()
	{
		when(Boolean.valueOf(real.isFlattenedSolutionLoaded())).thenReturn(Boolean.TRUE);

		assertSame(project, model.getActiveProject());
		assertArrayEquals(new ServoyProject[] { project }, model.getModulesOfActiveProject());
		assertFalse(model.isProjectActive(project));
	}

	@Test
	void theBuildOfTheActiveProjectsWaitsUntilTheModelIsDone()
	{
		model.buildActiveProjectsInJob();

		ArgumentCaptor<IModelDoneListener> listener = ArgumentCaptor.forClass(IModelDoneListener.class);
		verify(real).addDoneListener(listener.capture());
		verify(real, never()).buildActiveProjectsInJob();

		listener.getValue().modelDone();
		verify(real).buildActiveProjectsInJob();
	}

	@Test
	void theOtherCallsGoToTheRealModel() throws Exception
	{
		IValidateName validator = mock(IValidateName.class);
		ServoyResourcesProject resources = mock(ServoyResourcesProject.class);
		FlattenedSolution flattened = mock(FlattenedSolution.class);
		DataModelManager dmm = mock(DataModelManager.class);
		IPersist persist = mock(IPersist.class);
		IRootObject root = mock(IRootObject.class);
		ITable table = mock(ITable.class);
		when(real.getServoyProject("crm")).thenReturn(project);
		when(real.getNameValidator()).thenReturn(validator);
		when(real.getActiveResourcesProject()).thenReturn(resources);
		when(real.getFlattenedSolution()).thenReturn(flattened);
		when(real.getEditingFlattenedSolution(persist)).thenReturn(flattened);
		when(real.getDataModelManager()).thenReturn(dmm);
		when(real.getActiveRootObjects(7)).thenReturn(List.of(root));
		when(real.getActiveRootObject("blue", 7)).thenReturn(root);
		when(real.getServoyProjects()).thenReturn(new ServoyProject[] { project });
		when(real.getResourceProjects()).thenReturn(new ServoyResourcesProject[] { resources });
		when(Boolean.valueOf(real.isSolutionActive("crm"))).thenReturn(Boolean.TRUE);
		when(Boolean.valueOf(real.isActiveSolutionNGClient())).thenReturn(Boolean.TRUE);
		when(Boolean.valueOf(real.isActiveSolutionMobile())).thenReturn(Boolean.TRUE);
		when(Boolean.valueOf(real.isSolutionImportInProgress())).thenReturn(Boolean.TRUE);
		when(Boolean.valueOf(real.shouldBeModuleOfActiveSolution("mod"))).thenReturn(Boolean.TRUE);

		assertSame(project, model.getServoyProject("crm"));
		assertSame(validator, model.getNameValidator());
		assertSame(resources, model.getActiveResourcesProject());
		assertSame(flattened, model.getFlattenedSolution());
		assertSame(flattened, model.getEditingFlattenedSolution(persist));
		assertSame(dmm, model.getDataModelManager());
		assertEquals(List.of(root), model.getActiveRootObjects(7));
		assertSame(root, model.getActiveRootObject("blue", 7));
		assertArrayEquals(new ServoyProject[] { project }, model.getServoyProjects());
		assertArrayEquals(new ServoyResourcesProject[] { resources }, model.getResourceProjects());
		assertTrue(model.isSolutionActive("crm"));
		assertTrue(model.isActiveSolutionNGClient());
		assertTrue(model.isActiveSolutionMobile());
		assertFalse(model.isActiveSolutionWeb());
		assertFalse(model.isActiveSolutionSmartClient());
		assertTrue(model.isSolutionImportInProgress());
		assertTrue(model.shouldBeModuleOfActiveSolution("mod"));

		model.setActiveProject(project, true);
		model.flushAllCachedData();
		model.flushDataProvidersForTable(table);
		model.firePersistChanged(true, persist, false);
		model.firePersistsChanged(false, List.of(persist));
		model.revertEditingPersist(project, persist);
		model.fireActiveProjectUpdated(3);
		model.setSolutionImportInProgressFlag(true);
		model.fireFormComponentChanged();
		model.startCollectingPersistChanges(true);
		model.stopCollectingPersistChanges(true);
		model.reportSaveError(new Exception("x"));
		model.dispose();

		verify(real).setActiveProject(project, true);
		verify(real).flushAllCachedData();
		verify(real).flushDataProvidersForTable(table);
		verify(real).firePersistChanged(true, persist, false);
		verify(real).firePersistsChanged(false, List.of(persist));
		verify(real).revertEditingPersist(project, persist);
		verify(real).fireActiveProjectUpdated(3);
		verify(real).setSolutionImportInProgressFlag(true);
		verify(real).fireFormComponentChanged();
		verify(real).startCollectingPersistChanges(true);
		verify(real).stopCollectingPersistChanges(true);
		verify(real).reportSaveError(any(Exception.class));
		verify(real).dispose();
	}
}
