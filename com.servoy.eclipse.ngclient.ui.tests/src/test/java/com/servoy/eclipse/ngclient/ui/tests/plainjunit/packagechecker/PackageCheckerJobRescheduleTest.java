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

package com.servoy.eclipse.ngclient.ui.tests.plainjunit.packagechecker;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.sablo.specification.SpecProviderState;

import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob;
import com.servoy.eclipse.ngclient.ui.tests.utils.FakePackageCheckerEnvironment;
import com.servoy.eclipse.ngclient.ui.tests.utils.GeneratedProject;

/**
 * SVY-21834 - the scheduled counter semantics of PackageCheckerJob
 * .finishAndReschedule: more than one request that came in while running
 * triggers one more check, a single run does not.
 */
class PackageCheckerJobRescheduleTest {
	@TempDir
	File tmp;

	/** parks the job, after it counted itself as running, until released */
	private static final class ParkingEnvironment extends FakePackageCheckerEnvironment {
		private final CountDownLatch arrived;
		private final CountDownLatch release;

		ParkingEnvironment(CountDownLatch arrived, CountDownLatch release) {
			this.arrived = arrived;
			this.release = release;
		}

		@Override
		public SpecProviderState serviceSpecProviderState() {
			arrived.countDown();
			try {
				assertTrue(release.await(30, TimeUnit.SECONDS), "not released");
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			return super.serviceSpecProviderState();
		}
	}

	private PackageCheckerJob job(String name, FakePackageCheckerEnvironment env) throws IOException {
		File folder = new File(tmp, name);
		GeneratedProject.create(folder, true, "{\"dependencies\":{}}");
		return new PackageCheckerJob(name, folder, null, null, env);
	}

	@Test
	@Timeout(60)
	void aSingleRunClosesTheConsoleAndDoesNotCheckAgain() throws Exception {
		assertFalse(Activator.isNodeExtractionAndTitaniumBuildDisabled(), "the job body is switched off");
		FakePackageCheckerEnvironment env = new FakePackageCheckerEnvironment();
		PackageCheckerJob job = job("single", env);

		job.schedule();
		job.join();

		assertAll(() -> assertTrue(env.consoleClosed), () -> assertTrue(env.checkPackagesRequests.isEmpty()),
				() -> assertFalse(WebPackagesListener.isBuildRunning()));
	}

	@Test
	@Timeout(60)
	void moreRequestsWhileRunningTriggerExactlyOneMoreCheck() throws Exception {
		assertFalse(Activator.isNodeExtractionAndTitaniumBuildDisabled(), "the job body is switched off");
		CountDownLatch arrived = new CountDownLatch(3);
		CountDownLatch release = new CountDownLatch(1);
		List<ParkingEnvironment> envs = List.of(new ParkingEnvironment(arrived, release),
				new ParkingEnvironment(arrived, release), new ParkingEnvironment(arrived, release));
		List<PackageCheckerJob> jobs = List.of(job("a", envs.get(0)), job("b", envs.get(1)), job("c", envs.get(2)));
		jobs.forEach(PackageCheckerJob::schedule);
		assertTrue(arrived.await(30, TimeUnit.SECONDS), "all three jobs run at the same time");
		assertTrue(WebPackagesListener.isBuildRunning(), "three requests are counted");

		release.countDown();
		for (PackageCheckerJob job : jobs)
			job.join();

		List<Boolean> requests = envs.stream().flatMap(e -> e.checkPackagesRequests.stream()).toList();
		assertAll(() -> assertEquals(List.of(Boolean.FALSE), requests, "one more (non clean) check"),
				() -> assertTrue(envs.stream().allMatch(e -> e.consoleClosed)),
				() -> assertFalse(WebPackagesListener.isBuildRunning(), "the counter starts over"));
	}
}
