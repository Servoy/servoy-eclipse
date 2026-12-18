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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.awt.Point;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.dltk.internal.javascript.ti.TypeSystemImpl;
import org.eclipse.dltk.javascript.typeinfo.RTypes;
import org.eclipse.dltk.javascript.typeinfo.TypeCompatibility;
import org.eclipse.dltk.javascript.typeinfo.model.Member;
import org.eclipse.dltk.javascript.typeinfo.model.Method;
import org.eclipse.dltk.javascript.typeinfo.model.Parameter;
import org.eclipse.dltk.javascript.typeinfo.model.ParameterKind;
import org.eclipse.dltk.javascript.typeinfo.model.SimpleType;
import org.eclipse.dltk.javascript.typeinfo.model.Type;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.sablo.specification.PackageSpecification;
import org.sablo.specification.PropertyDescription;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebObjectApiFunctionDefinition;
import org.sablo.specification.WebObjectHandlerFunctionDefinition;
import org.sablo.specification.WebObjectSpecification;
import org.sablo.specification.WebServiceSpecProvider;
import org.sablo.specification.property.CustomJSONArrayType;
import org.sablo.specification.property.CustomJSONObjectType;
import org.sablo.specification.property.CustomVariableArgsType;
import org.sablo.specification.property.IPropertyType;
import org.sablo.specification.property.types.BooleanPropertyType;
import org.sablo.specification.property.types.DoublePropertyType;
import org.sablo.specification.property.types.FloatPropertyType;
import org.sablo.specification.property.types.IntPropertyType;
import org.sablo.specification.property.types.LongPropertyType;
import org.sablo.specification.property.types.SecureStringPropertyType;
import org.sablo.specification.property.types.StringPropertyType;

import com.servoy.eclipse.ui.views.solutionexplorer.SolutionExplorerListContentProvider;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IFormElement;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.Part;
import com.servoy.j2db.persistence.Portal;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.server.ngclient.property.FoundsetPropertyTypeConfig;
import com.servoy.j2db.server.ngclient.property.types.DataproviderPropertyType;
import com.servoy.j2db.server.ngclient.property.types.FormComponentPropertyType;
import com.servoy.j2db.server.ngclient.property.types.ModifiablePropertyType;
import com.servoy.j2db.server.ngclient.property.types.ServoyStringPropertyType;
import com.servoy.j2db.server.ngclient.property.types.TagStringPropertyType;
import com.servoy.j2db.server.ngclient.property.types.TitleStringPropertyType;
import com.servoy.j2db.server.ngclient.utils.NGUtils;
import com.servoy.j2db.util.Debug;
import com.servoy.j2db.util.UUID;

class TypeCreatorWebComponentsTest
{
	private static final String COMPONENT = "pkg-comp";

	private TypeCreatorFixture tc;
	private MockedStatic<WebComponentSpecProvider> provider;
	private final SpecProviderState components = mock(SpecProviderState.class);

	@BeforeEach
	void setUp()
	{
		tc = new TypeCreatorFixture();
		try
		{
			provider = mockStatic(WebComponentSpecProvider.class);
			provider.when(WebComponentSpecProvider::getSpecProviderState).thenReturn(components);
		}
		catch (RuntimeException | Error e)
		{
			tc.close();
			throw e;
		}
	}

	@AfterEach
	void tearDown()
	{
		try
		{
			provider.close();
		}
		finally
		{
			tc.close();
		}
	}

	private static String typeName(Member member)
	{
		return member.getType() == null ? null : member.getType().getName();
	}

	private static String typeName(Parameter parameter)
	{
		return parameter.getType() == null ? null : parameter.getType().getName();
	}

	private static Type target(Member member)
	{
		return ((SimpleType)member.getType()).getTarget();
	}

	private static PropertyDescription pd(String name, IPropertyType< ? > type)
	{
		PropertyDescription pd = mock(PropertyDescription.class);
		doReturn(name).when(pd).getName();
		doReturn(type).when(pd).getType();
		return pd;
	}

	private static IPropertyType< ? > named(String typeName)
	{
		IPropertyType< ? > type = mock(IPropertyType.class);
		doReturn(typeName).when(type).getName();
		return type;
	}

	/** A component spec with these properties, known to the component spec provider under its name. */
	private WebObjectSpecification component(String name, PropertyDescription... properties)
	{
		WebObjectSpecification spec = mock(WebObjectSpecification.class);
		doReturn(name).when(spec).getName();
		Map<String, PropertyDescription> map = new LinkedHashMap<>();
		for (PropertyDescription property : properties)
		{
			map.put(property.getName(), property);
		}
		doReturn(map).when(spec).getProperties();
		doReturn(new LinkedHashMap<String, WebObjectApiFunctionDefinition>()).when(spec).getApiFunctions();
		doReturn(spec).when(components).getWebObjectSpecification(name);
		return spec;
	}

