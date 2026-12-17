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
package com.servoy.eclipse.debug.scriptingconsole;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.ITextViewer;
import org.eclipse.jface.text.Region;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ContentAssistProcessorTest
{
	private final ContentAssistProcessor processor = new ContentAssistProcessor(mock(IActiveClientProvider.class));

	private static ITextViewer viewer(String text)
	{
		ITextViewer viewer = mock(ITextViewer.class);
		doReturn(new Document(text)).when(viewer).getDocument();
		return viewer;
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "application.getV|16|getV", "'  forms'|7|forms", "a.b|2|''", "x|0|''", "abc|9|''" })
	@DisplayName("the prefix is the identifier before the offset")
	void prefix(String text, int offset, String expected)
	{
		assertEquals(expected, processor.extractPrefix(viewer(text), offset));
	}

	@Test
	@DisplayName("a document that fails gives an empty prefix")
	void prefixOnFailingDocument() throws Exception
	{
		IDocument document = mock(IDocument.class);
		doReturn(Integer.valueOf(10)).when(document).getLength();
		doThrow(new BadLocationException()).when(document).getChar(4);
		ITextViewer viewer = mock(ITextViewer.class);
		doReturn(document).when(viewer).getDocument();
		assertEquals("", processor.extractPrefix(viewer, 5));
	}

	@Test
	@DisplayName("templates are offered only when the word being typed has no . : @ or $ in it")
	void validLocation()
	{
		assertAll(() -> assertTrue(processor.isValidLocation(viewer("var x = for"), new Region(8, 3))),
			() -> assertFalse(processor.isValidLocation(viewer("var x = a.for"), new Region(10, 3))),
			() -> assertFalse(processor.isValidLocation(viewer("$for"), new Region(1, 3))),
			() -> assertFalse(processor.isValidLocation(viewer("x"), new Region(5, 3)), "a bad location is not valid"));
	}
}
