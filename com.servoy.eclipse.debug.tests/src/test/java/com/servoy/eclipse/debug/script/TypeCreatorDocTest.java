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
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import org.eclipse.dltk.javascript.typeinfo.TypeUtil;
import org.eclipse.dltk.javascript.typeinfo.model.AnyType;
import org.eclipse.dltk.javascript.typeinfo.model.ArrayType;
import org.eclipse.dltk.javascript.typeinfo.model.Member;
import org.eclipse.dltk.javascript.typeinfo.model.Parameter;
import org.eclipse.dltk.javascript.typeinfo.model.ParameterKind;
import org.eclipse.dltk.javascript.typeinfo.model.Property;
import org.eclipse.dltk.javascript.typeinfo.model.SimpleType;
import org.eclipse.dltk.javascript.typeinfo.model.Type;
import org.eclipse.dltk.javascript.typeinfo.model.TypeInfoModelFactory;
import org.eclipse.jface.resource.ImageDescriptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mozilla.javascript.MemberBox;

import com.servoy.base.persistence.IBaseColumn;
import com.servoy.base.persistence.constants.IColumnTypeConstants;
import com.servoy.j2db.documentation.ClientSupport;
import com.servoy.j2db.documentation.IObjectDocumentation;
import com.servoy.j2db.documentation.IParameter;
import com.servoy.j2db.documentation.ScriptParameter;
import com.servoy.j2db.persistence.Column;
import com.servoy.j2db.persistence.ColumnInfo;
import com.servoy.j2db.persistence.IDataProvider;
import com.servoy.j2db.persistence.LiteralDataprovider;
import com.servoy.j2db.persistence.Relation;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.scripting.IScriptObject;
import com.servoy.j2db.scripting.ITypedScriptObject;
import com.servoy.j2db.scripting.ScriptObjectRegistry;

/**
 * The documentation and the static helpers of {@link TypeCreator}. The documentation is cached per class in a static cache,
 * so every scenario documents its own class.
 */
