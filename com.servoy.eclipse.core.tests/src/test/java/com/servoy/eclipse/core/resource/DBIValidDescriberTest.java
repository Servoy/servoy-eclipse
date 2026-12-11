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

/**
 * The content describers that tell Eclipse which .dbi file is a server .dbi and which a table .dbi, so each opens in its
 * own editor.
 */
class DBIValidDescriberTest
{
	private static InputStream content(String text)
	{
		return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
	}

	@Test
	void aServerDbiHasOneOfTheServerSettings() throws IOException
	{
		ServerDBIValidDescriber describer = new ServerDBIValidDescriber();

		assertEquals(IContentDescriber.VALID, describer.describe(content("{\n\"sortIgnorecase\": true\n}"), null));
		assertEquals(IContentDescriber.VALID, describer.describe(content("{\"queryProcedures\":false}"), null));
		assertEquals(IContentDescriber.VALID, describer.describe(content("{\"clientOnlyConnections\":true}"), null));
		assertEquals(IContentDescriber.VALID, describer.describe(content("{\"sortingNullprecedence\":\"ascNullsFirst\"}"), null));
		assertEquals(IContentDescriber.INVALID, describer.describe(content("{\"name\":\"orders\",\"columns\":[]}"), null));
		assertEquals(0, describer.getSupportedOptions().length);
	}

	@Test
	void aTableDbiHasANameTableTypeOrColumns() throws IOException
	{
		TableDBIValidDescriber describer = new TableDBIValidDescriber();

		assertEquals(IContentDescriber.VALID, describer.describe(content("{\n\"name\":\"orders\"\n}"), null));
		assertEquals(IContentDescriber.VALID, describer.describe(content("{\"tableType\":0}"), null));
		assertEquals(IContentDescriber.VALID, describer.describe(content("{\"columns\":[]}"), null));
		assertEquals(IContentDescriber.INVALID, describer.describe(content("{\"sortIgnorecase\":true}"), null));
		assertEquals(0, describer.getSupportedOptions().length);
	}

	@Test
	void onlyTheFirstThousandLinesAreRead() throws IOException
	{
		StringBuilder text = new StringBuilder();
		for (int i = 0; i < 1000; i++)
		{
			text.append("{}\n");
		}
		text.append("\"name\"\n");

		assertEquals(IContentDescriber.INVALID, new TableDBIValidDescriber().describe(content(text.toString()), null));
		assertEquals(IContentDescriber.INVALID, new ServerDBIValidDescriber().describe(content(text.toString().replace("name", "sortIgnorecase")), null));
	}

	@Test
	void unreadableContentIsIndeterminate() throws IOException
	{
		InputStream broken = new InputStream()
		{
			@Override
			public int read() throws IOException
			{
				throw new IOException("disk gone");
			}
		};

		assertEquals(IContentDescriber.INDETERMINATE, new TableDBIValidDescriber().describe(broken, null));
		assertEquals(IContentDescriber.INDETERMINATE, new ServerDBIValidDescriber().describe(broken, null));
	}
}
