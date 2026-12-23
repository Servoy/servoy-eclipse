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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.dltk.javascript.typeinfo.TypeUtil;
import org.eclipse.dltk.javascript.typeinfo.model.ClassType;
import org.eclipse.dltk.javascript.typeinfo.model.Member;
import org.eclipse.dltk.javascript.typeinfo.model.Method;
import org.eclipse.dltk.javascript.typeinfo.model.Property;
import org.eclipse.dltk.javascript.typeinfo.model.SimpleType;
import org.eclipse.dltk.javascript.typeinfo.model.Type;
import org.eclipse.dltk.javascript.typeinfo.model.TypeInfoModelFactory;
import org.eclipse.dltk.javascript.typeinfo.model.Visibility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.servoy.base.persistence.IBaseColumn;
import com.servoy.eclipse.debug.tests.utils.ScriptContextFixture;
import com.servoy.eclipse.model.nature.ServoyDeveloperProject;
import com.servoy.eclipse.model.nature.ServoyNGPackageProject;
import com.servoy.j2db.persistence.AggregateVariable;
import com.servoy.j2db.persistence.Column;
import com.servoy.j2db.persistence.ColumnInfo;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IDataProvider;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.Relation;
import com.servoy.j2db.persistence.RepositoryException;

class ElementResolverTest
{
	private ScriptContextFixture fx;
	private ElementResolver resolver;

	@BeforeEach
	void setUp()
	{
		fx = new ScriptContextFixture();
		resolver = new ElementResolver();
	}

	@AfterEach
	void tearDown()
	{
		fx.close();
	}

	private static Type type(String name)
	{
		Type type = TypeInfoModelFactory.eINSTANCE.createType();
		type.setName(name);
		return type;
	}

	private static Property property(String name)
	{
		Property property = TypeInfoModelFactory.eINSTANCE.createProperty();
		property.setName(name);
		return property;
	}

	private static Relation relation(String name)
	{
		Relation relation = mock(Relation.class);
		doReturn(name).when(relation).getName();
		return relation;
	}

	private Form form(String name)
	{
		Form form = mock(Form.class);
		doReturn(name).when(form).getName();
		doReturn("db:/db/orders").when(form).getDataSource();
		doReturn(form).when(fx.flattenedSolution).getForm(name);
		doReturn(form).when(fx.flattenedSolution).getFlattenedForm(form);
		return form;
	}

	private ITable table() throws Exception
	{
		ITable table = mock(ITable.class);
		doReturn("db:/db/orders").when(table).getDataSource();
		IServer server = mock(IServer.class);
		doReturn(table).when(server).getTable("orders");
		doReturn(server).when(fx.solution).getServer("db");
		doReturn(table).when(fx.flattenedSolution).getTable("db:/db/orders");
		return table;
	}

	@Nested
	class TypeNames
	{
		@Test
		@DisplayName("without prefix all names that have a type are listed")
		void all()
		{
			Set<String> names = resolver.getTypeNames(null);
			assertTrue(names.containsAll(Set.of("application", "controller", "currentcontroller", "foundset", "elements", "containers", "forms",
				"scopes", "plugins", "alldataproviders", "datasources", "EventType", "JSPermission", "JSForm", "JSWebComponent")), names.toString());
		}

		@Test
		@DisplayName("a prefix keeps the names that start with it, ignoring case")
		void prefix()
		{
			assertAll(() -> assertEquals(Set.of("application"), resolver.getTypeNames("APP")),
				() -> assertEquals(resolver.getTypeNames(null), resolver.getTypeNames("  ")),
				() -> assertEquals(Set.of("JSPermission"), resolver.getTypeNames("jsp")));
		}
	}

	@Nested
	class ListGlobals
	{
		@Test
		@DisplayName("a developer project only knows developerBridge and forms")
		void developerProject()
		{
			doReturn(mock(ServoyDeveloperProject.class)).when(fx.developerModel).getServoyProject(ScriptContextFixture.SOLUTION);
			assertEquals(Set.of("developerBridge", "forms"), resolver.listGlobals(fx.context, null));
		}

