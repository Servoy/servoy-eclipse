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

import org.eclipse.dltk.internal.javascript.ti.TypeSystemImpl;
import org.eclipse.dltk.javascript.typeinfo.IRType;
import org.eclipse.dltk.javascript.typeinfo.IRTypeDeclaration;
import org.eclipse.dltk.javascript.typeinfo.ImmutableType;
import org.eclipse.dltk.javascript.typeinfo.RTypes;
import org.eclipse.dltk.javascript.typeinfo.TypeCompatibility;
import org.eclipse.dltk.javascript.typeinfo.model.Type;
import org.eclipse.dltk.javascript.typeinfo.model.TypeInfoModelFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.debug.tests.utils.DltkTypeInfoFixture;

@SuppressWarnings("restriction")
class ServoyDynamicIterableRuntimeTypeTest
{
	@BeforeAll
	static void loadTypeInfo()
	{
		DltkTypeInfoFixture.ensureLoaded();
	}

	private static Type type(String name)
	{
		Type type = TypeInfoModelFactory.eINSTANCE.createType();
		type.setName(name);
		return type;
	}

	private static IRTypeDeclaration declaration(String name)
	{
		IRTypeDeclaration declaration = mock(IRTypeDeclaration.class);
		doReturn(name).when(declaration).getName();
		return declaration;
	}

	@Test
	@DisplayName("the iterable type is the item type it was created with")
	void iterableType()
	{
		IRType item = RTypes.STRING;
		assertSame(item, new ServoyDynamicIterableRuntimeType(new TypeSystemImpl(), type("JSFoundSet<db:/a/b>"), item).getIterableType());
	}

	@Test
	@DisplayName("another iterable dynamic type is compared by name and config")
	void assignableByConfig()
	{
		TypeSystemImpl typeSystem = new TypeSystemImpl();
		ServoyDynamicIterableRuntimeType plain = new ServoyDynamicIterableRuntimeType(typeSystem, type("JSFoundSet"), RTypes.any());
		ServoyDynamicIterableRuntimeType specific = new ServoyDynamicIterableRuntimeType(typeSystem, type("JSFoundSet<db:/a/b>"), RTypes.any());
		ServoyDynamicIterableRuntimeType otherTable = new ServoyDynamicIterableRuntimeType(typeSystem, type("JSFoundSet<db:/a/c>"), RTypes.any());
		ServoyDynamicRuntimeType notIterable = new ServoyDynamicRuntimeType(typeSystem, type("JSFoundSet<db:/a/b>"));

		assertAll(() -> assertEquals(TypeCompatibility.TRUE, plain.isAssignableFrom(specific)),
			() -> assertEquals(TypeCompatibility.FALSE, specific.isAssignableFrom(otherTable)),
			() -> assertEquals(TypeCompatibility.FALSE, plain.isAssignableFrom(notIterable), "only iterable types are compared by name"),
			() -> assertEquals(TypeCompatibility.TRUE, specific.isAssignableFrom(RTypes.any())));
	}

	@Test
	@DisplayName("makeImmutable makes the declaration and the item type immutable when they can be")
	void makeImmutable()
	{
		HashMap<Object, Object> visited = new HashMap<>();
		IRTypeDeclaration immutableDeclaration = declaration("ImmutableDecl");
		IRTypeDeclaration declaration = mock(IRTypeDeclaration.class, withSettings().extraInterfaces(ImmutableType.class));
		doReturn(immutableDeclaration).when((ImmutableType< ? >)declaration).makeImmutable(visited);
		IRType immutableItem = mock(IRType.class);
		IRType item = mock(IRType.class, withSettings().extraInterfaces(ImmutableType.class));
		doReturn(immutableItem).when((ImmutableType< ? >)item).makeImmutable(visited);

		ServoyDynamicIterableRuntimeType both = new ServoyDynamicIterableRuntimeType(declaration, item).makeImmutable(visited);
		ServoyDynamicIterableRuntimeType onlyItem = new ServoyDynamicIterableRuntimeType(declaration("Plain"), item).makeImmutable(visited);
		ServoyDynamicIterableRuntimeType onlyDeclaration = new ServoyDynamicIterableRuntimeType(declaration, RTypes.STRING).makeImmutable(visited);
		ServoyDynamicIterableRuntimeType neither = new ServoyDynamicIterableRuntimeType(declaration("Plain"), RTypes.STRING);

		assertAll(() -> assertSame(immutableDeclaration, both.getDeclaration()), () -> assertSame(immutableItem, both.getIterableType()),
			() -> assertEquals("Plain", onlyItem.getDeclaration().getName()), () -> assertSame(immutableItem, onlyItem.getIterableType()),
			() -> assertSame(immutableDeclaration, onlyDeclaration.getDeclaration()), () -> assertSame(RTypes.STRING, onlyDeclaration.getIterableType()),
			() -> assertSame(neither, neither.makeImmutable(visited)), () -> assertNotSame(both, onlyItem));
	}
}
