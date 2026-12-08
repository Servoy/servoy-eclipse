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

package com.servoy.eclipse.model.tests.plainjunit.builder;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.IPreferencesService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.builder.MarkerMessages;
import com.servoy.eclipse.model.builder.ServoyBuilderTestAccess;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.eclipse.model.tests.plainjunit.utils.TestFlattenedSolution;
import com.servoy.eclipse.model.nature.ServoyResourcesProject;
import com.servoy.base.persistence.IBaseColumn;
import com.servoy.j2db.persistence.AbstractRepository;
import com.servoy.j2db.persistence.Column;
import com.servoy.j2db.persistence.ColumnInfo;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.ServerConfig;
import com.servoy.j2db.persistence.SolutionMetaData;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * The project level checks of {@link com.servoy.eclipse.model.builder.ServoyBuilder}, driven through checkResource(project) like an
 * incremental build does: the modules of a solution, the resources projects, the login solution and the i18n table. The model, the projects and
 * the server manager are mocks, the solution is a real one.
 */
class ServoyBuilderProjectTest
{
	private RepositoryFixture fixture;
	private Solution solution;
	private IProject project;
	private ServoyProject servoyProject;
	private IServoyModel model;
	private IServerManagerInternal serverManager;
	private ServoyBuilderTestAccess builder;

