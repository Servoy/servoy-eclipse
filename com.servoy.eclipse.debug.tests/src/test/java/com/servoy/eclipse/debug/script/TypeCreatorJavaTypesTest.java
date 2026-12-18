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

import static com.servoy.eclipse.debug.script.TypeCreatorFixture.member;
import static com.servoy.eclipse.debug.script.TypeCreatorFixture.members;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.List;
import java.util.Set;

import org.eclipse.dltk.javascript.typeinfo.model.ClassType;
import org.eclipse.dltk.javascript.typeinfo.model.Member;
import org.eclipse.dltk.javascript.typeinfo.model.Method;
import org.eclipse.dltk.javascript.typeinfo.model.Parameter;
import org.eclipse.dltk.javascript.typeinfo.model.ParameterKind;
import org.eclipse.dltk.javascript.typeinfo.model.Property;
import org.eclipse.dltk.javascript.typeinfo.model.Type;
import org.eclipse.dltk.javascript.typeinfo.model.TypeKind;
import org.eclipse.dltk.javascript.typeinfo.model.Visibility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebObjectSpecification;
import org.sablo.specification.WebServiceSpecProvider;

import com.servoy.eclipse.debug.script.TypeCreatorScriptables.Calc;
import com.servoy.j2db.persistence.Relation;
import com.servoy.j2db.plugins.IClientPlugin;
import com.servoy.j2db.server.ngclient.utils.NGUtils;
import com.servoy.j2db.util.Debug;

