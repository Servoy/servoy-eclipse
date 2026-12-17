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
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.dltk.internal.javascript.ti.TypeSystemImpl;
import org.eclipse.dltk.javascript.typeinfo.IRMember;
import org.eclipse.dltk.javascript.typeinfo.IRMethod;
import org.eclipse.dltk.javascript.typeinfo.IRRecordMember;
import org.eclipse.dltk.javascript.typeinfo.IRRecordType;
import org.eclipse.dltk.javascript.typeinfo.IRSimpleType;
import org.eclipse.dltk.javascript.typeinfo.IRType;
import org.eclipse.dltk.javascript.typeinfo.IRTypeDeclaration;
import org.eclipse.dltk.javascript.typeinfo.ImmutableType;
import org.eclipse.dltk.javascript.typeinfo.RTypes;
import org.eclipse.dltk.javascript.typeinfo.TypeCompatibility;
import org.eclipse.dltk.javascript.typeinfo.TypeUtil;
import org.eclipse.dltk.javascript.typeinfo.model.Member;
import org.eclipse.dltk.javascript.typeinfo.model.Method;
import org.eclipse.dltk.javascript.typeinfo.model.Property;
import org.eclipse.dltk.javascript.typeinfo.model.Type;
import org.eclipse.dltk.javascript.typeinfo.model.TypeInfoModelFactory;
import org.eclipse.dltk.javascript.typeinfo.model.Visibility;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.debug.tests.utils.DltkTypeInfoFixture;

@SuppressWarnings("restriction")
class CustomTypeMetaTypeTest
{
	private final TypeSystemImpl typeSystem = new TypeSystemImpl();
	private final CustomTypeMetaType metaType = new CustomTypeMetaType(typeSystem);

	@BeforeAll
	static void loadTypeInfo()
	{
		DltkTypeInfoFixture.ensureLoaded();
	}

	private static Property property(String name, String typeName)
	{
		Property property = TypeInfoModelFactory.eINSTANCE.createProperty();
		property.setName(name);
		if (typeName != null) property.setType(TypeUtil.ref(typeName));
		return property;
	}

	private static Type customType(Member... members)
	{
		Type type = TypeInfoModelFactory.eINSTANCE.createType();
		type.setName("CustomType<pkg.item>");
		for (Member member : members)
		{
			type.getMembers().add(member);
		}
		return type;
	}

	private IRRecordType record(Member... members)
	{
		return RTypes.recordType(typeSystem, List.of(members));
	}

	@Test
	@DisplayName("the meta type has a fixed id and prefers the type system it was created with")
	void identity()
	{
		assertAll(() -> assertEquals("CustomTypeMetaType", metaType.getId()), () -> assertSame(typeSystem, metaType.getPreferredTypeSystem(customType())));
	}

	@Nested
	class FromType
	{
		@Test
		@DisplayName("a custom type with a method (API) is a plain simple type")
		void withApi()
		{
			Method method = TypeInfoModelFactory.eINSTANCE.createMethod();
			method.setName("doIt");
			IRType result = metaType.toRType(typeSystem, customType(property("a", "Number"), method));
			assertAll(() -> assertInstanceOf(IRSimpleType.class, result), () -> assertFalse(result instanceof IRRecordType));
		}

		@Test
		@DisplayName("a custom type without API is a simple type that is also a record type with only optional members")
		void withoutApi()
		{
			IRType result = metaType.toRType(typeSystem, customType(property("a", "Number"), property("b", null)));

			IRRecordType record = assertInstanceOf(IRRecordType.class, result);
			IRRecordMember a = record.getMember("a");
			IRRecordMember b = record.getMember("b");
			assertAll(() -> assertInstanceOf(IRSimpleType.class, result), () -> assertEquals("CustomType<pkg.item>", result.getName()),
				() -> assertEquals(2, record.getMembers().size()), () -> assertEquals("Number", a.getType().getName()),
				() -> assertSame(RTypes.any(), b.getType(), "a member without type is any"), () -> assertTrue(a.isOptional()),
				() -> assertEquals(Visibility.PUBLIC, a.getVisibility()), () -> assertTrue(a.isVisible()), () -> assertFalse(a.isStatic()),
				() -> assertFalse(a.isDeprecated()), () -> assertNull(a.getDeclaringType()), () -> assertTrue(a.getSuppressedWarnings().isEmpty()),
				() -> assertFalse(a.isSuppressed(null)), () -> assertInstanceOf(Property.class, a.getSource()), () -> assertNull(record.getMember("c")));
		}

		@Test
		@DisplayName("an empty or partial object literal can be assigned, an unknown or wrongly typed property cannot")
		void assignment()
		{
			IRType custom = metaType.toRType(typeSystem, customType(property("a", "Number"), property("b", "String")));
			IRType empty = metaType.toRType(typeSystem, customType());

			assertAll(() -> assertEquals(TypeCompatibility.TRUE, custom.isAssignableFrom(RTypes.emptyRecordType())),
				() -> assertEquals(TypeCompatibility.TRUE, custom.isAssignableFrom(record(property("a", "Number")))),
				() -> assertEquals(TypeCompatibility.FALSE, custom.isAssignableFrom(record(property("c", "Number")))),
				() -> assertEquals(TypeCompatibility.FALSE, custom.isAssignableFrom(record(property("a", "String")))),
				() -> assertEquals(TypeCompatibility.TRUE, empty.isAssignableFrom(record(property("x", "String")))),
				() -> assertEquals(TypeCompatibility.TRUE, custom.isAssignableFrom(custom)),
				() -> assertEquals(TypeCompatibility.FALSE, custom.isAssignableFrom(RTypes.STRING)));
		}