		@Test
		@DisplayName("a file of an inactive solution has no globals")
		void inactiveSolution()
		{
			fx.deactivateSolution();
			assertEquals(Set.of(), resolver.listGlobals(fx.context, null));
		}

		@Test
		@DisplayName("in globals.js the form only names are removed and the global relations are added")
		void globalsFile() throws Exception
		{
			Relation global = relation("glob_rel");
			doReturn(List.of(global).iterator()).when(fx.flattenedSolution).getRelations(null, true, false);

			Set<String> names = resolver.listGlobals(fx.context, null);

			assertAll(() -> assertTrue(names.containsAll(Set.of("application", "glob_rel", "scopes")), names.toString()),
				() -> assertFalse(names.contains("controller")), () -> assertFalse(names.contains("foundset")),
				() -> assertFalse(names.contains("elements")), () -> assertFalse(names.contains("globals"), "the globals file itself has no globals prefix"),
				() -> assertFalse(names.contains("servoyDeveloper"), "only in the scripting console"));
		}

		@Test
		@DisplayName("in another scope the globals prefix is added; the scripting console also gets servoyDeveloper")
		void otherScopeInConsole() throws Exception
		{
			fx.file("utils.js");
			doReturn(List.<Relation> of().iterator()).when(fx.flattenedSolution).getRelations(null, true, false);
			ValueCollectionProvider.setGenerateFullGlobalCollection(Boolean.TRUE);
			Set<String> names;
			try
			{
				names = resolver.listGlobals(fx.context, null);
			}
			finally
			{
				ValueCollectionProvider.setGenerateFullGlobalCollection(Boolean.FALSE);
			}
			assertTrue(names.containsAll(Set.of("globals", "servoyDeveloper")), names.toString());
		}

		@Test
		@DisplayName("a failing relation lookup in a scope is logged and the other names stay")
		void relationsFail() throws Exception
		{
			RepositoryException failure = new RepositoryException("broken");
			doThrow(failure).when(fx.flattenedSolution).getRelations(null, true, false);

			Set<String> names = resolver.listGlobals(fx.context, null);

			assertTrue(names.contains("application"));
			fx.log.verify(() -> com.servoy.eclipse.model.util.ServoyLog.logError("Can't get global relations", failure));
		}

		@Test
		@DisplayName("in a form file the super form, data providers and relations of its table are added; containers only for responsive forms")
		void formFile() throws Exception
		{
			fx.file("forms/f1.js");
			Form form = form("f1");
			doReturn("base").when(form).getExtendsID();
			ITable table = table();
			doReturn(Map.of("orderid", mock(IDataProvider.class))).when(fx.flattenedSolution).getAllDataProvidersForTable(table);
			doReturn(List.of(relation("orders_to_lines")).iterator()).when(fx.flattenedSolution).getRelations(table, true, false);

			Set<String> names = resolver.listGlobals(fx.context, null);

			assertAll(() -> assertTrue(names.containsAll(Set.of("controller", "foundset", "elements", "globals", "_super", "orderid", "orders_to_lines")),
				names.toString()), () -> assertFalse(names.contains("containers")));
		}

		@Test
		@DisplayName("a responsive form keeps containers and a form without super form has no _super")
		void responsiveFormFile() throws Exception
		{
			fx.file("forms/f1.js");
			Form form = form("f1");
			doReturn(Boolean.TRUE).when(form).isResponsiveLayout();
			table();
			doReturn(List.<Relation> of().iterator()).when(fx.flattenedSolution).getRelations(any(ITable.class), eq(true), eq(false));

			Set<String> names = resolver.listGlobals(fx.context, null);

			assertAll(() -> assertTrue(names.contains("containers")), () -> assertFalse(names.contains("_super")));
		}

