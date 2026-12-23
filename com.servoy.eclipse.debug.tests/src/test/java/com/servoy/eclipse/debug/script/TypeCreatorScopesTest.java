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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.runtime.Path;
import org.eclipse.dltk.javascript.typeinfo.model.Member;
import org.eclipse.dltk.javascript.typeinfo.model.Type;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.sablo.specification.PackageSpecification;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebLayoutSpecification;

import com.servoy.base.persistence.IBaseColumn;
import com.servoy.base.persistence.constants.IColumnTypeConstants;
import com.servoy.base.persistence.constants.IFormConstants;
import com.servoy.j2db.persistence.AggregateVariable;
import com.servoy.j2db.persistence.Column;
import com.servoy.j2db.persistence.ColumnInfo;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IDataProvider;
import com.servoy.j2db.persistence.IRootObject;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.Relation;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.ScriptCalculation;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.Pair;

class TypeCreatorScopesTest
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

	@Nested
	class Scopes
	{
		@Test
		@DisplayName("the generic Scopes type only has a hidden array lookup of Scope")
		void generic()
		{
			Type scopes = tc.type("Scopes");
			Member lookup = member(scopes, "[]");
			assertAll(() -> assertEquals(1, scopes.getMembers().size()), () -> assertEquals("Scope", typeName(lookup)), () -> assertFalse(lookup.isVisible()));
		}

		@Test
		@DisplayName("Scopes<solution> has a read only property per scope, typed by the scope and its solution, with the scope file as resource")
		void perSolution()
		{
			tc.workspace();
			Solution module = mock(Solution.class);
			doReturn("mod").when(module).getName();
			doReturn(module).when(module).getRootObject();
			doReturn(tc.fx.solution).when(tc.fx.solution).getRootObject();
			doReturn(List.of(new Pair<String, IRootObject>("globals", tc.fx.solution), new Pair<String, IRootObject>("utils", module)))
				.when(tc.fx.flattenedSolution)
				.getScopes();

			Type scopes = tc.type("Scopes<sol>");

			Member utils = member(scopes, "utils");
			assertAll(() -> assertEquals("Scopes", scopes.getSuperType().getName()),
				() -> assertEquals("Scope<sol/globals>", typeName(member(scopes, "globals"))),
				() -> assertEquals("Scope<mod/utils>", typeName(utils)),
				() -> assertEquals("Global scope utils defined in solution mod", utils.getDescription()),
				() -> assertNotNull(utils.getAttribute(TypeCreator.RESOURCE)));
		}

		@Test
		@DisplayName("a scope of the active solution or a module has the globals members and its relations as super type")
		void scope()
		{
			doReturn(List.of(new Pair<String, IRootObject>("utils", tc.fx.solution))).when(tc.fx.flattenedSolution).getScopes();
			doReturn(Boolean.TRUE).when(tc.fx.flattenedSolution).hasModule("mod");

			Type main = tc.type("Scope<sol/globals>");
			Type module = tc.type("Scope<mod/utils>");
			Type other = tc.type("Scope<other/utils>");
			Type byScopeName = tc.type("Scope<utils>");

			assertAll(() -> assertNotNull(member(main, "allmethods")), () -> assertNotNull(member(main, "allvariables")),
				() -> assertNotNull(member(main, "allrelations")), () -> assertEquals("Relations<sol/globals>", main.getSuperType().getName()),
				() -> assertEquals("Relations<mod/utils>", module.getSuperType().getName()), () -> assertNull(other.getSuperType(), "not of this solution"),
				() -> assertEquals("Relations<utils>", byScopeName.getSuperType().getName(), "a scope name resolves to its solution"));
		}

		@Test
		@DisplayName("the generic Scope type has no members")
		void genericScope()
		{
			assertEquals(List.of(), tc.type("Scope").getMembers());
		}
	}

	@Nested
	class Forms
	{
		@Test
		@DisplayName("Forms<solution> lists the forms that are no form components, typed RuntimeForm<name>, with their data source and comment")
		void forms()
		{
			Form orders = tc.form("orders", "db:/db/orders");
			doReturn("main form").when(orders).getComment();
			Form noDataSource = tc.form("empty", null);
			Form component = tc.form("comp", null);
			doReturn(Boolean.TRUE).when(component).isFormComponent();
			Form deprecated = tc.form("old", null);
			doReturn("use orders").when(deprecated).getDeprecated();
			doReturn(List.of(orders, noDataSource, component, deprecated).iterator()).when(tc.fx.flattenedSolution).getForms(false);

			Type forms = tc.type("Forms<sol>");

			Member ordersMember = member(forms, "orders");
			assertAll(() -> assertEquals("Forms<sol>", forms.getName()), () -> assertEquals("Forms", forms.getSuperType().getName()),
				() -> assertEquals("RuntimeForm<orders>", typeName(ordersMember)),
				() -> assertSame(orders, ordersMember.getAttribute(TypeCreator.LAZY_VALUECOLLECTION)),
				() -> assertEquals("Form based on datasource: db:/db/orders<br/> Comment: main form", ordersMember.getDescription()),
				() -> assertEquals("Form based on datasource: <no datasource>", member(forms, "empty").getDescription()),
				() -> assertNull(member(forms, "comp")),
				() -> assertTrue(member(forms, "old").isDeprecated()),
				() -> assertTrue(member(forms, "old").getDescription().endsWith("<b>Deprecated:</b>use orders")));
		}

		@Test
		@DisplayName("without a flattened solution Forms<> is the generic Forms type")
		void noSolution()
		{
			tc.fx.deactivateSolution();
			assertEquals("Forms", tc.type("Forms<sol>").getName());
		}

		@Test
		@DisplayName("a form with a data source has a foundset of it, elements and hidden containers of the form, and the table's traits")
		void runtimeForm() throws Exception
		{
			tc.table("orders");
			tc.form("f1", "db:/db/orders");

			Type form = tc.type("RuntimeForm<f1>");

			assertAll(() -> assertEquals("RuntimeForm", form.getSuperType().getName()),
				() -> assertEquals("JSFoundSet<db:/db/orders>", typeName(member(form, "foundset"))),
				() -> assertEquals("Elements<f1>", typeName(member(form, "elements"))), () -> assertTrue(member(form, "elements").isVisible()),
				() -> assertEquals("RuntimeContainers<f1>", typeName(member(form, "containers"))), () -> assertFalse(member(form, "containers").isVisible()),
				() -> assertFalse(member(form, "_super").isVisible()),
				() -> assertEquals(List.of("Dataproviders<sol;db:/db/orders>", "Relations<sol;db:/db/orders>"),
					form.getTraits().stream().map(Type::getName).toList()),
				() -> assertNotNull(form.getAttribute(TypeCreator.LAZY_VALUECOLLECTION)));
		}

		@Test
		@DisplayName("a form extending another has that form as super type and as _super value collection")
		void superForm() throws Exception
		{
			Form base = tc.form("base", null);
			Form sub = tc.form("sub", null);
			doReturn("base").when(sub).getExtendsID();

			Type type = tc.type("RuntimeForm<sub>");

			assertAll(() -> assertEquals("RuntimeForm<base>", type.getSuperType().getName()),
				() -> assertSame(base, member(type, "_super").getAttribute(TypeCreator.LAZY_VALUECOLLECTION)),
				() -> assertEquals(Boolean.TRUE, member(type, "_super").getAttribute(ValueCollectionProvider.SUPER_SCOPE)),
				() -> assertNull(member(type, "foundset"), "no data source"));
		}

		@Test
		@DisplayName("a view data source gives a ViewFoundSet of the view table of a module; without that table there is no form type")
		void viewForm() throws Exception
		{
			com.servoy.eclipse.model.view.ViewFoundsetsServer viewServer = mock(com.servoy.eclipse.model.view.ViewFoundsetsServer.class);
			ITable view = mock(com.servoy.eclipse.model.view.ViewFoundsetTable.class);
			doReturn("view:orders").when(view).getDataSource();
			doReturn(view).when(viewServer).getTable("orders");
			doReturn(viewServer).when(tc.fx.servoyProject).getViewFoundsetsServer();
			doReturn(new com.servoy.eclipse.model.nature.ServoyProject[] { tc.fx.servoyProject }).when(tc.fx.developerModel).getModulesOfActiveProject();
			doReturn(java.util.Collections.emptyIterator()).when(tc.fx.flattenedSolution).getTableNodes(view);
			tc.form("v", "view:orders");
			tc.form("missing", "view:nope");
			assertAll(() -> assertEquals("ViewFoundSet<view:orders>", typeName(member(tc.type("RuntimeForm<v>"), "foundset"))),
				() -> assertNull(tc.type("RuntimeForm<missing>")));
		}

		@Test
		@DisplayName("the form's encapsulation hides foundset, controller, data providers and elements; a responsive form shows its containers")
		void encapsulation() throws Exception
		{
			Form form = tc.form("f1", null);
			doReturn(Integer
				.valueOf(IFormConstants.HIDE_FOUNDSET | IFormConstants.HIDE_CONTROLLER | IFormConstants.HIDE_DATAPROVIDERS | IFormConstants.HIDE_ELEMENTS))
					.when(form).getEncapsulation();
			doReturn(Boolean.TRUE).when(form).isResponsiveLayout();

			Type type = tc.type("RuntimeForm<f1>");

			assertAll(() -> assertEquals("JSFoundSet", typeName(member(type, "foundset"))), () -> assertFalse(member(type, "foundset").isVisible()),
				() -> assertFalse(member(type, "controller").isVisible()), () -> assertFalse(member(type, "alldataproviders").isVisible()),
				() -> assertEquals("Array<String>", typeName(member(type, "allrelations"))), () -> assertFalse(member(type, "elements").isVisible()),
				() -> assertTrue(member(type, "containers").isVisible()));
		}

		@Test
		@DisplayName("an unknown form or no flattened solution gives no form type")
		void unknownForm()
		{
			Type unknown = tc.type("RuntimeForm<nope>");
			tc.fx.deactivateSolution();
			assertAll(() -> assertNull(unknown), () -> assertNull(tc.type("RuntimeForm<other>")));
		}

		@Test
		@DisplayName("the generic RuntimeForm has a hidden _super")
		void genericForm()
		{
			assertFalse(member(tc.type("RuntimeForm"), "_super").isVisible());
		}

		@Test
		@DisplayName("RuntimeContainers of a responsive form lists its named layout containers; otherwise it is empty")
		void containers() throws Exception
		{
			LayoutContainer container = mock(LayoutContainer.class);
			doReturn("main").when(container).getName();
			doReturn("pkg").when(container).getPackageName();
			doReturn("row").when(container).getSpecName();
			doReturn(Collections.emptyIterator()).when(container).getLayoutContainers();
			doReturn(Collections.emptyIterator()).when(container).getWebComponents();
			LayoutContainer unnamed = mock(LayoutContainer.class);
			doReturn(Collections.emptyIterator()).when(unnamed).getLayoutContainers();
			doReturn(Collections.emptyIterator()).when(unnamed).getWebComponents();
			Form responsive = tc.form("r", null);
			doReturn(Boolean.TRUE).when(responsive).isResponsiveLayout();
			doReturn(List.of(container, unnamed).iterator()).when(responsive).getAllLayoutContainers();
			tc.form("plain", null);
			@SuppressWarnings("unchecked")
			PackageSpecification<WebLayoutSpecification> pkg = mock(PackageSpecification.class);
			doReturn(mock(WebLayoutSpecification.class)).when(pkg).getSpecification("row");
			SpecProviderState state = mock(SpecProviderState.class);
			doReturn(Map.of("pkg", pkg)).when(state).getLayoutSpecifications();

			Type responsiveContainers;
			try (MockedStatic<WebComponentSpecProvider> provider = mockStatic(WebComponentSpecProvider.class))
			{
				provider.when(WebComponentSpecProvider::getSpecProviderState).thenReturn(state);
				responsiveContainers = tc.type("RuntimeContainers<r>");
			}
			Type plainContainers = tc.type("RuntimeContainers<plain>");
			Type unknown = tc.type("RuntimeContainers<nope>");

			Type responsive_ = responsiveContainers;
			assertAll(() -> assertEquals("Object", responsive_.getSuperType().getName()), () -> assertEquals(List.of(), plainContainers.getMembers()),
				() -> assertEquals(List.of(), unknown.getMembers()), () -> assertEquals(1, responsive_.getMembers().size()),
				() -> assertEquals("main", responsive_.getMembers().get(0).getName()),
				() -> assertEquals("RuntimeContainer", typeName(member(responsive_, "main"))));
		}

		@Test
		@DisplayName("a form component type has the members of the form's elements; without solution there is none")
		void formComponentType()
		{
			Field field = mock(Field.class);
			doReturn("customer").when(field).getName();
			Field unnamed = mock(Field.class);
			Form form = tc.form("fc", null);
			doReturn(List.of(field, unnamed)).when(form).getFlattenedObjects(any());
			Type type = tc.type("FormComponentType<fc>");
			Type unknown = tc.type("FormComponentType<nope>");
			tc.fx.deactivateSolution();
			assertAll(() -> assertEquals(1, type.getMembers().size()), () -> assertEquals("customer", type.getMembers().get(0).getName()),
				() -> assertEquals("RuntimeTextField", typeName(member(type, "customer"))), () -> assertEquals(List.of(), unknown.getMembers()),
				() -> assertNull(tc.type("FormComponentType<other>")));
		}
	}

	@Nested
	class RelationsAndDataproviders
	{
		@Test
		@DisplayName("Relations of a table lists its valid relations as foundsets, with the relation as resource and its description")
		void relations() throws Exception
		{
			ITable table = tc.table("orders");
			tc.table("lines");
			Relation relation = tc.relation("orders_to_lines", "orders", "lines");
			doReturn("lines of the order").when(relation).getComment();
			Relation invalid = tc.relation("broken", "orders", "missing");
			invalid.valid = Boolean.FALSE;
			doReturn(List.of(relation, invalid).iterator()).when(tc.fx.flattenedSolution).getRelations(table, true, false, false, false, false);

			Type relations = tc.type("Relations<sol;db:/db/orders>");

			Member member = member(relations, "orders_to_lines");
			assertAll(() -> assertEquals(1, relations.getMembers().size()), () -> assertEquals("JSFoundSet<orders_to_lines>", typeName(member)),
				() -> assertSame(relation, member.getAttribute(TypeCreator.RESOURCE)), () -> assertTrue(member.isVisible()),
				() -> assertEquals("Self referencing relation defined in solution:sol<br/>On table: db->lines<br/>Comment: lines of the order",
					member.getDescription()));
		}

		@Test
		@DisplayName("a relation on a table hidden in developer is deprecated; invisible relations are hidden")
		void hiddenTableAndInvisible() throws Exception
		{
			ITable table = tc.table("orders");
			tc.table("hidden");
			Relation relation = tc.relation("to_hidden", "orders", "hidden");
			IServerInternal server = mock(IServerInternal.class);
			doReturn(Boolean.TRUE).when(server).isTableMarkedAsHiddenInDeveloper("hidden");
			doReturn(server).when(tc.dataSourceManager).getServer("db:/db/hidden");
			doReturn(List.of(relation).iterator(), List.of(relation).iterator()).when(tc.fx.flattenedSolution).getRelations(table, true, false, false, false,
				false);

			Member visible = member(tc.type("Relations<sol;db:/db/orders>"), "to_hidden");
			Member invisible = member(tc.type("InvisibleRelations<sol;db:/db/orders>"), "to_hidden");

			assertAll(() -> assertTrue(visible.isDeprecated()), () -> assertTrue(visible.getDescription().endsWith("marked as HIDDEN in developer</b>.")),
				() -> assertFalse(invisible.isVisible()), () -> assertFalse(invisible.isDeprecated()));
		}

		@Test
		@DisplayName("the global relations of a scope are those that use that scope; a failing lookup is logged")
		void scopeRelations() throws Exception
		{
			doReturn(tc.fx.servoyProject).when(tc.fx.finderModel).getServoyProject("sol");
			Relation used = tc.relation("glob_used", "orders", "lines");
			doReturn(Boolean.TRUE).when(used).usesScope("utils");
			Relation unused = tc.relation("glob_unused", "orders", "lines");
			tc.table("lines");
			doReturn(List.of(used, unused).iterator()).when(tc.fx.flattenedSolution).getRelations(null, true, false, true, false, false);

			Type relations = tc.type("Relations<sol/utils>");
			RepositoryException failure = new RepositoryException("down");
			doThrow(failure).when(tc.fx.flattenedSolution).getRelations(null, true, false, true, false, false);
			tc.type("Relations<sol/other>");

			assertAll(() -> assertNotNull(member(relations, "glob_used")), () -> assertNull(member(relations, "glob_unused")));
			tc.fx.log.verify(() -> com.servoy.eclipse.model.util.ServoyLog.logError(failure));
		}

		@Test
		@DisplayName("Dataproviders of a table without solution lists the columns typed by their column type, skipping excluded ones")
		void tableColumns() throws Exception
		{
			Column text = column("name", IColumnTypeConstants.TEXT);
			Column date = column("created", IColumnTypeConstants.DATETIME);
			Column media = column("photo", IColumnTypeConstants.MEDIA);
			Column uuid = column("uid", IColumnTypeConstants.TEXT);
			ColumnInfo uuidInfo = mock(ColumnInfo.class);
			doReturn(Boolean.TRUE).when(uuidInfo).hasFlag(IBaseColumn.UUID_COLUMN);
			doReturn("unique id\nper row").when(uuidInfo).getDescription();
			doReturn(uuidInfo).when(uuid).getColumnInfo();
			Column excluded = column("secret", IColumnTypeConstants.TEXT);
			ColumnInfo excludedInfo = mock(ColumnInfo.class);
			doReturn(Boolean.TRUE).when(excludedInfo).isExcluded();
			doReturn(excludedInfo).when(excluded).getColumnInfo();
			tc.table("orders", text, date, media, uuid, excluded);

			Type type = tc.type("Dataproviders<db:/db/orders>");

			assertAll(() -> assertEquals("String", typeName(member(type, "name"))), () -> assertEquals("Date", typeName(member(type, "created"))),
				() -> assertEquals("Any", typeName(member(type, "photo"))), () -> assertEquals("UUID", typeName(member(type, "uid"))),
				() -> assertEquals("Column<br/>unique id<br/>per row", member(type, "uid").getDescription()), () -> assertNull(member(type, "secret")),
				() -> assertSame(text, member(type, "name").getAttribute(TypeCreator.RESOURCE)));
		}

		@Test
		@DisplayName("Dataproviders of a table in a solution adds its aggregates and calculations, deprecated for a hidden table, on the table's columns type")
		void solutionDataproviders() throws Exception
		{
			ITable table = tc.table("orders");
			doReturn(Boolean.TRUE).when(table).isMarkedAsHiddenInDeveloper();
			AggregateVariable sum = mock(AggregateVariable.class);
			doReturn("sum_total").when(sum).getDataProviderID();
			doReturn(Integer.valueOf(IColumnTypeConstants.NUMBER)).when(sum).getDataProviderType();
			doReturn(tc.fx.solution).when(sum).getRootObject();
			ScriptCalculation calc = mock(ScriptCalculation.class);
			doReturn("calc_label").when(calc).getDataProviderID();
			doReturn(Integer.valueOf(IColumnTypeConstants.INTEGER)).when(calc).getDataProviderType();
			doReturn(tc.fx.solution).when(calc).getRootObject();
			Map<String, IDataProvider> providers = new java.util.LinkedHashMap<>();
			providers.put("orderid", column("orderid", IColumnTypeConstants.INTEGER));
			providers.put("sum_total", sum);
			providers.put("calc_label", calc);
			doReturn(providers).when(tc.fx.flattenedSolution).getAllDataProvidersForTable(table);

			Type type = tc.type("Dataproviders<sol;db:/db/orders>");
			Type invisible = tc.type("InvisibleDataproviders<sol;db:/db/orders>");

			Member aggregate = member(type, "sum_total");
			assertAll(() -> assertEquals("Dataproviders<db:/db/orders>", type.getSuperType().getName()),
				() -> assertNull(member(type, "orderid"), "columns are in the super type"),
				() -> assertEquals("Number", typeName(aggregate)), () -> assertTrue(aggregate.isDeprecated()),
				() -> assertEquals("Aggregate (sol) <b>of table marked as HIDDEN in developer</b>", aggregate.getDescription()),
				() -> assertEquals("Calculation (sol) <b>of table marked as HIDDEN in developer</b>", member(type, "calc_label").getDescription()),
				() -> assertFalse(member(invisible, "calc_label").isVisible()));
		}

		@Test
		@DisplayName("an unknown data source gives empty relations and data providers")
		void unknownDataSource()
		{
			assertAll(() -> assertEquals(List.of(), tc.type("Dataproviders<db:/db/nope>").getMembers()),
				() -> assertEquals(List.of(), tc.type("Relations<sol;db:/db/nope>").getMembers()));
		}
	}

	@Test
	@DisplayName("the elements of a form are typed by their runtime type; without elements the type only refers to Elements")
	void elements()
	{
		tc.form("f1", null);
		Type elements = tc.type("Elements<f1>");
		Type unknown = tc.type("Elements<nope>");
		assertAll(() -> assertEquals("Elements", elements.getSuperType().getName()), () -> assertNull(unknown.getSuperType()),
			() -> assertNotNull(member(tc.type("Elements"), "allnames")));
	}

	@Test
	@DisplayName("the relations of a table are looked up as primary table, unsorted, without globals")
	void relationLookupFlags() throws Exception
	{
		ITable table = tc.table("orders");
		doReturn(List.<Relation> of().iterator()).when(tc.fx.flattenedSolution).getRelations(eq(table), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean(),
			anyBoolean());
		assertEquals(List.of(), tc.type("Relations<sol;db:/db/orders>").getMembers());
		org.mockito.Mockito.verify(tc.fx.flattenedSolution).getRelations(table, true, false, false, false, false);
	}

	@Test
	@DisplayName("the in-memory server of the modules is used for mem: data sources")
	void memTable() throws Exception
	{
		com.servoy.eclipse.model.inmemory.MemServer memServer = mock(com.servoy.eclipse.model.inmemory.MemServer.class);
		ITable memTable = mock(com.servoy.eclipse.model.inmemory.MemTable.class);
		doReturn(memTable).when(memServer).getTable("cache");
		doReturn(memServer).when(tc.fx.servoyProject).getMemServer();
		doReturn(new com.servoy.eclipse.model.nature.ServoyProject[] { tc.fx.servoyProject }).when(tc.fx.developerModel).getModulesOfActiveProject();
		doReturn(List.of(column("key", IColumnTypeConstants.TEXT))).when(memTable).getColumns();
		assertEquals("String", typeName(member(tc.type("Dataproviders<mem:cache>"), "key")));
	}

	/**
	 * SVY-21490: the resource of a scope property (used for F3 navigation) is the scope file, tests/&lt;scope&gt;.js for a test scope.
	 */
	@Nested
	class ScopeResources
	{
		@Test
		@DisplayName("a test scope's resource is <solution>/tests/<scope>.js, a production scope's resource <solution>/<scope>.js")
		void scopeResourcePaths()
		{
			IWorkspaceRoot root = tc.workspace();
			IFile testFile = mock(IFile.class);
			IFile productionFile = mock(IFile.class);
			doReturn(testFile).when(root).getFile(Path.fromPortableString("sol/tests/mytests.js"));
			doReturn(productionFile).when(root).getFile(Path.fromPortableString("sol/utils.js"));
			doReturn(tc.fx.solution).when(tc.fx.solution).getRootObject();
			doReturn(new String[] { "mytests" }).when(tc.fx.solution).getRuntimeProperty(Solution.TEST_SCOPE_NAMES);
			doReturn(List.of(new Pair<String, IRootObject>("mytests", tc.fx.solution), new Pair<String, IRootObject>("utils", tc.fx.solution)))
				.when(tc.fx.flattenedSolution)
				.getScopes();

			Type scopes = tc.type("Scopes<sol>");

			assertAll(() -> assertSame(testFile, member(scopes, "mytests").getAttribute(TypeCreator.RESOURCE)),
				() -> assertSame(productionFile, member(scopes, "utils").getAttribute(TypeCreator.RESOURCE)));
		}
	}
}