	@BeforeEach
	void setUp() throws Exception
	{
		fixture = new RepositoryFixture();
		solution = fixture.newSolution("sol");
		model = ModelTestAccess.installMockServoyModel();
		IApplicationServerSingleton applicationServer = ModelTestAccess.installMockApplicationServer();
		serverManager = mock(IServerManagerInternal.class);
		when(serverManager.getServerNames(any(boolean.class), any(boolean.class), any(boolean.class), any(boolean.class))).thenReturn(new String[0]);
		when(applicationServer.getServerManager()).thenReturn(serverManager);
		when(applicationServer.getDeveloperRepository()).thenReturn(fixture.repository());

		// the project preferences of a project (ProjectScope) answer the default
		IEclipsePreferences node = mock(IEclipsePreferences.class);
		when(node.get(anyString(), any())).thenAnswer(invocation -> invocation.getArgument(1));
		when(node.node(anyString())).thenReturn(node);
		IPreferencesService preferences = mock(IPreferencesService.class);
		when(preferences.getRootNode()).thenReturn(node);
		fixture.workspace().platform().when(Platform::getPreferencesService).thenReturn(preferences);

		project = fixture.workspace().project("sol");
		IProjectDescription description = mock(IProjectDescription.class);
		when(description.getReferencedProjects()).thenReturn(new IProject[0]);
		when(project.getDescription()).thenReturn(description);
		when(project.getReferencedProjects()).thenReturn(new IProject[0]);
		servoyProject = mock(ServoyProject.class);
		when(servoyProject.getProject()).thenReturn(project);
		when(servoyProject.getSolution()).thenReturn(solution);
		when(servoyProject.getSolutionMetaData()).thenReturn((com.servoy.j2db.persistence.SolutionMetaData)solution.getRootObjectMetaData());
		when(servoyProject.getDeserializeExceptions()).thenReturn(new HashMap<>());
		when(project.hasNature(ServoyProject.NATURE_ID)).thenReturn(Boolean.TRUE);
		when(project.getNature(ServoyProject.NATURE_ID)).thenReturn(servoyProject);
		when(model.isSolutionActive("sol")).thenReturn(Boolean.TRUE);
		when(model.getServoyProject("sol")).thenReturn(servoyProject);
		when(model.getActiveProject()).thenReturn(servoyProject);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { servoyProject });
		TestFlattenedSolution flattened = new TestFlattenedSolution(solution);
		when(model.getFlattenedSolution()).thenReturn(flattened);
		when(servoyProject.getEditingFlattenedSolution()).thenReturn(flattened);
		builder = new ServoyBuilderTestAccess();
	}

	@AfterEach
	void tearDown()
	{
		fixture.close();
	}

	private List<String> messages()
	{
		return fixture.workspace().messages();
	}

	@Test
	@DisplayName("a module of the solution that is not in the workspace is reported with the module and solution name")
	void moduleNotFound() throws Exception
	{
		solution.setModulesNames("missing");

		builder.checkResource(project);

		assertAll(() -> assertTrue(messages().contains(MarkerMessages.ModuleNotFound.fill("missing", "sol").getText()), messages().toString()),
			() -> assertEquals("missing", fixture.workspace().markers().get(0).attributes().get("moduleName")));
	}

	/** a module of the solution: a solution with its own workspace project, known to the model */
	private ServoyProject module(String name, int solutionType) throws Exception
	{
		Solution moduleSolution = fixture.newSolution(name);
		((SolutionMetaData)moduleSolution.getRootObjectMetaData()).setSolutionType(solutionType);
		IProject moduleProject = fixture.workspace().project(name);
		fixture.workspace().inRoot(moduleProject);
		ServoyProject module = mock(ServoyProject.class);
		when(module.getProject()).thenReturn(moduleProject);
		when(module.getSolution()).thenReturn(moduleSolution);
		when(module.getSolutionMetaData()).thenReturn((SolutionMetaData)moduleSolution.getRootObjectMetaData());
		when(model.getServoyProject(name)).thenReturn(module);
		return module;
	}

	@Test
	@DisplayName("a non mobile solution with a mobile module is reported as a misplaced module")
	void mobileModuleInNormalSolution() throws Exception
	{
		solution.setModulesNames("mod");
		module("mod", SolutionMetaData.MOBILE);

		builder.checkResource(project);

		assertTrue(messages().contains("Module mod is a non-mobile solution module, it should have solution type Mobile shared module or other non-mobile type."),
			messages().toString());
	}

	@Test
	@DisplayName("a mobile solution with a module that is not mobile is misplaced, and invalid when it has more than relations and calculations")
	void normalModuleInMobileSolution() throws Exception
	{
		((SolutionMetaData)solution.getRootObjectMetaData()).setSolutionType(SolutionMetaData.MOBILE);
		solution.setModulesNames("mod");
		ServoyProject module = module("mod", SolutionMetaData.SOLUTION);
		module.getSolution().createNewForm(new ScriptNameValidator(), null, "f1", null, true, new java.awt.Dimension(10, 10));

		builder.checkResource(project);

		assertAll(() -> assertTrue(messages().contains("Module mod is a mobile solution module, it should have solution type Mobile or Mobile shared module."),
			messages().toString()),
			() -> assertTrue(messages().contains("Module mod is a mobile solution module, so it should contain only relations and calculations."),
				messages().toString()));
	}

	@Test
	@DisplayName("a solution and a module with a higher file version than this Servoy are reported")
	void higherFileVersion() throws Exception
	{
		((SolutionMetaData)solution.getRootObjectMetaData()).setFileVersion(AbstractRepository.repository_version + 1);
		solution.setModulesNames("mod");
		ServoyProject module = module("mod", SolutionMetaData.SOLUTION);
		module.getSolutionMetaData().setFileVersion(AbstractRepository.repository_version + 1);

		builder.checkResource(project);

		assertAll(() -> assertTrue(messages().contains(MarkerMessages.SolutionWithHigherFileVersion.fill("Solution", "sol").getText()), messages().toString()),
			() -> assertTrue(messages().contains(MarkerMessages.SolutionWithHigherFileVersion.fill("Module", "mod").getText()), messages().toString()));
	}

	@Test
	@DisplayName("a module that uses another resources project than the solution is reported")
	void differentResourcesProject() throws Exception
	{
		solution.setModulesNames("mod");
		ServoyProject module = module("mod", SolutionMetaData.SOLUTION);
		when(servoyProject.getResourcesProject()).thenReturn(mock(ServoyResourcesProject.class));
		when(module.getResourcesProject()).thenReturn(mock(ServoyResourcesProject.class));

		builder.checkResource(project);

		assertTrue(messages().contains(MarkerMessages.ModuleDifferentResourceProject.fill("mod", "sol").getText()), messages().toString());
	}

	@Test
	@DisplayName("a solution that references more than one resources project, or a project that is not there, is reported")
	void resourceReferences() throws Exception
	{
		IProject first = fixture.workspace().project("res1");
		IProject second = fixture.workspace().project("res2");
		IProject gone = mock(IProject.class);
		when(gone.getName()).thenReturn("gone");
		for (IProject resources : new IProject[] { first, second })
		{
			when(resources.isAccessible()).thenReturn(Boolean.TRUE);
			when(resources.hasNature(ServoyResourcesProject.NATURE_ID)).thenReturn(Boolean.TRUE);
		}
		when(project.getDescription().getReferencedProjects()).thenReturn(new IProject[] { first, second, gone });

		builder.checkResource(project);

		assertAll(() -> assertTrue(messages().contains(MarkerMessages.ReferencesToMultipleResources.fill("sol").getText()), messages().toString()),
			() -> assertTrue(messages().contains(MarkerMessages.MissingProjectReference.fill("gone", "sol").getText()), messages().toString()),
			() -> assertEquals("gone", fixture.workspace().markers().stream().map(m -> m.attributes().get("projectReferenceName")).filter(java.util.Objects::nonNull)
				.findFirst().orElse(null)));
	}

	@Test
	@DisplayName("an i18n table that is hidden in developer, and a module with another i18n table, are reported")
	void i18n() throws Exception
	{
		solution.setI18nDataSource("db:/srv/i18n");
		solution.setModulesNames("mod");
		ServoyProject module = module("mod", SolutionMetaData.SOLUTION);
		module.getSolution().setI18nDataSource("db:/srv/other");
		IServerInternal server = (IServerInternal)mock(IServer.class, Mockito.withSettings().extraInterfaces(IServerInternal.class));
		ServerConfig config = mock(ServerConfig.class);
		when(config.isEnabled()).thenReturn(Boolean.TRUE);
		when(server.getConfig()).thenReturn(config);
		when(server.isValid()).thenReturn(Boolean.TRUE);
		when(server.isTableMarkedAsHiddenInDeveloper("i18n")).thenReturn(Boolean.TRUE);
		Mockito.doReturn(server).when(serverManager).getServer("srv");

		builder.checkResource(project);

		assertAll(
			() -> assertTrue(messages().contains(MarkerMessages.TableMarkedAsHiddenButUsedIn.fill("db:/srv/i18n", "i18n for solution ", "sol").getText()),
				messages().toString()),
			() -> assertTrue(messages().contains(MarkerMessages.ModuleDifferentI18NTable.fill("mod", "sol").getText()), messages().toString()));
	}

	private Column column(String name, ColumnInfo info)
	{
		Column column = mock(Column.class);
		when(column.getName()).thenReturn(name);
		when(column.getDataProviderID()).thenReturn(name);
		when(column.getDataProviderType()).thenReturn(Integer.valueOf(IColumnTypes.TEXT));
		when(column.getColumnInfo()).thenReturn(info);
		// a mock answers 0, which is the servoy sequence
		when(column.getSequenceType()).thenReturn(Integer.valueOf(ColumnInfo.NO_SEQUENCE_SELECTED));
		return column;
	}

	/** an enabled server with one loaded table that has the given columns, known to the server manager */
	private ITable tableWithColumns(Column... columns) throws Exception
	{
		IServerInternal server = (IServerInternal)mock(IServer.class, Mockito.withSettings().extraInterfaces(IServerInternal.class));
		ITable table = mock(ITable.class);
		when(table.getColumns()).thenReturn(List.of(columns));
		for (Column column : columns)
		{
			when(table.getColumn(column.getName())).thenReturn(column);
		}
		// the builder asks for the tables without the partitions of partitioned tables (they share the .dbi of their root table)
		when(server.getTableAndViewNames(true, false, false)).thenReturn(List.of("orders"));
		when(server.isTableLoaded("orders")).thenReturn(Boolean.TRUE);
		when(server.getTable("orders")).thenReturn(table);
		Mockito.doReturn(server).when(serverManager).getServer("srv", true, true);
		when(serverManager.getServerNames(true, true, false, true)).thenReturn(new String[] { "srv" });
		return table;
	}

	@Test
	@DisplayName("the columns of the tables of the servers are checked: uuid, sequence, row identity, identity, foreign type, tenant, lookup and duplicate names")
	void columns() throws Exception
	{
		ColumnInfo uuidInfo = new ColumnInfo(true);
		Column uuid = column("uuid_col", uuidInfo);
		when(uuid.getSequenceType()).thenReturn(Integer.valueOf(ColumnInfo.UUID_GENERATOR));
		ColumnInfo sequenceInfo = new ColumnInfo(true);
		Column sequence = column("seq_col", sequenceInfo);
		when(sequence.getSequenceType()).thenReturn(Integer.valueOf(ColumnInfo.SERVOY_SEQUENCE));
		Column rowIdent = column("ident_col", new ColumnInfo(true));
		when(rowIdent.getAllowNull()).thenReturn(Boolean.TRUE);
		when(rowIdent.getRowIdentType()).thenReturn(Integer.valueOf(IBaseColumn.PK_COLUMN));
		Column identity = column("identity_col", new ColumnInfo(true));
		when(identity.isDBIdentity()).thenReturn(Boolean.TRUE);
		ColumnInfo foreignInfo = new ColumnInfo(true);
		foreignInfo.setForeignType("nowhere");
		Column foreign = column("foreign_col", foreignInfo);
		ColumnInfo tenantInfo1 = new ColumnInfo(true);
		tenantInfo1.setFlags(IBaseColumn.TENANT_COLUMN);
		ColumnInfo tenantInfo2 = new ColumnInfo(true);
		tenantInfo2.setFlags(IBaseColumn.TENANT_COLUMN);
		Column tenant1 = column("tenant1", tenantInfo1);
		Column tenant2 = column("tenant2", tenantInfo2);
		ColumnInfo lookupInfo = new ColumnInfo(true);
		lookupInfo.setAutoEnterType(ColumnInfo.LOOKUP_VALUE_AUTO_ENTER);
		lookupInfo.setLookupValue("nothing");
		Column lookup = column("lookup_col", lookupInfo);
		Column first = column("same", null);
		Column second = column("same", null);
		ITable table = tableWithColumns(uuid, sequence, rowIdent, identity, foreign, tenant1, tenant2, lookup, first, second);
		when(table.isTableInvalidInDeveloperBecauseNoPk()).thenReturn(Boolean.TRUE);

		builder.checkResource(project);

		List<String> messages = messages();
		assertAll(() -> assertTrue(messages.contains(MarkerMessages.InvalidTableNoPrimaryKey.fill("orders").getText()), messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.ColumnUUIDFlagNotSet.fill("orders", "uuid_col").getText()), messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.ColumnIncompatibleTypeForSequence.fill("orders", "seq_col").getText()), messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.ColumnRowIdentShouldNotAllowNull.fill("orders", "ident_col").getText()), messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.ColumnDatabaseIdentityProblem.fill("orders", "identity_col").getText()), messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.ColumnForeignTypeProblem.fill("orders", "foreign_col", "nowhere").getText()), messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.ColumnMultipleTenantTypeProblem.fill("orders", "tenant1").getText()), messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.ColumnLookupInvalid.fill("orders", "lookup_col").getText()), messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.ColumnDuplicateNameDPID.fill("orders", "same", "same").getText()), messages.toString()));
	}

	@Test
	@DisplayName("a table that is hidden in developer, or a column that is fine, gets no column markers")
	void columnsWithoutProblems() throws Exception
	{
		ColumnInfo info = new ColumnInfo(true);
		Column fine = column("fine", info);
		tableWithColumns(fine);

		builder.checkResource(project);

		assertEquals(List.of(), messages());
	}

	@Test
	@DisplayName("the files of the active solution that could not be read are reported with the reason, or with a general text when there is none")
	void deserializeErrors() throws Exception
	{
		HashMap<java.io.File, String> exceptions = new HashMap<>();
		exceptions.put(new java.io.File("forms/broken.frm"), "Unexpected token at character 12 of the file");
		exceptions.put(new java.io.File("forms/empty.frm"), null);
		when(servoyProject.getDeserializeExceptions()).thenReturn(exceptions);

		builder.checkResource(project);

		assertAll(
			() -> assertTrue(messages().contains(MarkerMessages.SolutionDeserializeError.fill("sol", "Unexpected token at character 12 of the file").getText()),
				messages().toString()),
			() -> assertTrue(messages().contains(MarkerMessages.SolutionDeserializeError.fill("sol", "Errors in file content.").getText()),
				messages().toString()));
	}

	@Test
	@DisplayName("a module that should be active but has no solution and no read errors is reported as probably corrupted")
	void moduleWithoutSolution() throws Exception
	{
		when(model.isSolutionActive("sol")).thenReturn(Boolean.FALSE);
		when(model.shouldBeModuleOfActiveSolution("sol")).thenReturn(Boolean.TRUE);
		when(servoyProject.getSolution()).thenReturn(null);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[0]);

		builder.checkResource(project);

		assertTrue(messages().contains(
			MarkerMessages.SolutionDeserializeError.fill("sol", "Probably some corrupted file(s). Please check solution metadata file.").getText()),
			messages().toString());
	}

	@Test
	@DisplayName("a table node of a database table that has no .dbi file is reported as lingering table files, one that has the file is not")
	void lingeringTableFiles() throws Exception
	{
		com.servoy.eclipse.model.repository.DataModelManager dataModelManager = mock(com.servoy.eclipse.model.repository.DataModelManager.class);
		when(model.getDataModelManager()).thenReturn(dataModelManager);
		when(servoyProject.getEditingSolution()).thenReturn(solution);
		solution.createNewTableNode("db:/srv/orders");
		solution.createNewTableNode("db:/srv/items");
		org.eclipse.core.resources.IFile existing = fixture.workspace().file("/sol/items.dbi");
		when(dataModelManager.getDBIFile("db:/srv/items")).thenReturn(existing);

		builder.checkResource(project);

		assertAll(() -> assertTrue(messages().contains(MarkerMessages.LingeringTableFiles.fill("orders").getText()), messages().toString()),
			() -> assertEquals(false, messages().contains(MarkerMessages.LingeringTableFiles.fill("items").getText()), messages().toString()));
	}

	@Test
	@DisplayName("an in memory table that is in two solutions of the active solution is reported on the solution that comes second")
	void duplicateMemTable() throws Exception
	{
		when(model.getDataModelManager()).thenReturn(mock(com.servoy.eclipse.model.repository.DataModelManager.class));
		when(servoyProject.getEditingSolution()).thenReturn(solution);
		solution.setModulesNames("mod");
		ServoyProject module = module("mod", SolutionMetaData.SOLUTION);
		Solution moduleSolution = module.getSolution();
		when(model.getDataSourceManager()).thenReturn(mock(com.servoy.eclipse.model.extensions.IDataSourceManager.class));
		when(module.getEditingSolution()).thenReturn(moduleSolution);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { servoyProject, module });
		solution.createNewTableNode("mem:tbl");
		module.getSolution().createNewTableNode("mem:tbl");
		com.servoy.eclipse.model.inmemory.MemServer first = mock(com.servoy.eclipse.model.inmemory.MemServer.class);
		com.servoy.eclipse.model.inmemory.MemServer second = mock(com.servoy.eclipse.model.inmemory.MemServer.class);
		com.servoy.eclipse.model.inmemory.MemTable firstTable = mock(com.servoy.eclipse.model.inmemory.MemTable.class);
		com.servoy.eclipse.model.inmemory.MemTable secondTable = mock(com.servoy.eclipse.model.inmemory.MemTable.class);
		when(servoyProject.getMemServer()).thenReturn(first);
		when(module.getMemServer()).thenReturn(second);
		when(first.getTable("tbl")).thenReturn(firstTable);
		when(first.getServoyProject()).thenReturn(servoyProject);
		when(firstTable.getParent()).thenReturn(first);
		when(second.getTable("tbl")).thenReturn(secondTable);
		when(second.hasTable("tbl")).thenReturn(Boolean.TRUE);

		builder.checkResource(project);

		assertTrue(messages().contains(MarkerMessages.DuplicateMemTable.fill("tbl", "sol", "mod").getText()), messages().toString());
	}

	@Test
	@DisplayName("an element that sits in a parent where it does not belong is reported as manually moved")
	void badStructure() throws Exception
	{
		com.servoy.j2db.persistence.Form form = solution.createNewForm(new ScriptNameValidator(), null, "f1", null, true, new java.awt.Dimension(10, 10));
		com.servoy.j2db.persistence.ValueList valueList = solution.createNewValueList(new ScriptNameValidator(), "vl1");
		valueList.setParent(form);

		builder.checkResource(project);

		assertTrue(messages().contains(MarkerMessages.SolutionBadStructure_EntityManuallyMoved.fill("sol", "vl1").getText()), messages().toString());
	}

	@Test
	@DisplayName("elements in a table node, portal, relation or tab panel that cannot be there are reported as manually moved")
	void badStructureInOtherParents() throws Exception
	{
		ScriptNameValidator validator = new ScriptNameValidator();
		com.servoy.j2db.persistence.Form form = solution.createNewForm(validator, null, "f1", null, true, new java.awt.Dimension(10, 10));
		com.servoy.j2db.persistence.Portal portal = form.createNewPortal("portal1", new java.awt.Point(0, 0));
		com.servoy.j2db.persistence.TabPanel tabPanel = form.createNewTabPanel("tabs1");
		com.servoy.j2db.persistence.Relation relation = solution.createNewRelation(validator, "rel1", "db:/srvA/orders", "db:/srvB/items",
			com.servoy.base.query.IQueryConstants.INNER_JOIN);
		com.servoy.j2db.persistence.TableNode tableNode = solution.createNewTableNode("db:/srv/orders");
		when(model.getDataModelManager()).thenReturn(mock(com.servoy.eclipse.model.repository.DataModelManager.class));
		when(servoyProject.getEditingSolution()).thenReturn(solution);
		String[] names = { "inPortal", "inRelation", "inTabs", "inTable" };
		com.servoy.j2db.persistence.ISupportChilds[] parents = { portal, relation, tabPanel, tableNode };
		for (int i = 0; i < names.length; i++)
		{
			solution.createNewValueList(validator, names[i]).setParent(parents[i]);
		}

		builder.checkResource(project);

		List<String> messages = messages();
		for (String name : names)
		{
			assertTrue(messages.contains(MarkerMessages.SolutionBadStructure_EntityManuallyMoved.fill("sol", name).getText()), name + " " + messages);
		}
	}

	@Test
	@DisplayName("a column of a table that a mobile solution uses is reported when its name is a reserved word, and not when the solution is not mobile")
	void reservedWindowObjectColumn() throws Exception
	{
		ColumnInfo info = new ColumnInfo(true);
		Column reserved = column("reserved_col", info);
		when(reserved.hasBadNaming(any(), org.mockito.ArgumentMatchers.eq(true))).thenReturn(Boolean.TRUE);
		tableWithColumns(reserved);
		solution.createNewForm(new ScriptNameValidator(), null, "f1", "db:/srv/orders", true, new java.awt.Dimension(10, 10));
		String expected = MarkerMessages.ReservedWindowObjectColumn.fill("reserved_col").getText();

		builder.checkResource(project);
		List<String> notMobile = List.copyOf(messages());
		((SolutionMetaData)solution.getRootObjectMetaData()).setSolutionType(SolutionMetaData.MOBILE);
		builder.checkResource(project);

		assertAll(() -> assertEquals(false, notMobile.contains(expected), notMobile.toString()),
			() -> assertTrue(messages().contains(expected), messages().toString()));
	}

	/** a service provider whose validator "v" and converter "c" have one global method property, named "method" */
	private void validatorAndConverter() throws Exception
	{
		com.servoy.j2db.dataprocessing.IPropertyDescriptor descriptor = mock(com.servoy.j2db.dataprocessing.IPropertyDescriptor.class);
		when(descriptor.getType()).thenReturn(Integer.valueOf(com.servoy.j2db.dataprocessing.IPropertyDescriptor.GLOBAL_METHOD));
		java.util.Map<String, String> defaults = java.util.Map.of("method", "");
		com.servoy.j2db.dataprocessing.IColumnValidator validator = mock(com.servoy.j2db.dataprocessing.IColumnValidator.class,
			Mockito.withSettings().extraInterfaces(com.servoy.j2db.dataprocessing.IPropertyDescriptorProvider.class));
		when(validator.getName()).thenReturn("v");
		when(validator.getDefaultProperties()).thenReturn(defaults);
		when(((com.servoy.j2db.dataprocessing.IPropertyDescriptorProvider)validator).getPropertyDescriptor("method")).thenReturn(descriptor);
		com.servoy.j2db.dataprocessing.IColumnConverter converter = mock(com.servoy.j2db.dataprocessing.IColumnConverter.class,
			Mockito.withSettings().extraInterfaces(com.servoy.j2db.dataprocessing.IPropertyDescriptorProvider.class));
		when(converter.getName()).thenReturn("c");
		when(converter.getDefaultProperties()).thenReturn(defaults);
		when(((com.servoy.j2db.dataprocessing.IPropertyDescriptorProvider)converter).getPropertyDescriptor("method")).thenReturn(descriptor);
		com.servoy.j2db.dataprocessing.IColumnValidatorManager validators = mock(com.servoy.j2db.dataprocessing.IColumnValidatorManager.class);
		when(validators.getValidator("v")).thenReturn(validator);
		@SuppressWarnings("unchecked")
		com.servoy.j2db.dataprocessing.IConverterManager<com.servoy.j2db.dataprocessing.IColumnConverter> converters = mock(
			com.servoy.j2db.dataprocessing.IConverterManager.class);
		when(converters.getConverter("c")).thenReturn(converter);
		com.servoy.j2db.dataprocessing.IFoundSetManagerInternal foundSets = mock(com.servoy.j2db.dataprocessing.IFoundSetManagerInternal.class);
		when(foundSets.getColumnValidatorManager()).thenReturn(validators);
		when(foundSets.getColumnConverterManager()).thenReturn(converters);
		com.servoy.j2db.IServiceProvider serviceProvider = mock(com.servoy.j2db.IServiceProvider.class);
		when(serviceProvider.getFoundSetManager()).thenReturn(foundSets);
		ModelTestAccess.installServoyModel(model, serviceProvider);
	}

	private Column columnWithValidator(String name, String method)
	{
		ColumnInfo info = new ColumnInfo(true);
		info.setValidatorName("v");
		info.setValidatorProperties("{\"method\":\"" + method + "\"}");
		return column(name, info);
	}

	private Column columnWithConverter(String name, String method)
	{
		ColumnInfo info = new ColumnInfo(true);
		info.setConverterName("c");
		info.setConverterProperties("{\"method\":\"" + method + "\"}");
		return column(name, info);
	}

	@Test
	@DisplayName("a validator or converter whose global method does not exist is reported on the column, one that is deprecated is reported as deprecated usage")
	void validatorAndConverterMethods() throws Exception
	{
		com.servoy.j2db.persistence.ScriptMethod old = solution.createNewGlobalScriptMethod(new ScriptNameValidator(), "globals", "oldFn");
		old.setDeclaration("/** @deprecated */\nfunction oldFn() {}");
		validatorAndConverter();
		tableWithColumns(columnWithValidator("v_missing", "globals.missing"), columnWithValidator("v_old", "globals.oldFn"),
			columnWithConverter("c_missing", "globals.missing"), columnWithConverter("c_old", "globals.oldFn"));

		builder.checkResource(project);

		List<String> messages = messages();
		String deprecated = old.getDisplayName() + "()";
		assertAll(() -> assertTrue(messages.contains(MarkerMessages.ColumnValidatorInvalid.fill("orders", "v_missing").getText()), messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.ElementUsingDeprecatedFunction.fill(deprecated, "table orders", "v").getText()),
				messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.ColumnConverterInvalid.fill("orders", "c_missing").getText()), messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.ElementUsingDeprecatedFunction.fill(deprecated, "table orders", "c").getText()),
				messages.toString()));
	}

	@Test
	@DisplayName("a validator or converter whose global method exists and is not deprecated gets no marker")
	void validatorAndConverterFine() throws Exception
	{
		solution.createNewGlobalScriptMethod(new ScriptNameValidator(), "globals", "fine");
		validatorAndConverter();
		tableWithColumns(columnWithValidator("v_fine", "globals.fine"), columnWithConverter("c_fine", "globals.fine"));

		builder.checkResource(project);

		assertEquals(List.of(), messages());
	}

	/** a table with one column that gets its value from the given lookup */
	private void tableWithLookup(String columnName, String lookupValue) throws Exception
	{
		ColumnInfo info = new ColumnInfo(true);
		info.setAutoEnterType(ColumnInfo.LOOKUP_VALUE_AUTO_ENTER);
		info.setLookupValue(lookupValue);
		tableWithColumns(column(columnName, info));
	}

	@Test
	@DisplayName("a lookup on a global variable or method that does not exist, or on a relation that does not exist, is invalid")
	void lookupInvalid() throws Exception
	{
		tableWithLookup("col1", "globals.missing");
		builder.checkResource(project);
		List<String> global = List.copyOf(messages());

		tableWithLookup("col2", "norelation.column");
		builder.checkResource(project);

		String forGlobal = MarkerMessages.ColumnLookupInvalid.fill("orders", "col1").getText();
		String forRelation = MarkerMessages.ColumnLookupInvalid.fill("orders", "col2").getText();
		assertAll(() -> assertTrue(global.contains(forGlobal), global.toString()), () -> assertTrue(messages().contains(forRelation), messages().toString()));
	}

	@Test
	@DisplayName("a lookup on a deprecated global variable or a deprecated global method is reported as deprecated usage on the column")
	void lookupDeprecated() throws Exception
	{
		com.servoy.j2db.persistence.ScriptVariable variable = solution.createNewScriptVariable(new ScriptNameValidator(), "globals", "oldVar",
			IColumnTypes.TEXT);
		variable.setComment("/** @deprecated */");
		com.servoy.j2db.persistence.ScriptMethod method = solution.createNewGlobalScriptMethod(new ScriptNameValidator(), "globals", "oldFn");
		method.setDeclaration("/** @deprecated */\nfunction oldFn() {}");

		tableWithLookup("col1", "globals.oldVar");
		builder.checkResource(project);
		List<String> forVariable = List.copyOf(messages());
		tableWithLookup("col2", "globals.oldFn");
		builder.checkResource(project);

		assertAll(
			() -> assertTrue(forVariable.contains(MarkerMessages.ElementUsingDeprecatedVariable.fill("oldVar", "table orders", "Lookup value").getText()),
				forVariable.toString()),
			() -> assertTrue(messages().contains(
				MarkerMessages.ElementUsingDeprecatedFunction.fill(method.getDisplayName() + "()", "table orders", "Lookup value").getText()),
				messages().toString()));
	}

	@Test
	@DisplayName("a server without its driver and a server that is a clone of itself are reported on the active solution")
	void servers() throws Exception
	{
		IServerInternal server = (IServerInternal)mock(IServer.class, Mockito.withSettings().extraInterfaces(IServerInternal.class));
		ServerConfig config = mock(ServerConfig.class);
		when(config.getDriver()).thenReturn("missing.Driver");
		when(server.getConfig()).thenReturn(config);
		when(serverManager.getServerNames(true, false, false, true)).thenReturn(new String[] { "srv" });
		Mockito.doReturn(server).when(serverManager).getServer("srv", true, false);
		when(serverManager.getAllDriverClassNames()).thenReturn(new String[] { "other.Driver" });
		when(serverManager.isServerDataModelCloneCycling(server)).thenReturn(Boolean.TRUE);

		builder.checkResource(project);

		assertAll(() -> assertTrue(messages().contains(MarkerMessages.MissingDriver.fill("srv", "missing.Driver").getText()), messages().toString()),
			() -> assertTrue(messages().contains(MarkerMessages.ServerCloneCycle.fill("srv").getText()), messages().toString()),
			() -> assertEquals("srv", fixture.workspace().markers().get(0).attributes().get("serverName")));
	}

	@Test
	@DisplayName("a form of a login solution that has a datasource is reported with the property that is wrong")
	void loginSolution() throws Exception
	{
		((SolutionMetaData)solution.getRootObjectMetaData()).setSolutionType(SolutionMetaData.LOGIN_SOLUTION);
		solution.createNewForm(new ScriptNameValidator(), null, "f1", "db:/srv/orders", true, new java.awt.Dimension(10, 10));

		builder.checkResource(project);

		assertAll(() -> assertTrue(messages().contains(
			"Form 'f1' is part of a login solution and it must not have the datasource property set; its current datasource is : 'db:/srv/orders'"),
			messages().toString()),
			() -> assertTrue(fixture.workspace().markers().stream().anyMatch(m -> "dataSource".equals(m.attributes().get("PropertyName")))));
	}

	@Test
	@DisplayName("a relation or valuelist on a server that does not exist is reported once for each missing server, with the server name")
	void missingServers() throws Exception
	{
		solution.createNewRelation(new ScriptNameValidator(), "rel1", "db:/srvA/orders", "db:/srvB/items", com.servoy.base.query.IQueryConstants.INNER_JOIN);

		builder.checkResource(project);

		assertAll(() -> assertTrue(messages().contains(MarkerMessages.ServerNotAccessibleFirstOccurence.fill("sol", "srvA").getText()), messages().toString()),
			() -> assertTrue(messages().contains(MarkerMessages.ServerNotAccessibleFirstOccurence.fill("sol", "srvB").getText()), messages().toString()),
			() -> assertTrue(fixture.workspace().markers().stream().anyMatch(m -> "srvA".equals(m.attributes().get("missingServer")))));
	}

	@Test
	@DisplayName("an element name that is not a valid identifier is reported on the element")
	void invalidIdentifier() throws Exception
	{
		com.servoy.j2db.persistence.ValueList valueList = solution.createNewValueList(new ScriptNameValidator(), "vl1");
		valueList.setName("bad name");

		builder.checkResource(project);

		assertTrue(messages().contains(MarkerMessages.ElementNameInvalidIdentifier.fill("bad name").getText()), messages().toString());
	}

	@Test
	@DisplayName("the contents of a table node whose table cannot be found are reported as referencing an invalid table")
	void tableNodeWithoutTable() throws Exception
	{
		IServerInternal server = (IServerInternal)mock(IServer.class, Mockito.withSettings().extraInterfaces(IServerInternal.class));
		Mockito.doReturn(server).when(serverManager).getServer("srv");
		when(model.getDataSourceManager()).thenReturn(mock(com.servoy.eclipse.model.extensions.IDataSourceManager.class));
		solution.getOrCreateTableNode("db:/srv/orders").createNewFoundsetMethod(new ScriptNameValidator(), "doIt", null);

		builder.checkResource(project);

		assertTrue(messages().contains(MarkerMessages.ItemReferencesInvalidTable.fill("Function", "doIt", "orders").getText()), messages().toString());
	}

	@Test
	@DisplayName("the contents of a table node whose table is hidden in developer are reported as using a hidden table")
	void tableNodeWithHiddenTable() throws Exception
	{
		IServerInternal server = (IServerInternal)mock(IServer.class, Mockito.withSettings().extraInterfaces(IServerInternal.class));
		Mockito.doReturn(server).when(serverManager).getServer("srv");
		ITable table = mock(ITable.class);
		when(table.getDataSource()).thenReturn("db:/srv/orders");
		when(table.isMarkedAsHiddenInDeveloper()).thenReturn(Boolean.TRUE);
		com.servoy.eclipse.model.extensions.IDataSourceManager dataSources = mock(com.servoy.eclipse.model.extensions.IDataSourceManager.class);
		when(dataSources.getDataSource("db:/srv/orders")).thenReturn(table);
		when(model.getDataSourceManager()).thenReturn(dataSources);
		solution.getOrCreateTableNode("db:/srv/orders").createNewFoundsetMethod(new ScriptNameValidator(), "doIt", null);

		builder.checkResource(project);

		assertTrue(messages().contains(MarkerMessages.TableMarkedAsHiddenButUsedIn.fill("db:/srv/orders", "Function ", "doIt").getText()), messages().toString());
	}
}