	private static void api(WebObjectSpecification spec, WebObjectApiFunctionDefinition... apis)
	{
		Map<String, WebObjectApiFunctionDefinition> map = new LinkedHashMap<>();
		for (WebObjectApiFunctionDefinition api : apis)
		{
			map.put(api.getName(), api);
		}
		doReturn(map).when(spec).getApiFunctions();
	}

	@Nested
	class RuntimeWebComponent
	{
		@Test
		@DisplayName("a component type has its scriptable properties, skipping the servoy default, design, private and data provider ones")
		void properties()
		{
			PropertyDescription design = pd("designOnly", StringPropertyType.INSTANCE);
			doReturn("design").when(design).getTag("scope");
			PropertyDescription secret = pd("secret", StringPropertyType.INSTANCE);
			doReturn("private").when(secret).getTag("scope");
			PropertyDescription old = pd("old", StringPropertyType.INSTANCE);
			doReturn(Boolean.TRUE).when(old).isDeprecated();
			WebObjectSpecification spec = component(COMPONENT, pd("text", StringPropertyType.INSTANCE), pd("location", named("point")),
				pd("size", named("dimension")), pd("anchors", named("int")), pd("dataProviderID", DataproviderPropertyType.INSTANCE), design, secret, old,
				pd("tabSeqID", IntPropertyType.INSTANCE));
			doReturn(Boolean.TRUE).when(spec).isDeprecated();
			doReturn("use the new one").when(spec).getDeprecatedMessage();

			Type type = tc.type("RuntimeWebComponent<pkg-comp>");

			assertAll(() -> assertEquals("RuntimeWebComponent<pkg-comp>", type.getName()), () -> assertTrue(type.isDeprecated()),
				() -> assertEquals("use the new one", type.getDescription()), () -> assertEquals("String", typeName(member(type, "text"))),
				() -> assertEquals("Number", typeName(member(type, "tabSeq")), "the ID postfix is removed"),
				() -> assertTrue(member(type, "old").isDeprecated()), () -> assertFalse(member(type, "text").isDeprecated()),
				() -> assertEquals(Set.of("text", "tabSeq", "old"), Set.copyOf(type.getMembers().stream().map(Member::getName).toList())),
				() -> assertEquals("RuntimeWebComponent", type.getSuperType().getName()));
		}

		@Test
		@DisplayName("cssPosition is deprecated in a responsive form and not in an absolute one, which also gets the location methods")
		void cssPosition()
		{
			component(COMPONENT, pd("cssPosition", named("CSSPosition")));

			Type responsive = tc.type("RuntimeWebComponent<pkg-comp>");
			Type absolute = tc.type("RuntimeWebComponent<pkg-comp_abs>");

			Method setLocation = (Method)member(absolute, "setLocation");
			assertAll(() -> assertTrue(member(responsive, "cssPosition").isDeprecated()),
				() -> assertTrue(member(responsive, "cssPosition").getDescription().startsWith("<b>Deprecated:</b> do not use cssPosition")),
				() -> assertFalse(member(absolute, "cssPosition").isDeprecated()), () -> assertNull(member(responsive, "setLocation")),
				() -> assertEquals(List.of("x", "y"), setLocation.getParameters().stream().map(Parameter::getName).toList()),
				() -> assertEquals("Number", typeName(setLocation.getParameters().get(0))), () -> assertNotNull(member(absolute, "getLocationX")),
				() -> assertNotNull(member(absolute, "getLocationY")), () -> assertEquals("RuntimeWebComponent<pkg-comp>", absolute.getSuperType().getName()));
		}

		@Test
		@DisplayName("a component with a styleClass property gets the style class methods")
		void styleClass()
		{
			PropertyDescription styleClass = pd("styleClass", named("styleclass"));
			WebObjectSpecification spec = component(COMPONENT, styleClass);
			doReturn(styleClass).when(spec).getProperty("styleClass");
			component("pkg-plain");

			Type type = tc.type("RuntimeWebComponent<pkg-comp>");
			Type plain = tc.type("RuntimeWebComponent<pkg-plain>");

			Method add = (Method)member(type, "addStyleClass");
			assertAll(() -> assertEquals("styleclass", add.getParameters().get(0).getName()),
				() -> assertEquals("String", typeName(add.getParameters().get(0))),
				() -> assertNotNull(member(type, "removeStyleClass")), () -> assertNotNull(member(type, "hasStyleClass")),
				() -> assertTrue(((Method)member(type, "getStyleClasses")).getParameters().isEmpty()), () -> assertNull(member(plain, "addStyleClass")));
		}

