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
package com.servoy.eclipse.debug.script;

import static com.servoy.eclipse.debug.script.TypeCreatorFixture.column;
import static com.servoy.eclipse.debug.script.TypeCreatorFixture.member;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;

import java.sql.Types;
import java.util.LinkedHashMap;
import java.util.List;

import org.eclipse.dltk.javascript.typeinfo.model.AnyType;
import org.eclipse.dltk.javascript.typeinfo.model.FunctionType;
import org.eclipse.dltk.javascript.typeinfo.model.Member;
import org.eclipse.dltk.javascript.typeinfo.model.Method;
import org.eclipse.dltk.javascript.typeinfo.model.Parameter;
import org.eclipse.dltk.javascript.typeinfo.model.ParameterKind;
import org.eclipse.dltk.javascript.typeinfo.model.Type;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.servoy.base.persistence.IBaseColumn;
import com.servoy.base.persistence.constants.IColumnTypeConstants;
import com.servoy.eclipse.core.repository.EclipseUserManager;
import com.servoy.eclipse.model.inmemory.MemServer;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.dataprocessing.IDataSet;
import com.servoy.j2db.persistence.Column;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.Menu;
import com.servoy.j2db.persistence.Procedure;
import com.servoy.j2db.persistence.ProcedureColumn;
import com.servoy.j2db.persistence.Relation;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.ServerConfig;
import com.servoy.j2db.persistence.ValueList;
import com.servoy.j2db.query.ColumnType;
import com.servoy.j2db.scripting.info.EventType;

class TypeCreatorDataSourcesTest
{
	private TypeCreatorFixture tc;

	@BeforeEach
	void setUp()
	{
		tc = new TypeCreatorFixture();
	}

	@AfterEach
	void tearDown()
	{
		tc.close();
	}

	private static String typeName(Member member)
	{
		return member.getType() == null ? null : member.getType().getName();
	}

	private static String typeName(Parameter parameter)
	{
		return parameter.getType() == null ? null : parameter.getType().getName();
	}

	private static Method method(Type type, String name, int parameters)
	{
		return (Method)TypeCreatorFixture.members(type, name).stream().filter(m -> ((Method)m).getParameters().size() == parameters).findFirst().get();
	}

	@Nested
	class FoundSets
	{
		@Test
		@DisplayName("a table foundset returns records and foundsets of that table and has a forEach callback typed by them")
		void tableFoundset() throws Exception
		{
			tc.table("orders");
			Type foundset = tc.type("JSFoundSet<db:/db/orders>");
			FunctionType callback = (FunctionType)method(foundset, "forEach", 1).getParameters().get(0).getType();
			assertAll(() -> assertEquals("JSFoundSet", foundset.getSuperType().getName()),
				() -> assertEquals("JSRecord<db:/db/orders>", typeName(method(foundset, "getSelectedRecord", 0))),
				() -> assertEquals("Array<JSRecord<db:/db/orders>>", typeName(method(foundset, "getSelectedRecords", 0))),
				() -> assertEquals("JSFoundSet<db:/db/orders>", typeName(method(foundset, "duplicateFoundSet", 0))),
				() -> assertEquals("QBSelect<db:/db/orders>", typeName(method(foundset, "getQuery", 0))),
				() -> assertEquals("Array<JSRecord>", typeName(method(foundset, "getParentRecords", 0)), "no relation, parent unknown"),
				() -> assertEquals("JSRecord<db:/db/orders>", typeName(callback.getParameters().get(0))),
				() -> assertEquals(ParameterKind.OPTIONAL, callback.getParameters().get(1).getKind()),
				() -> assertEquals("JSFoundSet<db:/db/orders>", typeName(callback.getParameters().get(2))));
		}

