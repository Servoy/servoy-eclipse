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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.dltk.javascript.typeinfo.TypeMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebObjectSpecification;
import org.sablo.specification.WebServiceSpecProvider;
import org.sablo.specification.property.ICustomType;

import com.servoy.eclipse.debug.tests.utils.ScriptContextFixture;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.ScriptVariable;
import com.servoy.j2db.server.ngclient.utils.NGUtils;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.Debug;

class TypeProviderTest
{
	private ScriptContextFixture fx;
	private TypeProvider provider;
	private List<ScriptMethod> globalMethods;
	private List<Form> forms;

	/** The constant types ElementResolver knew before; the type creator behind the provider registers more when it initializes. */
	private final Map<String, String> constantTypeNames = new HashMap<>(ElementResolver.constantTypeNames);

	@BeforeEach
	void setUp()
	{
		fx = new ScriptContextFixture();
		provider = new TypeProvider();
		globalMethods = List.of();
		forms = List.of();
		doAnswer(invocation -> globalMethods.iterator()).when(fx.flattenedSolution).getScriptMethods(false);
		doAnswer(invocation -> forms.iterator()).when(fx.flattenedSolution).getForms(false);
	}

	@AfterEach
	void tearDown()
	{
		try
		{
			fx.close();
		}
		finally
		{
			ElementResolver.constantTypeNames.clear();
			ElementResolver.constantTypeNames.putAll(constantTypeNames);
		}
	}

	private static ScriptMethod method(String name, String scope, boolean constructor, boolean isPrivate)
	{
		ScriptMethod method = mock(ScriptMethod.class);
		doReturn(name).when(method).getName();
		doReturn(scope).when(method).getScopeName();
		doReturn(Boolean.valueOf(constructor)).when(method).isConstructor();
		doReturn(Boolean.valueOf(isPrivate)).when(method).isPrivate();
		return method;
	}

	private static ScriptVariable variable(String name, boolean isEnum, boolean constant)
	{
		ScriptVariable variable = mock(ScriptVariable.class);
		doReturn(name).when(variable).getName();
		doReturn(Boolean.valueOf(isEnum)).when(variable).isEnum();
		doReturn(Boolean.valueOf(constant)).when(variable).isConstant();
		return variable;
	}

	private Form form(String name, ScriptMethod... methods)
	{
		Form form = mock(Form.class);
		doReturn(name).when(form).getName();
		doAnswer(invocation -> List.of(methods).iterator()).when(form).getScriptMethods(false);
		doReturn(form).when(fx.flattenedSolution).getForm(name);
		return form;
	}

	@Test
	@DisplayName("a file of a solution that is not active has no types")
	void inactiveSolution()
	{
		fx.deactivateSolution();
		assertEquals(Set.of(), provider.listTypes(fx.context, TypeMode.CODE, null));
	}

	@Test
	@DisplayName("without prefix the Servoy types are listed, in JSDoc also scopes and forms")
	void noPrefix()
	{
		Set<String> code = provider.listTypes(fx.context, TypeMode.CODE, "");
		Set<String> jsdoc = provider.listTypes(fx.context, TypeMode.JSDOC, null);
		assertAll(
			() -> assertTrue(code.containsAll(Set.of("JSRecord", "JSFoundSet", "RuntimeForm", "Continuation", "JSDataSet", "CustomType")), code.toString()),
			() -> assertFalse(code.contains("scopes")), () -> assertTrue(jsdoc.containsAll(Set.of("scopes", "forms"))));
	}

	@Nested
	class JsDocScopes
	{
		@Test
		@DisplayName("scopes. lists the scopes that start with the prefix")
		void scopeNames()
		{
			doReturn(List.of("utils", "globals", "other")).when(fx.flattenedSolution).getScopeNames();
			assertEquals(Set.of("scopes.utils"), provider.listTypes(fx.context, TypeMode.JSDOC, "scopes.u"));
		}

		@Test
		@DisplayName("scopes.<scope>. lists its public constructors and its enum and constant variables")
		void scopeMembers()
		{
			doReturn(List.of("utils")).when(fx.flattenedSolution).getScopeNames();
			doReturn(List.of(method("Person", "utils", true, false), method("Hidden", "utils", true, true), method("helper", "utils", false, false)).iterator())
				.when(fx.flattenedSolution).getScriptMethods("utils", false);
			doReturn(List.of(variable("COLORS", true, false), variable("MAX", false, true), variable("counter", false, false)).iterator())
				.when(fx.flattenedSolution).getScriptVariables("utils", false);

			assertEquals(Set.of("scopes.utils.Person", "scopes.utils.COLORS", "scopes.utils.MAX"),
				provider.listTypes(fx.context, TypeMode.JSDOC, "scopes.utils."));
		}