		@Test
		@DisplayName("in a calculations file the names not available in calcs are removed and the table's data providers and relations are added")
		void calculationsFile() throws Exception
		{
			fx.file("datasources/db/orders_calculations.js");
			ITable table = table();
			doReturn(Map.of("total", mock(IDataProvider.class))).when(fx.flattenedSolution).getAllDataProvidersForTable(table);
			doReturn(List.of(relation("orders_to_lines")).iterator()).when(fx.flattenedSolution).getRelations(table, true, false);

			Set<String> names = resolver.listGlobals(fx.context, null);

			assertAll(() -> assertTrue(names.containsAll(Set.of("getDataSource", "globals", "total", "orders_to_lines", "application")), names.toString()),
				() -> assertFalse(names.contains("forms")), () -> assertFalse(names.contains("databaseManager")),
				() -> assertFalse(names.contains("currentcontroller")));
		}

		@Test
		@DisplayName("in a foundset file the foundset members that are not plain data providers are added")
		void foundsetFile() throws Exception
		{
			fx.file("datasources/db/orders_entity.js");
			ITable table = table();
			Type foundset = type("JSFoundSet<db:/db/orders>");
			foundset.getMembers().add(property("orderid"));
			foundset.getMembers().add(property("sum_total"));
			foundset.getMembers().add(property("myMethod"));
			doReturn(foundset).when(fx.context).getType("JSFoundSet<db:/db/orders>");
			doReturn(Map.of("orderid", mock(Column.class), "sum_total", mock(AggregateVariable.class))).when(fx.flattenedSolution)
				.getAllDataProvidersForTable(table);

			Set<String> names = resolver.listGlobals(fx.context, null);

			assertAll(() -> assertTrue(names.containsAll(Set.of("sum_total", "myMethod", "databaseManager")), names.toString()),
				() -> assertFalse(names.contains("orderid")), () -> assertFalse(names.contains("forms")));
		}

		@Test
		@DisplayName("a _server.js file of an NG package project gets the server side scripting names")
		void ngPackageServerFile() throws Exception
		{
			fx.deactivateSolution();
			fx.file("comp/comp_server.js");
			doReturn(Boolean.TRUE).when(fx.project).hasNature(ServoyNGPackageProject.NATURE_ID);

			assertEquals(Set.of("servoyApi", "console"), resolver.listGlobals(fx.context, null));
		}
	}

	@Nested
	class ResolveElements
	{
		@ParameterizedTest
		@ValueSource(strings = { "Object", "String", "Promise" })
		@DisplayName("the JavaScript base types are not resolved here")
		void baseTypes(String name)
		{
			assertNull(resolver.resolveElements(fx.context, name));
		}

		@Test
		@DisplayName("document and $ are known so they are never reported")
		void domNames()
		{
			fx.deactivateSolution();
			Member document = resolver.resolveElement(fx.context, "document");
			Member dollar = resolver.resolveElement(fx.context, "$");

			assertAll(() -> assertInstanceOf(Property.class, document), () -> assertTrue(((Property)document).isReadOnly()),
				() -> assertInstanceOf(Method.class, dollar), () -> assertEquals("selector", ((Method)dollar).getParameters().get(0).getName()));
		}

		@Test
		@DisplayName("globals needs an active solution and refers to its globals scope")
		void globals()
		{
			SimpleType scope = TypeUtil.ref(type("Scope<sol/globals>"));
			doReturn(scope).when(fx.context).getTypeRef("Scope<sol/globals>");

			Property globals = (Property)resolver.resolveElement(fx.context, "globals");
			fx.deactivateSolution();

			assertAll(() -> assertEquals("globals", globals.getName()), () -> assertTrue(globals.isReadOnly()), () -> assertSame(scope, globals.getType()),
				() -> assertNull(resolver.resolveElements(fx.context, "globals")));
		}