		@Test
		@DisplayName("a form component property is typed by the form of the type name, in the solution's bucket")
		void formComponent()
		{
			component(COMPONENT, pd("containedForm", FormComponentPropertyType.INSTANCE));

			Type type = tc.type("RuntimeWebComponent<pkg-comp<containedForm:f1,>>");

			assertAll(() -> assertEquals("FormComponentType<f1>", typeName(member(type, "containedForm"))),
				() -> assertSame(ServoyDynamicMetaType.META_TYPE, type.getMetaType()));
		}

		@Test
		@DisplayName("custom object properties are CustomType, custom arrays are arrays of their element type")
		void customTypes()
		{
			CustomJSONObjectType< ? , ? > item = new CustomJSONObjectType<>("pkg-comp.item", pd("item", named("JSON_obj")));
			CustomJSONArrayType< ? , ? > items = new CustomJSONArrayType<>(pd("items", item));
			CustomJSONArrayType< ? , ? > strings = new CustomJSONArrayType<>(pd("strings", StringPropertyType.INSTANCE));
			component(COMPONENT, pd("item", item), pd("items", items), pd("strings", strings));

			Type type = tc.type("RuntimeWebComponent<pkg-comp>");

			assertAll(() -> assertEquals("CustomType<pkg-comp.item>", typeName(member(type, "item"))),
				() -> assertEquals("Array<CustomType<pkg-comp.item>>", typeName(member(type, "items"))),
				() -> assertEquals("Array<string>", typeName(member(type, "strings")), "a custom array of a non custom type is named after the spec type"));
		}

		@Test
		@DisplayName("without '<' the RuntimeWebComponent type is the documented IRuntimeWebComponent; an unknown spec gives no type")
		void genericAndUnknown()
		{
			Type generic = tc.type("RuntimeWebComponent");
			assertAll(() -> assertNotNull(member(generic, "cssPosition")), () -> assertNull(tc.type("RuntimeWebComponent<pkg-nope>")));
		}

		@Test
		@DisplayName("the property types map to their JavaScript types")
		void propertyTypes()
		{
			component(COMPONENT, pd("bool", BooleanPropertyType.INSTANCE), pd("int", IntPropertyType.INSTANCE), pd("long", LongPropertyType.INSTANCE),
				pd("float", FloatPropertyType.INSTANCE), pd("double", DoublePropertyType.INSTANCE), pd("secure", SecureStringPropertyType.INSTANCE),
				pd("servoyString", ServoyStringPropertyType.INSTANCE), pd("modifiable", ModifiablePropertyType.INSTANCE),
				pd("tagString", TagStringPropertyType.INSTANCE), pd("title", TitleStringPropertyType.NG_INSTANCE), pd("date", named("date")),
				pd("runtime", named("runtimecomponent")), pd("record", named("record")), pd("foundsetRef", named("foundsetRef")),
				pd("other", named("something")));

			Type type = tc.type("RuntimeWebComponent<pkg-comp>");

			assertAll(() -> assertEquals("Boolean", typeName(member(type, "bool"))), () -> assertEquals("Number", typeName(member(type, "int"))),
				() -> assertEquals("Number", typeName(member(type, "long"))), () -> assertEquals("Number", typeName(member(type, "float"))),
				() -> assertEquals("Number", typeName(member(type, "double"))), () -> assertEquals("String", typeName(member(type, "secure"))),
				() -> assertEquals("String", typeName(member(type, "servoyString"))), () -> assertEquals("String", typeName(member(type, "modifiable"))),
				() -> assertEquals("String", typeName(member(type, "tagString"))), () -> assertEquals("String", typeName(member(type, "title"))),
				() -> assertEquals("Date", typeName(member(type, "date"))), () -> assertEquals("Component", typeName(member(type, "runtime"))),
				() -> assertEquals("JSRecord", typeName(member(type, "record"))), () -> assertEquals("JSFoundSet", typeName(member(type, "foundsetRef"))),
				() -> assertEquals("something", typeName(member(type, "other")), "an unmapped type keeps its spec name"));
		}

		@Test
		@DisplayName("a valuelist property has a name and a dataset")
		void valuelist()
		{
			component(COMPONENT, pd("valuelistID", named("valuelist")));

			Type valuelist = target(member(tc.type("RuntimeWebComponent<pkg-comp>"), "valuelist"));

			assertAll(() -> assertEquals("ValueListPropertyType", valuelist.getName()), () -> assertEquals("String", typeName(member(valuelist, "name"))),
				() -> assertEquals("JSDataSet", typeName(member(valuelist, "dataset"))));
		}

