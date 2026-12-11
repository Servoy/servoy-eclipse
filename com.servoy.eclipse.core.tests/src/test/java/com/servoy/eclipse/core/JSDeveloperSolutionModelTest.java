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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.awt.Dimension;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.core.tests.utils.CoreTestSolution;
import com.servoy.eclipse.core.util.RunInWorkspaceJob;
import com.servoy.eclipse.model.inmemory.MemServer;
import com.servoy.eclipse.model.inmemory.MemTable;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.eclipse.model.repository.EclipseRepository;
import com.servoy.eclipse.model.util.IFileAccess;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.IDebugClient;
import com.servoy.j2db.dataprocessing.BufferedDataSet;
import com.servoy.j2db.dataprocessing.IFoundSetManagerInternal;
import com.servoy.j2db.dataprocessing.JSDataSet;
import com.servoy.j2db.persistence.Column;
import com.servoy.j2db.persistence.DummyValidator;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.query.ColumnType;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * The developer solution model (servoyDeveloper.save/updateInMemDataSource in a debug client): what each save writes into the
 * solution files. The jobs are not scheduled; the test runs their bodies, writes to a temporary folder and reads the files back.
 */
class JSDeveloperSolutionModelTest
{
	@TempDir
	Path dir;

	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
	private final IDebugClient client = mock(IDebugClient.class);
	private final IFoundSetManagerInternal foundSetManager = mock(IFoundSetManagerInternal.class);
	private final FlattenedSolution flattenedSolution = mock(FlattenedSolution.class);
	private final ServoyProject activeProject = mock(ServoyProject.class);
	private final List<Job> scheduled = new ArrayList<>();

	private Solution main;
	private Solution copy;
	private JSDeveloperSolutionModel developer;

	@BeforeEach
	void setUp() throws Exception
	{
		main = CoreTestSolution.newSolution("crm");
		copy = CoreTestSolution.newSolution("crm");

		ServoyModelManager.setModelForTests(model);
		when(model.getActiveProject()).thenReturn(activeProject);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[0]);
		when(activeProject.getEditingSolution()).thenReturn(main);
		when(activeProject.getModules()).thenReturn(new Solution[] { main });

		when(client.getFlattenedSolution()).thenReturn(flattenedSolution);
		when(client.getFoundSetManager()).thenReturn(foundSetManager);
		when(client.getSolutionName()).thenReturn("crm");
		when(flattenedSolution.getSolutionCopy()).thenReturn(copy);
		when(flattenedSolution.getSolution()).thenReturn(main);
		when(foundSetManager.getInMemDataSourceNames()).thenReturn(Collections.emptyList());

		IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
		EclipseRepository repository = mock(EclipseRepository.class, withSettings().defaultAnswer(CALLS_REAL_METHODS));
		when(appServer.getDeveloperRepository()).thenReturn(repository);
		ApplicationServerRegistry.destroy();
		ApplicationServerRegistry.setApplicationServerSingleton(appServer);