		@Test
		@DisplayName("a related foundset has the foreign table's records, the primary table's parents and its internal members marked hidden in related")
		void relatedFoundset() throws Exception
		{
			tc.table("orders");
			tc.table("lines");
			tc.relation("orders_to_lines", "orders", "lines");

			Type foundset = tc.type("JSFoundSet<orders_to_lines>");

			assertAll(() -> assertEquals("JSFoundSet<db:/db/lines>", foundset.getSuperType().getName()),
				() -> assertEquals("JSRecord<db:/db/lines>", typeName(method(foundset, "getSelectedRecord", 0))),
				() -> assertEquals("Array<JSRecord<db:/db/orders>>", typeName(method(foundset, "getParentRecords", 0))),
				() -> assertEquals("JSFoundSet<db:/db/lines>", typeName(method(foundset, "unrelate", 0))),
				() -> assertTrue(foundset.getMembers().stream().anyMatch(m -> Boolean.TRUE.equals(m.getAttribute(TypeCreator.HIDDEN_IN_RELATED)))));
		}

		@Test
		@DisplayName("an unknown table, an invalid relation or no solution gives no foundset type")
		void unknown()
		{
			Type unknownTable = tc.type("JSFoundSet<db:/db/nope>");
			Type unknownRelation = tc.type("JSFoundSet<nope>");
			tc.fx.deactivateSolution();
			assertAll(() -> assertNull(unknownTable), () -> assertNull(unknownRelation), () -> assertNull(tc.type("JSFoundSet<db:/db/other>")));
		}

		@Test
		@DisplayName("a record of a table has its foundset; the plain JSRecord and JSFoundSet have deprecated hidden index properties")
		void record() throws Exception
		{
			tc.table("orders");
			Type record = tc.type("JSRecord<db:/db/orders>");
			Type foundset = tc.type("JSFoundSet");
			assertAll(() -> assertEquals("JSFoundSet<db:/db/orders>", typeName(member(record, "foundset"))),
				() -> assertEquals("JSRecord", record.getSuperType().getName()),
				() -> assertTrue(member(foundset, "maxRecordIndex").isDeprecated()), () -> assertFalse(member(foundset, "selectedIndex").isVisible()),
				() -> assertNotNull(member(tc.type("JSRecord"), "foundset")));
		}

		@Test
		@DisplayName("a record type config gives a foundset with properties for its fields")
		void recordConfig()
		{
			Type foundset = tc.type("JSFoundSet<{name:String}>");
			assertEquals("String", typeName(member(foundset, "name")));
		}

		@Test
		@DisplayName("a table hidden in developer makes its foundset deprecated")
		void hiddenTable() throws Exception
		{
			ITable orders = tc.table("orders");
			doReturn(Boolean.TRUE).when(orders).isMarkedAsHiddenInDeveloper();
			Type foundset = tc.type("JSFoundSet<db:/db/orders>");
			assertAll(() -> assertTrue(foundset.isDeprecated()),
				() -> assertEquals("<b>Based on a table that is marked as HIDDEN in developer</b>", foundset.getDescription()));
		}

		@Test
		@DisplayName("a view foundset and record of a view table give view records and foundsets of that view")
		void viewFoundset() throws Exception
		{
			com.servoy.eclipse.model.view.ViewFoundsetsServer viewServer = mock(com.servoy.eclipse.model.view.ViewFoundsetsServer.class);
			ITable view = mock(com.servoy.eclipse.model.view.ViewFoundsetTable.class);
			doReturn("view:orders").when(view).getDataSource();
			doReturn(view).when(viewServer).getTable("orders");
			doReturn(viewServer).when(tc.fx.servoyProject).getViewFoundsetsServer();
			doReturn(new ServoyProject[] { tc.fx.servoyProject }).when(tc.fx.developerModel).getModulesOfActiveProject();
			doReturn(java.util.Collections.emptyIterator()).when(tc.fx.flattenedSolution).getTableNodes(view);

			Type foundset = tc.type("ViewFoundSet<view:orders>");
			Type record = tc.type("ViewRecord<view:orders>");

			assertAll(() -> assertEquals("ViewFoundSet", foundset.getSuperType().getName()),
				() -> assertEquals("ViewRecord<view:orders>", typeName(method(foundset, "getSelectedRecord", 0))),
				() -> assertEquals("ViewFoundSet<view:orders>", typeName(member(record, "foundset"))),
				() -> assertEquals("ViewRecord", record.getSuperType().getName()),
				() -> assertEquals("JSFoundSet", tc.type("ViewFoundSet").getSuperType().getName()), () -> assertNotNull(tc.type("ViewRecord")));
		}

