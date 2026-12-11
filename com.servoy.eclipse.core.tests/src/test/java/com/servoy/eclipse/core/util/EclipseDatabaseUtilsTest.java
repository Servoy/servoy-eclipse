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
package com.servoy.eclipse.core.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Types;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.servoy.base.persistence.IBaseColumn;
import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.j2db.persistence.Column;
import com.servoy.j2db.persistence.ColumnInfo;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.IValidateName;
import com.servoy.j2db.persistence.Relation;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.ServerConfig;
import com.servoy.j2db.query.ColumnType;
import com.servoy.j2db.util.xmlxport.ColumnInfoDef;
import com.servoy.j2db.util.xmlxport.TableDef;

/**
 * Creating a table from the contents of a .dbi file (with a mocked server, table and data model manager), and the small
 * helpers of EclipseDatabaseUtils.
 */
class EclipseDatabaseUtilsTest
{
	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
	private final DataModelManager dmm = mock(DataModelManager.class);
	private final IServerInternal server = mock(IServerInternal.class);
	private final ITable table = mock(ITable.class);
	private final Map<String, Column> columns = new HashMap<>();

	@BeforeEach
	void setUp() throws Exception
	{
		ServoyModelManager.setModelForTests(model);
		when(model.getDataModelManager()).thenReturn(dmm);
		when(model.getNameValidator()).thenReturn((name, skip, context, sqlRelated) -> {
		});
		when(dmm.serializeTableInfo(any())).thenCallRealMethod();
		when(server.getName()).thenReturn("example_data");
		when(server.createNewTable(any(IValidateName.class), eq("orders"), eq(false), anyBoolean())).thenReturn(table);
		when(table.getName()).thenReturn("orders");
		when(table.getServerName()).thenReturn("example_data");
		when(table.createNewColumn(any(IValidateName.class), any(String.class), any(ColumnType.class))).thenAnswer(invocation -> {
			Column column = mock(Column.class);
			columns.put(invocation.getArgument(1), column);
			return column;
		});
		when(table.getColumn(any(String.class))).thenAnswer(invocation -> columns.get(invocation.getArgument(0)));
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
	}

	private static ColumnInfoDef column(String name, int sqlType, int flags, int creationOrder)
	{
		ColumnInfoDef cid = new ColumnInfoDef();
		cid.name = name;
		cid.columnType = ColumnType.getInstance(sqlType, sqlType == Types.VARCHAR ? 50 : 0, 0);
		cid.flags = flags;
		cid.allowNull = flags == 0;
		cid.creationOrderIndex = creationOrder;
		return cid;
	}

	private String dbi(String tableName, ColumnInfoDef... cids) throws Exception
	{
		TableDef tableDef = new TableDef();
		tableDef.name = tableName;
		for (ColumnInfoDef cid : cids)
		{
			tableDef.columnInfoDefSet.add(cid);
		}
		return dmm.serializeTableInfo(tableDef);
	}

	@Test
	void theDbiFileMustBeValidAndMatchTheTable() throws Exception
	{
		assertTrue(EclipseDatabaseUtils.createNewTableFromColumnInfo(server, "orders", "no json", EclipseDatabaseUtils.NO_UPDATE)
			.startsWith("Corrupt .dbi file: "));
		assertEquals("Table name does not match dbi file name for orders",
			EclipseDatabaseUtils.createNewTableFromColumnInfo(server, "orders", dbi("customers", column("id", Types.INTEGER, 1, 0)),
				EclipseDatabaseUtils.NO_UPDATE));
		assertEquals("Table orders does not have any columns",
			EclipseDatabaseUtils.createNewTableFromColumnInfo(server, "orders", dbi("orders"), EclipseDatabaseUtils.NO_UPDATE));
		verify(server, never()).createNewTable(any(IValidateName.class), any(String.class), anyBoolean(), anyBoolean());
	}

	@Test
	void withoutADataModelManagerNothingIsCreated()
	{
		when(model.getDataModelManager()).thenReturn(null);

		assertEquals("Cannot find database information manager. There may be problems with the resources project.",
			EclipseDatabaseUtils.createNewTableFromColumnInfo(server, "orders", "{}", EclipseDatabaseUtils.NO_UPDATE));
	}

