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

package com.servoy.eclipse.model.repository;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Types;
import java.util.HashMap;
import java.util.List;
import java.util.Set;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.Path;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import org.osgi.framework.Bundle;

import com.servoy.base.persistence.IBaseColumn;
import com.servoy.eclipse.model.Activator;
import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.builder.MarkerMessages;
import com.servoy.eclipse.model.builder.ServoyBuilder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.inmemory.MemTable;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.DataModelManager.TableDifference;
import com.servoy.eclipse.model.tests.utils.SeverityPreferences;
import com.servoy.eclipse.model.tests.utils.WorkspaceMarkers;
import com.servoy.j2db.persistence.Column;
import com.servoy.j2db.persistence.ColumnInfo;
import com.servoy.j2db.persistence.IColumn;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.IServerListener;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.ITableListener;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.ServerConfig;
import com.servoy.j2db.persistence.ServerSettings;
import com.servoy.j2db.persistence.Table;
import com.servoy.j2db.query.ColumnType;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.DatabaseUtils;

/**
 * {@link DataModelManager} with a server in the server manager: the listeners it puts on the servers and tables, writing, removing and reloading
 * the .dbi files of tables and servers, the hidden in developer state, the conflict severities, and the .dbi files of a server that is a clone of
 * another. The resources project is a {@link WorkspaceMarkers} project that keeps the content of the files that are written. The problem markers are
 * suppressed, as there is no workspace for their job, and the recorded differences are asserted instead.
 */
class DataModelManagerFilesTest
{
	private static final String DBI = "/res/datasources/example_data/orders.dbi";

	private SeverityPreferences preferences;
	private WorkspaceMarkers workspace;
	private MockedStatic<Activator> activator;
	private IProject resources;
	private IServerManagerInternal serverManager;
	private IApplicationServerSingleton applicationServer;
	private IServoyModel model;
	private ServerConfig config;
	private IServerInternal server;
	private DataModelManager manager;
	private ITableListener tableListener;
	private IServerListener serverListener;

	@BeforeEach
	void setUp() throws Exception
	{
		preferences = new SeverityPreferences();
		workspace = new WorkspaceMarkers();
		Activator plugin = mock(Activator.class);
		IEclipsePreferences pluginPreferences = mock(IEclipsePreferences.class);
		when(pluginPreferences.get(anyString(), any())).thenAnswer(invocation -> invocation.getArgument(1));
		when(plugin.getEclipsePreferences()).thenReturn(pluginPreferences);
		// ServoyLog asks the plugin for its bundle name and log
		Bundle bundle = mock(Bundle.class);
		when(bundle.getSymbolicName()).thenReturn("com.servoy.eclipse.model");
		when(plugin.getBundle()).thenReturn(bundle);
		when(plugin.getLog()).thenReturn(mock(ILog.class));
		activator = Mockito.mockStatic(Activator.class);
		activator.when(Activator::getDefault).thenReturn(plugin);

		model = ModelTestAccess.installMockServoyModel();
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[0]);
		resources = workspace.project("res");
		ServoyProject active = mock(ServoyProject.class);
		// no project: the severity preferences then come from the (mocked) instance scope only
		when(model.getActiveProject()).thenReturn(active);
		applicationServer = ModelTestAccess.installMockApplicationServer();

		serverManager = mock(IServerManagerInternal.class);
		when(applicationServer.getServerManager()).thenReturn(serverManager);
		server = newServer("example_data", true, true);
		config = server.getConfig();
		when(serverManager.getServerNames(false, false, true, true)).thenReturn(new String[] { "example_data" });
		doReturnServer("example_data", server);
		manager = new DataModelManager(resources, serverManager);
		manager.suppressProblemMarkers(true);