		@Test
		@DisplayName("a top level name is a read only property of the type of that name, with its description")
		void topLevelName()
		{
			Type jsApplication = type("JSApplication");
			jsApplication.setDescription("the application");
			doReturn(jsApplication).when(fx.context).getType("JSApplication");

			Property application = (Property)resolver.resolveElement(fx.context, "application");

			assertAll(() -> assertEquals("application", application.getName()), () -> assertTrue(application.isReadOnly()),
				() -> assertSame(jsApplication, ((SimpleType)application.getType()).getTarget()),
				() -> assertEquals("the application", application.getDescription()),
				() -> assertTrue(application.isVisible()), () -> assertFalse(application.isDeprecated()));
		}

		@Test
		@DisplayName("a deprecated or invisible type gives a deprecated or invisible property, and alldataproviders is always deprecated")
		void deprecatedNames()
		{
			fx.file("forms/f1.js");
			form("f1");
			Type security = type("JSSecurity");
			security.setDeprecated(true);
			security.setVisible(false);
			doReturn(security).when(fx.context).getType("JSSecurity");
			doReturn(type("Array")).when(fx.context).getType("Array");

			Property securityProperty = (Property)resolver.resolveElement(fx.context, "security");
			Property all = (Property)resolver.resolveElement(fx.context, "alldataproviders");

			assertAll(() -> assertTrue(securityProperty.isDeprecated()), () -> assertFalse(securityProperty.isVisible()), () -> assertTrue(all.isDeprecated()),
				() -> assertFalse(all.isVisible()));
		}

		@Test
		@DisplayName("a constant type name is a class reference to that type")
		void constantType()
		{
			Type jsForm = type("JSForm");
			doReturn(jsForm).when(fx.context).getType("JSForm");

			Property property = (Property)resolver.resolveElement(fx.context, "JSForm");

			assertSame(jsForm, assertInstanceOf(ClassType.class, property.getType()).getTarget());
		}

		@Test
		@DisplayName("an Any type gives an any typed property")
		void anyType()
		{
			doReturn(type("Any")).when(fx.context).getType("JSDataSources");
			Property property = (Property)resolver.resolveElement(fx.context, "datasources");
			assertInstanceOf(org.eclipse.dltk.javascript.typeinfo.model.AnyType.class, property.getType());
		}

		@Test
		@DisplayName("form only names are hidden outside forms, and names not available in calculations or foundset methods are hidden there")
		void hiddenNames()
		{
			doReturn(type("Controller")).when(fx.context).getType("Controller");
			doReturn(type("JSDatabaseManager")).when(fx.context).getType("JSDatabaseManager");
			doReturn(type("Forms")).when(fx.context).getType("Forms");
			Set<Member> controllerInGlobals = resolver.resolveElements(fx.context, "controller");
			fx.file("datasources/db/orders_calculations.js");
			Set<Member> databaseManagerInCalc = resolver.resolveElements(fx.context, "databaseManager");
			fx.file("datasources/db/orders_entity.js");
			Set<Member> formsInFoundset = resolver.resolveElements(fx.context, "forms");
			Set<Member> databaseManagerInFoundset = resolver.resolveElements(fx.context, "databaseManager");

			assertAll(() -> assertNull(controllerInGlobals), () -> assertNull(databaseManagerInCalc), () -> assertNull(formsInFoundset),
				() -> assertEquals(1, databaseManagerInFoundset.size()));
		}

