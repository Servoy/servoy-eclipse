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
package com.servoy.eclipse.core.quickfix.dbi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Types;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.json.JSONException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import com.servoy.base.persistence.IBaseColumn;
import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.model.builder.ServoyBuilder;
import com.servoy.eclipse.model.preferences.DbiPreferences;
import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.eclipse.model.repository.DataModelManager.TableDifference;
import com.servoy.j2db.persistence.Column;
import com.servoy.j2db.persistence.ColumnInfo;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.IValidateName;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.ValidatorSearchContext;
import com.servoy.j2db.query.ColumnType;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.DatabaseUtils;
import com.servoy.j2db.util.xmlxport.ColumnInfoDef;
import com.servoy.j2db.util.xmlxport.TableDef;

/**
 * The quick fixes for differences between a table in the database and its .dbi file. The fixes that change the .dbi file
 * get a real .dbi content (written with DataModelManager.serializeTableInfo) and the test reads back what they write; the
 * fixes that change the database are checked on the calls they make to a mocked server and table.
 */
class DBIQuickFixTest
{
	private static final String SERVER = "example_data";
	private static final String TABLE = "orders";

	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
	private final DataModelManager dmm = mock(DataModelManager.class);
	private final ITable table = mock(ITable.class);
	private final IFile dbiFile = mock(IFile.class);
	private final IServerInternal server = mock(IServerInternal.class, withSettings().extraInterfaces(IServer.class));

	@BeforeEach
	void setUp() throws Exception
	{
		ServoyModelManager.setModelForTests(model);
		when(model.getDataModelManager()).thenReturn(dmm);
		when(dmm.serializeTableInfo(any())).thenCallRealMethod();
		when(dmm.getDBIFile(SERVER, TABLE)).thenReturn(dbiFile);
		when(table.getServerName()).thenReturn(SERVER);
		when(table.getName()).thenReturn(TABLE);

		IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
		IServerManagerInternal serverManager = mock(IServerManagerInternal.class);
		when(appServer.getServerManager()).thenReturn(serverManager);
		when(serverManager.getServer(SERVER)).thenReturn((IServer)server);
		ApplicationServerRegistry.destroy();
		ApplicationServerRegistry.setApplicationServerSingleton(appServer);
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
		ApplicationServerRegistry.destroy();
	}

	private static ColumnInfoDef def(String name, ColumnType type, boolean allowNull, int flags)
	{
		ColumnInfoDef cid = new ColumnInfoDef();
		cid.name = name;
		cid.columnType = type;
		cid.allowNull = allowNull;
		cid.flags = flags;
		return cid;
	}

	private static ColumnType integer()
	{
		return ColumnType.getInstance(Types.INTEGER, 0, 0);
	}

	private static ColumnType text(int length)
	{
		return ColumnType.getInstance(Types.VARCHAR, length, 0);
	}

	private static TableDifference difference(int type, String column, ColumnInfoDef tableDefinition, ColumnInfoDef dbiDefinition, boolean renamable)
	{
		TableDifference difference = mock(TableDifference.class);
		when(Integer.valueOf(difference.getType())).thenReturn(Integer.valueOf(type));
		when(difference.getServerName()).thenReturn(SERVER);
		when(difference.getTableName()).thenReturn(TABLE);
		when(difference.getColumnName()).thenReturn(column);
		when(difference.getTableDefinition()).thenReturn(tableDefinition);
		when(difference.getDbiFileDefinition()).thenReturn(dbiDefinition);
		when(Boolean.valueOf(difference.isRenamable())).thenReturn(Boolean.valueOf(renamable));
		return difference;
	}

	private TableDifference differenceOnTable(int type, String column, ColumnInfoDef tableDefinition, ColumnInfoDef dbiDefinition)
	{
		TableDifference difference = difference(type, column, tableDefinition, dbiDefinition, false);
		when(difference.getTable()).thenReturn(table);
		return difference;
	}

