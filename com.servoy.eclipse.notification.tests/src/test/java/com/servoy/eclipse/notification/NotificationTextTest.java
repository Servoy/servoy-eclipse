/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2017 Servoy BV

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

package com.servoy.eclipse.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

public class NotificationTextTest
{
	@Test
	void textIsKeptWhenHtmlIsNotEscaped()
	{
		assertEquals("<b>bold</b> text", NotificationText.formatDescription("<b>bold</b> text", false));
	}

	@Test
	void htmlTagsAreReplacedByASpace()
	{
		assertEquals("hello  world", NotificationText.formatDescription("<p>hello</p> world", true));
	}

	@Test
	void consecutiveTagsCollapseIntoOneSpace()
	{
		assertEquals("a b", NotificationText.formatDescription("a<br> <br/>b", true));
	}

	@Test
	void leadingAndTrailingTagsAreTrimmed()
	{
		assertEquals("text", NotificationText.formatDescription("<p>text</p>", true));
	}

	@Test
	void tagsSpanningLinesAreStripped()
	{
		assertEquals("x y", NotificationText.formatDescription("x<a\nhref='u'>y", true));
	}

	@Test
	void exactly50CharactersAreNotShortened()
	{
		String text = "a".repeat(50);
		assertEquals(text, NotificationText.formatDescription(text, true));
	}

	@Test
	void longerThan50CharactersIsCutTo47PlusEllipsis()
	{
		String text = "b".repeat(51);
		assertEquals("b".repeat(47) + "...", NotificationText.formatDescription(text, true));
	}

	@Test
	void longTextIsNotShortenedWhenHtmlIsNotEscaped()
	{
		String text = "c".repeat(80);
		assertEquals(text, NotificationText.formatDescription(text, false));
	}
}