	@Test
	void theColumnsAreCreatedInCreationOrderAndGetTheirColumnInfo() throws Exception
	{
		ColumnInfoDef note = column("note", Types.VARCHAR, 0, 2);
		note.titleText = "Note";
		note.defaultFormat = "#";
		ColumnInfoDef id = column("id", Types.INTEGER, IBaseColumn.PK_COLUMN, 0);
		id.autoEnterType = ColumnInfo.SEQUENCE_AUTO_ENTER;
		id.autoEnterSubType = ColumnInfo.DATABASE_SEQUENCE;
		when(Boolean.valueOf(server.supportsSequenceType(ColumnInfo.DATABASE_SEQUENCE, null))).thenReturn(Boolean.TRUE);

		String problems = EclipseDatabaseUtils.createNewTableFromColumnInfo(server, "orders", dbi("orders", note, column("amount", Types.INTEGER, 0, 1), id),
			EclipseDatabaseUtils.UPDATE_NOW);

		assertNull(problems);
		InOrder order = inOrder(table, dmm, server);
		order.verify(table).createNewColumn(any(IValidateName.class), eq("id"), any(ColumnType.class));
		order.verify(table).createNewColumn(any(IValidateName.class), eq("amount"), any(ColumnType.class));
		order.verify(table).createNewColumn(any(IValidateName.class), eq("note"), any(ColumnType.class));
		order.verify(dmm).setWritesEnabled(false);
		order.verify(server).syncTableObjWithDB(table, false, false);
		order.verify(dmm).setWritesEnabled(true);
		order.verify(server).createMissingDBSequences(table);
		order.verify(dmm).updateAllColumnInfo(table, false);
		verify(columns.get("id")).setDatabasePK(true);
		verify(columns.get("id")).setSequenceType(ColumnInfo.DATABASE_SEQUENCE);
		verify(columns.get("note")).setAllowNull(true);
		verify(columns.get("note"))
			.setColumnInfo(org.mockito.ArgumentMatchers.argThat(ci -> "Note".equals(ci.getTitleText()) && "#".equals(ci.getDefaultFormat())));
	}

	@Test
	void anUnsupportedSequenceTypeFallsBackToAServoySequenceAndIsReported() throws Exception
	{
		ColumnInfoDef id = column("id", Types.INTEGER, IBaseColumn.PK_COLUMN, 0);
		id.autoEnterType = ColumnInfo.SEQUENCE_AUTO_ENTER;
		id.autoEnterSubType = ColumnInfo.DATABASE_IDENTITY;

		String problems = EclipseDatabaseUtils.createNewTableFromColumnInfo(server, "orders", dbi("orders", id), EclipseDatabaseUtils.UPDATE_LATER);

		verify(columns.get("id")).setSequenceType(ColumnInfo.SERVOY_SEQUENCE);
		assertTrue(problems.contains("sequence type which is not supported by the database"), problems);
		verify(dmm).updateAllColumnInfo(table, true);
	}

	@Test
	void aDifferentTableTypeIsReportedAsAWarning() throws Exception
	{
		when(Integer.valueOf(table.getTableType())).thenReturn(Integer.valueOf(ITable.VIEW));

		String problems = EclipseDatabaseUtils.createNewTableFromColumnInfo(server, "orders", dbi("orders", column("id", Types.INTEGER, 1, 0)),
			EclipseDatabaseUtils.NO_UPDATE);

		assertTrue(problems.startsWith("WARNING! The table 'orders in server 'example_data' has type VIEW but in the import it has type TABLE"), problems);
		verify(dmm, never()).updateAllColumnInfo(any(ITable.class), anyBoolean());
	}

	@Test
	void aFailingSyncRemovesTheNewTableAndReportsTheProblem() throws Exception
	{
		doThrow(new RepositoryException("no connection")).when(server).syncTableObjWithDB(table, false, false);

		String problems = EclipseDatabaseUtils.createNewTableFromColumnInfo(server, "orders", dbi("orders", column("id", Types.INTEGER, 1, 0)),
			EclipseDatabaseUtils.UPDATE_NOW);

		assertEquals("no connection\n", problems);
		verify(server).removeTable(table);
		verify(dmm).setWritesEnabled(true);
	}