		@Test
		@DisplayName("a type whose member refers back to the custom type itself does not recurse endlessly")
		void selfReference()
		{
			Type type = customType(property("a", "Number"));
			Property self = TypeInfoModelFactory.eINSTANCE.createProperty();
			self.setName("parent");
			self.setType(TypeUtil.ref(type));
			type.getMembers().add(self);

			IRRecordType record = assertInstanceOf(IRRecordType.class, metaType.toRType(typeSystem, type));
			assertEquals("CustomType<pkg.item>", record.getMember("parent").getType().getName());
		}
	}

	@Nested
	class FromDeclaration
	{
		private IRMember member(String name, Class< ? extends IRMember> kind)
		{
			IRMember member = mock(kind);
			doReturn(name).when(member).getName();
			doReturn(RTypes.NUMBER).when(member).getType();
			return member;
		}

		@Test
		@DisplayName("a declaration with a method is a plain simple type over that declaration")
		void withApi()
		{
			IRTypeDeclaration declaration = mock(IRTypeDeclaration.class);
			doReturn(List.of(member("a", IRMember.class), member("run", IRMethod.class))).when(declaration).getMembers();
			IRType result = metaType.toRType(declaration);
			assertAll(() -> assertFalse(result instanceof IRRecordType), () -> assertSame(declaration, ((IRSimpleType)result).getDeclaration()));
		}

		@Test
		@DisplayName("a declaration without methods is a record type with an optional member per declared member")
		void withoutApi()
		{
			IRTypeDeclaration declaration = mock(IRTypeDeclaration.class);
			IRMember a = member("a", IRMember.class);
			doReturn("source").when(a).getSource();
			doReturn(List.of(a)).when(declaration).getMembers();

			IRRecordType record = assertInstanceOf(IRRecordType.class, metaType.toRType(declaration));
			assertAll(() -> assertSame(declaration, ((IRSimpleType)record).getDeclaration()), () -> assertSame(RTypes.NUMBER, record.getMember("a").getType()),
				() -> assertTrue(record.getMember("a").isOptional()), () -> assertEquals("source", record.getMember("a").getSource()));
		}

		@Test
		@DisplayName("makeImmutable keeps a record with nothing to make immutable, and copies it when a member type or the declaration changes")
		void makeImmutable()
		{
			IRTypeDeclaration plainDeclaration = mock(IRTypeDeclaration.class);
			doReturn(List.of(member("a", IRMember.class))).when(plainDeclaration).getMembers();
			IRRecordType plain = (IRRecordType)metaType.toRType(plainDeclaration);

			Map<Object, Object> visited = new HashMap<>();
			IRType immutableMemberType = mock(IRType.class);
			IRType mutableMemberType = mock(IRType.class, withSettings().extraInterfaces(ImmutableType.class));
			doReturn(immutableMemberType).when((ImmutableType< ? >)mutableMemberType).makeImmutable(visited);
			IRMember changing = member("b", IRMember.class);
			doReturn(mutableMemberType).when(changing).getType();
			IRTypeDeclaration changingDeclaration = mock(IRTypeDeclaration.class);
			doReturn(List.of(changing)).when(changingDeclaration).getMembers();
			IRRecordType changingRecord = (IRRecordType)metaType.toRType(changingDeclaration);

			IRTypeDeclaration immutableDeclaration = mock(IRTypeDeclaration.class);
			IRTypeDeclaration mutableDeclaration = mock(IRTypeDeclaration.class, withSettings().extraInterfaces(ImmutableType.class));
			doReturn(List.of(member("c", IRMember.class))).when(mutableDeclaration).getMembers();
			Map<Object, Object> visited2 = new HashMap<>();
			doReturn(immutableDeclaration).when((ImmutableType< ? >)mutableDeclaration).makeImmutable(visited2);
			IRRecordType declarationRecord = (IRRecordType)metaType.toRType(mutableDeclaration);

			IRRecordType changed = changingRecord.makeImmutable(visited);
			IRRecordType changedDeclaration = declarationRecord.makeImmutable(visited2);

			assertAll(() -> assertSame(plain, plain.makeImmutable(new HashMap<>())),
				() -> assertNotSame(changingRecord, changed), () -> assertSame(immutableMemberType, changed.getMember("b").getType()),
				() -> assertSame(changingRecord, changingRecord.makeImmutable(visited), "already visited returns the placeholder"),
				() -> assertSame(immutableDeclaration, ((IRSimpleType)changedDeclaration).getDeclaration()),
				() -> assertSame(RTypes.NUMBER, changedDeclaration.getMember("c").getType()));
		}
	}
}
