package com.servoy.eclipse.cypress.headless;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.servoy.j2db.persistence.Column;
import com.servoy.j2db.persistence.ColumnInfo;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.IValidateName;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.query.ColumnType;

/** {@link CypressFormTestRunner#createTableFromColumnInfo}: creating an in-memory test table from the .dbi content. */
class CypressFormTestRunnerCreateTableTest
{
	private final CypressFormTestRunner runner = new CypressFormTestRunner();
	private final List<Column> columns = new ArrayList<>();
	private IServerInternal server;
	private ITable table;

	@BeforeEach
	void setUp() throws Exception
	{
		table = mock(ITable.class);
		doAnswer(invocation -> {
			Column column = new Column(table, invocation.getArgument(1), invocation.getArgument(2), false);
			columns.add(column);
			return column;
		}).when(table).createNewColumn(any(IValidateName.class), anyString(), any(ColumnType.class));
		doReturn("orders-table").when(table).toString();

		server = mock(IServerInternal.class);
		doReturn(table).when(server).createNewTable(any(IValidateName.class), eq("orders"), anyBoolean(), anyBoolean());
		doReturn(Boolean.TRUE).when(server).supportsSequenceType(anyInt(), any());
		doReturn("servoy_test").when(server).getName();
	}

	private static String dbi(String tableName, String columnsJson)
	{
		return "{\"name\":\"" + tableName + "\",\"tableType\":0,\"hiddenInDeveloper\":true,\"columns\":[" + columnsJson + "]}";
	}

	private static String column(String name, int order, int flags, Integer autoEnterSubType)
	{
		return "{\"name\":\"" + name + "\",\"creationOrderIndex\":" + order + ",\"dataType\":4,\"allowNull\":" + (flags == 0) + ",\"flags\":" + flags +
			(autoEnterSubType == null ? "" : ",\"autoEnterType\":" + ColumnInfo.SEQUENCE_AUTO_ENTER + ",\"autoEnterSubType\":" + autoEnterSubType) + "}";
	}

	@Test
	void corruptDbi_isReported()
	{
		String problems = runner.createTableFromColumnInfo(server, "orders", "{not json");
		assertTrue(problems.startsWith("Corrupt .dbi file: "), problems);
		verifyNoInteractions(server);
	}

	@Test
	void dbiForAnotherTable_isReported()
	{
		assertEquals("Table name does not match dbi file name for orders",
			runner.createTableFromColumnInfo(server, "orders", dbi("customers", column("id", 0, 1, null))));
		verifyNoInteractions(server);
	}

	@Test
	void dbiWithoutColumns_isReported()
	{
		assertEquals("Table orders does not have any columns", runner.createTableFromColumnInfo(server, "orders", dbi("orders", "")));
		verifyNoInteractions(server);
	}

	@Test
	void createsTheTableWithItsColumnsInCreationOrderAndSyncsIt() throws Exception
	{
		String problems = runner.createTableFromColumnInfo(server, "orders",
			dbi("orders", column("name", 2, 0, null) + "," + column("id", 1, 1, Integer.valueOf(ColumnInfo.SERVOY_SEQUENCE))));

		assertNull(problems);
		InOrder order = inOrder(server, table);
		order.verify(server).createNewTable(any(IValidateName.class), eq("orders"), eq(false), eq(true));
		order.verify(table).setMarkedAsMetaData(false);
		order.verify(server).setTableMarkedAsHiddenInDeveloper(table, true, true);
		order.verify(table).createNewColumn(any(IValidateName.class), eq("id"), any(ColumnType.class));
		order.verify(table).createNewColumn(any(IValidateName.class), eq("name"), any(ColumnType.class));
		order.verify(server).syncTableObjWithDB(table, false, false);
		order.verify(server).createMissingDBSequences(table);
		assertTrue(columns.get(0).isDatabasePK(), "the column flagged as pk is the database pk");
		assertEquals(ColumnInfo.SERVOY_SEQUENCE, columns.get(0).getSequenceType());
	}

	@Test
	void unsupportedSequenceType_fallsBackToTheServoySequenceWithAWarning() throws Exception
	{
		doReturn(Boolean.FALSE).when(server).supportsSequenceType(anyInt(), any());
		String problems = runner.createTableFromColumnInfo(server, "orders",
			dbi("orders", column("id", 1, 1, Integer.valueOf(ColumnInfo.DATABASE_SEQUENCE))));
		assertTrue(problems.contains("has sequence type " + ColumnInfo.DATABASE_SEQUENCE + " which is not supported by the database"), problems);
		assertEquals(ColumnInfo.SERVOY_SEQUENCE, columns.get(0).getSequenceType());
	}

	@Test
	void failedSync_removesTheTableNotInTheDatabaseAndReportsTheError() throws Exception
	{
		doThrow(new RepositoryException("sync broke")).when(server).syncTableObjWithDB(table, false, false);
		String problems = runner.createTableFromColumnInfo(server, "orders", dbi("orders", column("id", 1, 1, null)));
		assertEquals("sync broke\n", problems);
		verify(server).removeTable(table);
		verify(server, never()).createMissingDBSequences(table);
	}

	@Test
	void failedSync_keepsATableThatExistsInTheDatabase() throws Exception
	{
		doThrow(new IllegalStateException("odd")).when(server).syncTableObjWithDB(table, false, false);
		doReturn(Boolean.TRUE).when(table).getExistInDB();
		runner.createTableFromColumnInfo(server, "orders", dbi("orders", column("id", 1, 1, null)));
		verify(server, never()).removeTable(table);
	}

	@Test
	void failedSequenceCreation_isReported() throws Exception
	{
		doThrow(new SQLException("no sequences")).when(server).createMissingDBSequences(table);
		String problems = runner.createTableFromColumnInfo(server, "orders", dbi("orders", column("id", 1, 1, null)));
		assertTrue(problems.startsWith("Could not create db sequences for table orders-table"), problems);
	}
}