		@Test
		@DisplayName("the dynamic type names use the form, its data source or the main solution")
		void dynamicTypeNames()
		{
			fx.file("forms/f1.js");
			Form form = form("f1");
			Type elements = type("Elements<f1>");
			Type containers = type("RuntimeContainers<f1>");
			Type foundset = type("JSFoundSet<db:/db/orders>");
			Type forms = type("Forms<sol>");
			Type scopes = type("Scopes<sol>");
			doReturn(elements).when(fx.context).getType("Elements<f1>");
			doReturn(containers).when(fx.context).getType("RuntimeContainers<f1>");
			doReturn(foundset).when(fx.context).getType("JSFoundSet<db:/db/orders>");
			doReturn(forms).when(fx.context).getType("Forms<sol>");
			doReturn(scopes).when(fx.context).getType("Scopes<sol>");
			Type viewFoundset = type("ViewFoundSet<view:v1>");
			doReturn(viewFoundset).when(fx.context).getType("ViewFoundSet<view:v1>");

			Member elementsMember = resolver.resolveElement(fx.context, "elements");
			Member containersMember = resolver.resolveElement(fx.context, "containers");
			Member foundsetMember = resolver.resolveElement(fx.context, "foundset");
			Member formsMember = resolver.resolveElement(fx.context, "forms");
			Member scopesMember = resolver.resolveElement(fx.context, "scopes");
			doReturn("view:v1").when(form).getDataSource();
			Member viewFoundsetMember = resolver.resolveElement(fx.context, "foundset");

			assertAll(() -> assertSame(elements, ((SimpleType)elementsMember.getType()).getTarget()),
				() -> assertSame(containers, ((SimpleType)containersMember.getType()).getTarget()),
				() -> assertSame(foundset, ((SimpleType)foundsetMember.getType()).getTarget()),
				() -> assertSame(forms, ((SimpleType)formsMember.getType()).getTarget()),
				() -> assertSame(scopes, ((SimpleType)scopesMember.getType()).getTarget()),
				() -> assertSame(viewFoundset, ((SimpleType)viewFoundsetMember.getType()).getTarget()));
		}

		@Test
		@DisplayName("without active solution the dynamic type names fall back to their generic names")
		void dynamicTypeNamesWithoutSolution()
		{
			fx.deactivateSolution();
			Type forms = type("Forms");
			Type scopes = type("Scopes");
			doReturn(forms).when(fx.context).getType("Forms");
			doReturn(scopes).when(fx.context).getType("Scopes");
			doReturn(type("JSFoundSet")).when(fx.context).getType("JSFoundSet");

			assertAll(() -> assertSame(forms, ((SimpleType)resolver.resolveElement(fx.context, "forms").getType()).getTarget()),
				() -> assertSame(scopes, ((SimpleType)resolver.resolveElement(fx.context, "scopes").getType()).getTarget()));
		}

		@Test
		@DisplayName("a member that the scope type already has is returned from that type")
		void memberOfScopeType()
		{
			Type scope = type("Scope<sol/globals>");
			Property counter = property("counter");
			scope.getMembers().add(counter);
			doReturn(scope).when(fx.context).getType("Scope<sol/globals>");

			assertEquals(Set.of(counter), resolver.resolveElements(fx.context, "counter"));
		}

		@Test
		@DisplayName("a form member is made visible when its type is visible, and hidden when its type is hidden")
		void formMembersVisibility()
		{
			fx.file("forms/f1.js");
			form("f1");
			Type runtimeForm = type("RuntimeForm<f1>");
			Property hiddenWithVisibleType = property("shown");
			hiddenWithVisibleType.setVisible(false);
			hiddenWithVisibleType.setType(TypeUtil.ref(type("Visible")));
			Type hiddenType = type("Hidden");
			hiddenType.setVisible(false);
			Property visibleWithHiddenType = property("hidden");
			visibleWithHiddenType.setType(TypeUtil.ref(hiddenType));
			runtimeForm.getMembers().add(hiddenWithVisibleType);
			runtimeForm.getMembers().add(visibleWithHiddenType);
			doReturn(runtimeForm).when(fx.context).getType("RuntimeForm<f1>");

			Member shown = resolver.resolveElement(fx.context, "shown");
			Member hidden = resolver.resolveElement(fx.context, "hidden");

			assertAll(() -> assertTrue(shown.isVisible()), () -> assertEquals(Visibility.PUBLIC, shown.getVisibility()),
				() -> assertFalse(hidden.isVisible()), () -> assertEquals(Visibility.INTERNAL, hidden.getVisibility()),
				() -> assertFalse(hiddenWithVisibleType.isVisible(), "the type's own member is not changed"));
		}

