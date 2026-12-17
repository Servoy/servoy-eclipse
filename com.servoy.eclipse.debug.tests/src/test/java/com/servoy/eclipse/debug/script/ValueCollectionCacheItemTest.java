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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import java.util.HashSet;
import java.util.Set;

import org.eclipse.core.resources.IFile;
import org.eclipse.dltk.javascript.typeinference.IValueCollection;
import org.eclipse.dltk.javascript.typeinference.IValueCollectionReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ValueCollectionCacheItemTest
{
	@Test
	@DisplayName("the collection is returned while no file changed, and null once one of them changed")
	void invalidatedByAChangedFile()
	{
		IFile a = mock(IFile.class);
		IFile b = mock(IFile.class);
		doReturn(Long.valueOf(10)).when(a).getModificationStamp();
		doReturn(Long.valueOf(20)).when(b).getModificationStamp();
		IValueCollection collection = mock(IValueCollection.class);
		IValueCollectionReference reference = mock(IValueCollectionReference.class);
		doReturn(collection).when(reference).getValueCollection();
		ValueCollectionCacheItem item = new ValueCollectionCacheItem(Set.of(a, b), reference);

		IValueCollection beforeChange = item.get();
		doReturn(Long.valueOf(21)).when(b).getModificationStamp();

		assertAll(() -> assertSame(collection, beforeChange), () -> assertNull(item.get()));
	}

	@Test
	@DisplayName("files is a read-only copy of the files the item was created with")
	void filesIsACopy()
	{
		IFile a = mock(IFile.class);
		Set<IFile> files = new HashSet<>(Set.of(a));
		ValueCollectionCacheItem item = new ValueCollectionCacheItem(files, mock(IValueCollectionReference.class));
		files.add(mock(IFile.class));

		assertAll(() -> assertEquals(Set.of(a), item.files()), () -> assertThrows(UnsupportedOperationException.class, () -> item.files().clear()));
	}
}