		@Test
		@DisplayName("a foundset property has foundset and relationname, and dataproviders as configured: dynamic, fixed or none")
		void foundset()
		{
			PropertyDescription dynamic = pd("dynamic", named("foundset"));
			doReturn(new FoundsetPropertyTypeConfig(false, true, null, false, 0, false, false)).when(dynamic).getConfig();
			PropertyDescription fixed = pd("fixed", named("foundset"));
			doReturn(new FoundsetPropertyTypeConfig(false, false, new String[] { "a", "b" }, false, 0, false, false)).when(fixed).getConfig();
			PropertyDescription none = pd("none", named("foundset"));
			doReturn(new FoundsetPropertyTypeConfig(false, false, null, false, 0, false, false)).when(none).getConfig();
			component(COMPONENT, dynamic, fixed, none, pd("plain", named("foundset")));

			Type type = tc.type("RuntimeWebComponent<pkg-comp>");

			Type dynamicType = target(member(type, "dynamic"));
			Type fixedDataproviders = target(member(target(member(type, "fixed")), "dataproviders"));
			assertAll(() -> assertEquals("FoundsetPropertyType", dynamicType.getName()),
				() -> assertEquals("JSFoundSet", typeName(member(dynamicType, "foundset"))),
				() -> assertEquals("String", typeName(member(dynamicType, "relationname"))),
				() -> assertEquals("Object", typeName(member(dynamicType, "dataproviders"))),
				() -> assertEquals("FixedFoundsetDataproviders", fixedDataproviders.getName()),
				() -> assertEquals(List.of("a", "b"), fixedDataproviders.getMembers().stream().map(Member::getName).toList()),
				() -> assertEquals("String", typeName(member(fixedDataproviders, "a"))),
				() -> assertNull(member(target(member(type, "none")), "dataproviders")),
				() -> assertNull(member(target(member(type, "plain")), "dataproviders")));
		}
	}

	@Nested
	class ApiMethods
	{
		@Test
		@DisplayName("an api without documentation gets a generated description from its parameters and return type")
		void generatedDoc()
		{
			WebObjectApiFunctionDefinition api = new WebObjectApiFunctionDefinition("doIt");
			api.setReturnType(pd("ret", BooleanPropertyType.INSTANCE));
			PropertyDescription optional = pd("b", IntPropertyType.INSTANCE);
			doReturn(Boolean.TRUE).when(optional).isOptional();
			api.addParameter(pd("a", StringPropertyType.INSTANCE));
			api.addParameter(optional);
			api(component(COMPONENT), api);

			Method method = (Method)member(tc.type("RuntimeWebComponent<pkg-comp>"), "doIt");

			assertAll(() -> assertEquals("<br/>@param {string} <b>a</b><br/>@param {int} <b>b</b><br/><br/> @return {boolean}", method.getDescription()),
				() -> assertFalse(method.isDeprecated()), () -> assertEquals("Boolean", typeName(method)),
				() -> assertEquals("String", typeName(method.getParameters().get(0))), () -> assertEquals("Number", typeName(method.getParameters().get(1))),
				() -> assertEquals(ParameterKind.OPTIONAL, method.getParameters().get(1).getKind()),
				() -> assertEquals(ParameterKind.NORMAL, method.getParameters().get(0).getKind()));
		}

		@Test
		@DisplayName("a deprecated api without documentation has the deprecation message as description")
		void deprecatedWithoutDoc()
		{
			WebObjectApiFunctionDefinition api = new WebObjectApiFunctionDefinition("old");
			api.setDeprecated("use doIt");
			api(component(COMPONENT), api);

			Method method = (Method)member(tc.type("RuntimeWebComponent<pkg-comp>"), "old");

			assertAll(() -> assertEquals("use doIt", method.getDescription()), () -> assertTrue(method.isDeprecated()), () -> assertNull(method.getType()));
		}

		@Test
		@DisplayName("a documented api uses its documentation; @deprecated in it makes the method deprecated")
		void documented()
		{
			WebObjectApiFunctionDefinition plain = new WebObjectApiFunctionDefinition("run");
			plain.setDocumentation("Runs the action");
			WebObjectApiFunctionDefinition deprecated = new WebObjectApiFunctionDefinition("stop");
			deprecated.setDocumentation("Stops it @deprecated");
			deprecated.setDeprecated("true");
			WebObjectApiFunctionDefinition withMessage = new WebObjectApiFunctionDefinition("pause");
			withMessage.setDocumentation("Pauses it");
			withMessage.setDeprecated("use stop");
			api(component(COMPONENT), plain, deprecated, withMessage);

			Type type;
			try (MockedStatic<SolutionExplorerListContentProvider> parser = mockStatic(SolutionExplorerListContentProvider.class, CALLS_REAL_METHODS))
			{
				parser.when(() -> SolutionExplorerListContentProvider.getParsedComment(anyString(), eq("elements.elem"), eq(true), eq(false)))
					.thenAnswer(invocation -> "parsed:" + invocation.getArgument(0));
				type = tc.type("RuntimeWebComponent<pkg-comp>");
			}

			Type type_ = type;
			assertAll(() -> assertEquals("parsed:Runs the action", member(type_, "run").getDescription()),
				() -> assertFalse(member(type_, "run").isDeprecated()), () -> assertTrue(member(type_, "stop").isDeprecated()),
				() -> assertEquals("parsed:Stops it @deprecated", member(type_, "stop").getDescription(), "no deprecation message is appended"),
				() -> assertEquals("parsed:Pauses ituse stop", member(type_, "pause").getDescription()),
				() -> assertTrue(member(type_, "pause").isDeprecated()));
		}