		@Test
		@DisplayName("a relation name is a foundset of that relation with the relation as resource")
		void relationName() throws Exception
		{
			Relation relation = ElementResolverTest.relation("orders_to_lines");
			doReturn(relation).when(fx.flattenedSolution).getRelation("orders_to_lines");
			doReturn("old").when(relation).getDeprecated();
			doThrow(new RepositoryException("bad")).when(relation).getPrimaryDataProviders(fx.flattenedSolution);
			Type foundset = type("JSFoundSet<orders_to_lines>");
			doReturn(foundset).when(fx.context).getType("JSFoundSet<orders_to_lines>");

			Property property = (Property)resolver.resolveElement(fx.context, "orders_to_lines");

			assertAll(() -> assertSame(foundset, ((SimpleType)property.getType()).getTarget()),
				() -> assertSame(relation, property.getAttribute(TypeCreator.RESOURCE)),
				() -> assertTrue(property.isDeprecated()),
				() -> assertTrue(property.getDescription().startsWith("Relation with errors (check for problem markers):bad"), property.getDescription()));
		}

		@Test
		@DisplayName("a column of the form's table is a writable property typed by the column, with the column description")
		void column() throws Exception
		{
			fx.file("forms/f1.js");
			form("f1");
			ITable table = table();
			Column column = mock(Column.class);
			ColumnInfo info = mock(ColumnInfo.class);
			doReturn(info).when(column).getColumnInfo();
			doReturn(Boolean.TRUE).when(info).hasFlag(IBaseColumn.UUID_COLUMN);
			doReturn("line1\nline2").when(info).getDescription();
			doReturn(Map.of("orderid", column)).when(fx.flattenedSolution).getAllDataProvidersForTable(table);
			Type uuid = type("UUID");
			doReturn(uuid).when(fx.context).getType("UUID");
			doReturn(type("RuntimeForm<f1>")).when(fx.context).getType("RuntimeForm<f1>");

			Property property = (Property)resolver.resolveElement(fx.context, "orderid");

			assertAll(() -> assertFalse(property.isReadOnly()), () -> assertSame(uuid, ((SimpleType)property.getType()).getTarget()),
				() -> assertSame(column, property.getAttribute(TypeCreator.RESOURCE)),
				() -> assertEquals("Column<br/>line1<br/>line2", property.getDescription()));
		}

		@Test
		@DisplayName("in a calculation file getDataSource is a String method when it is no data provider")
		void getDataSourceInCalc() throws Exception
		{
			fx.file("datasources/db/orders_calculations.js");
			ITable table = table();
			doReturn(Map.of()).when(fx.flattenedSolution).getAllDataProvidersForTable(table);

			Method method = (Method)resolver.resolveElement(fx.context, "getDataSource");

			assertAll(() -> assertEquals("getDataSource", method.getName()), () -> assertEquals("String", method.getType().getName()));
		}

		@Test
		@DisplayName("in a foundset file an unknown name is looked up in the foundset type of the table")
		void foundsetMember() throws Exception
		{
			fx.file("datasources/db/orders_entity.js");
			ITable table = table();
			doReturn(Map.of()).when(fx.flattenedSolution).getAllDataProvidersForTable(table);
			Type foundset = type("JSFoundSet<db:/db/orders>");
			Property myMethod = property("myMethod");
			foundset.getMembers().add(myMethod);
			doReturn(foundset).when(fx.context).getType("JSFoundSet<db:/db/orders>");

			assertEquals(Set.of(myMethod), resolver.resolveElements(fx.context, "myMethod"));
		}