	/** makes the .dbi file exist with the given columns */
	private void dbiFileWith(ColumnInfoDef... columns) throws Exception
	{
		TableDef tableDef = new TableDef();
		tableDef.name = TABLE;
		tableDef.columnInfoDefSet.addAll(List.of(columns));
		String content = dmm.serializeTableInfo(tableDef);
		when(Boolean.valueOf(dbiFile.exists())).thenReturn(Boolean.TRUE);
		when(dbiFile.getContents(true)).thenAnswer(invocation -> new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
	}

	/** the columns the fix wrote to the .dbi file */
	private List<ColumnInfoDef> writtenColumns() throws Exception
	{
		ArgumentCaptor<InputStream> source = ArgumentCaptor.forClass(InputStream.class);
		verify(dbiFile).setContents(source.capture(), eq(true), eq(false), isNull());
		return DatabaseUtils.deserializeTableInfo(new String(source.getValue().readAllBytes(), StandardCharsets.UTF_8), false).columnInfoDefSet;
	}

	private void verifyNothingWritten() throws CoreException
	{
		verify(dbiFile, never()).setContents(any(InputStream.class), anyBoolean(), anyBoolean(), any(IProgressMonitor.class));
	}

	private static Column column(String name)
	{
		Column column = mock(Column.class);
		when(column.getName()).thenReturn(name);
		return column;
	}

	@Test
	void theFixesForAColumnMissingInOneOfTheTwoPlaces()
	{
		TableDifference missingFromDb = difference(TableDifference.COLUMN_MISSING_FROM_DB, "a", null, null, false);
		TableDifference missingFromDbi = difference(TableDifference.COLUMN_MISSING_FROM_DBI_FILE, "a", null, null, false);

		assertTrue(DBIQuickFixCreateColumnInDB.getInstance().canHandleDifference(missingFromDb));
		assertFalse(DBIQuickFixCreateColumnInDB.getInstance().canHandleDifference(missingFromDbi));
		assertTrue(DBIQuickFixDeleteInfoForColumn.getInstance().canHandleDifference(missingFromDb));
		assertFalse(DBIQuickFixDeleteInfoForColumn.getInstance().canHandleDifference(missingFromDbi));
		assertTrue(DBIQuickFixCreateInfoForColumn.getInstance().canHandleDifference(missingFromDbi));
		assertFalse(DBIQuickFixCreateInfoForColumn.getInstance().canHandleDifference(missingFromDb));
		assertTrue(DBIQuickFixDeleteColumnFromDB.getInstance().canHandleDifference(missingFromDbi));
		assertFalse(DBIQuickFixDeleteColumnFromDB.getInstance().canHandleDifference(missingFromDb));
		for (TableDifferenceQuickFix fix : List.of(DBIQuickFixCreateColumnInDB.getInstance(), DBIQuickFixDeleteInfoForColumn.getInstance(),
			DBIQuickFixCreateInfoForColumn.getInstance(), DBIQuickFixDeleteColumnFromDB.getInstance(), DBIQuickFixRenameInfoFromColumn.getInstance(),
			DBIQuickFixUpdateInfoFromColumn.getInstance(), DBIQuickFixUpdateColumnFromInfo.getInstance(),
			DBIQuickFixChangeInfoPkIntoUserRowIdent.getInstance()))
		{
			assertFalse(fix.canHandleDifference(null), fix.getLabel());
		}
	}

	@Test
	void renameIsOfferedOnlyForARenamableMissingColumn()
	{
		DBIQuickFixRenameInfoFromColumn rename = DBIQuickFixRenameInfoFromColumn.getInstance();

		assertTrue(rename.canHandleDifference(difference(TableDifference.COLUMN_MISSING_FROM_DB, "_user", null, null, true)));
		assertTrue(rename.canHandleDifference(difference(TableDifference.COLUMN_MISSING_FROM_DBI_FILE, "_user", null, null, true)));
		assertFalse(rename.canHandleDifference(difference(TableDifference.COLUMN_MISSING_FROM_DB, "_user", null, null, false)));
		assertFalse(rename.canHandleDifference(difference(TableDifference.COLUMN_CONFLICT, "_user", null, null, true)));
	}

	@Test
	void updateInfoFromColumnIsOfferedForAConflictInTypeNullabilityOrPk()
	{
		DBIQuickFixUpdateInfoFromColumn fix = DBIQuickFixUpdateInfoFromColumn.getInstance();
		ColumnInfoDef dbi = def("a", integer(), true, 0);

		assertTrue(fix.canHandleDifference(difference(TableDifference.COLUMN_CONFLICT, "a", def("a", text(10), true, 0), dbi, false)));
		assertTrue(fix.canHandleDifference(difference(TableDifference.COLUMN_CONFLICT, "a", def("a", integer(), false, 0), dbi, false)));
		assertTrue(fix.canHandleDifference(difference(TableDifference.COLUMN_CONFLICT, "a", def("a", integer(), true, IBaseColumn.PK_COLUMN), dbi, false)));
		assertFalse(fix.canHandleDifference(difference(TableDifference.COLUMN_CONFLICT, "a", def("a", integer(), true, 0), dbi, false)));
		assertTrue(fix.canHandleDifference(difference(TableDifference.COLUMN_SEQ_TYPE_OVERRIDEN, "a", null, null, false)));
	}

	@Test
	void updateColumnFromInfoIsOfferedForAnotherTypeOrWhenOnlyTheDbiAllowsNull()
	{
		DBIQuickFixUpdateColumnFromInfo fix = DBIQuickFixUpdateColumnFromInfo.getInstance();

		assertTrue(fix.canHandleDifference(difference(TableDifference.COLUMN_CONFLICT, "a", def("a", text(10), true, 0), def("a", integer(), true, 0), false)));
		assertTrue(
			fix.canHandleDifference(difference(TableDifference.COLUMN_CONFLICT, "a", def("a", integer(), false, 0), def("a", integer(), true, 0), false)));
		assertFalse(
			fix.canHandleDifference(difference(TableDifference.COLUMN_CONFLICT, "a", def("a", integer(), true, 0), def("a", integer(), false, 0), false)));
		assertFalse(fix.canHandleDifference(difference(TableDifference.COLUMN_MISSING_FROM_DB, "a", null, null, false)));
	}

	@Test
	void changePkIntoRowIdentIsOfferedWhenOnlyTheDbiSaysPk()
	{
		DBIQuickFixChangeInfoPkIntoUserRowIdent fix = DBIQuickFixChangeInfoPkIntoUserRowIdent.getInstance();

		assertTrue(fix.canHandleDifference(
			difference(TableDifference.COLUMN_CONFLICT, "id", def("id", integer(), false, 0), def("id", integer(), false, IBaseColumn.PK_COLUMN), false)));
		assertFalse(fix.canHandleDifference(difference(TableDifference.COLUMN_CONFLICT, "id", def("id", integer(), false, IBaseColumn.PK_COLUMN),
			def("id", integer(), false, IBaseColumn.PK_COLUMN), false)));
		assertFalse(fix.canHandleDifference(difference(TableDifference.COLUMN_CONFLICT, "id", def("id", integer(), false, 0),
			def("id", integer(), false, IBaseColumn.USER_ROWID_COLUMN), false)));
	}

	@Test
	void theShortLabelAndTheDescriptionAreTheLabelUnlessAFixHasItsOwn()
	{
		TableDifferenceQuickFix update = DBIQuickFixUpdateInfoFromColumn.getInstance();
		assertEquals(update.getLabel(), update.getShortLabel());
		assertEquals(update.getLabel(), update.getDescription());
		assertNull(update.getImage());
		assertEquals("Update .dbi", DBIQuickFixCreateInfoForColumn.getInstance().getShortLabel());
		assertEquals("Delete column from DB.", DBIQuickFixDeleteColumnFromDB.getInstance().getShortLabel());
		assertSame(DBIQuickFixDeleteColumnFromDB.getInstance(), DBIQuickFixDeleteColumnFromDB.getInstance());
	}

	@Test
	void deleteInfoForColumnRemovesOnlyThatColumnFromTheDbiFile() throws Exception
	{
		dbiFileWith(def("id", integer(), false, IBaseColumn.PK_COLUMN), def("gone", text(20), true, 0));

		DBIQuickFixDeleteInfoForColumn.getInstance()
			.run(difference(TableDifference.COLUMN_MISSING_FROM_DB, "gone", null, def("gone", text(20), true, 0), false));

		assertEquals(List.of("id"), writtenColumns().stream().map(c -> c.name).toList());
	}

	@Test
	void deleteInfoForColumnDoesNotWriteWhenTheColumnIsNotInTheFile() throws Exception
	{
		dbiFileWith(def("id", integer(), false, IBaseColumn.PK_COLUMN));

		DBIQuickFixDeleteInfoForColumn.getInstance()
			.run(difference(TableDifference.COLUMN_MISSING_FROM_DB, "gone", null, def("gone", text(20), true, 0), false));

		verifyNothingWritten();
	}

	@Test
	void changePkIntoRowIdentRewritesTheFlagsOfThatColumn() throws Exception
	{
		dbiFileWith(def("id", integer(), false, IBaseColumn.PK_COLUMN | IBaseColumn.UUID_COLUMN), def("other", integer(), true, IBaseColumn.PK_COLUMN));

		DBIQuickFixChangeInfoPkIntoUserRowIdent.getInstance().run(difference(TableDifference.COLUMN_CONFLICT, "id", null, null, false));

		List<ColumnInfoDef> written = writtenColumns();
		assertEquals(IBaseColumn.USER_ROWID_COLUMN | IBaseColumn.UUID_COLUMN, written.get(0).flags);
		assertEquals(IBaseColumn.PK_COLUMN, written.get(1).flags);
	}

	@Test
	void renameInfoFromColumnPrefixesTheReservedColumnName() throws Exception
	{
		dbiFileWith(def("user", text(20), true, 0), def("id", integer(), false, IBaseColumn.PK_COLUMN));

		DBIQuickFixRenameInfoFromColumn.getInstance().run(difference(TableDifference.COLUMN_MISSING_FROM_DBI_FILE, "_user", null, null, true));

		assertEquals(List.of("_user", "id"), writtenColumns().stream().map(c -> c.name).toList());
	}

	@Test
	void createInfoForColumnAddsTheColumnInNameOrder() throws Exception
	{
		dbiFileWith(def("alpha", integer(), true, 0), def("charlie", integer(), true, 0));
		Column alpha = column("alpha");
		Column bravo = column("bravo");
		Column charlie = column("charlie");
		ColumnInfo info = mock(ColumnInfo.class);
		when(info.getTitleText()).thenReturn("Bravo");
		when(bravo.getColumnInfo()).thenReturn(info);
		when(Boolean.valueOf(bravo.getExistInDB())).thenReturn(Boolean.TRUE);
		when(bravo.getConfiguredColumnType()).thenReturn(text(30));
		when(table.getColumn("bravo")).thenReturn(bravo);
		when(table.getColumns()).thenReturn(List.of(alpha, bravo, charlie));
		when(table.getColumnsSortedByName()).thenAnswer(invocation -> List.of(alpha, bravo, charlie).iterator());

		new DBIQuickFixCreateInfoForColumn()
		{
			@Override
			protected String getDbiSortingKey()
			{
				return DbiPreferences.DBI_SORT_BY_NAME;
			}
		}.run(differenceOnTable(TableDifference.COLUMN_MISSING_FROM_DBI_FILE, "bravo", null, null));

		List<ColumnInfoDef> written = writtenColumns();
		assertEquals(List.of("alpha", "bravo", "charlie"), written.stream().map(c -> c.name).toList());
		assertEquals("Bravo", written.get(1).titleText);
		assertEquals(text(30), written.get(1).columnType);
		assertEquals(-1, written.get(1).creationOrderIndex);
		verify(dmm).createNewColumnInfo(bravo, false);
	}

	@Test
	void createInfoForColumnDoesNotWriteWhenTheTableHasNoSuchColumn() throws Exception
	{
		dbiFileWith(def("alpha", integer(), true, 0));

		DBIQuickFixCreateInfoForColumn.getInstance().run(differenceOnTable(TableDifference.COLUMN_MISSING_FROM_DBI_FILE, "bravo", null, null));

		verifyNothingWritten();
	}

	@Test
	void updateInfoFromCompatibleColumnTakesTypeNullabilityAndPkFromTheDatabaseAndKeepsTheRest() throws Exception
	{
		ColumnInfoDef inFile = def("code", text(50), true, IBaseColumn.USER_ROWID_COLUMN);
		inFile.titleText = "Code";
		dbiFileWith(def("id", integer(), false, IBaseColumn.PK_COLUMN), inFile);
		List<Column> columns = List.of(column("code"), column("id"));
		when(table.getColumns()).thenReturn(columns);

		new DBIQuickFixUpdateInfoFromColumn()
		{
			@Override
			protected String getDbiSortingKey()
			{
				return DbiPreferences.DBI_SORT_BY_INDEX;
			}
		}.run(differenceOnTable(TableDifference.COLUMN_CONFLICT, "code", def("code", text(100), false, IBaseColumn.PK_COLUMN), inFile));

		List<ColumnInfoDef> written = writtenColumns();
		ColumnInfoDef code = written.get(1);
		assertEquals(text(100), code.columnType);
		assertFalse(code.allowNull);
		// a pk is never a row ident column as well
		assertEquals(IBaseColumn.PK_COLUMN, code.flags);
		assertEquals("Code", code.titleText);
		// the creation order follows the real table when the .dbi files are sorted by index
		assertEquals(0, code.creationOrderIndex);
		assertEquals(1, written.get(0).creationOrderIndex);
		verify(dmm, never()).createNewColumnInfo(any(), anyBoolean());
	}

	@Test
	void updateInfoFromAnIncompatibleColumnReplacesTheInfoWithDefaults() throws Exception
	{
		ColumnInfoDef inFile = def("amount", integer(), true, 0);
		inFile.titleText = "Old title";
		dbiFileWith(inFile);
		Column amount = column("amount");
		ColumnInfo info = mock(ColumnInfo.class);
		when(amount.getColumnInfo()).thenReturn(info);
		when(Boolean.valueOf(amount.getExistInDB())).thenReturn(Boolean.TRUE);
		when(amount.getConfiguredColumnType()).thenReturn(text(40));
		when(table.getColumn("amount")).thenReturn(amount);
		when(table.getColumns()).thenReturn(List.of(amount));

		new DBIQuickFixUpdateInfoFromColumn()
		{
			@Override
			protected String getDbiSortingKey()
			{
				return DbiPreferences.DBI_SORT_BY_NAME;
			}
		}.run(differenceOnTable(TableDifference.COLUMN_CONFLICT, "amount", def("amount", text(40), true, 0), inFile));

		ColumnInfoDef written = writtenColumns().get(0);
		assertEquals(text(40), written.columnType);
		assertNull(written.titleText);
		verify(dmm).createNewColumnInfo(amount, false);
	}

	@Test
	void aMissingDbiFileIsNotWritten() throws Exception
	{
		when(Boolean.valueOf(dbiFile.exists())).thenReturn(Boolean.FALSE);
		TableDifference difference = difference(TableDifference.COLUMN_MISSING_FROM_DB, "gone", null, def("gone", integer(), true, 0), false);

		DBIQuickFixDeleteInfoForColumn.getInstance().run(difference);
		DBIQuickFixChangeInfoPkIntoUserRowIdent.getInstance().run(difference);
		DBIQuickFixRenameInfoFromColumn.getInstance().run(difference);

		verify(dbiFile, never()).getContents(anyBoolean());
		verifyNothingWritten();
	}

	@Test
	void aDbiFileThatCannotBeReadIsKeptAsTheExceptionOfTheFix() throws Exception
	{
		when(Boolean.valueOf(dbiFile.exists())).thenReturn(Boolean.TRUE);
		CoreException locked = new CoreException(new Status(IStatus.ERROR, "test", "locked"));
		when(dbiFile.getContents(true)).thenThrow(locked);
		DBIQuickFixDeleteInfoForColumn fix = DBIQuickFixDeleteInfoForColumn.getInstance();

		fix.run(difference(TableDifference.COLUMN_MISSING_FROM_DB, "gone", null, def("gone", integer(), true, 0), false));

		Exception stored = fix.retrieveException(true);
		assertNotNull(stored);
		assertSame(locked, stored.getCause());
		assertNull(fix.retrieveException(true));
	}

	@Test
	void dbiContentThatIsNotJsonIsKeptAsTheExceptionOfTheFix() throws Exception
	{
		when(Boolean.valueOf(dbiFile.exists())).thenReturn(Boolean.TRUE);
		when(dbiFile.getContents(true)).thenAnswer(invocation -> new ByteArrayInputStream("no json".getBytes(StandardCharsets.UTF_8)));
		DBIQuickFixChangeInfoPkIntoUserRowIdent fix = DBIQuickFixChangeInfoPkIntoUserRowIdent.getInstance();

		fix.run(difference(TableDifference.COLUMN_CONFLICT, "id", null, null, false));

		Exception stored = fix.retrieveException(false);
		assertTrue(stored.getCause() instanceof JSONException);
		// not cleared when asked to keep it
		assertNotNull(fix.retrieveException(true));
		verifyNothingWritten();
	}

	@Test
	void deleteColumnFromDbDropsTheColumnWithDbiWritesDisabled() throws Exception
	{
		DBIQuickFixDeleteColumnFromDB.getInstance().run(differenceOnTable(TableDifference.COLUMN_MISSING_FROM_DBI_FILE, "extra", null, null));

		InOrder order = inOrder(dmm, table, server);
		order.verify(dmm).setWritesEnabled(false);
		order.verify(table).removeColumn("extra");
		order.verify(server).syncTableObjWithDB(table, false, true);
		order.verify(dmm).loadAllColumnInfo(table);
		order.verify(dmm).setWritesEnabled(true);
	}

	@Test
	void aFailingDatabaseSyncIsKeptAndTheDbiWritesAreEnabledAgain() throws Exception
	{
		RepositoryException failure = new RepositoryException("no connection");
		when(server.syncTableObjWithDB(table, false, true)).thenThrow(failure);
		DBIQuickFixDeleteColumnFromDB fix = DBIQuickFixDeleteColumnFromDB.getInstance();

		fix.run(differenceOnTable(TableDifference.COLUMN_MISSING_FROM_DBI_FILE, "extra", null, null));

		assertSame(failure, fix.retrieveException(true).getCause());
		verify(dmm).setWritesEnabled(true);
		verify(dmm, never()).loadAllColumnInfo(any());
	}

	@Test
	void createColumnInDbCreatesTheColumnFromTheDbiDefinition() throws Exception
	{
		ColumnInfoDef inFile = def("id", integer(), false, IBaseColumn.PK_COLUMN);
		inFile.autoEnterType = ColumnInfo.SEQUENCE_AUTO_ENTER;
		inFile.autoEnterSubType = ColumnInfo.DATABASE_SEQUENCE;
		Column created = column("id");
		when(table.createNewColumn(any(IValidateName.class), eq("id"), eq(integer()))).thenReturn(created);
		when(Boolean.valueOf(server.supportsSequenceType(ColumnInfo.DATABASE_SEQUENCE, null))).thenReturn(Boolean.TRUE);

		DBIQuickFixCreateColumnInDB.getInstance().run(differenceOnTable(TableDifference.COLUMN_MISSING_FROM_DB, "id", null, inFile));

		verify(created).setDatabasePK(true);
		verify(created).setFlags(IBaseColumn.PK_COLUMN);
		verify(created).setAllowNull(false);
		verify(created).setSequenceType(ColumnInfo.DATABASE_SEQUENCE);
		InOrder order = inOrder(dmm, server, dbiFile);
		order.verify(dmm).setWritesEnabled(false);
		order.verify(server).syncTableObjWithDB(table, false, true);
		order.verify(dmm).loadAllColumnInfo(table);
		order.verify(dbiFile).touch(null);
		order.verify(dmm).setWritesEnabled(true);
	}

	@Test
	void anInvalidNameWhileCreatingTheColumnIsKeptAsTheExceptionOfTheFix() throws Exception
	{
		IValidateName normalValidator = mock(IValidateName.class);
		RepositoryException invalid = new RepositoryException("invalid name");
		org.mockito.Mockito.doThrow(invalid).when(normalValidator).checkName(eq("select"), isNull(), any(ValidatorSearchContext.class), eq(true));
		when(model.getNameValidator()).thenReturn(normalValidator);
		ArgumentCaptor<IValidateName> validator = ArgumentCaptor.forClass(IValidateName.class);
		Column select = column("select");
		when(table.createNewColumn(validator.capture(), eq("select"), any(ColumnType.class))).thenReturn(select);
		DBIQuickFixCreateColumnInDB fix = DBIQuickFixCreateColumnInDB.getInstance();
		fix.retrieveException(true);

		fix.run(differenceOnTable(TableDifference.COLUMN_MISSING_FROM_DB, "select", null, def("select", integer(), true, 0)));
		assertNull(fix.retrieveException(false));
		// the fix's validator does not throw, it keeps the problem
		validator.getValue().checkName("select", null, new ValidatorSearchContext(1), true);

		assertSame(invalid, fix.retrieveException(true).getCause());
	}

	@Test
	void updateColumnFromInfoReplacesTheDatabaseColumn() throws Exception
	{
		ColumnInfoDef inFile = def("amount", integer(), true, 0);
		Column created = column("amount");
		when(table.createNewColumn(any(IValidateName.class), eq("amount"), eq(integer()))).thenReturn(created);

		DBIQuickFixUpdateColumnFromInfo.getInstance()
			.run(differenceOnTable(TableDifference.COLUMN_CONFLICT, "amount", def("amount", text(10), true, 0), inFile));

		InOrder order = inOrder(dmm, table, server, created);
		order.verify(dmm).setWritesEnabled(false);
		order.verify(table).removeColumn("amount");
		order.verify(created).setAllowNull(true);
		order.verify(server).syncTableObjWithDB(table, false, true);
		order.verify(dmm).loadAllColumnInfo(table);
		order.verify(dmm).setWritesEnabled(true);
		verify(created, never()).setSequenceType(org.mockito.ArgumentMatchers.anyInt());
	}

	/** the fix that replaces a database column, with the warnings it would show recorded */
	private DBIQuickFixUpdateColumnFromInfo updateColumnFromInfo(List<String> warnings)
	{
		return new DBIQuickFixUpdateColumnFromInfo()
		{
			@Override
			protected void showWarning(String title, String message)
			{
				warnings.add(title + ": " + message);
			}
		};
	}

	private TableDifference sequenceConflict(int sequenceType, boolean supported) throws Exception
	{
		ColumnInfoDef inFile = def("id", integer(), false, IBaseColumn.PK_COLUMN);
		inFile.autoEnterType = ColumnInfo.SEQUENCE_AUTO_ENTER;
		inFile.autoEnterSubType = sequenceType;
		when(Boolean.valueOf(server.supportsSequenceType(sequenceType, null))).thenReturn(Boolean.valueOf(supported));
		TableDifference difference = differenceOnTable(TableDifference.COLUMN_CONFLICT, "id", def("id", text(10), false, 0), inFile);
		when(difference.getColumnString()).thenReturn("example_data.orders.id");
		return difference;
	}

	@Test
	void anUnsupportedSequenceTypeBecomesAServoySequenceWithAWarning() throws Exception
	{
		Column created = column("id");
		when(table.createNewColumn(any(IValidateName.class), eq("id"), eq(integer()))).thenReturn(created);
		List<String> warnings = new java.util.ArrayList<>();

		updateColumnFromInfo(warnings).run(sequenceConflict(ColumnInfo.DATABASE_SEQUENCE, false));

		verify(created).setDatabasePK(true);
		verify(created).setSequenceType(ColumnInfo.SERVOY_SEQUENCE);
		assertEquals(1, warnings.size());
		assertTrue(warnings.get(0).startsWith("Unsupported sequence type: The DB information on column 'example_data.orders.id' has '"),
			warnings.get(0));
		verify(server).syncTableObjWithDB(table, false, true);
	}

	@Test
	void aDbIdentColumnInAnExistingTableIsOnlyMarkedAsSuch() throws Exception
	{
		Column created = column("id");
		when(table.createNewColumn(any(IValidateName.class), eq("id"), eq(integer()))).thenReturn(created);
		List<String> warnings = new java.util.ArrayList<>();

		updateColumnFromInfo(warnings).run(sequenceConflict(ColumnInfo.DATABASE_IDENTITY, true));

		verify(created).setSequenceType(ColumnInfo.DATABASE_IDENTITY);
		assertEquals(1, warnings.size());
		assertTrue(warnings.get(0).startsWith("Creating 'dbident' column in existing table: "), warnings.get(0));
	}

	@Test
	void aSupportedSequenceTypeIsSetWithoutAWarning() throws Exception
	{
		Column created = column("id");
		when(table.createNewColumn(any(IValidateName.class), eq("id"), eq(integer()))).thenReturn(created);
		List<String> warnings = new java.util.ArrayList<>();

		updateColumnFromInfo(warnings).run(sequenceConflict(ColumnInfo.DATABASE_SEQUENCE, true));

		verify(created).setSequenceType(ColumnInfo.DATABASE_SEQUENCE);
		assertTrue(warnings.isEmpty(), warnings.toString());
	}

	@Test
	void aFailingColumnReplacementIsKeptAndTheDbiWritesAreEnabledAgain() throws Exception
	{
		RepositoryException failure = new RepositoryException("no connection");
		Column amount = column("amount");
		when(table.createNewColumn(any(IValidateName.class), eq("amount"), eq(integer()))).thenReturn(amount);
		when(server.syncTableObjWithDB(table, false, true)).thenThrow(failure);
		DBIQuickFixUpdateColumnFromInfo fix = updateColumnFromInfo(new java.util.ArrayList<>());

		fix.run(differenceOnTable(TableDifference.COLUMN_CONFLICT, "amount", def("amount", text(10), true, 0), def("amount", integer(), true, 0)));

		assertSame(failure, fix.retrieveException(true).getCause());
		verify(dmm).setWritesEnabled(true);
		verify(dmm, never()).loadAllColumnInfo(any());
	}

	@Test
	void updateInfoFromAColumnWithAScaleAddsItAsACompatibleType() throws Exception
	{
		ColumnType decimal = ColumnType.getInstance(Types.NUMERIC, 10, 2);
		ColumnType wider = ColumnType.getInstance(Types.NUMERIC, 12, 2);
		ColumnInfoDef inFile = def("price", decimal, true, 0);
		inFile.compatibleColumnTypes = List.of(ColumnType.getInstance(Types.NUMERIC, 8, 2));
		dbiFileWith(inFile);
		List<Column> columns = List.of(column("price"));
		when(table.getColumns()).thenReturn(columns);

		new DBIQuickFixUpdateInfoFromColumn()
		{
			@Override
			protected String getDbiSortingKey()
			{
				return DbiPreferences.DBI_SORT_BY_NAME;
			}
		}.run(differenceOnTable(TableDifference.COLUMN_CONFLICT, "price", def("price", wider, true, 0), inFile));

		ColumnInfoDef written = writtenColumns().get(0);
		assertEquals(wider, written.columnType);
		assertEquals(List.of(ColumnType.getInstance(Types.NUMERIC, 8, 2), wider), written.compatibleColumnTypes);
		assertEquals(-1, written.creationOrderIndex, "not sorted by index");
	}

	@Test
	void updateInfoFromColumnTakesTheSequenceSubTypeOfTheDatabaseForAPk() throws Exception
	{
		ColumnInfoDef inFile = def("id", integer(), false, IBaseColumn.PK_COLUMN);
		inFile.autoEnterType = ColumnInfo.SEQUENCE_AUTO_ENTER;
		inFile.autoEnterSubType = ColumnInfo.SERVOY_SEQUENCE;
		dbiFileWith(inFile);
		List<Column> columns = List.of(column("id"));
		when(table.getColumns()).thenReturn(columns);
		ColumnInfoDef inDb = def("id", integer(), false, IBaseColumn.PK_COLUMN);
		inDb.autoEnterType = ColumnInfo.SEQUENCE_AUTO_ENTER;
		inDb.autoEnterSubType = ColumnInfo.DATABASE_IDENTITY;

		new DBIQuickFixUpdateInfoFromColumn()
		{
			@Override
			protected String getDbiSortingKey()
			{
				return DbiPreferences.DBI_SORT_BY_NAME;
			}
		}.run(differenceOnTable(TableDifference.COLUMN_SEQ_TYPE_OVERRIDEN, "id", inDb, inFile));

		assertEquals(ColumnInfo.DATABASE_IDENTITY, writtenColumns().get(0).autoEnterSubType);
	}

	@Test
	void updateInfoFromColumnWithoutADbiFileWritesNothing() throws Exception
	{
		when(Boolean.valueOf(dbiFile.exists())).thenReturn(Boolean.FALSE);

		DBIQuickFixUpdateInfoFromColumn.getInstance()
			.run(differenceOnTable(TableDifference.COLUMN_CONFLICT, "a", def("a", text(10), true, 0), def("a", integer(), true, 0)));

		verifyNothingWritten();
	}

	/** the fix that creates a database column, with the warnings it would show recorded */
	private static DBIQuickFixCreateColumnInDB createColumnInDB(List<String> warnings)
	{
		return new DBIQuickFixCreateColumnInDB()
		{
			@Override
			protected void showWarning(String title, String message)
			{
				warnings.add(title + ": " + message);
			}
		};
	}

	private TableDifference missingColumnWithSequence(int sequenceType, boolean supported) throws Exception
	{
		ColumnInfoDef inFile = def("id", integer(), false, IBaseColumn.PK_COLUMN);
		inFile.autoEnterType = ColumnInfo.SEQUENCE_AUTO_ENTER;
		inFile.autoEnterSubType = sequenceType;
		when(Boolean.valueOf(server.supportsSequenceType(sequenceType, null))).thenReturn(Boolean.valueOf(supported));
		TableDifference difference = differenceOnTable(TableDifference.COLUMN_MISSING_FROM_DB, "id", null, inFile);
		when(difference.getColumnString()).thenReturn("example_data.orders.id");
		return difference;
	}

	@Test
	void aNewColumnWithAnUnsupportedSequenceTypeGetsAServoySequenceWithAWarning() throws Exception
	{
		Column created = column("id");
		when(table.createNewColumn(any(IValidateName.class), eq("id"), eq(integer()))).thenReturn(created);
		List<String> warnings = new java.util.ArrayList<>();

		createColumnInDB(warnings).run(missingColumnWithSequence(ColumnInfo.DATABASE_SEQUENCE, false));

		verify(created).setSequenceType(ColumnInfo.SERVOY_SEQUENCE);
		assertEquals(1, warnings.size());
		assertTrue(warnings.get(0).startsWith("Unsupported sequence type: The DB information on column 'example_data.orders.id' has '"),
			warnings.get(0));
		verify(server).syncTableObjWithDB(table, false, true);
	}

	@Test
	void aNewDbIdentColumnInAnExistingTableIsOnlyMarkedAsSuchWithAWarning() throws Exception
	{
		Column created = column("id");
		when(table.createNewColumn(any(IValidateName.class), eq("id"), eq(integer()))).thenReturn(created);
		List<String> warnings = new java.util.ArrayList<>();

		createColumnInDB(warnings).run(missingColumnWithSequence(ColumnInfo.DATABASE_IDENTITY, true));

		verify(created).setSequenceType(ColumnInfo.DATABASE_IDENTITY);
		assertEquals(1, warnings.size());
		assertTrue(warnings.get(0).startsWith("Creating 'dbident' column in existing table: "), warnings.get(0));
	}

	@Test
	void aFailingColumnCreationIsKeptAndTheDbiWritesAreEnabledAgain() throws Exception
	{
		RepositoryException failure = new RepositoryException("no connection");
		Column created = column("amount");
		when(table.createNewColumn(any(IValidateName.class), eq("amount"), eq(integer()))).thenReturn(created);
		when(server.syncTableObjWithDB(table, false, true)).thenThrow(failure);
		DBIQuickFixCreateColumnInDB fix = createColumnInDB(new java.util.ArrayList<>());

		fix.run(differenceOnTable(TableDifference.COLUMN_MISSING_FROM_DB, "amount", null, def("amount", integer(), true, 0)));

		assertSame(failure, fix.retrieveException(true).getCause());
		verify(dmm).setWritesEnabled(true);
		verify(dbiFile, never()).touch(any());
	}

	private static IMarker marker(String serverName, String tableName, String columnName)
	{
		IMarker marker = mock(IMarker.class);
		when(Boolean.valueOf(marker.exists())).thenReturn(Boolean.TRUE);
		when(marker.getAttribute(TableDifference.ATTRIBUTE_SERVERNAME, null)).thenReturn(serverName);
		when(marker.getAttribute(TableDifference.ATTRIBUTE_TABLENAME, null)).thenReturn(tableName);
		when(marker.getAttribute(TableDifference.ATTRIBUTE_COLUMNNAME, null)).thenReturn(columnName);
		return marker;
	}

	@Test
	void theDifferenceOfAMarkerComesFromTheDataModelManager()
	{
		TableDifference difference = difference(TableDifference.COLUMN_MISSING_FROM_DB, "a", null, null, false);
		when(dmm.getColumnDifference(SERVER, TABLE, "a")).thenReturn(difference);
		IMarker gone = marker(SERVER, TABLE, "a");
		when(Boolean.valueOf(gone.exists())).thenReturn(Boolean.FALSE);

		assertSame(difference, TableDifferenceQuickFix.getTableDifference(marker(SERVER, TABLE, "a")));
		assertNull(TableDifferenceQuickFix.getTableDifference(marker(null, TABLE, "a")));
		assertNull(TableDifferenceQuickFix.getTableDifference(gone));
		when(model.getDataModelManager()).thenReturn(null);
		assertNull(TableDifferenceQuickFix.getTableDifference(marker(SERVER, TABLE, "a")));
	}

	@Test
	void otherMarkersAreTheDatabaseMarkersTheFixCanHandleExceptTheCurrentOne() throws CoreException
	{
		TableDifference missingFromDb = difference(TableDifference.COLUMN_MISSING_FROM_DB, "a", null, null, false);
		TableDifference missingFromDbi = difference(TableDifference.COLUMN_MISSING_FROM_DBI_FILE, "b", null, null, false);
		when(dmm.getColumnDifference(SERVER, TABLE, "a")).thenReturn(missingFromDb);
		when(dmm.getColumnDifference(SERVER, TABLE, "b")).thenReturn(missingFromDbi);
		IMarker current = marker(SERVER, TABLE, "a");
		IMarker sameKind = marker(SERVER, TABLE, "a");
		IMarker otherKind = marker(SERVER, TABLE, "b");
		IMarker otherType = marker(SERVER, TABLE, "a");
		for (IMarker m : List.of(current, sameKind, otherKind))
		{
			when(m.getType()).thenReturn(ServoyBuilder.DATABASE_INFORMATION_MARKER_TYPE);
		}
		when(otherType.getType()).thenReturn("org.eclipse.core.resources.problemmarker");
		IMarker broken = marker(SERVER, TABLE, "a");
		when(broken.getType()).thenThrow(new CoreException(Status.CANCEL_STATUS));
		DBIQuickFixDeleteInfoForColumn fix = DBIQuickFixDeleteInfoForColumn.getInstance();
		fix.setCurrentMarker(current);

		IMarker[] others = fix.findOtherMarkers(new IMarker[] { current, sameKind, otherKind, otherType, broken });

		assertEquals(List.of(sameKind), List.of(others));
	}

	@Test
	void runningOnAMarkerUsesItsDifference() throws Exception
	{
		dbiFileWith(def("id", integer(), false, 0), def("gone", integer(), true, 0));
		TableDifference goneDifference = difference(TableDifference.COLUMN_MISSING_FROM_DB, "gone", null, def("gone", integer(), true, 0), false);
		when(dmm.getColumnDifference(SERVER, TABLE, "gone")).thenReturn(goneDifference);
		IMarker withoutDifference = marker(SERVER, TABLE, "unknown");
		IMarker gone = marker(SERVER, TABLE, "gone");

		DBIQuickFixDeleteInfoForColumn.getInstance().run(withoutDifference);
		verifyNothingWritten();
		DBIQuickFixDeleteInfoForColumn.getInstance().run(gone);

		assertEquals(List.of("id"), writtenColumns().stream().map(c -> c.name).toList());
	}
}