		@Test
		@DisplayName("a menu item record has the menu item properties, its children and its foundset")
		void menuItemRecord()
		{
			Type record = tc.type("MenuItemRecord");
			assertAll(() -> assertEquals("String", typeName(member(record, "itemID"))), () -> assertEquals("Boolean", typeName(member(record, "enabled"))),
				() -> assertEquals("MenuFoundSet", typeName(member(record, "children_menu_items"))),
				() -> assertEquals("Object", typeName(member(record, "callbackArguments"))));
		}

		@Test
		@DisplayName("a dataset with a record config has its fields and JSDataSet as super type; without config it is no dataset")
		void dataset()
		{
			Type dataset = tc.type("JSDataSet<{name:String,count:Number}>");
			assertAll(() -> assertEquals("JSDataSet", dataset.getSuperType().getName()), () -> assertEquals("Number", typeName(member(dataset, "count"))),
				() -> assertNull(tc.creator.createType(TypeCreatorFixture.CONTEXT, "JSDataSet<")));
		}
	}

	@Nested
	class QueryBuilder
	{
		@Test
		@DisplayName("a query of a table returns its parts for that table and the root is a plain QBSelect")
		void select() throws Exception
		{
			tc.table("orders");
			Type select = tc.type("QBSelect<db:/db/orders>");
			assertAll(() -> assertEquals("QBSelect", select.getSuperType().getName()),
				() -> assertEquals("QBJoins<db:/db/orders>", typeName(member(select, "joins"))),
				() -> assertEquals("QBColumns<db:/db/orders>", typeName(member(select, "columns"))),
				() -> assertEquals("QBSelect", typeName(member(select, "root"))),
				() -> assertEquals("QBTableClause", tc.type("QBSelect").getSuperType().getName()));
		}

		@Test
		@DisplayName("the columns of a table are typed by their column type, excluded columns skipped")
		void columns() throws Exception
		{
			Column vector = column("embedding", IColumnTypeConstants.MEDIA);
			doReturn(Boolean.TRUE).when(vector).hasFlag(IBaseColumn.VECTOR_COLUMN);
			Column excluded = column("secret", IColumnTypeConstants.TEXT);
			doReturn(Boolean.TRUE).when(excluded).hasFlag(IBaseColumn.EXCLUDED_COLUMN);
			Column array = column("tags", 0);
			doReturn(ColumnType.getInstance(Types.ARRAY, 0, 0, Types.VARCHAR)).when(array).getColumnType();
			Column other = column("blob", 0);
			doReturn(ColumnType.getInstance(Types.OTHER, 0, 0)).when(other).getColumnType();
			tc.table("orders", column("created", IColumnTypeConstants.DATETIME), column("name", IColumnTypeConstants.TEXT),
				column("price", IColumnTypeConstants.NUMBER), column("id", IColumnTypeConstants.INTEGER), column("photo", IColumnTypeConstants.MEDIA), vector,
				excluded, array, other);

			Type columns = tc.type("QBColumns<db:/db/orders>");

			assertAll(() -> assertEquals("QBDatetimeColumn<db:/db/orders>", typeName(member(columns, "created"))),
				() -> assertEquals("QBTextColumn<db:/db/orders>", typeName(member(columns, "name"))),
				() -> assertEquals("QBNumberColumn<db:/db/orders>", typeName(member(columns, "price"))),
				() -> assertEquals("QBIntegerColumn<db:/db/orders>", typeName(member(columns, "id"))),
				() -> assertEquals("QBMediaColumn<db:/db/orders>", typeName(member(columns, "photo"))),
				() -> assertEquals("QBVectorColumn<db:/db/orders>", typeName(member(columns, "embedding"))),
				() -> assertEquals("QBArrayColumn<db:/db/orders>", typeName(member(columns, "tags"))),
				() -> assertEquals("QBColumn<db:/db/orders>", typeName(member(columns, "blob"))), () -> assertNull(member(columns, "secret")),
				() -> assertEquals("Object", columns.getSuperType().getName()));
		}