		@Test
		@DisplayName("overloads become methods of the same name; custom, array, object and varargs types are mapped")
		void overloadsAndTypes()
		{
			CustomJSONObjectType< ? , ? > item = new CustomJSONObjectType<>("pkg-comp.item", pd("item", named("JSON_obj")));
			WebObjectApiFunctionDefinition api = new WebObjectApiFunctionDefinition("find");
			api.setReturnType(pd("ret", item));
			WebObjectApiFunctionDefinition overload = new WebObjectApiFunctionDefinition("find");
			overload.setReturnType(pd("ret", new CustomJSONArrayType<>(pd("items", item))));
			overload.addParameter(pd("names", new CustomJSONArrayType<>(pd("names", StringPropertyType.INSTANCE))));
			overload.addParameter(pd("rest", new CustomVariableArgsType(pd("rest", StringPropertyType.INSTANCE))));
			api.addOverLoad(overload);
			WebObjectApiFunctionDefinition object = new WebObjectApiFunctionDefinition("get");
			object.setReturnType(pd("ret", named("object")));
			api(component(COMPONENT), api, object);

			Type type = tc.type("RuntimeWebComponent<pkg-comp>");

			List<Member> finds = members(type, "find");
			Method second = (Method)finds.get(1);
			assertAll(() -> assertEquals(2, finds.size()), () -> assertEquals("CustomType<pkg-comp.item>", typeName(finds.get(0))),
				() -> assertEquals("Array<CustomType<pkg-comp.item>>", typeName(second)),
				() -> assertEquals("Array<string>", typeName(second.getParameters().get(0))),
				() -> assertEquals(ParameterKind.VARARGS, second.getParameters().get(1).getKind()),
				() -> assertEquals("Object", typeName(member(type, "get"))));
		}
	}

	@Test
	@DisplayName("a web service of the plugins list is a type without the component super type and style class methods")
	void webService()
	{
		PropertyDescription styleClass = pd("styleClass", named("styleclass"));
		WebObjectSpecification service = component("svc", pd("cssPosition", named("CSSPosition")), styleClass);
		doReturn(styleClass).when(service).getProperty("styleClass");
		doReturn("svc").when(service).getScriptingName();
		WebObjectApiFunctionDefinition api = new WebObjectApiFunctionDefinition("call");
		api(service, api);
		SpecProviderState services = mock(SpecProviderState.class);
		Type type;
		try (MockedStatic<WebServiceSpecProvider> serviceProvider = mockStatic(WebServiceSpecProvider.class);
			MockedStatic<NGUtils> ngUtils = mockStatic(NGUtils.class))
		{
			serviceProvider.when(WebServiceSpecProvider::getSpecProviderState).thenReturn(services);
			ngUtils.when(() -> NGUtils.getAllWebServiceSpecificationsThatCanBeAddedToJavaPluginsList(services))
				.thenReturn(new WebObjectSpecification[] { service });
			tc.type("Plugins");
			type = tc.type("WebService<svc>");
		}

		Type service_ = type;
		assertAll(() -> assertEquals("WebService<svc>", service_.getName()), () -> assertNull(service_.getSuperType()),
			() -> assertFalse(member(service_, "cssPosition").isDeprecated()), () -> assertNull(member(service_, "addStyleClass")),
			() -> assertNotNull(member(service_, "call")));
	}