		@Test
		@DisplayName("the members of a scope are filtered by the rest of the prefix")
		void scopeMembersFiltered()
		{
			doReturn(List.of("utils")).when(fx.flattenedSolution).getScopeNames();
			doReturn(List.of(method("Person", "utils", true, false), method("Animal", "utils", true, false)).iterator()).when(fx.flattenedSolution)
				.getScriptMethods("utils", false);
			doReturn(List.<ScriptVariable> of().iterator()).when(fx.flattenedSolution).getScriptVariables("utils", false);

			assertEquals(Set.of("scopes.utils.Person"), provider.listTypes(fx.context, TypeMode.JSDOC, "scopes.utils.p"));
		}
	}

	@Nested
	class JsDocForms
	{
		@Test
		@DisplayName("forms. lists the forms that start with the prefix")
		void formNames()
		{
			forms = List.of(form("orders"), form("customers"));
			assertEquals(Set.of("forms.orders"), provider.listTypes(fx.context, TypeMode.JSDOC, "forms.o"));
		}

		@Test
		@DisplayName("forms.<form>. lists the public constructors of that form")
		void formConstructors()
		{
			forms = List.of(form("orders", method("Line", null, true, false), method("Secret", null, true, true), method("onShow", null, false, false)));
			assertEquals(Set.of("forms.orders.Line"), provider.listTypes(fx.context, TypeMode.JSDOC, "forms.orders."));
		}

		@Test
		@DisplayName("another dotted prefix lists nothing")
		void otherDottedPrefix()
		{
			assertEquals(Set.of(), provider.listTypes(fx.context, TypeMode.JSDOC, "plugins.http.X"));
		}
	}

	@Test
	@DisplayName("a plain JSDoc prefix lists the constructors of other scopes and other forms")
	void constructorsOfOtherScopesAndForms()
	{
		globalMethods = List.of(method("PersonA", "utils", true, false), method("PersonOwn", "globals", true, false),
			method("PersonPrivate", "utils", true, true),
			method("other", "utils", true, false));
		forms = List.of(form("f2", method("PersonForm", null, true, false), method("NotThis", null, true, false)));

		Set<String> names = provider.listTypes(fx.context, TypeMode.JSDOC, "Per");

		assertAll(() -> assertTrue(names.containsAll(Set.of("scopes.utils.PersonA", "forms.f2.PersonForm")), names.toString()),
			() -> assertFalse(names.contains("scopes.globals.PersonOwn"), "not of the scope of the current file"),
			() -> assertFalse(names.contains("scopes.utils.PersonPrivate")), () -> assertFalse(names.contains("forms.f2.NotThis")));
	}

	@Test
	@DisplayName("in a form file the constructors of that form itself are not listed")
	void notTheCurrentForm()
	{
		fx.file("forms/f2.js");
		forms = List.of(form("f2", method("PersonForm", null, true, false)));
		assertFalse(provider.listTypes(fx.context, TypeMode.JSDOC, "Per").contains("forms.f2.PersonForm"));
	}

	@Test
	@DisplayName("SVY-21490: in tests/<scope>.js the constructors of that scope itself are not listed, those of other scopes are")
	void notTheCurrentTestScope()
	{
		fx.file("tests/mytests.js");
		globalMethods = List.of(method("PersonOwn", "mytests", true, false), method("PersonOther", "utils", true, false));

		Set<String> names = provider.listTypes(fx.context, TypeMode.JSDOC, "Per");

		assertAll(() -> assertTrue(names.contains("scopes.utils.PersonOther"), names.toString()),
			() -> assertFalse(names.contains("scopes.mytests.PersonOwn"), names.toString()));
	}

	@Test
	@DisplayName("SVY-21490: in tests/forms/<form>.js the constructors of that form itself are not listed")
	void notTheCurrentTestForm()
	{
		fx.file("tests/forms/f2.js");
		forms = List.of(form("f2", method("PersonForm", null, true, false)), form("f3", method("PersonOther", null, true, false)));

		Set<String> names = provider.listTypes(fx.context, TypeMode.JSDOC, "Per");

		assertAll(() -> assertTrue(names.contains("forms.f3.PersonOther"), names.toString()),
			() -> assertFalse(names.contains("forms.f2.PersonForm"), names.toString()));
	}

	@Test
	@DisplayName("prefixes of the record, foundset and query types add those types, continuation and RuntimeForm")
	void builtinPrefixes()
	{
		assertAll(() -> assertTrue(provider.listTypes(fx.context, TypeMode.CODE, "JSRec").contains("JSRecord")),
			() -> assertTrue(provider.listTypes(fx.context, TypeMode.CODE, "jsfound").contains("JSFoundSet")),
			() -> assertTrue(provider.listTypes(fx.context, TypeMode.CODE, "QBSel").contains("QBSelect")),
			() -> assertTrue(provider.listTypes(fx.context, TypeMode.CODE, "cont").contains("Continuation")),
			() -> assertTrue(provider.listTypes(fx.context, TypeMode.CODE, "runtimef").contains("RuntimeForm")),
			() -> assertTrue(provider.listTypes(fx.context, TypeMode.JSDOC, "sco").contains("scopes")),
			() -> assertFalse(provider.listTypes(fx.context, TypeMode.CODE, "sco").contains("scopes")));
	}

