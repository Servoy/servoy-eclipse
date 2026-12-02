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

package com.servoy.eclipse.model.tests.plainjunit.inmemory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.inmemory.MemServer;
import com.servoy.eclipse.model.inmemory.MemTable;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Column;
import com.servoy.j2db.persistence.ColumnInfo;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.ITableListener;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.ServerSettings;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.TableNode;
import com.servoy.j2db.query.ColumnType;
import com.servoy.j2db.util.ServoyJSONObject;

/**
 * The in memory server and its tables ({@link MemServer}, {@link MemTable}): they are loaded from the table nodes of the solution that have an in
 * memory data source and a columns definition, and are kept in the server by name. The solution and the table nodes are real persists, the project
 * and the data model manager are mocks.
 */
class MemServerTest
{
	private static final String COLUMNS = "{\"name\":\"t1\",\"tableType\":0,\"columns\":[{\"creationOrderIndex\":0,\"name\":\"id\",\"dataType\":4,\"allowNull\":false,\"flags\":1},"
		+ "{\"creationOrderIndex\":1,\"name\":\"title\",\"dataType\":12,\"length\":50,\"allowNull\":true}]}";

	private RepositoryFixture fixture;
	private Solution solution;
	private ServoyProject servoyProject;
	private IServoyModel model;
	private DataModelManager dataModelManager;

	@BeforeEach
	void setUp() throws Exception
	{
		fixture = new RepositoryFixture();
		solution = fixture.newSolution("sol");
		servoyProject = mock(ServoyProject.class);
		when(servoyProject.getSolution()).thenReturn(solution);
		when(servoyProject.getEditingSolution()).thenReturn(solution);
		model = ModelTestAccess.currentModel();
		dataModelManager = mock(DataModelManager.class);
		when(model.getDataModelManager()).thenReturn(dataModelManager);
	}

	@AfterEach
	void tearDown()
	{
		fixture.close();
	}

	private TableNode tableNode(String dataSource, String columns) throws Exception
	{
		TableNode node = solution.getOrCreateTableNode(dataSource);
		if (columns != null) node.setColumns(new ServoyJSONObject(columns, false));
		return node;
	}

	@Test
	@DisplayName("the tables of the in memory table nodes with columns are loaded, other data sources and nodes without columns are not")
	void initLoadsInMemoryTables() throws Exception
	{
		TableNode node = tableNode("mem:t1", COLUMNS);
		tableNode("mem:nocolumns", null);
		tableNode("db:/srv/other", COLUMNS);

		MemServer server = new MemServer(servoyProject);

		assertEquals(List.of("t1"), server.getTableNames(false));
		assertTrue(server.hasTable("t1"));
		assertFalse(server.hasTable("nocolumns"));
		assertFalse(server.hasTable("other"));
		MemTable table = server.getTable("t1");
		assertEquals("mem:t1", table.getDataSource());
		assertTrue(table.getExistInDB());
		assertTrue(table.isInitialized());
		assertEquals(List.of("id", "title"), table.getColumns().stream().map(Column::getName).toList());
		assertEquals(IColumnTypes.INTEGER, table.getColumn("id").getDataProviderType());
		assertEquals("t1", node.getTableName());
	}

	@Test
	@DisplayName("reloading the server drops the tables that are no longer in the solution")
	void initReloads() throws Exception
	{
		tableNode("mem:t1", COLUMNS);
		MemServer server = new MemServer(servoyProject);
		assertTrue(server.hasTable("t1"));
		solution.removeChild(solution.getTableNodes("mem:t1").next());

		server.init();

		assertFalse(server.hasTable("t1"));
		assertEquals(List.of(), server.getTableAndViewNames(false));
	}

	@Test
	@DisplayName("the server describes itself as the in memory server")
	void serverProperties() throws Exception
	{
		MemServer server = new MemServer(servoyProject);

		assertEquals("mem", server.getName());
		assertEquals("inmem", server.getDatabaseType());
		assertEquals("mem:t1", server.getTableDatasource("t1").replace("mem:/", "mem:").replace("mem://", "mem:"));
		assertSame(servoyProject, server.getServoyProject());
		assertTrue(server.isValid());
		assertEquals("", server.getConfig().getServerName());
		assertSame(ServerSettings.DEFAULT, server.getSettings());
		assertEquals(List.of(), server.getTenantColumns());
		assertTrue(server.getProcedures().isEmpty());
		assertNull(server.getProcedure("p", new Object[0]));
		assertNull(server.getServerURL());
		assertFalse(server.supportsSequenceType(1, null));
		assertFalse(server.dropTable(null));
	}