		@Test
		@DisplayName("the columns of a relation are those of its foreign table")
		void relationColumns() throws Exception
		{
			tc.table("lines", column("qty", IColumnTypeConstants.INTEGER));
			tc.relation("orders_to_lines", "orders", "lines");
			assertEquals("QBIntegerColumn<db:/db/lines>", typeName(member(tc.type("QBColumns<orders_to_lines>"), "qty")));
		}

		@Test
		@DisplayName("the joins of a table list its valid relations as joins; multi-server ones are deprecated and a hidden table deprecates the type")
		void joins() throws Exception
		{
			ITable orders = tc.table("orders");
			doReturn(Boolean.TRUE).when(orders).isMarkedAsHiddenInDeveloper();
			tc.table("lines");
			Relation toLines = tc.relation("orders_to_lines", "orders", "lines");
			Relation multi = tc.relation("orders_to_remote", "orders", "lines");
			doReturn(Boolean.TRUE).when(multi).isMultiServer();
			doReturn(List.of(toLines, multi).iterator()).when(tc.fx.flattenedSolution).getRelations(orders, true, false, false, false, false);

			Type joins = tc.type("QBJoins<db:/db/orders>");

			assertAll(() -> assertEquals("QBJoin<orders_to_lines>", typeName(member(joins, "orders_to_lines"))),
				() -> assertFalse(member(joins, "orders_to_lines").isDeprecated()),
				() -> assertTrue(member(joins, "orders_to_remote").isDeprecated()),
				() -> assertTrue(member(joins, "orders_to_remote").getDescription().endsWith("<b>Joins cannot be made using multi-server relations</b>")),
				() -> assertTrue(joins.isDeprecated()));
		}

		@Test
		@DisplayName("a failing relation lookup for the joins is logged")
		void joinsFail() throws Exception
		{
			ITable orders = tc.table("orders");
			RepositoryException failure = new RepositoryException("down");
			doThrow(failure).when(tc.fx.flattenedSolution).getRelations(orders, true, false, false, false, false);
			assertEquals("QBJoins", tc.type("QBJoins<db:/db/orders>").getSuperType().getName());
			tc.fx.log.verify(() -> com.servoy.eclipse.model.util.ServoyLog.logError(failure));
		}

		@Test
		@DisplayName("the parent of a join of a relation is a table clause of the relation's primary table")
		void join() throws Exception
		{
			tc.relation("orders_to_lines", "orders", "lines");
			Type join = tc.type("QBJoin<orders_to_lines>");
			assertAll(() -> assertEquals("QBTableClause<db:/db/orders>", typeName(member(join, "parent"))),
				() -> assertEquals("QBColumns<orders_to_lines>", typeName(member(join, "columns"))),
				() -> assertEquals("QBJoin", join.getSuperType().getName()),
				() -> assertEquals("QBTableClause", tc.type("QBJoin").getSuperType().getName()));
		}
	}

	@Nested
	class DataSources
	{
		@Test
		@DisplayName("a data source of a table returns its foundsets, records and queries for that table")
		void dataSource() throws Exception
		{
			tc.table("orders");
			Type dataSource = tc.type("JSDataSource<db:/db/orders>");
			assertAll(() -> assertEquals("JSDataSource", dataSource.getSuperType().getName()),
				() -> assertEquals("JSFoundSet<db:/db/orders>", typeName(method(dataSource, "getFoundSet", 0))),
				() -> assertEquals("QBSelect<db:/db/orders>", typeName(method(dataSource, "createSelect", 0))),
				() -> assertEquals("JSRecord<db:/db/orders>", typeName(method(dataSource, "getRecord", 1))));
		}

