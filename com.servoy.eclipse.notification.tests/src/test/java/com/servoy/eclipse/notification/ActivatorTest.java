/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2027 Servoy BV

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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import org.eclipse.jface.preference.IPreferenceStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.notification.rss.RSSNotificationJob;
import com.servoy.eclipse.ui.preferences.DesignerPreferences;

/**
 * {@link Activator#startNotificationJob()} / {@link Activator#stopNotificationJob()} with the real jobs (they are scheduled 20 and 40 seconds
 * ahead, the tests cancel them before that) and the designer preference mocked.
 */
public class ActivatorTest
{
	private MockedStatic<Activator> activatorStatic;
	private final Activator activator = new Activator();
	private RSSNotificationJob servoyJob, forumJob;

	@BeforeEach
	void mockSharedInstance()
	{
		Activator shared = mock(Activator.class);
		doReturn(mock(IPreferenceStore.class)).when(shared).getPreferenceStore();
		activatorStatic = Mockito.mockStatic(Activator.class, Mockito.CALLS_REAL_METHODS);
		activatorStatic.when(Activator::getDefault).thenReturn(shared);
	}

	@AfterEach
	void cancelJobs()
	{
		if (servoyJob != null) servoyJob.cancel();
		if (forumJob != null) forumJob.cancel();
		activator.stopNotificationJob();
		activatorStatic.close();
	}

	private void start(boolean showForum)
	{
		try (MockedConstruction<DesignerPreferences> prefs = Mockito.mockConstruction(DesignerPreferences.class,
			(mock, context) -> doReturn(showForum).when(mock).showForumNotifications()))
		{
			activator.startNotificationJob();
		}
		servoyJob = activator.servoyNotificationJob;
		forumJob = activator.forumNotificationJob;
	}

	@Test
	void startsServoyAndForumJobWhenForumNotificationsAreOn()
	{
		start(true);

		assertNotNull(servoyJob);
		assertNotNull(forumJob);
	}

	@Test
	void startsOnlyServoyJobWhenForumNotificationsAreOff()
	{
		start(false);

		assertNotNull(servoyJob);
		assertNull(forumJob);
	}

	@Test
	void secondStartKeepsTheRunningJobs()
	{
		start(true);
		RSSNotificationJob firstServoy = servoyJob;
		RSSNotificationJob firstForum = forumJob;

		start(true);

		assertSame(firstServoy, activator.servoyNotificationJob);
		assertSame(firstForum, activator.forumNotificationJob);
	}

	@Test
	void stopStopsAndForgetsBothJobs()
	{
		start(true);

		activator.stopNotificationJob();

		assertFalse(servoyJob.shouldSchedule());
		assertFalse(forumJob.shouldSchedule());
		assertNull(activator.servoyNotificationJob);
		assertNull(activator.forumNotificationJob);
	}
}
