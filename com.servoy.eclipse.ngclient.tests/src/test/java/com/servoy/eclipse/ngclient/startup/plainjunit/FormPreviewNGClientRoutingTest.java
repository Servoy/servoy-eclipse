package com.servoy.eclipse.ngclient.startup.plainjunit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.sablo.eventthread.IEventDispatcher;

import com.servoy.eclipse.ngclient.startup.FormPreviewNGClient;

class FormPreviewNGClientRoutingTest
{
	@Test
	void runRoutingPostsToDispatcherWhenOffEventThread()
	{
		IEventDispatcher dispatcher = mock(IEventDispatcher.class);
		when(dispatcher.isEventDispatchThread()).thenReturn(false);
		AtomicBoolean ran = new AtomicBoolean();
		Runnable action = () -> ran.set(true);

		FormPreviewNGClient.runRouting(dispatcher, action);

		verify(dispatcher).addEvent(action);
		assertFalse(ran.get(), "the action must be posted, not run on the calling thread");
	}

	@Test
	void runRoutingRunsDirectlyOnEventThread()
	{
		IEventDispatcher dispatcher = mock(IEventDispatcher.class);
		when(dispatcher.isEventDispatchThread()).thenReturn(true);
		AtomicBoolean ran = new AtomicBoolean();

		FormPreviewNGClient.runRouting(dispatcher, () -> ran.set(true));

		assertTrue(ran.get());
		verify(dispatcher, never()).addEvent(any(Runnable.class));
	}

	@Test
	void runRoutingRunsDirectlyWithoutDispatcher()
	{
		AtomicBoolean ran = new AtomicBoolean();

		FormPreviewNGClient.runRouting(null, () -> ran.set(true));

		assertTrue(ran.get());
	}

	@Test
	void shutdownRoutingRunsDirectlyWithoutDispatcher()
	{
		AtomicInteger runs = new AtomicInteger();

		FormPreviewNGClient.shutdownRouting(null, runs::incrementAndGet, () -> true);

		assertEquals(1, runs.get());
	}

	@Test
	void shutdownRoutingRunsDirectlyOnEventThread()
	{
		IEventDispatcher dispatcher = mock(IEventDispatcher.class);
		when(dispatcher.isEventDispatchThread()).thenReturn(true);
		AtomicInteger runs = new AtomicInteger();

		FormPreviewNGClient.shutdownRouting(dispatcher, runs::incrementAndGet, () -> true);

		assertEquals(1, runs.get());
		verify(dispatcher, never()).addEvent(any(Runnable.class));
	}

	@Test
	void shutdownRoutingPostsToDispatcherAndWaitsForCompletion()
	{
		IEventDispatcher dispatcher = mock(IEventDispatcher.class);
		when(dispatcher.isEventDispatchThread()).thenReturn(false);
		doAnswer(inv -> {
			Thread t = new Thread((Runnable)inv.getArgument(0));
			t.start();
			return null;
		}).when(dispatcher).addEvent(any(Runnable.class));
		AtomicBoolean ran = new AtomicBoolean();

		FormPreviewNGClient.shutdownRouting(dispatcher, () -> ran.set(true), () -> true);

		assertTrue(ran.get(), "shutdownRouting must wait until the posted shutdown completed");
	}

	@Test
	void shutdownRoutingProceedsWhenInterrupted()
	{
		IEventDispatcher dispatcher = mock(IEventDispatcher.class);
		when(dispatcher.isEventDispatchThread()).thenReturn(false);
		AtomicBoolean ran = new AtomicBoolean();
		Thread.currentThread().interrupt();
		try
		{
			FormPreviewNGClient.shutdownRouting(dispatcher, () -> ran.set(true), () -> false);

			assertTrue(Thread.currentThread().isInterrupted(), "the interrupt flag must be restored");
			assertFalse(ran.get(), "the dispatcher never ran the posted action");
		}
		finally
		{
			Thread.interrupted();
		}
	}

	@Test
	void shutdownExistingWithoutInstanceClearsInstance()
	{
		FormPreviewNGClient.shutdownExisting();

		assertNull(FormPreviewNGClient.getInstance());
	}

	@Test
	void setPendingTargetFormNameDoesNotChangeInstance()
	{
		FormPreviewNGClient before = FormPreviewNGClient.getInstance();

		FormPreviewNGClient.setPendingTargetFormName("someForm");

		assertSame(before, FormPreviewNGClient.getInstance());
	}
}