@SuppressWarnings("deprecation")
class TypeCreatorDocTest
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

	private static final class TypedDoc
	{
	}

	private static final class FunctionDoc
	{
	}

	private static final class OldStyleDoc
	{
	}

	private static final class OldStyleDeprecated
	{
	}

	private static final class Undocumented
	{
	}

	private static final class TopDoc
	{
	}

	private static final class NoTopDoc
	{
	}

	private static final class LegacyParams
	{
	}

	private static final class TypedParams
	{
	}

	private static ITypedScriptObject typed(Class< ? > cls)
	{
		ITypedScriptObject scriptObject = mock(ITypedScriptObject.class);
		ScriptObjectRegistry.registerScriptObjectForClass(cls, scriptObject);
		return scriptObject;
	}

	/** A Java method of a script object, with these parameter types. */
	private static MemberBox member(Class< ? >... parameterTypes)
	{
		MemberBox member = mock(MemberBox.class);
		doReturn(parameterTypes).when(member).getParameterTypes();
		return member;
	}

	@Nested
	class GetDoc
	{
		@Test
		@DisplayName("a typed script object gives the deprecation, tooltip, escaped sample, parameters and return of the method")
		void typedDocumentation()
		{
			Class< ? >[] args = { String.class, Number[].class };
			ITypedScriptObject scriptObject = typed(TypedDoc.class);
			doReturn(Boolean.TRUE).when(scriptObject).isDeprecated("find", args);
			doReturn("use search").when(scriptObject).getDeprecatedText("find", args);
			doReturn("Finds things").when(scriptObject).getToolTip("find", args, ClientSupport.ng);
			doReturn("var x = a < b;").when(scriptObject).getSample("find", args, ClientSupport.ng);
			doReturn(new IParameter[] { new ScriptParameter("name", null, String.class, "the name", false, false), new ScriptParameter("values", null,
				Number[].class, null, false, true), new ScriptParameter("map", null, null, "Map<String,Number>", null, true, false) }).when(scriptObject)
					.getParameters("find", args);
			doReturn(String.class).when(scriptObject).getReturnedType("find", args);
			doReturn("the result").when(scriptObject).getReturnDescription("find", args);

			String doc = TypeCreator.getDoc("find", TypedDoc.class, args);

			assertEquals("<br/><b>@deprecated</b>&nbsp;use search<br/><br/>Finds things<br/><br/><b>@sample</b><pre>var x = a &lt; b;</pre><br/>" +
				"<b>@param</b> {String} name the name<br/><b>@param</b> {Number...} values<br/><b>@param</b> {Map&lt;String,Number&gt;} map<br/>" +
				"<br/><b>@return</b> String the result", doc);
		}

		@Test
		@DisplayName("a Function parameter documented as a function type gets no type; a return type in the description is not repeated")
		void functionParameter()
		{
			Class< ? >[] args = { org.mozilla.javascript.Function.class };
			ITypedScriptObject scriptObject = typed(FunctionDoc.class);
			doReturn("Loops").when(scriptObject).getToolTip("each", args, ClientSupport.ng);
			doReturn(new IParameter[] { new ScriptParameter("callback", null, org.mozilla.javascript.Function.class, "{(item:Object)=>void} the callback",
				false, false) })
					.when(scriptObject).getParameters("each", args);
			doReturn(String.class).when(scriptObject).getReturnedType("each", args);
			doReturn("{String} the text").when(scriptObject).getReturnDescription("each", args);
			doReturn(Boolean.TRUE).when(scriptObject).isDeprecated("each", args);

			String doc = TypeCreator.getDoc("each", FunctionDoc.class, args);

			assertEquals(
				"<br/><b>@deprecated</b><br/><br/>Loops<br/><b>@param</b> callback {(item:Object)=>void} the callback<br/><br/><b>@return</b> {String} the text",
				doc);
		}

		@Test
		@DisplayName("an old style script object gives tooltip and sample; the documentation is cached per signature")
		void oldStyle()
		{
			IScriptObject scriptObject = mock(IScriptObject.class);
			ScriptObjectRegistry.registerScriptObjectForClass(OldStyleDoc.class, scriptObject);
			doReturn("Old tooltip").when(scriptObject).getToolTip("run");
			doReturn("run();").when(scriptObject).getSample("run");

			String doc = TypeCreator.getDoc("run", OldStyleDoc.class, null);
			doReturn("Changed").when(scriptObject).getToolTip("run");

			assertAll(() -> assertEquals("<br/>Old tooltip<br/><br/><b>@sample</b><pre>run();</pre><br/>", doc),
				() -> assertSame(doc, TypeCreator.getDoc("run", OldStyleDoc.class, null)));
		}

		@Test
		@DisplayName("an old style deprecated method without tooltip only shows the deprecation")
		void oldStyleDeprecated()
		{
			IScriptObject scriptObject = mock(IScriptObject.class);
			ScriptObjectRegistry.registerScriptObjectForClass(OldStyleDeprecated.class, scriptObject);
			doReturn(Boolean.TRUE).when(scriptObject).isDeprecated("run");
			assertEquals("<br/><b>@deprecated</b><br/>", TypeCreator.getDoc("run", OldStyleDeprecated.class, null));
		}

		@Test
		@DisplayName("without script object the documentation is the name; without class there is none")
		void noScriptObject()
		{
			assertAll(() -> assertEquals("run", TypeCreator.getDoc("run", Undocumented.class, null)), () -> assertNull(TypeCreator.getDoc("run", null, null)));
		}
	}

	@Nested
	class TopLevelDoc
	{
		@Test
		@DisplayName("the object documentation gives the deprecation and the description for the active client")
		void documented()
		{
			ITypedScriptObject scriptObject = typed(TopDoc.class);
			IObjectDocumentation documentation = mock(IObjectDocumentation.class);
			doReturn(Boolean.TRUE).when(documentation).isDeprecated();
			doReturn("The object").when(documentation).getDescription(ClientSupport.ng);
			doReturn(documentation).when(scriptObject).getObjectDocumentation();
			assertEquals("<br/><b>@deprecated</b><br/><br/>The object<br/>", TypeCreator.getTopLevelDoc(TopDoc.class));
		}

		@Test
		@DisplayName("without object documentation there is none, also from the cache")
		void undocumented()
		{
			typed(NoTopDoc.class);
			assertAll(() -> assertNull(TypeCreator.getTopLevelDoc(NoTopDoc.class)), () -> assertNull(TypeCreator.getTopLevelDoc(NoTopDoc.class)),
				() -> assertNull(TypeCreator.getTopLevelDoc(null)));
		}
	}

	@Nested
	class GetParameters
	{
		private IScriptObject legacy(String method, String... names)
		{
			IScriptObject scriptObject = mock(IScriptObject.class);
			doReturn(names).when(scriptObject).getParameterNames(method);
			ScriptObjectRegistry.registerScriptObjectForClass(LegacyParams.class, scriptObject);
			return scriptObject;
		}

		@Test
		@DisplayName("with as many names as parameters, bracketed names are optional")
		void sameCount() throws Exception
		{
			legacy("m", "a", "[b]");
			IParameter[] parameters = tc.creator.getParameters("m", LegacyParams.class, member(String.class, Number.class));
			assertAll(() -> assertEquals("a", parameters[0].getName()), () -> assertFalse(parameters[0].isOptional()),
				() -> assertEquals("String", parameters[0].getType()), () -> assertEquals("b", parameters[1].getName()),
				() -> assertTrue(parameters[1].isOptional()), () -> assertSame(Number.class, parameters[1].getRealType()));
		}

		@Test
		@DisplayName("with more names than parameters only the first names are used, an optional varargs name becomes a vararg")
		void moreNames() throws Exception
		{
			legacy("m", "a", "[...rest]", "c");
			IParameter[] parameters = tc.creator.getParameters("m", LegacyParams.class, member(String.class, String.class));
			assertAll(() -> assertEquals(2, parameters.length), () -> assertEquals("rest", parameters[1].getName()),
				() -> assertTrue(parameters[1].isVarArgs()),
				() -> assertFalse(parameters[1].isOptional()));
		}

		@Test
		@DisplayName("a single array parameter keeps all names, optional ones stay bracketed and [... names are varargs")
		void arrayParameter() throws Exception
		{
			legacy("m", "a", "[b]", "[...c]");
			IParameter[] parameters = tc.creator.getParameters("m", LegacyParams.class, member(Object[].class));
			assertAll(() -> assertEquals(3, parameters.length), () -> assertEquals("b", parameters[1].getName()), () -> assertTrue(parameters[1].isOptional()),
				() -> assertEquals("[...c]", parameters[2].getName()), () -> assertTrue(parameters[2].isVarArgs()),
				() -> assertNull(parameters[2].getRealType()));
		}

		@Test
		@DisplayName("fewer names than parameters, no class or no names give no parameters")
		void none() throws Exception
		{
			legacy("m", "a");
			assertAll(() -> assertNull(tc.creator.getParameters("m", LegacyParams.class, member(String.class, String.class))),
				() -> assertNull(tc.creator.getParameters("m", null, member(String.class))),
				() -> assertNull(tc.creator.getParameters("other", LegacyParams.class, member(String.class))));
		}

		@Test
		@DisplayName("a typed script object gives its parameters for the parameter types of the member")
		void typedObject() throws Exception
		{
			IParameter[] expected = { new ScriptParameter("text", null, String.class, false, false) };
			doReturn(expected).when(typed(TypedParams.class)).getParameters("m", new Class< ? >[] { String.class });
			assertSame(expected, tc.creator.getParameters("m", TypedParams.class, member(String.class)));
		}
	}

	@Nested
	class RelationDescription
	{
		private Relation relation(String name)
		{
			Relation relation = mock(Relation.class);
			doReturn(name).when(relation).getName();
			Solution solution = mock(Solution.class);
			doReturn("sol").when(solution).getName();
			doReturn(solution).when(relation).getRootObject();
			doReturn("srv").when(relation).getPrimaryServerName();
			doReturn("orders").when(relation).getPrimaryTableName();
			doReturn("srv").when(relation).getForeignServerName();
			doReturn("lines").when(relation).getForeignTableName();
			return relation;
		}

		@Test
		@DisplayName("a global relation shows its foreign table")
		void global()
		{
			Relation relation = relation("glob");
			doReturn(Boolean.TRUE).when(relation).isGlobal();
			assertEquals("Global relation defined in solution: sol<br/>On table: srv->lines<br/>",
				TypeCreator.getRelationDescription(relation, new IDataProvider[0], new Column[0]));
		}

		@Test
		@DisplayName("a relation with keys shows from, to and each key, literals with their operator, unresolved ones as such; the result is cached")
		void keys()
		{
			Relation relation = relation("orders_to_lines");
			doReturn(new int[] { 0, 0, 0 }).when(relation).getOperators();
			IDataProvider orderId = mock(IDataProvider.class);
			doReturn("orderid").when(orderId).getDataProviderID();
			Column lineOrderId = mock(Column.class);
			doReturn("order_id").when(lineOrderId).getDataProviderID();
			Column type = mock(Column.class);
			doReturn("type").when(type).getDataProviderID();

			String description = TypeCreator.getRelationDescription(relation, new IDataProvider[] { orderId, new LiteralDataprovider("1"), null },
				new Column[] { lineOrderId, type, null });

			assertAll(
				() -> assertEquals("Relation defined in solution: sol<br/>From: srv -> orders<br/>To: srv -> lines<br/>&nbsp;&nbsp;orderid -> order_id<br/>" +
					"&nbsp;&nbsp;1.0&nbsp;=&nbsp;type<br/>&nbsp;&nbsp;unresolved -> unresolved<br/>", description),
				() -> assertSame(description, TypeCreator.getRelationDescription(relation, new IDataProvider[0], new Column[0])));
		}
	}

	@Nested
	class Members
	{
		@Test
		@DisplayName("a cloned property keeps its flags, attributes and read only state and takes the given type")
		void cloneProperty()
		{
			Property property = TypeInfoModelFactory.eINSTANCE.createProperty();
			property.setName("p");
			property.setReadOnly(true);
			property.setDeprecated(true);
			property.setStatic(true);
			property.setVisible(false);
			property.setDescription("desc");
			property.setAttribute(TypeCreator.RESOURCE, "res");
			SimpleType type = TypeInfoModelFactory.eINSTANCE.createSimpleType();

			Property clone = (Property)TypeCreator.clone(property, type);

			assertAll(() -> assertEquals("p", clone.getName()), () -> assertTrue(clone.isReadOnly()), () -> assertTrue(clone.isDeprecated()),
				() -> assertTrue(clone.isStatic()), () -> assertFalse(clone.isVisible()), () -> assertEquals("desc", clone.getDescription()),
				() -> assertEquals("res", clone.getAttribute(TypeCreator.RESOURCE)), () -> assertSame(type, clone.getType()));
		}

		@Test
		@DisplayName("without a type a clone keeps the direct type or an any type; method parameters are cloned")
		void cloneWithoutType()
		{
			Property any = TypeInfoModelFactory.eINSTANCE.createProperty();
			any.setType(TypeInfoModelFactory.eINSTANCE.createAnyType());
			Type target = TypeInfoModelFactory.eINSTANCE.createType();
			target.setName("Target");
			Property direct = TypeInfoModelFactory.eINSTANCE.createProperty();
			direct.setDirectType(target);
			org.eclipse.dltk.javascript.typeinfo.model.Method method = TypeInfoModelFactory.eINSTANCE.createMethod();
			Parameter array = TypeInfoModelFactory.eINSTANCE.createParameter();
			array.setName("values");
			array.setKind(ParameterKind.VARARGS);
			array.setType(TypeUtil.arrayOf("Number"));
			Parameter typed = TypeInfoModelFactory.eINSTANCE.createParameter();
			typed.setName("t");
			typed.setDirectType(target);
			Parameter untyped = TypeInfoModelFactory.eINSTANCE.createParameter();
			untyped.setName("u");
			method.getParameters().add(array);
			method.getParameters().add(typed);
			method.getParameters().add(untyped);

			Member anyClone = TypeCreator.clone(any, null);
			Member directClone = TypeCreator.clone(direct, null);
			org.eclipse.dltk.javascript.typeinfo.model.Method methodClone = (org.eclipse.dltk.javascript.typeinfo.model.Method)TypeCreator.clone(method, null);

			assertAll(() -> assertInstanceOf(AnyType.class, anyClone.getType()), () -> assertSame(target, ((SimpleType)directClone.getType()).getTarget()),
				() -> assertEquals(ParameterKind.VARARGS, methodClone.getParameters().get(0).getKind()),
				() -> assertEquals("Array<Number>", assertInstanceOf(ArrayType.class, methodClone.getParameters().get(0).getType()).getName()),
				() -> assertSame(target, methodClone.getParameters().get(1).getDirectType()), () -> assertNull(methodClone.getParameters().get(2).getType()),
				() -> assertNull(methodClone.getType()));
		}

		@Test
		@DisplayName("a record type has a property per field, typed Object when no type is given")
		void recordType()
		{
			Type record = TypeCreator.getRecordType("{name:String, count:Number,other}");
			assertAll(() -> assertEquals(3, record.getMembers().size()), () -> assertEquals("String", record.getMembers().get(0).getType().getName()),
				() -> assertEquals("count", record.getMembers().get(1).getName()),
				() -> assertEquals("Object", record.getMembers().get(2).getType().getName()));
		}

		@Test
		@DisplayName("a deprecated property says so in its description; without image it takes the image of its type")
		void createProperty()
		{
			ImageDescriptor image = mock(ImageDescriptor.class);
			Type type = TypeInfoModelFactory.eINSTANCE.createType();
			type.setAttribute(TypeCreator.IMAGE_DESCRIPTOR, image);
			Property withDescription = TypeCreator.createProperty("a", false, TypeUtil.ref(type), "desc", null, "res", "use b");
			Property withoutDescription = TypeCreator.createProperty("b", true, null, null, image, null, "gone");
			Property typeless = tc.creator.createProperty(TypeCreatorFixture.CONTEXT, "c", true, null, image);
			assertAll(() -> assertEquals("desc<br><b>Deprecated:</b>use b", withDescription.getDescription()), () -> assertTrue(withDescription.isDeprecated()),
				() -> assertSame(image, withDescription.getAttribute(TypeCreator.IMAGE_DESCRIPTOR)),
				() -> assertEquals("res", withDescription.getAttribute(TypeCreator.RESOURCE)),
				() -> assertEquals("<b>Deprecated:</b>gone", withoutDescription.getDescription()), () -> assertTrue(withoutDescription.isReadOnly()),
				() -> assertNull(typeless.getType()), () -> assertEquals("String",
					tc.creator.createProperty(TypeCreatorFixture.CONTEXT, "d", false, "String", "text", null, "r").getType().getName()));
		}

		@Test
		@DisplayName("an array lookup type has one hidden read only [] property of the class's simple name")
		void arrayLookup()
		{
			Type type = tc.creator.createArrayLookupType(TypeCreatorFixture.CONTEXT, com.servoy.j2db.dataprocessing.JSDataSet.class);
			Property lookup = (Property)type.getMembers().get(0);
			assertAll(() -> assertEquals("[]", lookup.getName()), () -> assertFalse(lookup.isVisible()), () -> assertTrue(lookup.isReadOnly()),
				() -> assertEquals("JSDataSet", lookup.getType().getName()));
		}

		@Test
		@DisplayName("getMember and getMembers look in the type and its super types")
		void memberLookup()
		{
			Type type = tc.type("JSFoundSet");
			assertAll(() -> assertEquals("getSize", TypeCreator.getMember("getSize", type).getName()), () -> assertNull(TypeCreator.getMember("nope", type)),
				() -> assertTrue(TypeCreator.getMembers("loadRecords", type).size() > 1, "the overloads"),
				() -> assertTrue(TypeCreator.getMembers("loadRecords", type).stream().allMatch(m -> "loadRecords".equals(m.getName()))),
				() -> assertTrue(TypeCreator.getMembers("nope", type).isEmpty()));
		}
	}

	@Nested
	class DataProviderType
	{
		private IDataProvider provider(int type)
		{
			IDataProvider provider = mock(IDataProvider.class);
			doReturn(Integer.valueOf(type)).when(provider).getDataProviderType();
			return provider;
		}

		@Test
		@DisplayName("a data provider is typed by its column type, media as Any, and a UUID column as UUID")
		void types()
		{
			Column uuid = mock(Column.class);
			ColumnInfo info = mock(ColumnInfo.class);
			doReturn(Boolean.TRUE).when(info).hasFlag(IBaseColumn.UUID_COLUMN);
			doReturn(info).when(uuid).getColumnInfo();
			assertAll(() -> assertEquals("Date", TypeCreator.getDataProviderType(tc.fx.context, provider(IColumnTypeConstants.DATETIME)).getName()),
				() -> assertEquals("Number", TypeCreator.getDataProviderType(tc.fx.context, provider(IColumnTypeConstants.INTEGER)).getName()),
				() -> assertEquals("Number", TypeCreator.getDataProviderType(tc.fx.context, provider(IColumnTypeConstants.NUMBER)).getName()),
				() -> assertEquals("String", TypeCreator.getDataProviderType(tc.fx.context, provider(IColumnTypeConstants.TEXT)).getName()),
				() -> assertEquals("Any", TypeCreator.getDataProviderType(tc.fx.context, provider(IColumnTypeConstants.MEDIA)).getName()),
				() -> assertEquals("UUID", TypeCreator.getDataProviderType(tc.fx.context, uuid).getName()));
		}
	}
}