		@Test
		@DisplayName("servoyDeveloper and developerBridge need an active project, developerBridge also a developer project")
		void developerNames()
		{
			doReturn(type("servoyDeveloper")).when(fx.context).getType("servoyDeveloper");
			doReturn(type("developerBridge")).when(fx.context).getType("developerBridge");
			Set<Member> bridgeInNormalProject = resolver.resolveElements(fx.context, "developerBridge");
			doReturn(mock(ServoyDeveloperProject.class)).when(fx.developerModel).getServoyProject(ScriptContextFixture.SOLUTION);
			Set<Member> bridgeInDeveloperProject = resolver.resolveElements(fx.context, "developerBridge");
			doReturn(null).when(fx.finderModel).getActiveProject();

			assertAll(() -> assertEquals(Set.of(), bridgeInNormalProject), () -> assertEquals(1, bridgeInDeveloperProject.size()),
				() -> assertNull(resolver.resolveElements(fx.context, "servoyDeveloper")),
				() -> assertNull(resolver.resolveElements(fx.context, "developerBridge")));
		}

		@Test
		@DisplayName("in a _server.js file of an NG package the server side names are typed by their own type, but only with an active project")
		void serverSideNames() throws Exception
		{
			fx.deactivateSolution();
			fx.file("comp/comp_server.js");
			doReturn(Boolean.TRUE).when(fx.project).hasNature(ServoyNGPackageProject.NATURE_ID);
			SimpleType consoleType = TypeUtil.ref(type("console"));
			doReturn(consoleType).when(fx.context).getTypeRef("console");

			Property console = (Property)resolver.resolveElement(fx.context, "console");
			doReturn(null).when(fx.finderModel).getActiveProject();

			assertAll(() -> assertSame(consoleType, console.getType()),
				() -> assertEquals("Supports console logging in the serverside scripting code of web objects.", console.getDescription()),
				() -> assertNull(resolver.resolveElements(fx.context, "servoyApi")));
		}

		@Test
		@DisplayName("_super is a property with the super form as lazy value collection")
		void superForm()
		{
			fx.file("forms/f1.js");
			Form form = form("f1");
			doReturn("base").when(form).getExtendsID();
			Form base = mock(Form.class);
			doReturn(base).when(fx.flattenedSolution).getForm("base");

			Set<Member> members = resolver.resolveElements(fx.context, "_super");
			doReturn(null).when(fx.flattenedSolution).getForm("base");

			Member member = members.iterator().next();
			assertAll(() -> assertEquals(1, members.size()), () -> assertSame(base, member.getAttribute(TypeCreator.LAZY_VALUECOLLECTION)),
				() -> assertEquals(Boolean.TRUE, member.getAttribute(ValueCollectionProvider.SUPER_SCOPE)),
				() -> assertEquals(Set.of(), resolver.resolveElements(fx.context, "_super")));
		}
	}

	@Test
	@DisplayName("the project name comes from the reference source, else from the model element, and the form from a form file only")
	void staticLookups()
	{
		fx.file("forms/f1.js");
		Form form = form("f1");
		assertAll(() -> assertEquals("sol", ElementResolver.getProjectName(fx.context)),
			() -> assertSame(fx.flattenedSolution, ElementResolver.getFlattenedSolution(fx.context)),
			() -> assertSame(form, ElementResolver.getForm(fx.context)), () -> assertNull(ElementResolver.getFlattenedSolution((String)null)));
		fx.file("globals.js");
		assertNull(ElementResolver.getForm(fx.context));
		doReturn(null).when(fx.modelElement).getResource();
		assertNull(ElementResolver.getProjectName(fx.context));
	}