	@Test
	@DisplayName("a new table is created once per name")
	void createNewTable() throws Exception
	{
		MemServer server = new MemServer(servoyProject);

		MemTable first = server.createNewTable(null, "fresh");
		MemTable second = server.createNewTable(null, "fresh", true);

		assertSame(first, second);
		assertEquals("fresh", first.getName());
		assertEquals("mem:fresh", first.getDataSource());
		assertSame(first, server.createNewTable(null, "fresh", true, true));
		assertTrue(server.hasTable("fresh"));
		assertEquals(List.of("fresh"), server.getTableAndViewNames(true));
		assertEquals(List.of("fresh"), server.getTableAndViewNames(true, true));
		assertEquals(List.of(), server.getTableNames(false)); // not in the database yet
	}

	@Test
	@DisplayName("a copy of a table with the name of an existing table fails")
	void createNewTableDuplicate() throws Exception
	{
		MemServer server = new MemServer(servoyProject);
		MemTable existing = server.createNewTable(null, "taken");

		RepositoryException e = assertThrows(RepositoryException.class, () -> server.createNewTable(null, existing, "taken"));

		assertEquals("A table with name taken already exists", e.getMessage());
	}

	@Test
	@DisplayName("a table cannot be named after a reserved sql word")
	void createNewTableKeyword() throws Exception
	{
		MemServer server = new MemServer(servoyProject);
		MemTable source = server.createNewTable(null, "source");

		RepositoryException e = assertThrows(RepositoryException.class, () -> server.createNewTable(null, source, "select"));

		assertEquals("The name select is an reserved sql word", e.getMessage());
	}

	@Test
	@DisplayName("removing a table by name drops it and tells the listeners")
	void removeTableByName() throws Exception
	{
		tableNode("mem:t1", COLUMNS);
		MemServer server = new MemServer(servoyProject);
		MemTable table = server.getTable("t1");
		ITableListener listener = mock(ITableListener.class);
		server.addTableListener(listener);

		server.removeTable("t1");
		server.removeTable("unknown");

		assertFalse(server.hasTable("t1"));
		verify(listener).tablesRemoved(eq(server), argThat((ITable[] removed) -> removed.length == 1 && removed[0] == table), eq(true));
		server.removeTableListener(listener);
		server.createNewTable(null, "t2");
		server.removeTable("t2");
		verify(listener, org.mockito.Mockito.times(1)).tablesRemoved(any(), any(), anyBoolean());
	}

	@Test
	@DisplayName("removing a table object removes the table nodes of that table and the table itself")
	void removeTableObject() throws Exception
	{
		tableNode("mem:t1", COLUMNS);
		MemServer server = new MemServer(servoyProject);
		MemTable table = server.getTable("t1");
		FlattenedSolution flattened = mock(FlattenedSolution.class);
		when(flattened.getTableNodes(table)).thenReturn(Collections.emptyIterator());
		when(model.getFlattenedSolution()).thenReturn(flattened);
		ITableListener listener = mock(ITableListener.class);
		server.addTableListener(listener);

		assertNull(server.removeTable(table));
		assertNull(server.removeTable((ITable)null));

		assertFalse(server.hasTable("t1"));
		verify(listener).tablesRemoved(eq(server), any(), eq(true));
	}

	@Test
	@DisplayName("refreshing a table loads it again from the table node, an unknown table is ignored")
	void refreshTable() throws Exception
	{
		tableNode("mem:t1", COLUMNS);
		MemServer server = new MemServer(servoyProject);
		MemTable before = server.getTable("t1");

		server.refreshTable("t1");
		server.refreshTable("unknown");

		MemTable after = server.getTable("t1");
		assertNotNull(after);
		assertNotSame(before, after);
		assertEquals(List.of("id", "title"), after.getColumns().stream().map(Column::getName).toList());
	}

