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

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.model.util.ModelUtils;

public class StartupTest
{
	private static Activator earlyStartup(boolean testRunning)
	{
		Activator activator = mock(Activator.class);
		try (MockedStatic<Activator> activatorStatic = Mockito.mockStatic(Activator.class);
			MockedStatic<ModelUtils> modelUtils = Mockito.mockStatic(ModelUtils.class))
		{
			activatorStatic.when(Activator::getDefault).thenReturn(activator);
			modelUtils.when(ModelUtils::isTestRunning).thenReturn(Boolean.valueOf(testRunning));
			new Startup().earlyStartup();
		}
		return activator;
	}

	@Test
	void startsTheNotificationJobsInANormalDeveloper()
	{
		verify(earlyStartup(false)).startNotificationJob();
	}

	@Test
	void startsNoNotificationJobsWhileTestsRun()
	{
		verify(earlyStartup(true), never()).startNotificationJob();
	}
}
