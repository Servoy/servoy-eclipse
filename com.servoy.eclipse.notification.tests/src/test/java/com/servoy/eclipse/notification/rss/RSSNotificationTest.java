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

package com.servoy.eclipse.notification.rss;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Date;

import org.junit.jupiter.api.Test;

import com.rometools.rome.feed.synd.SyndContentImpl;
import com.rometools.rome.feed.synd.SyndEntry;
import com.rometools.rome.feed.synd.SyndEntryImpl;

public class RSSNotificationTest
{
	@Test
	void delegatesToTheFeedEntry()
	{
		SyndEntry entry = new SyndEntryImpl();
		entry.setTitle("a title");
		entry.setLink("http://example.com/x");
		Date date = new Date(1234567L);
		entry.setPublishedDate(date);
		SyndContentImpl description = new SyndContentImpl();
		description.setValue("a description");
		entry.setDescription(description);

		RSSNotification notification = new RSSNotification(entry);

		assertEquals("a title", notification.getTitle());
		assertEquals("a description", notification.getDescription());
		assertEquals("http://example.com/x", notification.getLink());
		assertEquals(date, notification.getDate());
	}

	@Test
	void descriptionIsNullWhenEntryHasNone()
	{
		assertNull(new RSSNotification(new SyndEntryImpl()).getDescription());
	}

	@Test
	void rssNotificationIsNeverACommand()
	{
		assertFalse(new RSSNotification(new SyndEntryImpl()).isCommand());
	}
}