	@Test
	@DisplayName("syncing a table creates the column info of the columns without one and writes it through the data model manager")
	void syncTableObjWithDB() throws Exception
	{
		MemServer server = new MemServer(servoyProject);
		MemTable table = server.createNewTable(null, "fresh");
		Column plain = table.createNewColumn(null, "plain", ColumnType.getInstance(IColumnTypes.TEXT, 20, 0), true);
		Column withInfo = table.createNewColumn(null, "info", ColumnType.getInstance(IColumnTypes.TEXT, 20, 0), true);
		withInfo.setColumnInfo(mock(ColumnInfo.class));

		assertNull(server.syncTableObjWithDB(table, true, false));

		verify(dataModelManager).createNewColumnInfo(plain, true);
		verify(dataModelManager, never()).createNewColumnInfo(withInfo, true);
		verify(dataModelManager).updateAllColumnInfo(table);
	}

	@Test
	@DisplayName("a table whose column info was not loaded yet gets it loaded when it is asked for")
	void getTableLoadsColumnInfo() throws Exception
	{
		MemServer server = new MemServer(servoyProject);
		MemTable table = server.createNewTable(null, "fresh");
		assertFalse(table.isInitialized());

		assertSame(table, server.getTable("fresh"));

		verify(dataModelManager).loadAllColumnInfo(table);
		assertTrue(table.isInitialized());
		assertNull(server.getTable("unknown"));
	}

	@Test
	@DisplayName("a table is changed when it differs from the stored columns of its table node, or when it has no table node")
	void isChanged() throws Exception
	{
		tableNode("mem:t1", COLUMNS);
		MemServer server = new MemServer(servoyProject);
		MemTable stored = server.getTable("t1");
		MemTable unsaved = server.createNewTable(null, "unsaved");

		when(dataModelManager.serializeTable(stored, false)).thenReturn(COLUMNS);
		assertFalse(stored.isChanged());

		when(dataModelManager.serializeTable(stored, false)).thenReturn(COLUMNS.replace("\"length\":50", "\"length\":60"));
		assertTrue(stored.isChanged());

		assertTrue(unsaved.isChanged());
	}

	@Test
	@DisplayName("setting the columns of a table stores them in the table node of the editing solution")
	void setColumns() throws Exception
	{
		MemServer server = new MemServer(servoyProject);
		MemTable table = server.createNewTable(null, "fresh");

		table.setColumns(COLUMNS);

		assertTrue(table.getExistInDB());
		TableNode node = solution.getTableNodes("mem:fresh").next();
		assertEquals(new ServoyJSONObject(COLUMNS, false).toString(), node.getColumns().toString());
		assertSame(servoyProject, table.getServoyProject());
	}

	@Test
	@DisplayName("a column that already exists cannot be created again")
	void duplicateColumn() throws Exception
	{
		MemServer server = new MemServer(servoyProject);
		MemTable table = server.createNewTable(null, "fresh");
		table.createNewColumn(null, "id", ColumnType.getInstance(IColumnTypes.INTEGER, 0, 0), false);

		RepositoryException e = assertThrows(RepositoryException.class,
			() -> table.createNewColumn(null, "id", ColumnType.getInstance(IColumnTypes.INTEGER, 0, 0), false));

		assertTrue(e.getMessage().contains("with name id already exists"), e.getMessage());
	}

	@Test
	@DisplayName("a column is removed from the table")
	void removeColumn() throws Exception
	{
		MemServer server = new MemServer(servoyProject);
		MemTable table = server.createNewTable(null, "fresh");
		Column id = table.createNewColumn(null, "id", ColumnType.getInstance(IColumnTypes.INTEGER, 0, 0), false);

		table.removeColumn(id);

		assertNull(table.getColumn("id"));
	}

	@Test
	@DisplayName("a table is identified by its server and name, and describes itself")
	void tableIdentity() throws Exception
	{
		MemServer server = new MemServer(servoyProject);
		MemServer otherServer = new MemServer(servoyProject);
		MemTable table = server.createNewTable(null, "fresh");

		assertEquals(table, server.createNewTable(null, "fresh"));
		assertFalse(table.equals(otherServer.createNewTable(null, "fresh")));
		assertFalse(table.equals("fresh"));
		assertEquals("fresh".hashCode(), table.hashCode());
		assertSame(server, table.getParent());
		assertEquals("fresh", table.getSQLName());
		assertEquals("mem", table.getServerName());
		assertNull(table.getCatalog());
		assertNull(table.getSchema());
		assertTrue(table.getIndexes().isEmpty());
		assertFalse(table.isMarkedAsMetaData());
		assertFalse(table.isMarkedAsHiddenInDeveloper());
		assertFalse(table.isTableInvalidInDeveloperBecauseNoPk());
	}
}
