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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;

import org.eclipse.dltk.internal.javascript.ti.TypeSystemImpl;
import org.eclipse.dltk.javascript.typeinfo.IRRecordType;
import org.eclipse.dltk.javascript.typeinfo.IRSimpleType;
import org.eclipse.dltk.javascript.typeinfo.IRType;
import org.eclipse.dltk.javascript.typeinfo.IRTypeDeclaration;
import org.eclipse.dltk.javascript.typeinfo.TypeUtil;
import org.eclipse.dltk.javascript.typeinfo.model.Method;
import org.eclipse.dltk.javascript.typeinfo.model.Type;
import org.eclipse.dltk.javascript.typeinfo.model.TypeInfoModelFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.debug.tests.utils.DltkTypeInfoFixture;

@SuppressWarnings("restriction")
class ServoyDynamicMetaTypeTest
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

	@Test
	@DisplayName("a declaration becomes a dynamic runtime type over that declaration")
	void fromDeclaration()
	{
		IRTypeDeclaration declaration = mock(IRTypeDeclaration.class);
		IRType result = ServoyDynamicMetaType.META_TYPE.toRType(declaration);
		assertAll(() -> assertEquals(ServoyDynamicRuntimeType.class, result.getClass()),
			() -> assertSame(declaration, ((ServoyDynamicRuntimeType)result).getDeclaration()),
			() -> assertEquals("ServoyDynamicType", ServoyDynamicMetaType.META_TYPE.getId()));
	}

	@Test
	@DisplayName("a foundset with getSelectedRecord is iterable over the type of the selected record")
	void foundsetIsIterableOverItsRecord()
	{
		Type record = type("JSRecord<db:/a/b>");
		Type foundset = type("JSFoundSet<db:/a/b>");
		Method getSelectedRecord = TypeInfoModelFactory.eINSTANCE.createMethod();
		getSelectedRecord.setName("getSelectedRecord");
		getSelectedRecord.setType(TypeUtil.ref(record));
		foundset.getMembers().add(getSelectedRecord);

		IRType result = ServoyDynamicMetaType.META_TYPE.toRType(new TypeSystemImpl(), foundset);

		ServoyDynamicIterableRuntimeType iterable = assertInstanceOf(ServoyDynamicIterableRuntimeType.class, result);
		assertAll(() -> assertEquals("JSFoundSet<db:/a/b>", iterable.getName()),
			() -> assertEquals("JSRecord<db:/a/b>", iterable.getIterableType().getName()));
	}

	@Test
	@DisplayName("a foundset whose getSelectedRecord has no type is a plain dynamic type")
	void foundsetWithoutRecordType()
	{
		Type foundset = type("JSFoundSet<db:/a/b>");
		Method getSelectedRecord = TypeInfoModelFactory.eINSTANCE.createMethod();
		getSelectedRecord.setName("getSelectedRecord");
		foundset.getMembers().add(getSelectedRecord);

		assertEquals(ServoyDynamicRuntimeType.class, ServoyDynamicMetaType.META_TYPE.toRType(new TypeSystemImpl(), foundset).getClass());
	}

	@Test
	@DisplayName("a typed dataset is iterable over a record type with the properties of its config")
	void datasetIsIterableOverItsRecordType()
	{
		IRType result = ServoyDynamicMetaType.META_TYPE.toRType(new TypeSystemImpl(), type("JSDataSet<{id:Number,name:String}>"));

		ServoyDynamicIterableRuntimeType iterable = assertInstanceOf(ServoyDynamicIterableRuntimeType.class, result);
		IRSimpleType item = assertInstanceOf(IRSimpleType.class, iterable.getIterableType());
		assertAll(() -> assertEquals("{id:Number,name:String}", item.getName()),
			() -> assertEquals("Number", item.getDeclaration().getSource().findDirectMember("id").getType().getName()),
			() -> assertEquals("String", item.getDeclaration().getSource().findDirectMember("name").getType().getName()));
	}

	@Test
	@DisplayName("any other type is a plain dynamic runtime type")
	void otherTypes()
	{
		IRType result = ServoyDynamicMetaType.META_TYPE.toRType(new TypeSystemImpl(), type("JSFoundSet"));
		assertAll(() -> assertEquals(ServoyDynamicRuntimeType.class, result.getClass()), () -> assertEquals("JSFoundSet", result.getName()),
			() -> assertFalse(result instanceof IRRecordType));
	}
}