	@Nested
	class CustomTypes
	{
		@Test
		@DisplayName("CustomType<spec.type> has the custom type's scriptable properties and api, its CustomTypeMetaType and its extends as super type")
		void customType()
		{
			PropertyDescription hidden = pd("hidden", StringPropertyType.INSTANCE);
			doReturn("design").when(hidden).getTag("scope");
			PropertyDescription old = pd("old", StringPropertyType.INSTANCE);
			doReturn(Boolean.TRUE).when(old).isDeprecated();
			PropertyDescription definition = pd("item", named("JSON_obj"));
			CustomJSONObjectType< ? , ? > item = new CustomJSONObjectType<>("pkg-comp.item", definition);
			Map<String, PropertyDescription> properties = new LinkedHashMap<>();
			properties.put("label", pd("label", StringPropertyType.INSTANCE));
			properties.put("hidden", hidden);
			properties.put("old", old);
			properties.put("data", pd("data", named("object")));
			properties.put("other", pd("other", named("thing")));
			properties.put("children", pd("children", new CustomJSONArrayType<>(pd("children", item))));
			properties.put("tags", pd("tags", new CustomJSONArrayType<>(pd("tags", StringPropertyType.INSTANCE))));
			doReturn(properties).when(definition).getProperties();
			item.setExtends("JSDataSet");
			item.addApiFunction(new WebObjectApiFunctionDefinition("select"));
			WebObjectSpecification spec = component(COMPONENT);
			doReturn(Map.of("item", item)).when(spec).getDeclaredCustomObjectTypes();

			Type type = tc.type("CustomType<pkg-comp.item>");

			assertAll(() -> assertEquals("CustomType<pkg-comp.item>", type.getName()), () -> assertInstanceOf(CustomTypeMetaType.class, type.getMetaType()),
				() -> assertEquals("JSDataSet", type.getSuperType().getName()), () -> assertEquals("String", typeName(member(type, "label"))),
				() -> assertNull(member(type, "hidden")), () -> assertTrue(member(type, "old").isDeprecated()),
				() -> assertEquals("Object", typeName(member(type, "data"))), () -> assertEquals("thing", typeName(member(type, "other"))),
				() -> assertEquals("Array<CustomType<pkg-comp.item>>", typeName(member(type, "children"))),
				() -> assertEquals("Array<string>", typeName(member(type, "tags"))), () -> assertNotNull(member(type, "select")));
		}

		@Test
		@DisplayName("a custom type of a service is found through the service spec provider")
		void serviceCustomType()
		{
			CustomJSONObjectType< ? , ? > setting = new CustomJSONObjectType<>("svc.setting", pd("setting", named("JSON_obj")));
			WebObjectSpecification service = mock(WebObjectSpecification.class);
			doReturn(Map.of("setting", setting)).when(service).getDeclaredCustomObjectTypes();
			SpecProviderState services = mock(SpecProviderState.class);
			doReturn(service).when(services).getWebObjectSpecification("svc");
			Type type;
			try (MockedStatic<WebServiceSpecProvider> serviceProvider = mockStatic(WebServiceSpecProvider.class))
			{
				serviceProvider.when(WebServiceSpecProvider::getSpecProviderState).thenReturn(services);
				type = tc.type("CustomType<svc.setting>");
			}
			Type setting_ = type;
			assertAll(() -> assertEquals("CustomType<svc.setting>", setting_.getName()), () -> assertNull(setting_.getSuperType()));
		}

		@Test
		@DisplayName("plain CustomType is an empty type; an unknown spec, unknown custom type or a name without spec gives none")
		void plainAndUnknown()
		{
			component(COMPONENT);
			SpecProviderState services = mock(SpecProviderState.class);
			Type plain = tc.type("CustomType");
			Type unknownType;
			Type unknownSpec;
			try (MockedStatic<WebServiceSpecProvider> serviceProvider = mockStatic(WebServiceSpecProvider.class))
			{
				serviceProvider.when(WebServiceSpecProvider::getSpecProviderState).thenReturn(services);
				unknownType = tc.type("CustomType<pkg-comp.nope>");
				unknownSpec = tc.type("CustomType<pkg-nope.item>");
			}
			Type unknownType_ = unknownType;
			Type unknownSpec_ = unknownSpec;
			assertAll(() -> assertEquals("CustomType", plain.getName()), () -> assertEquals(List.of(), plain.getMembers()), () -> assertNull(unknownType_),
				() -> assertNull(unknownSpec_), () -> assertNull(tc.type("CustomType<item>")));
		}
	}

	@Nested
	class JSWebComponentConstants
	{
		@Test
		@DisplayName("JSWebComponent has a static property per package, whose type lists its components lazily")
		void packages()
		{
			@SuppressWarnings("unchecked")
			PackageSpecification<WebObjectSpecification> pkg = mock(PackageSpecification.class);
			doReturn("pkg").when(pkg).getPackageName();
			doReturn(Map.of("pkg", pkg)).when(components).getWebObjectSpecifications();
			doReturn(List.of(COMPONENT, "invalid")).when(components).getWebObjectsInPackage("pkg");

			Type type = tc.type("JSWebComponent");
			Member pkgMember = member(type, "pkg");
			Type pkgType = pkgMember.getDirectType();
			List<Member> pkgMembers;
			try (MockedStatic<Debug> debug = mockStatic(Debug.class))
			{
				pkgMembers = new ArrayList<>(pkgType.getMembers());
				debug.verify(() -> Debug.log("Invalid component name in package: invalid"));
			}

			List<Member> pkgMembers_ = pkgMembers;
			assertAll(() -> assertEquals("JSWebComponent", type.getSuperType().getName()), () -> assertTrue(pkgMember.isStatic()),
				() -> assertEquals("JSPackage<pkg>", pkgType.getName()),
				() -> assertEquals(List.of("comp"), pkgMembers_.stream().map(Member::getName).toList()),
				() -> assertEquals("JSComponent<pkg-comp>", pkgMembers_.get(0).getDirectType().getName()),
				() -> assertSame(pkgMembers_.get(0), pkgType.getMembers().get(0), "the members are loaded once"));
		}