	@Test
	void aColumnThatCouldNotBeCreatedIsReported() throws Exception
	{
		when(table.getColumn("id")).thenReturn(null);

		String problems = EclipseDatabaseUtils.createNewTableFromColumnInfo(server, "orders", dbi("orders", column("id", Types.INTEGER, 1, 0)),
			EclipseDatabaseUtils.UPDATE_NOW);

		assertEquals("Column 'id' in table 'orders' for server 'example_data' does not exist and could not be created.\n", problems);
	}

	@Test
	void anInvalidNameIsOnlyAWarning() throws Exception
	{
		when(model.getNameValidator()).thenReturn((name, skip, context, sqlRelated) -> {
			throw new RepositoryException("bad name " + name);
		});
		when(server.createNewTable(any(IValidateName.class), eq("orders"), eq(false), anyBoolean())).thenAnswer(invocation -> {
			((IValidateName)invocation.getArgument(0)).checkName("orders", null, null, true);
			return table;
		});

		String problems = EclipseDatabaseUtils.createNewTableFromColumnInfo(server, "orders", dbi("orders", column("id", Types.INTEGER, 1, 0)),
			EclipseDatabaseUtils.NO_UPDATE);

		assertEquals("WARNING! bad name orders\n", problems);
	}

	@Test
	void theRelationsStringJoinsTheNamesWithDots() throws Exception
	{
		Relation a = mock(Relation.class);
		Relation b = mock(Relation.class);
		when(a.getName()).thenReturn("orders_to_lines");
		when(b.getName()).thenReturn("lines_to_products");

		assertEquals("orders_to_lines.lines_to_products", EclipseDatabaseUtils.getRelationsString(new Relation[] { a, b }));
		assertEquals("", EclipseDatabaseUtils.getRelationsString(new Relation[0]));
		assertNull(EclipseDatabaseUtils.getRelationsString(null));
	}

	@Test
	void thePostgresUrlOfANewServerReplacesTheDatabaseName()
	{
		assertEquals("jdbc:postgresql://db.example.com:5432/crm?ssl=true",
			EclipseDatabaseUtils.getPostgresServerUrl(config("jdbc:postgresql://db.example.com:5432/example_data?ssl=true"), "crm"));
		assertEquals("jdbc:postgresql://localhost/crm", EclipseDatabaseUtils.getPostgresServerUrl(config("jdbc:postgresql://localhost/crm"), "crm"));
	}

	private static ServerConfig config(String url)
	{
		return new ServerConfig.Builder().setServerName("example_data").setServerUrl(url).setDriver("org.postgresql.Driver").build();
	}

	@Test
	void theTypeOfADataproviderOfAFormElementIsTheTypeOfItsVariable() throws Exception
	{
		com.servoy.j2db.persistence.Solution solution = com.servoy.eclipse.core.tests.utils.CoreTestSolution.newSolution("crm");
		com.servoy.j2db.persistence.Form form = solution.createNewForm(com.servoy.j2db.persistence.DummyValidator.INSTANCE, null, "orders", null,
			false, new java.awt.Dimension(300, 200));
		form.createNewScriptVariable(com.servoy.j2db.persistence.DummyValidator.INSTANCE, "total", com.servoy.j2db.persistence.IColumnTypes.NUMBER);
		com.servoy.j2db.persistence.Field field = form.createNewField(new java.awt.Point(0, 0));
		com.servoy.j2db.FlattenedSolution flattened = com.servoy.eclipse.core.tests.utils.CoreTestSolution.flattened(solution);
		when(model.getFlattenedSolution()).thenReturn(flattened);

		assertEquals(com.servoy.j2db.persistence.IColumnTypes.NUMBER, EclipseDatabaseUtils.getDataproviderType(field, null, "total"));
		assertEquals(com.servoy.j2db.persistence.IColumnTypes.TEXT, EclipseDatabaseUtils.getDataproviderType(field, null, "unknown"),
			"an unknown dataprovider is text");
		assertEquals(com.servoy.j2db.persistence.IColumnTypes.TEXT, EclipseDatabaseUtils.getDataproviderType(solution, null, "total"),
			"outside a form every dataprovider is text");
	}
}
