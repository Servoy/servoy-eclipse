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

package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.File;
import java.util.LinkedHashSet;

import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.jobs.Job;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.util.ModelUtils;
import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.CopySourceFolderAction;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob;
import com.servoy.eclipse.ngclient.ui.tests.utils.FakePackageCheckerEnvironment;
import com.servoy.eclipse.ngclient.ui.tests.utils.GeneratedProject;

/**
 * SVY-21834 - the real (not construction mocked) PackageCheckerJob that
 * checkPackages schedules: a job of the solution folder in the copy/build job
 * family, that waits for its start delay and can be cancelled before it runs.
 */
class WebPackagesListenerScheduledJobTest {
	@TempDir
	File tmp;

	@Test
	@Timeout(60)
	void theScheduledPackageCheckIsARealJobOfTheBuildFamilyThatWaitsForItsStartDelay() throws Exception {
		Activator activator = mock(Activator.class);
		when(activator.getSolutionProjectFolder()).thenReturn(new File(tmp, "sol"));
		IServoyModel model = mock(IServoyModel.class);
		when(model.getActiveProject()).thenReturn(mock(ServoyProject.class));
		boolean cancelled;
		boolean buildRunning;
		String name;
		try (MockedStatic<Activator> activatorStatic = mockStatic(Activator.class, CALLS_REAL_METHODS);
				MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class);
				MockedStatic<ModelUtils> modelUtils = mockStatic(ModelUtils.class)) {
			activatorStatic.when(Activator::getInstance).thenReturn(activator);
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
			modelUtils.when(ModelUtils::isTestRunning).thenReturn(Boolean.TRUE);

			WebPackagesListener.checkPackages(false);

			Job[] jobs = Job.getJobManager().find(CopySourceFolderAction.JOB_FAMILY);
			assertEquals(1, jobs.length);
			name = jobs[0].getName();
			buildRunning = WebPackagesListener.isBuildRunning();
			cancelled = jobs[0].cancel();
			jobs[0].join();
		} finally {
			resetScheduledCounter();
		}

		assertEquals("Checking/Installing Titanium NG Components and Services", name);
		assertTrue(cancelled, "a job that waits for its start delay is cancelled");
		assertTrue(buildRunning, "a scheduled check counts as a running build");
	}

	/**
	 * the cancelled job never ran its end, so the static counter of the listener is
	 * still 1: run a job to bring it back to 0
	 */
	private void resetScheduledCounter() throws Exception {
		FakePackageCheckerEnvironment env = new FakePackageCheckerEnvironment();
		File folder = new File(tmp, "reset");
		GeneratedProject.create(folder, true, "{\"dependencies\":{}}");
		PackageCheckerJob reset = new PackageCheckerJob("reset", folder, null, null, env);
		reset.schedule();
		reset.join();
		reset.runInstallBlock(new NullProgressMonitor(), env.console(), new LinkedHashSet<>(), false, null);
	}
}