	/**
	 * SVY-21490: a file in the tests folder of the solution gets the context of its production counterpart: tests/&lt;scope&gt;.js the
	 * one of a scope file, tests/forms/&lt;form&gt;.js the one of a form file.
	 */
	@Nested
	class TestsFolder
	{
		@Test
		@DisplayName("tests/<scope>.js is a scope file: no form only names, the globals prefix and the global relations")
		void testScopeFileListsScopeGlobals() throws Exception
		{
			fx.file("tests/utils.js");
			doReturn(List.of(relation("glob_rel")).iterator()).when(fx.flattenedSolution).getRelations(null, true, false);

			Set<String> names = resolver.listGlobals(fx.context, null);

			assertAll(() -> assertTrue(names.containsAll(Set.of("globals", "glob_rel", "scopes")), names.toString()),
				() -> assertFalse(names.contains("controller"), names.toString()), () -> assertFalse(names.contains("foundset")),
				() -> assertFalse(names.contains("elements")));
		}

		@Test
		@DisplayName("tests/<scope>.js gets the same names as the production <scope>.js")
		void testScopeFileListsTheSameAsProductionScopeFile() throws Exception
		{
			doAnswer(invocation -> List.of(relation("glob_rel")).iterator()).when(fx.flattenedSolution).getRelations(null, true, false);
			fx.file("utils.js");
			Set<String> production = resolver.listGlobals(fx.context, null);
			fx.file("tests/utils.js");
			Set<String> test = resolver.listGlobals(fx.context, null);

			assertEquals(production, test);
		}

		@Test
		@DisplayName("tests/forms/<form>.js is a form file: form names, the super form, the data providers and relations of its table")
		void testFormFileListsFormGlobals() throws Exception
		{
			fx.file("tests/forms/f1.js");
			Form form = form("f1");
			doReturn("base").when(form).getExtendsID();
			ITable table = table();
			doReturn(Map.of("orderid", mock(IDataProvider.class))).when(fx.flattenedSolution).getAllDataProvidersForTable(table);
			doReturn(List.of(relation("orders_to_lines")).iterator()).when(fx.flattenedSolution).getRelations(table, true, false);

			Set<String> names = resolver.listGlobals(fx.context, null);

			assertTrue(names.containsAll(Set.of("controller", "foundset", "elements", "globals", "_super", "orderid", "orders_to_lines")),
				names.toString());
		}

		@Test
		@DisplayName("a deeper folder below tests is neither a scope nor a form file")
		void nestedTestsFolderIsNoScopeOrFormFile() throws Exception
		{
			fx.file("tests/other/f1.js");
			Form form = form("f1");
			doReturn("base").when(form).getExtendsID();

			Set<String> names = resolver.listGlobals(fx.context, null);

			assertAll(() -> assertFalse(names.contains("_super"), names.toString()), () -> assertFalse(names.contains("globals"), names.toString()),
				() -> assertNull(ElementResolver.getForm(fx.context)));
		}

		@Test
		@DisplayName("in tests/<scope>.js a name resolves to the member of the scope type Scope<solution/scope>")
		void testScopeFileResolvesScopeMembers()
		{
			fx.file("tests/utils.js");
			Type scope = type("Scope<sol/utils>");
			Property counter = property("counter");
			scope.getMembers().add(counter);
			doReturn(scope).when(fx.context).getType("Scope<sol/utils>");

			assertEquals(Set.of(counter), resolver.resolveElements(fx.context, "counter"));
		}

		@Test
		@DisplayName("in tests/forms/<form>.js a name resolves to the member of RuntimeForm<form>, and the form is the context form")
		void testFormFileResolvesFormMembers()
		{
			fx.file("tests/forms/f1.js");
			Form form = form("f1");
			Type runtimeForm = type("RuntimeForm<f1>");
			Property shown = property("shown");
			runtimeForm.getMembers().add(shown);
			doReturn(runtimeForm).when(fx.context).getType("RuntimeForm<f1>");

			assertAll(() -> assertEquals(Set.of(shown), resolver.resolveElements(fx.context, "shown")),
				() -> assertSame(form, ElementResolver.getForm(fx.context)));
		}
	}
}