class TypeCreatorJavaTypesTest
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

	private static Method method(Type type, String name)
	{
		return (Method)member(type, name);
	}

	private static String typeName(Member member)
	{
		return member.getType() == null ? null : member.getType().getName();
	}

	private static String typeName(Parameter parameter)
	{
		return parameter.getType() == null ? null : parameter.getType().getName();
	}

	@Nested
	class CreateType
	{
		@Test
		@DisplayName("without an active project no type is created")
		void noActiveProject()
		{
			doReturn(null).when(tc.fx.finderModel).getActiveProject();
			assertNull(tc.type("JSDataSet"));
		}

		@ParameterizedTest
		@ValueSource(strings = { "String", "Object", "Promise", "Array<String>" })
		@DisplayName("the JavaScript base types and arrays are left to DLTK")
		void baseTypes(String name)
		{
			assertNull(tc.creator.createType(TypeCreatorFixture.CONTEXT, name));
		}

		@Test
		@DisplayName("Continuation is a function and byte a number, both JavaScript types")
		void continuationAndByte()
		{
			Type continuation = tc.type("Continuation");
			Type bytes = tc.type("byte");
			assertAll(() -> assertEquals(TypeKind.JAVASCRIPT, continuation.getKind()), () -> assertEquals("Function", continuation.getSuperType().getName()),
				() -> assertEquals(TypeKind.JAVASCRIPT, bytes.getKind()), () -> assertEquals("Number", bytes.getSuperType().getName()));
		}

		@Test
		@DisplayName("a created type is cached, so the same instance is returned the next time")
		void cached()
		{
			assertSame(tc.type("JSDataSet"), tc.type("JSDataSet"));
		}

		@Test
		@DisplayName("JSFoundset is an alias of JSFoundSet")
		void foundsetAlias()
		{
			assertEquals("JSFoundSet", tc.type("JSFoundset").getName());
		}

		@Test
		@DisplayName("an unknown name gives no type")
		void unknown()
		{
			assertNull(tc.type("NoSuchServoyType"));
		}
	}

	@Nested
	class JavaClasses
	{
		@Test
		@DisplayName("a Packages. class becomes a java type with its static fields and methods typed by the JavaScript names")
		void packagesClass()
		{
			Type integer = tc.type("Packages.java.lang.Integer");
			Property max = (Property)member(integer, "MAX_VALUE");
			Method parse = (Method)members(integer, "parseInt").stream().filter(m -> ((Method)m).getParameters().size() == 1).findFirst().get();
			assertAll(() -> assertEquals(TypeKind.JAVA, integer.getKind()), () -> assertSame(Integer.class, integer.getAttribute(JavaRuntimeType.JAVA_CLASS)),
				() -> assertTrue(max.isStatic()), () -> assertEquals("Number", typeName(max)), () -> assertTrue(parse.isStatic()),
				() -> assertEquals("Number", typeName(parse)), () -> assertEquals("String", typeName(parse.getParameters().get(0))));
		}

		@Test
		@DisplayName("java.* names are java classes too, and arrays, booleans, bytes and char sequences map to their JavaScript types")
		void javaTypes()
		{
			Type string = tc.type("java.lang.String");
			assertAll(() -> assertEquals("Array<String>", typeName(method(string, "split"))),
				() -> assertEquals("Array<byte>",
					typeName(members(string, "getBytes").stream().filter(m -> ((Method)m).getParameters().isEmpty()).findFirst().get())),
				() -> assertEquals("Boolean", typeName(method(string, "isEmpty"))), () -> assertEquals("Number", typeName(method(string, "length"))),
				() -> assertEquals("String", typeName(method(string, "subSequence"))), () -> assertNull(method(string, "notify").getType()),
				() -> assertEquals("Packages.java.lang.Class", typeName(method(string, "getClass"))));
		}

		@Test
		@DisplayName("a varargs parameter is VARARGS and an Object parameter gets no type so anything is accepted")
		void varargs()
		{
			Type string = tc.type("java.lang.String");
			Method format = (Method)members(string, "format").stream().filter(m -> ((Method)m).getParameters().size() == 2).findFirst().get();
			Parameter args = format.getParameters().get(1);
			assertAll(() -> assertEquals(ParameterKind.VARARGS, args.getKind()), () -> assertNull(args.getType()));
		}

		@Test
		@DisplayName("a deprecated java method stays deprecated")
		void deprecatedMethod()
		{
			assertTrue(method(tc.type("java.lang.Thread"), "stop").isDeprecated());
		}

		@Test
		@DisplayName("an inner class is found when its outer class is a type")
		void innerClass()
		{
			assertEquals("java.util.Map$Entry", tc.type("Packages.java.util.Map.Entry").getName());
		}

		@Test
		@DisplayName("a class that does not exist gives no type, also the next time")
		void missingClass()
		{
			assertAll(() -> assertNull(tc.type("Packages.no.such.Clazz")), () -> assertNull(tc.type("Packages.no.such.Clazz")));
		}
	}

	@Nested
	class ScriptableClasses
	{
		@BeforeEach
		void register()
		{
			tc.creator.addType("Calc", Calc.class);
		}

		@Test
		@DisplayName("js_ methods become methods and getter/setter pairs properties, all typed by their JavaScript names")
		void members()
		{
			Type calc = tc.type("Calc");
			Property name = (Property)member(calc, "name");
			Property title = (Property)member(calc, "title");
			Method greet = method(calc, "greet");
			assertAll(() -> assertEquals(TypeKind.JAVA, calc.getKind()), () -> assertEquals("String", typeName(name)), () -> assertFalse(name.isReadOnly()),
				() -> assertTrue(title.isReadOnly(), "JSReadonlyProperty"), () -> assertEquals("String", typeName(greet)),
				() -> assertEquals("String", typeName(greet.getParameters().get(0))), () -> assertNull(method(calc, "reset").getType()),
				() -> assertEquals("JSDataSet", typeName(method(calc, "getDataSet"))), () -> assertEquals("Array<String>", typeName(method(calc, "getNames"))),
				() -> assertEquals("Array<Any>", typeName(method(calc, "getValues"))), () -> assertEquals("Any", typeName(method(calc, "getAnything"))),
				() -> assertEquals("JSRecord", typeName(method(calc, "getRecord"))), () -> assertEquals("JSFoundSet", typeName(method(calc, "getFoundSet"))),
				() -> assertEquals("getDataSet", method(calc, "getDataSet").getDescription(), "without documentation the name is the description"));
		}

		@Test
		@DisplayName("a varargs array parameter is VARARGS of its component type, a plain array parameter an array")
		void arrayParameters()
		{
			Type calc = tc.type("Calc");
			Parameter sum = method(calc, "sum").getParameters().get(0);
			Parameter total = method(calc, "total").getParameters().get(0);
			assertAll(() -> assertEquals(ParameterKind.VARARGS, sum.getKind()), () -> assertEquals("Number", typeName(sum)),
				() -> assertEquals("Number", sum.getName()), () -> assertEquals(ParameterKind.NORMAL, total.getKind()),
				() -> assertEquals("Array<Number>", typeName(total)));
		}

		@Test
		@DisplayName("JSSignature overrides the argument and return types of a method")
		void signature()
		{
			Method check = method(tc.type("Calc"), "check");
			assertAll(() -> assertEquals("Boolean", typeName(check)), () -> assertEquals("String", typeName(check.getParameters().get(0))));
		}

		@Test
		@DisplayName("a method the active client type does not support is internal and sorted after the others")
		void clientSupport()
		{
			Type calc = tc.type("Calc");
			List<Member> all = calc.getMembers();
			Member mobileOnly = member(calc, "mobileOnly");
			assertAll(() -> assertEquals(Visibility.INTERNAL, mobileOnly.getVisibility()), () -> assertSame(mobileOnly, all.get(all.size() - 1)),
				() -> assertEquals(Visibility.PUBLIC, member(calc, "greet").getVisibility()));
		}

		@Test
		@DisplayName("with a data source config the record and foundset members get that data source")
		void config()
		{
			Type calc = tc.type("Calc<db:/db/orders>");
			assertAll(() -> assertEquals("Calc<db:/db/orders>", calc.getName()),
				() -> assertEquals("JSRecord<db:/db/orders>", typeName(method(calc, "getRecord"))),
				() -> assertEquals("JSFoundSet<db:/db/orders>", typeName(method(calc, "getFoundSet"))),
				() -> assertEquals("JSFoundSet", typeName(method(calc, "unrelated")), "no relation of that name"));
		}

		@Test
		@DisplayName("unrelated() of a relation config gives a foundset of the relation's foreign data source")
		void unrelated()
		{
			Relation relation = mock(Relation.class);
			doReturn("db:/db/lines").when(relation).getForeignDataSource();
			doReturn(relation).when(tc.fx.flattenedSolution).getRelation("orders_to_lines");
			assertEquals("JSFoundSet<db:/db/lines>", typeName(method(tc.type("Calc<orders_to_lines>"), "unrelated")));
		}

		@Test
		@DisplayName("for a Plugin<> config the record and foundset members keep their plain types")
		void pluginConfig()
		{
			tc.creator.addType("Plugin", Calc.class);
			assertEquals("JSRecord", typeName(method(tc.type("Plugin<x>"), "getRecord")));
		}
	}

	@Nested
	class SuperTypes
	{
		@Test
		@DisplayName("a scriptable class extending another registered one gets it as super type")
		void superClass()
		{
			tc.creator.addType("Base", TypeCreatorScriptables.Base.class);
			tc.creator.addType("Derived", TypeCreatorScriptables.Derived.class);
			assertEquals("Base", tc.type("Derived").getSuperType().getName());
		}

		@Test
		@DisplayName("ServoyDocumented.extendsComponent names the super type; an unknown one gives none")
		void extendsComponent()
		{
			tc.creator.addType("Calc", Calc.class);
			tc.creator.addType("Extending", TypeCreatorScriptables.Extending.class);
			tc.creator.addType("ExtendingUnknown", TypeCreatorScriptables.ExtendingUnknown.class);
			Type extending = tc.type("Extending");
			Type unknown = tc.type("ExtendingUnknown");
			assertAll(() -> assertEquals("Calc", extending.getSuperType().getName()),
				() -> assertNull(unknown.getSuperType(), "a component that is no type does not resolve"));
		}

		@Test
		@DisplayName("a deprecated class gives a deprecated, hidden type; a class only for mobile a hidden type in NG")
		@SuppressWarnings("deprecation")
		void deprecatedAndClientSupport()
		{
			tc.creator.addType("Old", TypeCreatorScriptables.Old.class);
			tc.creator.addType("MobileOnly", TypeCreatorScriptables.MobileOnly.class);
			Type old = tc.type("Old");
			Type mobile = tc.type("MobileOnly");
			assertAll(() -> assertTrue(old.isDeprecated()), () -> assertFalse(old.isVisible()), () -> assertFalse(mobile.isDeprecated()),
				() -> assertFalse(mobile.isVisible()));
		}
	}

	@Nested
	class Plugins
	{
		private IClientPlugin plugin(String name, Object scriptObject)
		{
			IClientPlugin plugin = mock(IClientPlugin.class);
			doReturn(name).when(plugin).getName();
			doReturn(scriptObject).when(plugin).getScriptObject();
			tc.plugins.add(plugin);
			return plugin;
		}

		@Test
		@DisplayName("the returned constants of a plugin are registered with and without the plugin prefix")
		void constants()
		{
			plugin("myplugin", new TypeCreatorScriptables.Plugin());
			Type colors = tc.type("COLORS");
			Type prefixed = tc.type("plugins.myplugin.COLORS");
			Type sizes = tc.type("Sizes");
			assertAll(() -> assertTrue(member(colors, "RED").isStatic()), () -> assertEquals("String", typeName(member(colors, "RED"))),
				() -> assertNotNull(member(prefixed, "BLUE")), () -> assertFalse(prefixed.isDeprecated()),
				() -> assertTrue(sizes.isDeprecated(), "the unprefixed name of a plugin type is deprecated"),
				() -> assertNotNull(tc.type("plugins.myplugin.Item")), () -> assertNull(tc.type("Item"), "a non constant type only has the prefixed name"),
				() -> assertNotNull(member(tc.type("plugins.myplugin.Gadget"), "getLabel"), "ServoyDocumented.scriptingName"),
				() -> assertNotNull(member(tc.type("plugins.myplugin.Shape"), "getKind")));
		}

		@Test
		@DisplayName("the type names can be filtered by prefix; plugin types also match on their last name part")
		void typeNames()
		{
			plugin("myplugin", new TypeCreatorScriptables.Plugin());
			tc.type("Plugins");
			tc.type("COLORS");
			assertAll(() -> assertEquals(Set.of("plugins.myplugin.Gadget"), tc.creator.getTypeNames("Gad")),
				() -> assertTrue(tc.creator.getTypeNames("plugins").containsAll(Set.of("plugins.myplugin.Item", "plugins.myplugin.Gadget"))),
				() -> assertTrue(tc.creator.getTypeNames(null).contains("CustomType")));
		}

		@Test
		@DisplayName("Plugins lists every plugin with a script object, typed Plugin<name>; the window plugin has deprecated aliases")
		void pluginsScope()
		{
			plugin("myplugin", new TypeCreatorScriptables.Plugin());
			plugin("window", new TypeCreatorScriptables.Plugin());
			plugin("empty", null);
			IClientPlugin broken = plugin("broken", null);
			doThrow(new IllegalStateException("no")).when(broken).getScriptObject();

			Type plugins;
			try (MockedStatic<Debug> debug = mockStatic(Debug.class))
			{
				plugins = tc.type("Plugins");
				debug.verify(() -> Debug.error("Could not get scriptobject from plugin broken"));
			}

			Type plugins_ = plugins;
			assertAll(() -> assertEquals("Array<String>", typeName(member(plugins_, "allnames"))),
				() -> assertEquals("Number", typeName(member(plugins_, "length"))),
				() -> assertEquals("Plugin<myplugin>", typeName(member(plugins_, "myplugin"))),
				() -> assertTrue(((Property)member(plugins_, "myplugin")).isReadOnly()),
				() -> assertNull(member(plugins_, "empty")), () -> assertNull(member(plugins_, "broken")),
				() -> assertTrue(member(plugins_, "kioskmode").isDeprecated()), () -> assertEquals("Plugin<window>", typeName(member(plugins_, "menubar"))));
		}

		@Test
		@DisplayName("a plugin type has its own members and class references to its returned constants")
		void pluginType()
		{
			plugin("myplugin", new TypeCreatorScriptables.Plugin());
			tc.type("Plugins");
			Type type = tc.type("Plugin<myplugin>");
			assertAll(() -> assertEquals("String", typeName(member(type, "getVersion"))),
				() -> assertEquals("plugins.myplugin.COLORS", assertInstanceOf(ClassType.class, member(type, "COLORS").getType()).getTarget().getName()),
				() -> assertEquals("plugins.myplugin.Item", ((ClassType)member(type, "Item").getType()).getTarget().getName()),
				() -> assertNull(member(type, "Calc"), "not a constant or JavaScript type"));
		}

		@Test
		@DisplayName("in NG the web services that can be in the plugins list are added and typed WebService<name>")
		void webServices()
		{
			WebObjectSpecification service = mock(WebObjectSpecification.class);
			doReturn("svc").when(service).getScriptingName();
			doReturn(java.util.Map.of("doIt", new org.sablo.specification.WebObjectApiFunctionDefinition("doIt"))).when(service).getApiFunctions();
			doReturn("a service").when(service).getDescriptionProcessed(org.mockito.ArgumentMatchers.eq(true), any());
			WebObjectSpecification empty = mock(WebObjectSpecification.class);
			doReturn("nothing").when(empty).getScriptingName();
			SpecProviderState services = mock(SpecProviderState.class);
			try (MockedStatic<WebServiceSpecProvider> provider = mockStatic(WebServiceSpecProvider.class);
				MockedStatic<NGUtils> ngUtils = mockStatic(NGUtils.class))
			{
				provider.when(WebServiceSpecProvider::getSpecProviderState).thenReturn(services);
				ngUtils.when(() -> NGUtils.getAllWebServiceSpecificationsThatCanBeAddedToJavaPluginsList(services))
					.thenReturn(new WebObjectSpecification[] { service, empty });
				Type plugins = tc.type("Plugins");
				assertAll(() -> assertEquals("WebService<svc>", typeName(member(plugins, "svc"))),
					() -> assertEquals("a service", member(plugins, "svc").getDescription()),
					() -> assertNull(member(plugins, "nothing"), "a service without api or properties"));
			}
		}
	}
}