		@Test
		@DisplayName("a component's constants are its non deprecated, non private properties and handlers, as strings that map on String")
		void componentConstants()
		{
			@SuppressWarnings("unchecked")
			PackageSpecification<WebObjectSpecification> pkg = mock(PackageSpecification.class);
			doReturn("pkg").when(pkg).getPackageName();
			doReturn(Map.of("pkg", pkg)).when(components).getWebObjectSpecifications();
			doReturn(List.of(COMPONENT)).when(components).getWebObjectsInPackage("pkg");
			PropertyDescription old = pd("old", StringPropertyType.INSTANCE);
			doReturn(Boolean.TRUE).when(old).isDeprecated();
			PropertyDescription secret = pd("secret", StringPropertyType.INSTANCE);
			doReturn("private").when(secret).getTag("scope");
			PropertyDescription text = pd("text", StringPropertyType.INSTANCE);
			WebObjectSpecification spec = component(COMPONENT, text, old, secret);
			doReturn(text).when(spec).getProperty("text");
			doReturn(old).when(spec).getProperty("old");
			doReturn(secret).when(spec).getProperty("secret");
			doReturn(new WebObjectHandlerFunctionDefinition("onClick")).when(spec).getHandler("onClick");
			WebObjectHandlerFunctionDefinition privateHandler = new WebObjectHandlerFunctionDefinition("onSecret");
			privateHandler.setPrivate(true);
			doReturn(privateHandler).when(spec).getHandler("onSecret");
			WebObjectHandlerFunctionDefinition deprecatedHandler = new WebObjectHandlerFunctionDefinition("onOld");
			deprecatedHandler.setDeprecated("true");
			doReturn(deprecatedHandler).when(spec).getHandler("onOld");
			doReturn(new java.util.LinkedHashSet<>(List.of("text", "old", "secret", "onClick", "onSecret", "onOld", "missing"))).when(spec)
				.getAllPropertiesNames();

			Type component = tc.type("JSWebComponent").getMembers().stream().filter(m -> "pkg".equals(m.getName())).findFirst().get().getDirectType()
				.getMembers().get(0).getDirectType();

			assertAll(() -> assertEquals(List.of("text", "onClick"), component.getMembers().stream().map(Member::getName).toList()),
				() -> assertEquals("String", typeName(member(component, "text"))),
				() -> assertEquals(TypeCompatibility.TRUE, ((SimpleTypeWithDefault)component.toRType(new TypeSystemImpl())).canMap(RTypes.STRING)),
				() -> assertEquals(TypeCompatibility.FALSE, ((SimpleTypeWithDefault)component.toRType(new TypeSystemImpl())).canMap(RTypes.NUMBER)));
		}
	}

	@Nested
	class Elements
	{
		private WebComponent webComponent(String name, String typeName, IPersist parent)
		{
			WebComponent element = mock(WebComponent.class);
			doReturn(name).when(element).getName();
			doReturn(typeName).when(element).getTypeName();
			doReturn(parent).when(element).getParent();
			return element;
		}

		@Test
		@DisplayName("web components are typed by their spec, with _abs in an absolute form and the form components of their form component properties")
		void webComponents()
		{
			component(COMPONENT);
			WebObjectSpecification withForm = component("pkg-holder");
			doReturn(List.of(pd("containedForm", FormComponentPropertyType.INSTANCE), pd("emptyForm", FormComponentPropertyType.INSTANCE))).when(withForm)
				.getProperties(FormComponentPropertyType.INSTANCE);
			tc.form("inner", null);
			Form absolute = tc.form("f1", null);
			Form responsive = mock(Form.class);
			doReturn(Boolean.TRUE).when(responsive).isResponsiveLayout();
			WebComponent holder = webComponent("holder", "pkg-holder", absolute);
			doReturn("inner").when(holder).getProperty("containedForm");
			List<IFormElement> elements = new ArrayList<>(List.of(webComponent("abs", COMPONENT, absolute), webComponent("resp", COMPONENT, responsive), holder,
				webComponent("unnamed", COMPONENT, absolute)));
			doReturn("").when(elements.get(3)).getName();
			doReturn(elements).when(absolute).getFlattenedObjects(any());

			Type type = tc.type("Elements<f1>");

			assertAll(() -> assertEquals("Elements", type.getSuperType().getName()),
				() -> assertEquals("RuntimeWebComponent<pkg-comp_abs>", typeName(member(type, "abs"))),
				() -> assertEquals("RuntimeWebComponent<pkg-comp>", typeName(member(type, "resp"))),
				() -> assertEquals("RuntimeWebComponent<pkg-holder<containedForm:inner,emptyForm:,>>", typeName(member(type, "holder"))),
				() -> assertTrue(((org.eclipse.dltk.javascript.typeinfo.model.Property)member(type, "abs")).isReadOnly()),
				() -> assertEquals(3, type.getMembers().size()));
		}