		@Test
		@DisplayName("datasources.db lists every server as DBDataSourceServer and datasources.sp only servers with procedures")
		void servers() throws Exception
		{
			IServerInternal db = (IServerInternal)tc.server;
			doReturn(mock(ServerConfig.class)).when(db).getConfig();
			IServer plain = mock(IServer.class, withSettings().extraInterfaces(IServerInternal.class));
			doReturn(mock(ServerConfig.class)).when((IServerInternal)plain).getConfig();
			doReturn(new String[] { "db", "plain" }).when(tc.serverManager).getServerNames(false, false, true, true);
			doReturn(db).when(tc.serverManager).getServer("db", false, false);
			doReturn(plain).when(tc.serverManager).getServer("plain", false, false);
			doReturn(List.of(new Procedure("p", List.of(), new LinkedHashMap<>()))).when(tc.server).getProcedures();

			Type dbType = tc.type("DBDataSource");
			Type spType = tc.type("SPDataSource");

			assertAll(() -> assertEquals("DBDataSourceServer<db:/db/>", typeName(member(dbType, "db"))), () -> assertNotNull(member(dbType, "plain")),
				() -> assertEquals("Server", member(dbType, "db").getDescription()),
				() -> assertEquals("SPDataSourceServer<db:/db/>", typeName(member(spType, "db"))),
				() -> assertNull(member(spType, "plain"), "no IServer with procedures"),
				() -> assertEquals("DBDataSourceServer", typeName(dbType.getSuperType().getMembers().get(0))));
		}

		@Test
		@DisplayName("a server lists its tables and views as JSDataSource of that table")
		void serverTables() throws Exception
		{
			doReturn(List.of("orders")).when((IServerInternal)tc.server).getTableAndViewNames(true, true);
			doReturn(Integer.valueOf(ITable.VIEW)).when(tc.server).getTableType("orders");

			Type server = tc.type("DBDataSourceServer<db:/db/>");

			Member orders = member(server, "orders");
			assertAll(() -> assertEquals("JSDataSource<db:/db/orders>", typeName(orders)), () -> assertEquals("VIEW", orders.getDescription()),
				() -> assertInstanceOf(TableConfig.class, orders.getAttribute(TypeCreator.RESOURCE)),
				() -> assertEquals("DBDataSourceServer", server.getSuperType().getName()),
				() -> assertEquals("DBDataSourceServer<db:/db/>", typeName(method(server, "getDataModelCloneFrom", 0))));
		}

		@Test
		@DisplayName("a failing table list of a server is logged")
		void serverTablesFail() throws Exception
		{
			RepositoryException failure = new RepositoryException("down");
			doThrow(failure).when((IServerInternal)tc.server).getTableAndViewNames(true, true);
			assertEquals(List.of(), tc.type("DBDataSourceServer<db:/db/>").getMembers().stream().filter(m -> !(m instanceof Method)).toList());
			tc.fx.log.verify(() -> com.servoy.eclipse.model.util.ServoyLog.logError(failure));
		}

