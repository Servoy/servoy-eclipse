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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import org.eclipse.dltk.javascript.typeinfo.IRType;
import org.eclipse.dltk.javascript.typeinfo.IRTypeTransformer;
import org.eclipse.dltk.javascript.typeinfo.TypeCompatibility;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AnyTypeTest
{
	@Test
	@DisplayName("AnyType is an extensible Object that accepts every type and is never transformed")
	void anyType()
	{
		AnyType any = new AnyType();
		IRTypeTransformer transformer = mock(IRTypeTransformer.class);
		assertAll(() -> assertEquals("Object", any.getName()), () -> assertEquals("Object", any.toString()),
			() -> assertEquals(TypeCompatibility.TRUE, any.isAssignableFrom(mock(IRType.class))), () -> assertNull(any.activeTypeSystem()),
			() -> assertTrue(any.isExtensible()), () -> assertFalse(any.isJavaScriptObject()), () -> assertFalse(any.isSynthetic()),
			() -> assertSame(any, any.normalize()), () -> assertSame(any, any.transform(transformer)));
		verifyNoInteractions(transformer);
	}
}
