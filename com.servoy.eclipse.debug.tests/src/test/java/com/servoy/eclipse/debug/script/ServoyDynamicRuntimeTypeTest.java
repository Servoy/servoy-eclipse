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
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

import org.eclipse.dltk.internal.javascript.ti.TypeSystemImpl;
import org.eclipse.dltk.javascript.typeinfo.IRTypeDeclaration;
import org.eclipse.dltk.javascript.typeinfo.ImmutableType;
import org.eclipse.dltk.javascript.typeinfo.TypeCompatibility;
import org.eclipse.dltk.javascript.typeinfo.model.Type;
import org.eclipse.dltk.javascript.typeinfo.model.TypeInfoModelFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.servoy.eclipse.debug.tests.utils.DltkTypeInfoFixture;

@SuppressWarnings("restriction")
class ServoyDynamicRuntimeTypeTest
{
	@BeforeAll
	static void loadTypeInfo()
	{
		DltkTypeInfoFixture.ensureLoaded();
	}

	private static IRTypeDeclaration declaration(String name)
	{
		IRTypeDeclaration declaration = mock(IRTypeDeclaration.class);
		doReturn(name).when(declaration).getName();
		return declaration;
	}

	private static Type type(String name)
	{
		Type type = TypeInfoModelFactory.eINSTANCE.createType();
		type.setName(name);
		return type;
	}

	@Nested
	class StaticIsAssignableFrom
	{
		@ParameterizedTest(name = "{0} <- {1} = {2}")
		@CsvSource(delimiter = '|', value = { //
			"JSFoundSet|JSFoundSet|TRUE", //
			"JSFoundSet|JSRecord|FALSE", //
			"JSFoundSet|JSFoundSet<db:/a/b>|TRUE", //
			"JSFoundSet<db:/a/b>|JSFoundSet|FALSE", //
			"JSFoundSet<db:/a/b>|JSFoundSet<db:/a/c>|FALSE", //
			"JSRecord<{a:Number}>|JSRecord<a:Number>|TRUE", //
			"JSRecord<{a:Number}>|JSRecord<{a:Number,b:String}>|TRUE", //
			"JSRecord<{a:Number,c}>|JSRecord<{a:Number,b:String,c}>|TRUE", //
			"JSRecord<{a:Number}>|JSRecord<{a:String}>|FALSE", //
			"JSRecord<{a:Number,c:String}>|JSRecord<{a:Number}>|FALSE", //
			"JSRecord<{c}>|JSRecord<{c:String}>|FALSE" })
		@DisplayName("compares names, and the configs in <...> as a subset of properties")
		void byName(String self, String current, TypeCompatibility expected)
		{
			assertEquals(expected, ServoyDynamicRuntimeType.isAssignableFrom(declaration(self), declaration(current), new HashSet<>()));
		}

		@Test
		@DisplayName("a super type or a trait with the same name makes it assignable")
		void superTypeAndTraits()
		{
			IRTypeDeclaration self = declaration("Base");
			IRTypeDeclaration viaSuper = declaration("Sub");
			doReturn(declaration("Base")).when(viaSuper).getSuperType();
			IRTypeDeclaration viaTrait = declaration("Other");
			doReturn(declaration("Mid")).when(viaTrait).getSuperType();
			doReturn(List.of(declaration("Unrelated"), declaration("Base"))).when(viaTrait).getTraits();

			assertAll(() -> assertEquals(TypeCompatibility.TRUE, ServoyDynamicRuntimeType.isAssignableFrom(self, viaSuper, new HashSet<>())),
				() -> assertEquals(TypeCompatibility.TRUE, ServoyDynamicRuntimeType.isAssignableFrom(self, viaTrait, new HashSet<>())));
		}

		@Test
		@DisplayName("a declaration that was already visited is not assignable (cycle guard)")
		void alreadyVisited()
		{
			IRTypeDeclaration current = declaration("Same");
			HashSet<IRTypeDeclaration> visited = new HashSet<>();
			visited.add(current);
			assertEquals(TypeCompatibility.FALSE, ServoyDynamicRuntimeType.isAssignableFrom(declaration("Same"), current, visited));
		}
	}

	@Test
	@DisplayName("two dynamic types with different Type objects are assignable by their config")
	void instanceFallsBackToNameComparison()
	{
		TypeSystemImpl typeSystem = new TypeSystemImpl();
		ServoyDynamicRuntimeType self = new ServoyDynamicRuntimeType(typeSystem, type("JSRecord<{a:Number}>"));
		ServoyDynamicRuntimeType wider = new ServoyDynamicRuntimeType(typeSystem, type("JSRecord<{a:Number,b:String}>"));
		ServoyDynamicRuntimeType other = new ServoyDynamicRuntimeType(typeSystem, type("JSRecord<{b:String}>"));

		assertAll(() -> assertEquals(TypeCompatibility.TRUE, self.isAssignableFrom(wider)),
			() -> assertEquals(TypeCompatibility.FALSE, self.isAssignableFrom(other)),
			() -> assertEquals(TypeCompatibility.TRUE, self.isAssignableFrom(self)));
	}

	@Test
	@DisplayName("makeImmutable wraps the immutable declaration, and keeps a mutable one as is")
	void makeImmutable()
	{
		IRTypeDeclaration immutableDeclaration = declaration("Immutable");
		IRTypeDeclaration declaration = mock(IRTypeDeclaration.class, withSettings().extraInterfaces(ImmutableType.class));
		HashMap<Object, Object> visited = new HashMap<>();
		doReturn(immutableDeclaration).when((ImmutableType< ? >)declaration).makeImmutable(visited);
		ServoyDynamicRuntimeType withImmutable = new ServoyDynamicRuntimeType(declaration);
		ServoyDynamicRuntimeType plain = new ServoyDynamicRuntimeType(declaration("Plain"));

		ServoyDynamicRuntimeType result = withImmutable.makeImmutable(visited);

		assertAll(() -> assertNotSame(withImmutable, result), () -> assertSame(immutableDeclaration, result.getDeclaration()),
			() -> assertSame(plain, plain.makeImmutable(new HashMap<>())));
	}
}
