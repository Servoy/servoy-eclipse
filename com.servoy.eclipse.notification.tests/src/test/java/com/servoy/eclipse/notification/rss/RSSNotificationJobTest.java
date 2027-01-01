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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Date;

import org.eclipse.jface.preference.IPersistentPreferenceStore;
import org.eclipse.jface.preference.IPreferenceStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.rometools.rome.feed.synd.SyndEntry;
import com.rometools.rome.feed.synd.SyndEntryImpl;
import com.rometools.rome.feed.synd.SyndFeed;
import com.rometools.rome.feed.synd.SyndFeedImpl;
import com.rometools.rome.io.FeedException;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.eclipse.notification.Activator;
import com.servoy.eclipse.notification.INotification;

public class RSSNotificationJobTest
{
	private static final String TIMESTAMP_KEY = "ts";

	private MockedStatic<Activator> activatorStatic;
	private MockedStatic<ServoyLog> logStatic;
	private Activator activator;
	private IPersistentPreferenceStore store;

	@BeforeEach
	void setUp()
	{
		store = mock(IPersistentPreferenceStore.class);
		activator = mock(Activator.class);
		doReturn(store).when(activator).getPreferenceStore();
		activatorStatic = Mockito.mockStatic(Activator.class);
		activatorStatic.when(Activator::getDefault).thenReturn(activator);
		logStatic = Mockito.mockStatic(ServoyLog.class);
	}

	@AfterEach
	void tearDown()
	{
		activatorStatic.close();
		logStatic.close();
	}

	private static SyndEntry entry(String title, Long time)
	{
		SyndEntry entry = new SyndEntryImpl();
		entry.setTitle(title);
		if (time != null) entry.setPublishedDate(new Date(time));
		return entry;
	}

	private static SyndFeed feed(Date published, SyndEntry... entries)
	{
		SyndFeed feed = new SyndFeedImpl();
		feed.setPublishedDate(published);
		for (SyndEntry e : entries)
			feed.getEntries().add(e);
		return feed;
	}

	private interface FeedSource
	{
		SyndFeed load() throws IOException, FeedException;
	}

	private RSSNotificationJob job(long lastTimestamp, FeedSource source)
	{
		when(store.getLong(TIMESTAMP_KEY)).thenReturn(lastTimestamp);
		return new RSSNotificationJob("title", "http://localhost/none", false, 3_600_000L, TIMESTAMP_KEY)
		{
			@Override
			SyndFeed loadFeed() throws IOException, FeedException
			{
				return source.load();
			}
		};
	}

	private static String titles(ArrayList<INotification> list)
	{
		StringBuilder sb = new StringBuilder();
		for (INotification n : list)
			sb.append(n.getTitle()).append(';');
		return sb.toString();
	}

	@Test
	void firstRunReturnsAllEntriesAndStoresNewestTimestamp()
	{
		RSSNotificationJob job = job(0, () -> feed(null, entry("new", 300L), entry("mid", 200L), entry("old", 100L)));

		assertEquals("new;mid;old;", titles(job.getRSSNotifications()));
		verify(store).setValue(TIMESTAMP_KEY, 300L);
	}

	@Test
	void timestampIsSavedWhenStoreIsPersistent() throws Exception
	{
		job(0, () -> feed(null, entry("new", 300L))).getRSSNotifications();

		verify(store).save();
	}

	@Test
	void nonPersistentStoreIsNotSaved()
	{
		IPreferenceStore plain = mock(IPreferenceStore.class);
		doReturn(plain).when(activator).getPreferenceStore();
		when(plain.getLong(TIMESTAMP_KEY)).thenReturn(0L);
		RSSNotificationJob job = new RSSNotificationJob("t", "u", false, 1L, TIMESTAMP_KEY)
		{
			@Override
			SyndFeed loadFeed()
			{
				return feed(null, entry("e", 5L));
			}
		};

		assertEquals(1, job.getRSSNotifications().size());

		verify(plain).setValue(TIMESTAMP_KEY, 5L);
	}

	@Test
	void onlyEntriesNewerThanTheLastSeenOneAreReturned()
	{
		RSSNotificationJob job = job(200L, () -> feed(null, entry("new", 300L), entry("same", 200L), entry("old", 100L)));

		assertEquals("new;", titles(job.getRSSNotifications()));
		verify(store).setValue(TIMESTAMP_KEY, 300L);
	}

	@Test
	void nothingNewReturnsNothingAndStoresNothing()
	{
		RSSNotificationJob job = job(500L, () -> feed(null, entry("a", 300L), entry("b", 100L)));

		assertTrue(job.getRSSNotifications().isEmpty());
		verify(store, never()).setValue(anyString(), anyLong());
	}

	@Test
	void entryWithoutDateFallsBackToFeedDate()
	{
		RSSNotificationJob job = job(0, () -> feed(new Date(700L), entry("nodate", null)));

		assertEquals("nodate;", titles(job.getRSSNotifications()));
		verify(store).setValue(TIMESTAMP_KEY, 700L);
	}

	@Test
	void entryWithoutAnyDateIsReturnedButNothingIsStored()
	{
		RSSNotificationJob job = job(0, () -> feed(null, entry("nodate", null)));

		assertEquals("nodate;", titles(job.getRSSNotifications()));
		verify(store, never()).setValue(anyString(), anyLong());
	}

	@Test
	void timestampOfEntryIsItsPublishedDate()
	{
		RSSNotificationJob job = job(0, () -> null);

		assertEquals(42L, job.getNotificationTimestamp(feed(new Date(9L)), new RSSNotification(entry("x", 42L))));
		assertEquals(9L, job.getNotificationTimestamp(feed(new Date(9L)), new RSSNotification(entry("x", null))));
		assertEquals(0L, job.getNotificationTimestamp(feed(null), new RSSNotification(entry("x", null))));
	}

	@Test
	void saveFailureIsLogged() throws Exception
	{
		Exception failure = new IOException("disk full");
		doThrow(failure).when(store).save();

		assertEquals(1, job(0, () -> feed(null, entry("e", 1L))).getRSSNotifications().size());

		logStatic.verify(() -> ServoyLog.logError(anyString(), eq(failure)));
	}

	@Test
	void unknownHostIsLoggedAsInfo()
	{
		assertTrue(job(0, () -> {
			throw new UnknownHostException("offline");
		}).getRSSNotifications().isEmpty());

		logStatic.verify(() -> ServoyLog.logInfo(anyString()));
	}

	@Test
	void missingFeedIsLoggedAsInfo()
	{
		assertTrue(job(0, () -> {
			throw new FileNotFoundException("gone");
		}).getRSSNotifications().isEmpty());

		logStatic.verify(() -> ServoyLog.logInfo(anyString()));
	}

	@Test
	void ioErrorIsLoggedAsInfo()
	{
		assertTrue(job(0, () -> {
			throw new IOException("reset");
		}).getRSSNotifications().isEmpty());

		logStatic.verify(() -> ServoyLog.logInfo(anyString()));
	}

	@Test
	void parseErrorIsLoggedAsError()
	{
		assertTrue(job(0, () -> {
			throw new FeedException("bad xml");
		}).getRSSNotifications().isEmpty());

		logStatic.verify(() -> ServoyLog.logError(anyString(), any(Throwable.class)));
	}

	@Test
	void stopPreventsRescheduling()
	{
		RSSNotificationJob job = job(0, () -> feed(null));

		assertTrue(job.shouldSchedule());
		job.stop();
		assertFalse(job.shouldSchedule());
	}
}