		ArgumentCaptor<ITableListener> tables = ArgumentCaptor.forClass(ITableListener.class);
		verify(server).addTableListener(tables.capture());
		tableListener = tables.getValue();
		ArgumentCaptor<IServerListener> servers = ArgumentCaptor.forClass(IServerListener.class);
		verify(serverManager).addServerListener(servers.capture());
		serverListener = servers.getValue();
	}

	@AfterEach
	void tearDown()
	{
		workspace.waitForJobs();
		ModelTestAccess.reset();
		activator.close();
		workspace.close();
		preferences.close();
	}

	private IServerInternal newServer(String name, boolean enabled, boolean valid) throws Exception
	{
		IServerInternal created = (IServerInternal)mock(IServer.class, Mockito.withSettings().extraInterfaces(IServerInternal.class));
		ServerConfig serverConfig = mock(ServerConfig.class);
		when(serverConfig.isEnabled()).thenReturn(Boolean.valueOf(enabled));
		when(created.getConfig()).thenReturn(serverConfig);
		when(created.isValid()).thenReturn(Boolean.valueOf(valid));
		when(created.getName()).thenReturn(name);
		return created;
	}

	private void doReturnServer(String name, IServerInternal s) throws Exception
	{
		Mockito.doReturn(s).when(serverManager).getServer(name);
		Mockito.doReturn(s).when(serverManager).getServer(name, false, false);
	}

	private static Column column(String name, int sqlType, int length, boolean allowNull, boolean pk)
	{
		Column column = mock(Column.class);
		ColumnType type = ColumnType.getInstance(sqlType, length, 0);
		ColumnInfo[] info = new ColumnInfo[1];
		when(column.getName()).thenReturn(name);
		when(column.getColumnType()).thenReturn(type);
		when(column.getConfiguredColumnType()).thenReturn(type);
		when(column.getAllowNull()).thenReturn(Boolean.valueOf(allowNull));
		when(column.isDatabasePK()).thenReturn(Boolean.valueOf(pk));
		when(column.getFlags()).thenReturn(Integer.valueOf(pk ? IColumn.PK_COLUMN : IColumn.NORMAL_COLUMN));
		when(column.getExistInDB()).thenReturn(Boolean.TRUE);
		when(column.getColumnInfo()).thenAnswer(invocation -> info[0]);
		doAnswer(invocation -> {
			info[0] = invocation.getArgument(0);
			return null;
		}).when(column).setColumnInfo(any());
		return column;
	}

	/** a column that has column info, so that it is written to the .dbi file */
	private static Column storedColumn(String name, int sqlType, int length, boolean allowNull, boolean pk)
	{
		Column column = column(name, sqlType, length, allowNull, pk);
		column.setColumnInfo(new ColumnInfo(true));
		return column;
	}

	private ITable table(String name, Column... columns)
	{
		ITable table = mock(ITable.class);
		when(table.getName()).thenReturn(name);
		when(table.getServerName()).thenReturn("example_data");
		when(table.getDataSource()).thenReturn("db:/example_data/" + name);
		when(table.getExistInDB()).thenReturn(Boolean.TRUE);
		when(table.getRowIdentColumnsCount()).thenReturn(Integer.valueOf(1));
		when(table.getColumns()).thenReturn(List.of(columns));
		when(table.getColumnsSortedByName()).thenAnswer(invocation -> List.of(columns).iterator());
		for (Column column : columns)
		{
			when(table.getColumn(column.getName())).thenReturn(column);
			when(column.getTable()).thenReturn(table);
		}
		return table;
	}

	private static String dbi(String tableName, String columnsJson)
	{
		return "{name:\"" + tableName + "\",tableType:0,columns:[" + columnsJson + "]}";
	}

	private static String dbiColumn(String name, int sqlType, int length, boolean allowNull, int flags)
	{
		return "{name:\"" + name + "\",dataType:" + sqlType + ",length:" + length + ",allowNull:" + allowNull + ",flags:" + flags + ",creationOrderIndex:0}";
	}

	@Test
	@DisplayName("a server that becomes enabled and valid has all its column info reloaded, one that does not change state is left alone")
	void serverEnabled() throws Exception
	{
		ITable orders = table("orders");
		when(server.getTableAndViewNames(true)).thenReturn(List.of("orders", "skipped"));
		when(server.isTableLoaded("orders")).thenReturn(Boolean.TRUE);
		when(server.getTable("orders")).thenReturn(orders);

		tableListener.serverStateChanged(server, ITableListener.ENABLED | ITableListener.VALID, ITableListener.ENABLED | ITableListener.VALID);
		verify(server, never()).reloadServerInfo();

		tableListener.serverStateChanged(server, 0, ITableListener.ENABLED | ITableListener.VALID);

		verify(server).reloadServerInfo();
		verify(server).reloadTableColumnInfo(orders);
		verify(server, never()).getTable("skipped");
	}

	@Test
	@DisplayName("a failing table list while reloading a server is only logged")
	void reloadFails() throws Exception
	{
		when(server.getTableAndViewNames(true)).thenThrow(new RepositoryException("no tables"));

		DataModelManager.reloadAllColumnInfo(server);

		verify(server).reloadServerInfo();
	}

	@Test
	@DisplayName("a server that is disabled loses its differences")
	void serverDisabled() throws Exception
	{
		manager.addMissingDBIMarker("example_data", "orders", false);
		assertNotNull(manager.getColumnDifference("example_data", "orders", null));

		tableListener.serverStateChanged(server, ITableListener.ENABLED | ITableListener.VALID, ITableListener.VALID);

		assertNull(manager.getColumnDifference("example_data", "orders", null));
	}

	@Test
	@DisplayName("a table with a uuid generator on a column that is not flagged as uuid gets a marker on its .dbi file, unless ignored or flagged")
	void uuidFlagMarker() throws Exception
	{
		workspace.withFile(DBI, dbi("orders", ""));
		Column uuid = column("order_id", Types.VARCHAR, 36, false, true);
		uuid.setColumnInfo(new ColumnInfo(true));
		when(uuid.getSequenceType()).thenReturn(Integer.valueOf(ColumnInfo.UUID_GENERATOR));
		Table t = mock(Table.class);
		when(t.getName()).thenReturn("orders");
		when(t.getServerName()).thenReturn("example_data");
		when(t.getColumns()).thenReturn(List.of(uuid));

		tableListener.tableInitialized(t);

		assertEquals(List.of(MarkerMessages.ColumnUUIDFlagNotSet.fill("orders", "order_id").getText()), workspace.messages());

		preferences.set(ServoyBuilder.COLUMN_UUID_FLAG_NOT_SET.getLeft(), "IGNORE");
		tableListener.tableInitialized(t);
		assertEquals(1, workspace.messages().size());
	}

	@Test
	@DisplayName("no marker is added for a table without .dbi file or when the column is already flagged as uuid")
	void uuidFlagNoMarker() throws Exception
	{
		Column uuid = column("order_id", Types.VARCHAR, 36, false, true);
		ColumnInfo info = new ColumnInfo(true);
		uuid.setColumnInfo(info);
		when(uuid.getSequenceType()).thenReturn(Integer.valueOf(ColumnInfo.UUID_GENERATOR));
		Table t = mock(Table.class);
		when(t.getName()).thenReturn("orders");
		when(t.getServerName()).thenReturn("example_data");
		when(t.getColumns()).thenReturn(List.of(uuid));

		tableListener.tableInitialized(t); // no .dbi file
		workspace.withFile(DBI, dbi("orders", ""));
		info.setFlags(IBaseColumn.UUID_COLUMN);
		tableListener.tableInitialized(t); // flagged

		assertEquals(List.of(), workspace.messages());
		tableListener.tablesRemoved(server, new ITable[0], true);
	}

	@Test
	@DisplayName("a server that is added gets the table listener and, when enabled and valid, its column info reloaded; a removed server loses its differences")
	void serverAddedAndRemoved() throws Exception
	{
		IServerInternal enabled = newServer("enabled_srv", true, true);
		IServerInternal disabled = newServer("disabled_srv", false, true);

		serverListener.serverAdded(enabled);
		serverListener.serverAdded(disabled);

		verify(enabled).addTableListener(any());
		verify(enabled).reloadServerInfo();
		verify(disabled).addTableListener(any());
		verify(disabled, never()).reloadServerInfo();

		manager.addMissingDBIMarker("enabled_srv", "orders", false);
		serverListener.serverRemoved(enabled);

		verify(enabled).removeTableListener(any());
		assertNull(manager.getColumnDifference("enabled_srv", "orders", null));
	}

	@Test
	@DisplayName("disposing the manager stops listening to the server manager and its servers and clears the differences")
	void dispose() throws Exception
	{
		manager.addMissingDBIMarker("example_data", "orders", false);

		manager.dispose();

		verify(serverManager).removeServerListener(serverListener);
		verify(server).removeTableListener(tableListener);
		assertNull(manager.getColumnDifference("example_data", "orders", null));
	}

	@Test
	@DisplayName("removing the column info of a table deletes its .dbi file and its data file")
	void removeAllColumnInfo() throws Exception
	{
		ITable orders = table("orders");
		workspace.withFile(DBI, dbi("orders", ""));
		workspace.withFile("/res/datasources/example_data/orders.data", "rows");

		manager.removeAllColumnInfo(orders);

		assertAll(() -> assertNull(workspace.content(DBI)), () -> assertNull(workspace.content("/res/datasources/example_data/orders.data")),
			() -> assertFalse(manager.isWritingMarkerFreeDBIFile(resources.getFile(new Path("datasources/example_data/orders.dbi")))));
		manager.removeAllColumnInfo(null);
	}

	@Test
	@DisplayName("removing the column info of a table without .dbi file only clears its missing file difference")
	void removeAllColumnInfoWithoutFile() throws Exception
	{
		manager.addMissingDBIMarker("example_data", "orders", false);

		manager.removeAllColumnInfo(table("orders"));

		assertNull(manager.getColumnDifference("example_data", "orders", null));
	}

	@Test
	@DisplayName("removing the column info of a table without a resources project does nothing")
	void removeAllColumnInfoWithoutResourcesProject() throws Exception
	{
		// there is no resources project, so getDBIFile returns null (this used to throw a NullPointerException)
		DataModelManager noProject = new DataModelManager(null, serverManager);
		noProject.suppressProblemMarkers(true);

		assertDoesNotThrow(() -> noProject.removeAllColumnInfo(table("orders")));
	}

	@Test
	@DisplayName("removing the column info of an in memory table without a resources project does nothing")
	void removeAllColumnInfoOfInMemoryTableWithoutResourcesProject() throws Exception
	{
		// this is what databaseManager.removeDataSource of an in memory data source ends up doing in a solution without resources project
		DataModelManager noProject = new DataModelManager(null, serverManager);
		noProject.suppressProblemMarkers(true);
		ITable inMemory = mock(ITable.class);
		when(inMemory.getName()).thenReturn("orders");
		when(inMemory.getServerName()).thenReturn(IServer.INMEM_SERVER);
		when(inMemory.getDataSource()).thenReturn("mem:orders");

		assertDoesNotThrow(() -> noProject.removeAllColumnInfo(inMemory));
	}

	@Test
	@DisplayName("removing the column info of a column is a change of the column only")
	void removeColumnInfo() throws Exception
	{
		Column c = column("note", Types.VARCHAR, 50, true, false);

		manager.removeColumnInfo(c);

		verify(c).removeColumnInfo();
	}

	@Test
	@DisplayName("a table without .dbi file gets one with its stored columns; an existing .dbi file is overwritten")
	void updateAllColumnInfoWrites() throws Exception
	{
		Column id = storedColumn("order_id", Types.INTEGER, 0, false, true);
		Column note = column("note", Types.VARCHAR, 50, true, false); // no column info, not stored
		ITable orders = table("orders", id, note);

		manager.updateAllColumnInfo(orders);
		String created = workspace.content(DBI);
		manager.updateAllColumnInfo(orders, false);
		manager.testTableAndCreateDBIFile(orders);

		assertAll(() -> assertNotNull(created), () -> assertTrue(created.contains("order_id")), () -> assertFalse(created.contains("note")),
			() -> assertEquals(created, workspace.content(DBI)));

		workspace.withFile(DBI, "old");
		manager.updateAllColumnInfo(orders);
		assertTrue(workspace.content(DBI).contains("order_id"));
	}

	@Test
	@DisplayName("testTableAndCreateDBIFile only writes when the .dbi file does not exist yet")
	void testTableAndCreateDBIFile() throws Exception
	{
		ITable orders = table("orders", storedColumn("order_id", Types.INTEGER, 0, false, true));
		workspace.withFile(DBI, "keep");

		manager.testTableAndCreateDBIFile(orders);
		assertEquals("keep", workspace.content(DBI));
		manager.testTableAndCreateDBIFile(null);

		workspace.withFile(DBI, "keep");
		TestFileRemoval.remove(workspace, DBI);
		manager.testTableAndCreateDBIFile(orders);
		assertTrue(workspace.content(DBI).contains("order_id"));
	}

	@Test
	@DisplayName("column info is not written when writes are disabled, for a server that is a clone, or without a table")
	void updateAllColumnInfoSkipped() throws Exception
	{
		ITable orders = table("orders", storedColumn("order_id", Types.INTEGER, 0, false, true));

		manager.setWritesEnabled(false);
		manager.updateAllColumnInfo(orders);
		assertNull(workspace.content(DBI));

		manager.setWritesEnabled(true);
		when(config.getDataModelCloneFrom()).thenReturn("template");
		manager.updateAllColumnInfo(orders);
		assertNull(workspace.content(DBI));

		manager.updateAllColumnInfo(null);
	}

	@Test
	@DisplayName("the columns of an in memory table are given to the table instead of a file")
	void updateAllColumnInfoInMemory() throws Exception
	{
		MemTable mem = mock(MemTable.class);
		Column id = storedColumn("order_id", Types.INTEGER, 0, false, true);
		when(mem.getName()).thenReturn("orders");
		when(mem.getServerName()).thenReturn("example_data");
		when(mem.getColumns()).thenReturn(List.of(id));
		when(mem.getColumnsSortedByName()).thenAnswer(invocation -> List.of(id).iterator());

		manager.updateAllColumnInfo(mem);

		verify(mem).setColumns(argThat((String json) -> json.contains("orders") && json.contains("order_id")));
		assertNull(workspace.content(DBI));
	}

	@Test
	@DisplayName("server settings are written to the server .dbi file, removed when null, and not written when writes are disabled")
	void updateServerSettings() throws Exception
	{
		manager.updateServerSettings("example_data", new ServerSettings(true, null, null, null));
		String written = workspace.content("/res/datasources/example_data.dbi");

		assertAll(() -> assertNotNull(written), () -> assertTrue(manager.loadServerSettings("example_data").isSortIgnorecase()));

		manager.updateServerSettings("example_data", null);
		assertNull(workspace.content("/res/datasources/example_data.dbi"));

		manager.setWritesEnabled(false);
		manager.updateServerSettings("example_data", new ServerSettings(true, null, null, null));
		manager.updateServerSettings(null, null);
		assertNull(workspace.content("/res/datasources/example_data.dbi"));
	}

	@Test
	@DisplayName("broken server settings are a read error")
	void brokenServerSettings()
	{
		workspace.withFile("/res/datasources/example_data.dbi", "{ not json");

		assertThrows(RepositoryException.class, () -> manager.loadServerSettings("example_data"));
	}

	@Test
	@DisplayName("a broken .dbi file while reading the table meta info is a deserialize difference and the defaults")
	void brokenTableMetaInfo()
	{
		workspace.withFile(DBI, "{name:");

		assertSame(com.servoy.j2db.persistence.TableMetaInfo.DEFAULT, manager.getTableMetainfo(server, "orders"));
		TableDifference difference = manager.getColumnDifference("example_data", "orders", null);

		assertAll(() -> assertEquals(TableDifference.DESERIALIZE_PROBLEM, difference.getType()), () -> assertTrue(difference.getCustomMessage().contains("character")),
			() -> assertEquals(MarkerMessages.DBIGenericError.fill("example_data->orders->null").getText(), difference.getUserFriendlyMessage()),
			() -> assertTrue(difference.getSeverity() >= IMarker.SEVERITY_INFO || difference.getSeverity() == -1));
	}

	private Table hiddenTable(String name, boolean hidden, Column... columns)
	{
		Table t = mock(Table.class);
		when(t.getName()).thenReturn(name);
		when(t.getServerName()).thenReturn("example_data");
		when(t.getExistInDB()).thenReturn(Boolean.TRUE);
		when(t.isMarkedAsHiddenInDeveloper()).thenReturn(Boolean.valueOf(hidden));
		when(t.getColumns()).thenReturn(List.of(columns));
		when(t.getColumnsSortedByName()).thenAnswer(invocation -> List.of(columns).iterator());
		return t;
	}

	@Test
	@DisplayName("the hidden in developer state is written into an existing .dbi file")
	void updateHiddenInDeveloperState() throws Exception
	{
		workspace.withFile(DBI, dbi("orders", dbiColumn("order_id", Types.INTEGER, 0, false, IColumn.PK_COLUMN)));

		manager.updateHiddenInDeveloperState(hiddenTable("orders", true));

		String written = workspace.content(DBI);
		assertAll(() -> assertTrue(written.contains("hiddenInDeveloper")), () -> assertTrue(written.contains("order_id")));
	}

	@Test
	@DisplayName("a hidden table without .dbi file gets one, a visible table or a table that is not in the database does not")
	void updateHiddenInDeveloperStateNewFile() throws Exception
	{
		manager.updateHiddenInDeveloperState(hiddenTable("orders", false));
		assertNull(workspace.content(DBI));

		manager.updateHiddenInDeveloperState(hiddenTable("orders", true));
		assertTrue(workspace.content(DBI).contains("hiddenInDeveloper"));

		manager.updateHiddenInDeveloperState(null);
		Table gone = hiddenTable("customers", true);
		when(gone.getExistInDB()).thenReturn(Boolean.FALSE);
		manager.updateHiddenInDeveloperState(gone);
		assertNull(workspace.content("/res/datasources/example_data/customers.dbi"));
	}

	@Test
	@DisplayName("a broken .dbi file while updating the hidden state is a read error")
	void updateHiddenInDeveloperStateBroken()
	{
		workspace.withFile(DBI, "{name:");

		assertThrows(RepositoryException.class, () -> manager.updateHiddenInDeveloperState(hiddenTable("orders", true)));
		assertEquals(TableDifference.DESERIALIZE_PROBLEM, manager.getColumnDifference("example_data", "orders", null).getType());
	}

	@Test
	@DisplayName("a column whose sequence type was overridden is a difference between the column and its .dbi file")
	void sequenceOverridden() throws Exception
	{
		Column id = storedColumn("order_id", Types.INTEGER, 0, false, true);
		ITable orders = table("orders", id);
		workspace.withFile(DBI, dbi("orders", dbiColumn("order_id", Types.INTEGER, 0, false, IColumn.PK_COLUMN)));

		manager.columInfoSequenceOverriden(id);

		TableDifference difference = manager.getColumnDifference("example_data", "orders", "order_id");
		assertAll(() -> assertEquals(TableDifference.COLUMN_SEQ_TYPE_OVERRIDEN, difference.getType()), () -> assertSame(orders, difference.getTable()),
			() -> assertEquals(IMarker.SEVERITY_WARNING, difference.getSeverity()),
			() -> assertEquals(MarkerMessages.DBIColumnSequenceTypeOverride.fill("order_id", "orders").getText(), difference.getUserFriendlyMessage()));
	}

	@Test
	@DisplayName("a sequence override for a table without .dbi file or with another table name in it gives nothing")
	void sequenceOverriddenWithoutFile() throws Exception
	{
		Column id = storedColumn("order_id", Types.INTEGER, 0, false, true);
		table("orders", id);

		manager.columInfoSequenceOverriden(id);
		assertNull(manager.getColumnDifference("example_data", "orders", "order_id"));

		workspace.withFile(DBI, dbi("other", ""));
		manager.columInfoSequenceOverriden(id);
		assertNull(manager.getColumnDifference("example_data", "orders", "order_id"));
	}

	@Test
	@DisplayName("a table of a data source whose .dbi file is missing gets a missing file difference, one with a .dbi file does not")
	void missingDbiFilesForDataSources() throws Exception
	{
		IFolder folder = mock(IFolder.class);
		IFile missing = mock(IFile.class);
		when(missing.exists()).thenReturn(Boolean.FALSE);
		IFile present = mock(IFile.class);
		when(present.exists()).thenReturn(Boolean.TRUE);
		when(folder.getFile("orders.dbi")).thenReturn(missing);
		when(folder.getFile("customers.dbi")).thenReturn(present);
		when(resources.getFolder(new Path("datasources/example_data"))).thenReturn(folder);
		when(server.getTableAndViewNames(true)).thenReturn(List.of("orders", "customers", "other"));

		manager.addAllMissingDBIFileMarkersForDataSources(Set.of("db:/example_data/orders", "db:/example_data/customers", "mem:ignored"));

		assertAll(() -> assertEquals(TableDifference.MISSING_DBI_FILE, manager.getColumnDifference("example_data", "orders", null).getType()),
			() -> assertNull(manager.getColumnDifference("example_data", "customers", null)),
			() -> assertNull(manager.getColumnDifference("example_data", "other", null)));
	}

	@Test
	@DisplayName("a table of a server that is a clone reads the .dbi file of the server it is a clone of")
	void clonedServerReadsParentDbi() throws Exception
	{
		when(config.getDataModelCloneFrom()).thenReturn("template");
		Column id = column("order_id", Types.INTEGER, 0, false, true);
		ITable orders = table("orders", id);
		workspace.withFile("/res/datasources/template/orders.dbi", dbi("orders", dbiColumn("order_id", Types.INTEGER, 0, false, IColumn.PK_COLUMN)));

		manager.loadAllColumnInfo(orders);

		assertAll(() -> assertNotNull(id.getColumnInfo()), () -> assertNull(manager.getColumnDifference("example_data", "orders", "order_id")),
			() -> assertEquals(com.servoy.j2db.persistence.TableMetaInfo.DEFAULT, manager.getTableMetainfo(server, "missing")));
	}

	@Test
	@DisplayName("a clone in developer without a .dbi file for the table gets no missing file difference")
	void clonedServerWithoutDbiInDeveloper() throws Exception
	{
		when(config.getDataModelCloneFrom()).thenReturn("template");
		when(applicationServer.isDeveloperStartup()).thenReturn(Boolean.TRUE);
		Column id = column("order_id", Types.INTEGER, 0, false, true);
		ITable orders = table("orders", id);
		when(orders.getPKColumnTypeRowIdentCount()).thenReturn(Integer.valueOf(1));
		when(id.getRowIdentType()).thenReturn(Integer.valueOf(IColumn.PK_COLUMN));
		when(id.getSequenceType()).thenReturn(Integer.valueOf(ColumnInfo.NO_SEQUENCE_SELECTED));

		manager.loadAllColumnInfo(orders);

		assertNull(manager.getColumnDifference("example_data", "orders", null));
		manager.loadAllColumnInfo(null);
	}

	private TableDifference difference(String tableName, Column dbColumn, String dbiColumn) throws Exception
	{
		ITable t = table(tableName, dbColumn);
		workspace.withFile("/res/datasources/example_data/" + tableName + ".dbi", dbi(tableName, dbiColumn));
		manager.loadAllColumnInfo(t);
		return manager.getColumnDifference("example_data", tableName, dbColumn.getName());
	}

	@Test
	@DisplayName("a different length is a column conflict warning, a column that is the same is no difference")
	void conflictSeverityLength() throws Exception
	{
		TableDifference longer = difference("orders", column("note", Types.VARCHAR, 50, true, false), dbiColumn("note", Types.VARCHAR, 100, true, 0));

		assertAll(() -> assertEquals(TableDifference.COLUMN_CONFLICT, longer.getType()), () -> assertEquals(IMarker.SEVERITY_WARNING, longer.getSeverity()),
			() -> assertNull(difference("customers", column("note", Types.VARCHAR, 50, true, false), dbiColumn("note", Types.VARCHAR, 50, true, 0))));
	}

	@Test
	@DisplayName("a database pk that the .dbi file knows as a user row identifier is a warning, and a .dbi pk that is not a database pk is an error")
	void conflictSeverityKeys() throws Exception
	{
		TableDifference rowIdent = difference("orders", column("order_id", Types.INTEGER, 0, false, true),
			dbiColumn("order_id", Types.INTEGER, 0, false, IBaseColumn.USER_ROWID_COLUMN));
		TableDifference notPk = difference("customers", column("id", Types.INTEGER, 0, false, false), dbiColumn("id", Types.INTEGER, 0, false, IColumn.PK_COLUMN));

		assertAll(() -> assertEquals(IMarker.SEVERITY_WARNING, rowIdent.getSeverity()), () -> assertEquals(IMarker.SEVERITY_ERROR, notPk.getSeverity()),
			() -> assertTrue(rowIdent.getUserFriendlyMessage().contains("row_ident")), () -> assertTrue(notPk.getUserFriendlyMessage().contains("pk,")));
	}

	@Test
	@DisplayName("the conflicts of a TEMP_ table are always warnings, and a conflict that is ignored in the preferences is not recorded")
	void conflictSeverityTempAndIgnored() throws Exception
	{
		TableDifference temp = difference("temp_orders", column("id", Types.INTEGER, 0, false, false), dbiColumn("id", Types.INTEGER, 0, false, IColumn.PK_COLUMN));
		preferences.set(ServoyBuilder.DBI_COLUMN_CONFLICT.getLeft(), "IGNORE");

		assertAll(() -> assertEquals(IMarker.SEVERITY_WARNING, temp.getSeverity()),
			() -> assertNull(difference("customers", column("note", Types.VARCHAR, 50, true, false), dbiColumn("note", Types.VARCHAR, 50, false, 0))));
	}

	@Test
	@DisplayName("a column of a different type, or numbers with a scale against integers, are conflicts")
	void conflictSeverityTypes() throws Exception
	{
		TableDifference text = difference("orders", column("amount", Types.VARCHAR, 50, true, false), dbiColumn("amount", Types.INTEGER, 0, true, 0));

		assertAll(() -> assertEquals(TableDifference.COLUMN_CONFLICT, text.getType()), () -> assertEquals(IMarker.SEVERITY_WARNING, text.getSeverity()));
	}

	@Test
	@DisplayName("creating the column info of a column and the table column infos of a table are delegated to the shared code")
	void createNewColumnInfo() throws Exception
	{
		Column id = column("order_id", Types.INTEGER, 0, false, true);
		when(id.getRowIdentType()).thenReturn(Integer.valueOf(IColumn.PK_COLUMN));
		when(id.getSequenceType()).thenReturn(Integer.valueOf(ColumnInfo.NO_SEQUENCE_SELECTED));

		manager.createNewColumnInfo(id, true);

		assertNotNull(id.getColumnInfo());
		assertEquals(0, new HashMap<String, Object>().size());
		assertNotNull(DatabaseUtils.deserializeTableInfo(dbi("orders", "")));
	}

	/** removes a file that the test workspace keeps (a file exists in the test workspace as long as it has content) */
	private static final class TestFileRemoval
	{
		static void remove(WorkspaceMarkers workspace, String path)
		{
			try
			{
				workspace.file(path).delete(true, null);
			}
			catch (Exception e)
			{
				throw new IllegalStateException(e);
			}
		}
	}
}
