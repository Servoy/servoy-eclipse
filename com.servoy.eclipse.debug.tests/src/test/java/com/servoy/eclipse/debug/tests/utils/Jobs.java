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
package com.servoy.eclipse.debug.tests.utils;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.jobs.Job;

/**
 * Runs a job's work on the test's thread, without a job manager: the code under test hands its job to a scheduling seam that a
 * test overrides, and the test then runs the job with this.
 */
public final class Jobs
{
	private Jobs()
	{
	}

	/**
	 * Calls {@link Job}'s protected run(IProgressMonitor), which the job manager calls when the job runs. Reflection on the
	 * Eclipse {@code Job} class is the only way in: the jobs are anonymous classes of the code under test, scheduled only
	 * through Job.schedule(), and a test in another package than {@code org.eclipse.core.runtime.jobs} cannot call the
	 * protected method otherwise.
	 */
	public static IStatus run(Job job, IProgressMonitor monitor)
	{
		try
		{
			Method run = Job.class.getDeclaredMethod("run", IProgressMonitor.class);
			run.setAccessible(true);
			return (IStatus)run.invoke(job, monitor);
		}
		catch (InvocationTargetException e)
		{
			if (e.getCause() instanceof RuntimeException runtime) throw runtime;
			if (e.getCause() instanceof Error error) throw error;
			throw new IllegalStateException(e.getCause());
		}
		catch (ReflectiveOperationException e)
		{
			throw new IllegalStateException(e);
		}
	}
}