		@Test
		@DisplayName("a procedure server lists its procedures, typed by their result sets, with parameters typed by their SQL type")
		void procedures() throws Exception
		{
			LinkedHashMap<String, List<ProcedureColumn>> one = new LinkedHashMap<>();
			one.put("rs", List.of());
			LinkedHashMap<String, List<ProcedureColumn>> two = new LinkedHashMap<>();
			two.put("first", List.of());
			two.put("second", List.of());
			List<ProcedureColumn> parameters = List.of(new ProcedureColumn("flag", ColumnType.getInstance(Types.BOOLEAN, 0, 0)),
				new ProcedureColumn("when", ColumnType.getInstance(Types.TIMESTAMP, 0, 0)),
				new ProcedureColumn("count", ColumnType.getInstance(Types.INTEGER, 0, 0)),
				new ProcedureColumn("name", ColumnType.getInstance(Types.VARCHAR, 0, 0)),
				new ProcedureColumn("data", ColumnType.getInstance(Types.BLOB, 0, 0)));
			doReturn(List.of(new Procedure("single", parameters, one), new Procedure("multi", List.of(), two),
				new Procedure("none", List.of(), new LinkedHashMap<>())))
					.when(tc.server).getProcedures();

			Type server = tc.type("SPDataSourceServer<db:/db/>");

			Method single = (Method)member(server, "single");
			Method multi = (Method)member(server, "multi");
			assertAll(() -> assertEquals("JSDataSet", typeName(single)), () -> assertEquals("Boolean", typeName(single.getParameters().get(0))),
				() -> assertEquals("Date", typeName(single.getParameters().get(1))), () -> assertEquals("Number", typeName(single.getParameters().get(2))),
				() -> assertEquals("String", typeName(single.getParameters().get(3))),
				() -> assertInstanceOf(AnyType.class, single.getParameters().get(4).getType()),
				() -> assertEquals("JSDataSet",
					typeName(member(((org.eclipse.dltk.javascript.typeinfo.model.SimpleType)multi.getType()).getTarget(), "second"))),
				() -> assertNull(member(server, "none").getType()), () -> assertEquals(List.of(), tc.type("SPDataSourceServer").getMembers()));
		}

		@Test
		@DisplayName("datasources.mem, view and menu list the in-memory tables, view foundsets and menus of the active modules")
		void memViewMenu() throws Exception
		{
			MemServer memServer = mock(MemServer.class);
			doReturn(List.of("cache")).when(memServer).getTableNames(false);
			doReturn(memServer).when(tc.fx.servoyProject).getMemServer();
			com.servoy.eclipse.model.view.ViewFoundsetsServer viewServer = mock(com.servoy.eclipse.model.view.ViewFoundsetsServer.class);
			doReturn(List.of("active")).when(viewServer).getTableNames(false);
			doReturn(viewServer).when(tc.fx.servoyProject).getViewFoundsetsServer();
			doReturn(new ServoyProject[] { tc.fx.servoyProject }).when(tc.fx.finderModel).getModulesOfActiveProject();
			ITable cache = mock(ITable.class);
			doReturn("mem:cache").when(cache).getDataSource();
			doReturn(cache).when(tc.dataSourceManager).getDataSource("mem:cache");
			ITable active = mock(ITable.class);
			doReturn("view:active").when(active).getDataSource();
			doReturn(active).when(tc.dataSourceManager).getDataSource("view:active");
			Menu menu = mock(Menu.class);
			doReturn("main").when(menu).getName();
			doReturn(List.of(menu).iterator()).when(tc.fx.flattenedSolution).getMenus(true);

			Type mem = tc.type("MemDataSource");
			Type view = tc.type("ViewDataSource");
			Type menus = tc.type("MenuDataSource");

			assertAll(() -> assertEquals("JSDataSource<mem:cache>", typeName(member(mem, "cache"))),
				() -> assertEquals("TABLE", member(mem, "cache").getDescription()),
				() -> assertEquals("JSViewDataSource<view:active>", typeName(member(view, "active"))),
				() -> assertEquals("JSMenuDataSource<menu:main>", typeName(member(menus, "main"))),
				() -> assertEquals("Menu datasource", member(menus, "main").getDescription()));
		}

		@Test
		@DisplayName("a view data source and menu data source of a config return their own foundsets")
		void typedConfigs()
		{
			Type view = tc.type("JSViewDataSource<view:active>");
			Type menu = tc.type("JSMenuDataSource<menu:main>");
			assertAll(() -> assertEquals("JSViewDataSource", view.getSuperType().getName()),
				() -> assertEquals("JSMenuDataSource", menu.getSuperType().getName()),
				() -> assertEquals("JSMenuDataSource<menu:main>", menu.getName()),
				() -> assertEquals("MenuFoundSet<menu:main>", typeName(method(menu, "getFoundSet", 0))));
		}
	}

