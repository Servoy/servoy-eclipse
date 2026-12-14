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
package com.servoy.eclipse.core.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.eclipse.core.runtime.content.IContentDescriber;
import org.junit.jupiter.api.Test;

import com.servoy.j2db.persistence.IRepository;

/**
 * The content describers that tell Eclipse which solution file is a form, a relation, a value list, a table node or a menu, by the typeid
 * line of the persist in the file.
 */
class PersistDescriberTest
{
	private static InputStream file(String text)
	{
		return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
	}

	private static String persistOfType(int typeId)
	{
		return "name:\"orders\",\ntypeid:" + typeId + ",\nuuid:\"6C2B1D9E-8A1F-4E0C-9B57-3D2A1E4F5A6B\"";
	}

	@Test
	void eachDescriberAcceptsTheTypesOfItsFiles()
	{
		assertEquals(IContentDescriber.VALID, new FormDescriber().describe(file(persistOfType(IRepository.FORMS)), null));
		assertEquals(IContentDescriber.VALID, new FormDescriber().describe(file(persistOfType(IRepository.TABPANELS)), null));
		assertEquals(IContentDescriber.VALID, new RelationDescriber().describe(file(persistOfType(IRepository.RELATIONS)), null));
		assertEquals(IContentDescriber.VALID, new ValuelistDescriber().describe(file(persistOfType(IRepository.VALUELISTS)), null));
		assertEquals(IContentDescriber.VALID, new TableDescriber().describe(file(persistOfType(IRepository.TABLENODES)), null));
		assertEquals(IContentDescriber.VALID, new TableDescriber().describe(file(persistOfType(IRepository.AGGREGATEVARIABLES)), null));
		assertEquals(IContentDescriber.VALID, new MenuDescriber().describe(file(persistOfType(IRepository.MENUS)), null));
	}

	@Test
	void aDescriberRefusesTheTypesOfOtherFiles()
	{
		assertEquals(IContentDescriber.INVALID, new FormDescriber().describe(file(persistOfType(IRepository.RELATIONS)), null));
		assertEquals(IContentDescriber.INVALID, new RelationDescriber().describe(file(persistOfType(IRepository.FORMS)), null));
		assertEquals(IContentDescriber.INVALID, new ValuelistDescriber().describe(file(persistOfType(IRepository.MENUS)), null));
		assertEquals(IContentDescriber.INVALID, new TableDescriber().describe(file(persistOfType(IRepository.VALUELISTS)), null));
		assertEquals(IContentDescriber.INVALID, new MenuDescriber().describe(file(persistOfType(IRepository.TABLENODES)), null));
	}

	@Test
	void theTypeIsTheLastLineWithoutTheCommaToo()
	{
		assertEquals(IContentDescriber.VALID, new RelationDescriber().describe(file("name:\"a_to_b\",\ntypeid:" + IRepository.RELATIONS), null));
	}

	@Test
	void aFileWithoutATypeIsInvalidAndOnlyTheFirstThousandLinesAreRead()
	{
		assertEquals(IContentDescriber.INVALID, new FormDescriber().describe(file("name:\"orders\""), null));
		assertEquals(IContentDescriber.INVALID, new FormDescriber().describe(file("x\n".repeat(1000) + "typeid:" + IRepository.FORMS), null));
	}

	@Test
	void aTypeThatIsNoNumberOrContentsThatCannotBeReadAreIndeterminate()
	{
		InputStream broken = new InputStream()
		{
			@Override
			public int read() throws IOException
			{
				throw new IOException("disk gone");
			}
		};

		assertEquals(IContentDescriber.INDETERMINATE, new FormDescriber().describe(file("typeid:form,"), null));
		assertEquals(IContentDescriber.INDETERMINATE, new FormDescriber().describe(broken, null));
		assertEquals(0, new FormDescriber().getSupportedOptions().length);
	}
}