		developer = new JSDeveloperSolutionModel(client)
		{
			@Override
			IFileAccess createFileAccess()
			{
				return new IOFileAccess(dir.toFile());
			}

			@Override
			void schedule(Job job)
			{
				scheduled.add(job);
			}
		};
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
		ApplicationServerRegistry.destroy();
	}

	private String read(String relativePath) throws Exception
	{
		return Files.readString(dir.resolve(relativePath), StandardCharsets.UTF_8);
	}

	private static Form form(Solution solution, String name) throws Exception
	{
		return solution.createNewForm(DummyValidator.INSTANCE, null, name, null, false, new Dimension(300, 200));
	}

	@Test
	void savingTheSolutionRunsInAWorkspaceJobAndAnObjectWithoutANameIsNotSaved()
	{
		developer.save();
		developer.save(Integer.valueOf(1));
		developer.save(null, true);

		assertEquals(1, scheduled.size(), "only save(); there is nothing to save for an object without a name");
		assertTrue(scheduled.get(0) instanceof RunInWorkspaceJob);
		assertEquals("Save solution data", scheduled.get(0).getName());
	}

	@Test
	void savingAFormWritesTheFormOfTheSolutionModelCopy() throws Exception
	{
		form(copy, "orders");

		IStatus status = developer.saveObject("orders", "orders", null, false, null, null);

		assertSame(Status.OK_STATUS, status);
		String frm = read("crm/forms/orders.frm");
		assertTrue(frm.contains("\"name\":\"orders\""), frm);
	}

	@Test
	void aFormThatTheSolutionModelDidNotCreateOrAlterCannotBeSaved()
	{
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
			() -> developer.saveObject("orders", "orders", null, false, null, null));

		assertEquals("The object orders is not solution model created/altered.", e.getMessage());
	}

	@Test
	void aFormOfAModuleIsSavedInThatModule() throws Exception
	{
		Solution module = CoreTestSolution.newSolution("base");
		Form inModule = form(module, "orders");
		form(copy, "orders").resetUUID(inModule.getUUID());
		when(activeProject.getModules()).thenReturn(new Solution[] { main, module });

		developer.saveObject("orders", "orders", null, false, null, null);

		assertTrue(Files.exists(dir.resolve("base/forms/orders.frm")));
		assertFalse(Files.exists(dir.resolve("crm/forms/orders.frm")));
	}

	@Test
	void aSolutionNameCannotMoveAnExistingFormToAnotherSolution() throws Exception
	{
		form(copy, "orders");
		Solution module = CoreTestSolution.newSolution("base");
		form(module, "orders");
		ServoyProject moduleProject = mock(ServoyProject.class);
		when(moduleProject.getSolution()).thenReturn(module);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { moduleProject });

		IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
			() -> developer.saveObject("orders", "orders", "crm", false, null, null));

		assertEquals("Solution name should not be specified for existing persists. The object 'orders' already exists in solution 'base'",
			e.getMessage());
	}

	@Test
	void savingTheSolutionWritesItsFormsAndScopesWithTheMethodsOfTheSolution() throws Exception
	{
		form(copy, "orders");
		copy.createNewScriptVariable(DummyValidator.INSTANCE, "globals", "counter", IColumnTypes.INTEGER);
		ScriptMethod method = main.createNewGlobalScriptMethod(DummyValidator.INSTANCE, "globals", "refresh");
		method.setDeclaration("function refresh() {}");

		developer.saveSolution(false);

		assertTrue(Files.exists(dir.resolve("crm/forms/orders.frm")));
		String globals = read("crm/globals.js");
		assertTrue(globals.contains("var counter"), globals);
		assertTrue(globals.contains("function refresh() {}"), "the method of the solution stays in the scope file: " + globals);
		assertFalse(copy.getScriptMethods("globals", false).hasNext(), "the method was only added to the copy to write the file");
	}

	@Test
	void savingTheSolutionAlsoSavesANewInMemoryTable() throws Exception
	{
		ITable table = mock(ITable.class);
		ITable created = mock(ITable.class);
		MemServer memServer = mock(MemServer.class);
		ServoyProject project = mock(ServoyProject.class);
		when(foundSetManager.getInMemDataSourceNames()).thenReturn(List.of("orders", "gone"));
		when(foundSetManager.getTable("mem:orders")).thenReturn(table);
		when(model.getServoyProject("crm")).thenReturn(project);
		when(project.getMemServer()).thenReturn(memServer);
		when(project.getEditingSolution()).thenReturn(main);
		when(memServer.createNewTable(any(), eq(table), eq("orders"))).thenReturn(created);

		developer.saveSolution(false);

		verify(memServer).syncTableObjWithDB(created, false, true);
		verify(memServer, never()).getTable("gone");
		assertTrue(Files.exists(dir.resolve("crm/datasources/mem/orders.tbl")));
	}

	@Test
	void anInMemoryDatasourceThatTheSolutionModelDidNotCreateCannotBeSaved()
	{
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
			() -> developer.saveObject("mem:orders", "mem:orders", null, false, null, null));

		assertEquals("Datasource is not a solution model created/altered datasource", e.getMessage());
	}

	private ServoyProject inMemoryProject(MemServer memServer, MemTable memTable) throws Exception
	{
		ServoyProject project = mock(ServoyProject.class);
		IProject eclipseProject = mock(IProject.class);
		when(eclipseProject.getName()).thenReturn("crm");
		when(project.getProject()).thenReturn(eclipseProject);
		ITable table = mock(ITable.class);
		when(foundSetManager.getTable("mem:orders")).thenReturn(table);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { project });
		DataModelManager dataModelManager = mock(DataModelManager.class);
		when(model.getDataModelManager()).thenReturn(dataModelManager);
		when(project.getMemServer()).thenReturn(memServer);
		when(project.getEditingSolution()).thenReturn(main);
		when(memServer.getTable("orders")).thenReturn(memTable);
		return project;
	}

	@Test
	void anExistingInMemoryTableIsOnlyOverwrittenByAnUpdate() throws Exception
	{
		inMemoryProject(mock(MemServer.class), mock(MemTable.class));

		IStatus status = developer.saveObject("mem:orders", "mem:orders", null, false, null, null);

		assertSame(Status.CANCEL_STATUS, status);
		verify(client).reportJSError("The in memory table 'orders' already exists. Please delete it, or use the 'updateInMemDataSource' method.", null);
		assertFalse(Files.exists(dir.resolve("crm/datasources/mem/orders.tbl")));
	}

	@Test
	void anExistingTableCannotBeSavedInAnotherSolution() throws Exception
	{
		inMemoryProject(mock(MemServer.class), mock(MemTable.class));

		IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
			() -> developer.saveObject("mem:orders", "mem:orders", "other", true, null, null));

		assertEquals("Solution name should not be specified for existing tables. Table 'orders' already exists in solution 'crm'", e.getMessage());
	}

	private static Column column(int sqlType)
	{
		Column column = mock(Column.class);
		when(column.getColumnType()).thenReturn(ColumnType.getColumnType(sqlType));
		return column;
	}

	@Test
	void anUpdateGivesTheInMemoryTableTheColumnsOfTheDataset() throws Exception
	{
		MemTable memTable = mock(MemTable.class);
		Column obsolete = column(Types.INTEGER);
		Column amount = column(Types.INTEGER);
		when(memTable.getColumnNames()).thenReturn(new String[] { "obsolete", "amount" }, new String[] { "amount" });
		when(memTable.getColumn("obsolete")).thenReturn(obsolete);
		when(memTable.getColumn("amount")).thenReturn(amount);
		when(memTable.getDataSource()).thenReturn("mem:orders");
		MemServer memServer = mock(MemServer.class);
		inMemoryProject(memServer, memTable);
		JSDataSet dataSet = new JSDataSet(new BufferedDataSet(new String[] { "amount", "note" }, new int[] { Types.VARCHAR, Types.VARCHAR }));

		IStatus status = developer.saveObject("mem:orders", "mem:orders", null, true, dataSet,
			new Object[] { Integer.valueOf(Types.VARCHAR), Integer.valueOf(Types.VARCHAR) });

		assertSame(Status.OK_STATUS, status);
		verify(memTable).removeColumn(obsolete);
		verify(memTable).createNewColumn(DummyValidator.INSTANCE, "note", ColumnType.getColumnType(Types.VARCHAR));
		verify(memTable, never()).createNewColumn(any(), eq("amount"), any(ColumnType.class));
		verify(client).reportJSWarning(
			"In memory table 'mem:orders' column 'amount' has SQL type " + Types.INTEGER + " while in the update it has " + Types.VARCHAR);
		verify(memServer).syncTableObjWithDB(memTable, false, false);
		assertTrue(Files.exists(dir.resolve("crm/datasources/mem/orders.tbl")));
	}

	@Test
	void anUpdateWithTypesForADifferentNumberOfColumnsIsAnError() throws Exception
	{
		MemTable memTable = mock(MemTable.class);
		when(memTable.getDataSource()).thenReturn("mem:orders");
		MemServer memServer = mock(MemServer.class);
		inMemoryProject(memServer, memTable);
		JSDataSet dataSet = new JSDataSet(new BufferedDataSet(new String[] { "amount", "note" }, new int[] { Types.VARCHAR, Types.VARCHAR }));

		developer.saveObject("mem:orders", "mem:orders", null, true, dataSet, new Object[] { Integer.valueOf(Types.VARCHAR) });

		verify(client).reportJSError(
			"Can't update in memory table 'mem:orders' as the number of column types does not match the number of columns of the dataset", null);
		verify(memTable, never()).createNewColumn(any(), anyString(), any(ColumnType.class));
		verify(memServer).syncTableObjWithDB(memTable, false, false);
	}
}