	@Nested
	class Constants
	{
		@Test
		@DisplayName("EventType lists the solution's event types as static properties of its own type")
		void eventTypes()
		{
			EventType custom = mock(EventType.class);
			doReturn("onCustom").when(custom).getName();
			doReturn("A custom event").when(custom).getDescription();
			EventType plain = mock(EventType.class);
			doReturn("onPlain").when(plain).getName();
			EventType form = mock(EventType.class);
			doReturn("onShow").when(form).getName();
			doReturn(Boolean.TRUE).when(form).isDefaultEvent();
			doReturn(List.of(custom, plain, form)).when(tc.fx.flattenedSolution).getEventTypes();

			Type type = tc.type("EventType<sol>");

			assertAll(() -> assertTrue(member(type, "onCustom").isStatic()),
				() -> assertSame(type, ((org.eclipse.dltk.javascript.typeinfo.model.SimpleType)member(type, "onCustom").getType()).getTarget()),
				() -> assertEquals("A custom event", member(type, "onCustom").getDescription()),
				() -> assertEquals("Custom event added from solution eventTypes property", member(type, "onPlain").getDescription()),
				() -> assertEquals("Default Form level event", member(type, "onShow").getDescription()),
				() -> assertEquals("EventType", type.getSuperType().getName()));
		}

		@Test
		@DisplayName("JSValueList.NAMES lists the value lists of the solution as strings")
		void valueLists()
		{
			ValueList colors = mock(ValueList.class);
			doReturn("colors").when(colors).getName();
			doReturn(List.of(colors).iterator()).when(tc.fx.flattenedSolution).getValueLists(false);

			Type type = tc.type("JSValueList");

			Member names = member(type, "NAMES");
			Member color = member(names.getDirectType(), "colors");
			assertAll(() -> assertTrue(names.isStatic()), () -> assertEquals("String", typeName(color)),
				() -> assertSame(colors, color.getAttribute(TypeCreator.RESOURCE)));
		}

		@Test
		@DisplayName("JSPermission lists the groups of the user manager except the administrators")
		void permissions()
		{
			EclipseUserManager userManager = mock(EclipseUserManager.class);
			IDataSet groups = mock(IDataSet.class);
			doReturn(Integer.valueOf(2)).when(groups).getRowCount();
			doReturn(new Object[] { Integer.valueOf(1), IRepository.ADMIN_GROUP }).when(groups).getRow(0);
			doReturn(new Object[] { Integer.valueOf(2), "sales" }).when(groups).getRow(1);
			doReturn("client").when(tc.applicationServer).getClientId();
			doReturn(groups).when(userManager).getGroups("client");
			doReturn(userManager).when(tc.fx.developerModel).getUserManager();

			Type type = tc.type("JSPermission");

			assertAll(() -> assertTrue(member(type, "sales").isStatic()), () -> assertNull(member(type, IRepository.ADMIN_GROUP)),
				() -> assertEquals("JSPermission", type.getSuperType().getName()));
		}

		@Test
		@DisplayName("JSForm has INSTANCES and NAMES of every form of the solution")
		void forms()
		{
			com.servoy.j2db.persistence.Form f1 = tc.form("f1", null);
			doReturn(List.of(f1).iterator()).when(tc.fx.flattenedSolution).getForms(true);

			Type type = tc.type("JSForm");

			Member instance = member(member(type, "INSTANCES").getDirectType(), "f1");
			Member name = member(member(type, "NAMES").getDirectType(), "f1");
			assertAll(() -> assertSame(type, ((org.eclipse.dltk.javascript.typeinfo.model.SimpleType)instance.getType()).getTarget()),
				() -> assertSame(f1, instance.getAttribute(TypeCreator.RESOURCE)), () -> assertEquals("String", typeName(name)));
		}
	}
}