	@Test
	@DisplayName("the full name RuntimeForm in JSDoc also lists RuntimeForm of every form")
	void runtimeFormPerForm()
	{
		forms = List.of(form("orders"));
		Set<String> names = provider.listTypes(fx.context, TypeMode.JSDOC, "form");
		assertTrue(names.containsAll(Set.of("RuntimeForm", "RuntimeForm<orders>")), names.toString());
	}

	@Test
	@DisplayName("the full name of a datasource type in JSDoc lists it for every table of every server; a failing server is logged")
	void datasourceTypes() throws Exception
	{
		IServerManagerInternal serverManager = mock(IServerManagerInternal.class);
		doReturn(new String[] { "db", "broken" }).when(serverManager).getServerNames(true, true, false, false);
		IServer db = mock(IServer.class);
		doReturn(List.of("orders", "lines")).when(db).getTableAndViewNames(true);
		IServer broken = mock(IServer.class);
		RepositoryException failure = new RepositoryException("down");
		doThrow(failure).when(broken).getTableAndViewNames(true);
		doReturn(db).when(serverManager).getServer("db");
		doReturn(broken).when(serverManager).getServer("broken");
		IApplicationServerSingleton applicationServer = mock(IApplicationServerSingleton.class);
		doReturn(serverManager).when(applicationServer).getServerManager();

		try (MockedStatic<ApplicationServerRegistry> registry = mockStatic(ApplicationServerRegistry.class);
			MockedStatic<Debug> debug = mockStatic(Debug.class))
		{
			registry.when(ApplicationServerRegistry::get).thenReturn(applicationServer);

			Set<String> names = provider.listTypes(fx.context, TypeMode.JSDOC, "jsfoundset");
			Set<String> codeNames = provider.listTypes(fx.context, TypeMode.CODE, "QBSelect");

			assertAll(() -> assertTrue(names.containsAll(Set.of("JSFoundSet<db:/db/orders>", "JSFoundSet<db:/db/lines>")), names.toString()),
				() -> assertFalse(codeNames.contains("QBSelect<db:/db/orders>"), "only in JSDoc"));
			debug.verify(() -> Debug.error(failure));
		}
	}

	@Test
	@DisplayName("CustomType lists the custom types declared by the components and services, RuntimeWebComponent the components")
	void webObjectTypes()
	{
		ICustomType< ? > item = mock(ICustomType.class);
		doReturn("comp.item").when(item).getName();
		ICustomType< ? > setting = mock(ICustomType.class);
		doReturn("svc.setting").when(setting).getName();
		WebObjectSpecification component = mock(WebObjectSpecification.class);
		doReturn("comp").when(component).getName();
		doReturn(Map.of("item", item)).when(component).getDeclaredCustomObjectTypes();
		WebObjectSpecification service = mock(WebObjectSpecification.class);
		doReturn(Map.of("setting", setting)).when(service).getDeclaredCustomObjectTypes();
		SpecProviderState components = mock(SpecProviderState.class);
		doReturn(new WebObjectSpecification[] { component }).when(components).getAllWebObjectSpecifications();
		SpecProviderState services = mock(SpecProviderState.class);

		try (MockedStatic<WebComponentSpecProvider> componentProvider = mockStatic(WebComponentSpecProvider.class);
			MockedStatic<WebServiceSpecProvider> serviceProvider = mockStatic(WebServiceSpecProvider.class);
			MockedStatic<NGUtils> ngUtils = mockStatic(NGUtils.class))
		{
			componentProvider.when(WebComponentSpecProvider::getSpecProviderState).thenReturn(components);
			serviceProvider.when(WebServiceSpecProvider::getSpecProviderState).thenReturn(services);
			ngUtils.when(() -> NGUtils.getAllWebServiceSpecificationsThatCanBeAddedToJavaPluginsList(any()))
				.thenReturn(new WebObjectSpecification[] { service });

			Set<String> custom = provider.listTypes(fx.context, TypeMode.JSDOC, "Custom");
			Set<String> runtime = provider.listTypes(fx.context, TypeMode.CODE, "RuntimeWeb");

			assertAll(() -> assertTrue(custom.containsAll(Set.of("CustomType<comp.item>", "CustomType<svc.setting>")), custom.toString()),
				() -> assertTrue(runtime.contains("RuntimeWebComponent<comp>"), runtime.toString()));
		}
	}

	@Test
	@DisplayName("the type creator is the one the provider resolves its types with")
	void typeCreator()
	{
		assertTrue(provider.getTypeCreator().getTypeNames(null).contains("JSDataSet"));
		assertTrue(provider.initialize(fx.context));
	}
}
