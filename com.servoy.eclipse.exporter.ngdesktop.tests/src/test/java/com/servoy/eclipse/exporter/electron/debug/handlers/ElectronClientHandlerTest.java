package com.servoy.eclipse.exporter.electron.debug.handlers;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.jobs.IJobChangeEvent;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.core.runtime.jobs.JobChangeAdapter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ElectronClientHandlerTest
{
	private final List<Job> scheduledJobs = new CopyOnWriteArrayList<>();
	private final JobChangeAdapter listener = new JobChangeAdapter()
	{
		@Override
		public void scheduled(IJobChangeEvent event)
		{
			scheduledJobs.add(event.getJob());
		}
	};

	@BeforeEach
	void setUp()
	{
		Job.getJobManager().addJobChangeListener(listener);
	}

	@AfterEach
	void tearDown()
	{
		Job.getJobManager().removeJobChangeListener(listener);
	}

	@Test
	void executeSchedulesTheUserLaunchJobAndReturnsNull() throws Exception
	{
		Object result = new ElectronClientHandler().execute(new ExecutionEvent());

		List<Job> launchJobs = scheduledJobs.stream().filter(job -> "Electron client launch".equals(job.getName())).toList();
		assertAll(
			() -> assertNull(result),
			() -> assertEquals(1, launchJobs.size(), "exactly one launch job is scheduled"),
			() -> assertTrue(launchJobs.get(0).isUser(), "the launch job is a user job"));
	}
}
