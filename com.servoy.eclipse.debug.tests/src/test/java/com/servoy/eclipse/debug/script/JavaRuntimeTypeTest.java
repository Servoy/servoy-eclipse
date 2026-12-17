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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import org.eclipse.dltk.internal.javascript.ti.TypeSystemImpl;
import org.eclipse.dltk.javascript.typeinfo.IRTypeDeclaration;
import org.eclipse.dltk.javascript.typeinfo.IRTypeTransformer;
import org.eclipse.dltk.javascript.typeinfo.RTypes;
import org.eclipse.dltk.javascript.typeinfo.TypeCompatibility;
import org.eclipse.dltk.javascript.typeinfo.model.Type;
import org.eclipse.dltk.javascript.typeinfo.model.TypeInfoModelFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.debug.tests.utils.DltkTypeInfoFixture;

@SuppressWarnings("restriction")
class JavaRuntimeTypeTest
{
	private final TypeSystemImpl typeSystem = new TypeSystemImpl();

	@BeforeAll
	static void loadTypeInfo()
	{
		DltkTypeInfoFixture.ensureLoaded();
	}

	private static Type javaType(String name, Class< ? > cls)
	{
		Type type = TypeInfoModelFactory.eINSTANCE.createType();
		type.setName(name);
		if (cls != null) type.setAttribute(JavaRuntimeType.JAVA_CLASS, cls);
		return type;
	}

	@Test
	@DisplayName("between java types the java classes decide")
	void javaClassesDecide()
	{
		JavaRuntimeType number = new JavaRuntimeType(typeSystem, javaType("java.lang.Number", Number.class));
		JavaRuntimeType integer = new JavaRuntimeType(typeSystem, javaType("java.lang.Integer", Integer.class));
		JavaRuntimeType noClass = new JavaRuntimeType(typeSystem, javaType("x.Unknown", null));

		assertAll(() -> assertEquals(TypeCompatibility.TRUE, number.isAssignableFrom(integer)),
			() -> assertEquals(TypeCompatibility.FALSE, integer.isAssignableFrom(number)),
			() -> assertEquals(TypeCompatibility.FALSE, number.isAssignableFrom(noClass)),
			() -> assertEquals(TypeCompatibility.FALSE, noClass.isAssignableFrom(number)));
	}

	@Test
	@DisplayName("java.lang.Object accepts every simple type, other java types only a type with them in its hierarchy")
	void simpleTypes()
	{
		JavaRuntimeType object = new JavaRuntimeType(typeSystem, javaType("java.lang.Object", Object.class));
		JavaRuntimeType base = new JavaRuntimeType(typeSystem, javaType("my.Base", null));
		Type sub = javaType("my.Sub", null);
		sub.setSuperType(javaType("my.Base", null));

		assertAll(() -> assertEquals(TypeCompatibility.TRUE, object.isAssignableFrom(RTypes.STRING)),
			() -> assertEquals(TypeCompatibility.TRUE, base.isAssignableFrom(RTypes.simple(typeSystem, sub))),
			() -> assertEquals(TypeCompatibility.FALSE, base.isAssignableFrom(RTypes.STRING)),
			() -> assertEquals(TypeCompatibility.FALSE, base.isAssignableFrom(RTypes.arrayOf(typeSystem, RTypes.STRING))),
			() -> assertFalse(base.isJavaScriptObject()));
	}

	@Test
	@DisplayName("equal when the other is a java runtime type of the same type")
	void equality()
	{
		Type type = javaType("java.lang.Number", Number.class);
		JavaRuntimeType one = new JavaRuntimeType(typeSystem, type);
		JavaRuntimeType same = new JavaRuntimeType(typeSystem, type);
		JavaRuntimeType other = new JavaRuntimeType(typeSystem, javaType("java.lang.Integer", Integer.class));

		assertAll(() -> assertEquals(one, same), () -> assertNotEquals(one, other),
			() -> assertNotEquals(one, new ServoyDynamicRuntimeType(typeSystem, type)));
	}

	@Test
	@DisplayName("transform keeps this type when the declaration is unchanged and wraps a new declaration otherwise")
	void transform()
	{
		JavaRuntimeType type = new JavaRuntimeType(typeSystem, javaType("java.lang.Number", Number.class));
		IRTypeDeclaration replacement = mock(IRTypeDeclaration.class);
		IRTypeTransformer identity = mock(IRTypeTransformer.class);
		doReturn(type.getDeclaration()).when(identity).transform(any(IRTypeDeclaration.class));
		IRTypeTransformer replacing = mock(IRTypeTransformer.class);
		doReturn(replacement).when(replacing).transform(any(IRTypeDeclaration.class));

		assertAll(() -> assertSame(type, type.transform(identity)),
			() -> assertSame(replacement, assertInstanceOf(JavaRuntimeType.class, type.transform(replacing)).getDeclaration()));
	}
}