		@Test
		@DisplayName("a web component without spec is skipped; groups, portal children and classic elements get their runtime types")
		void classicElements()
		{
			Form form = tc.form("f1", null);
			WebComponent unknown = webComponent("unknown", "pkg-nope", form);
			Field grouped = mock(Field.class);
			doReturn("grouped").when(grouped).getName();
			doReturn("grp").when(grouped).getGroupID();
			Field inner = mock(Field.class);
			doReturn("inner").when(inner).getName();
			Portal portal = mock(Portal.class);
			doReturn("portal").when(portal).getName();
			doReturn(List.<IPersist> of(inner).iterator()).when(portal).getAllObjects();
			doReturn(new ArrayList<>(List.<IFormElement> of(unknown, grouped, portal))).when(form).getFlattenedObjects(any());

			Type type;
			try (MockedStatic<Debug> debug = mockStatic(Debug.class))
			{
				type = tc.type("Elements<f1>");
			}

			Type type_ = type;
			assertAll(() -> assertNull(member(type_, "unknown")), () -> assertEquals("RuntimeTextField", typeName(member(type_, "grouped"))),
				() -> assertEquals("RuntimeGroup", typeName(member(type_, "grp"))), () -> assertEquals("RuntimePortal", typeName(member(type_, "portal"))),
				() -> assertEquals("RuntimeTextField", typeName(member(type_, "inner"))));
		}

		@SuppressWarnings("deprecation")
		@Test
		@DisplayName("in a table view the labels for fields in the body are left out; an extended form uses its flattened form")
		void tableViewLabels()
		{
			Form form = tc.form("f1", null);
			doReturn("base").when(form).getExtendsID();
			Form flattened = mock(Form.class);
			doReturn(flattened).when(tc.fx.flattenedSolution).getFlattenedForm(form);
			doReturn(Integer.valueOf(2)).when(flattened).getView();
			Part header = mock(Part.class);
			doReturn(Integer.valueOf(2)).when(header).getPartType();
			Part body = mock(Part.class);
			UUID bodyUUID = UUID.randomUUID();
			doReturn(Integer.valueOf(5)).when(body).getPartType();
			doReturn(bodyUUID).when(body).getUUID();
			doReturn(Integer.valueOf(100)).when(body).getHeight();
			doReturn(List.of(header, body).iterator()).when(flattened).getParts();
			doReturn(Integer.valueOf(0)).when(flattened).getPartStartYPos(bodyUUID.toString());
			GraphicalComponent bodyLabel = mock(GraphicalComponent.class);
			doReturn("bodyLabel").when(bodyLabel).getName();
			doReturn("name").when(bodyLabel).getLabelFor();
			doReturn(new Point(10, 20)).when(bodyLabel).getLocation();
			GraphicalComponent footerLabel = mock(GraphicalComponent.class);
			doReturn("footerLabel").when(footerLabel).getName();
			doReturn("name").when(footerLabel).getLabelFor();
			doReturn(new Point(10, 150)).when(footerLabel).getLocation();
			GraphicalComponent plainLabel = mock(GraphicalComponent.class);
			doReturn("plainLabel").when(plainLabel).getName();
			doReturn(new ArrayList<>(List.<IFormElement> of(bodyLabel, footerLabel, plainLabel))).when(flattened).getFlattenedObjects(any());

			Type type = tc.type("Elements<f1>");

			assertAll(() -> assertNull(member(type, "bodyLabel")), () -> assertEquals("RuntimeLabel", typeName(member(type, "footerLabel"))),
				() -> assertEquals("RuntimeLabel", typeName(member(type, "plainLabel"))));
		}

		@Test
		@DisplayName("a failure while listing the elements is logged and gives the elements type without members")
		void failure()
		{
			Form form = tc.form("f1", null);
			IllegalStateException failure = new IllegalStateException("broken");
			doThrow(failure).when(form).getFlattenedObjects(any());

			Type type = tc.type("Elements<f1>");

			assertAll(() -> assertEquals(List.of(), type.getMembers()), () -> assertEquals("Elements", type.getSuperType().getName()));
			tc.fx.log.verify(() -> com.servoy.eclipse.model.util.ServoyLog.logError(failure));
		}
	}
}
