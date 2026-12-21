package com.servoy.eclipse.cypress.headless;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.servoy.j2db.persistence.Column;
import com.servoy.j2db.persistence.ColumnInfo;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.query.ColumnType;

/** {@link CypressFormTestRunner#createTableFromColumnInfo}: creating an in-memory test table from the .dbi content. */
class CypressFormTestRunnerCreateTableTest
{
	private final CypressFormTestRunner runner = new CypressFormTestRunner();

	/** Records what the runner asks of the server and the table. */
	private static final class Recorder
	{
		final List<String> calls = new ArrayList<>();
		final List<Column> columns = new ArrayList<>();
		boolean sequenceSupported = true;
		Exception syncFailure;
		boolean existsInDB;
		SQLException sequenceFailure;
		ITable table;

		IServerInternal server()
		{
			table = (ITable)Proxy.newProxyInstance(ITable.class.getClassLoader(), new Class< ? >[] { ITable.class }, (proxy, method, args) -> {
				switch (method.getName())
				{
					case "createNewColumn" :
						calls.add("column " + args[1]);
						Column column = new Column((ITable)proxy, (String)args[1], (ColumnType)args[2], false);
						columns.add(column);
						return column;
					case "setMarkedAsMetaData" :
						calls.add("metadata " + args[0]);
						return null;
					case "getExistInDB" :
						return Boolean.valueOf(existsInDB);
					case "getName" :
					case "getSQLName" :
						return "orders";
					case "toString" :
						return "orders-table";
					case "hashCode" :
						return Integer.valueOf(System.identityHashCode(proxy));
					case "equals" :
						return Boolean.valueOf(proxy == args[0]);
					default :
						return defaultValue(method.getReturnType());
				}
			});
			return (IServerInternal)Proxy.newProxyInstance(IServerInternal.class.getClassLoader(), new Class< ? >[] { IServerInternal.class },
				(proxy, method, args) -> {
					switch (method.getName())
					{
						case "createNewTable" :
							calls.add("table " + args[1]);
							return table;
						case "setTableMarkedAsHiddenInDeveloper" :
							calls.add("hidden " + args[1]);
							return null;
						case "supportsSequenceType" :
							return Boolean.valueOf(sequenceSupported);
						case "syncTableObjWithDB" :
							calls.add("sync");
							if (syncFailure != null) throw syncFailure;
							return null;
						case "removeTable" :
							calls.add("remove");
							return null;
						case "createMissingDBSequences" :
							calls.add("sequences");
							if (sequenceFailure != null) throw sequenceFailure;
							return null;
						case "getName" :
							return "servoy_test";
						default :
							return defaultValue(method.getReturnType());
					}
				});
		}

		private static Object defaultValue(Class< ? > type)
		{
			if (type == boolean.class) return Boolean.FALSE;
			if (type == int.class) return Integer.valueOf(0);
			if (type == long.class) return Long.valueOf(0);
			return null;
		}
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
		String problems = runner.createTableFromColumnInfo(new Recorder().server(), "orders", "{not json");
		assertTrue(problems.startsWith("Corrupt .dbi file: "), problems);
	}

	@Test
	void dbiForAnotherTable_isReported()
	{
		assertEquals("Table name does not match dbi file name for orders",
			runner.createTableFromColumnInfo(new Recorder().server(), "orders", dbi("customers", column("id", 0, 1, null))));
	}

	@Test
	void dbiWithoutColumns_isReported()
	{
		assertEquals("Table orders does not have any columns", runner.createTableFromColumnInfo(new Recorder().server(), "orders", dbi("orders", "")));
	}

	@Test
	void createsTheTableWithItsColumnsInCreationOrderAndSyncsIt()
	{
		Recorder recorder = new Recorder();
		String problems = runner.createTableFromColumnInfo(recorder.server(), "orders",
			dbi("orders", column("name", 2, 0, null) + "," + column("id", 1, 1, Integer.valueOf(ColumnInfo.SERVOY_SEQUENCE))));
		assertNull(problems);
		assertEquals(List.of("table orders", "metadata false", "hidden true", "column id", "column name", "sync", "sequences"), recorder.calls);
		assertTrue(recorder.columns.get(0).isDatabasePK(), "the column flagged as pk is the database pk");
		assertEquals(ColumnInfo.SERVOY_SEQUENCE, recorder.columns.get(0).getSequenceType());
	}

	@Test
	void unsupportedSequenceType_fallsBackToTheServoySequenceWithAWarning()
	{
		Recorder recorder = new Recorder();
		recorder.sequenceSupported = false;
		String problems = runner.createTableFromColumnInfo(recorder.server(), "orders",
			dbi("orders", column("id", 1, 1, Integer.valueOf(ColumnInfo.DATABASE_SEQUENCE))));
		assertTrue(problems.contains("has sequence type " + ColumnInfo.DATABASE_SEQUENCE + " which is not supported by the database"), problems);
		assertEquals(ColumnInfo.SERVOY_SEQUENCE, recorder.columns.get(0).getSequenceType());
	}

	@Test
	void failedSync_removesTheTableNotInTheDatabaseAndReportsTheError()
	{
		Recorder recorder = new Recorder();
		recorder.syncFailure = new RepositoryException("sync broke");
		String problems = runner.createTableFromColumnInfo(recorder.server(), "orders", dbi("orders", column("id", 1, 1, null)));
		assertEquals("sync broke\n", problems);
		assertTrue(recorder.calls.contains("remove"), recorder.calls.toString());
		assertTrue(!recorder.calls.contains("sequences"), recorder.calls.toString());
	}

	@Test
	void failedSync_keepsATableThatExistsInTheDatabase()
	{
		Recorder recorder = new Recorder();
		recorder.syncFailure = new IllegalStateException("odd");
		recorder.existsInDB = true;
		runner.createTableFromColumnInfo(recorder.server(), "orders", dbi("orders", column("id", 1, 1, null)));
		assertTrue(!recorder.calls.contains("remove"), recorder.calls.toString());
	}

	@Test
	void failedSequenceCreation_isReported()
	{
		Recorder recorder = new Recorder();
		recorder.sequenceFailure = new SQLException("no sequences");
		String problems = runner.createTableFromColumnInfo(recorder.server(), "orders", dbi("orders", column("id", 1, 1, null)));
		assertTrue(problems.startsWith("Could not create db sequences for table orders-table"), problems);
	}
}
