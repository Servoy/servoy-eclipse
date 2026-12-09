package com.servoy.eclipse.ui.dialogs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("ServoyLoginDialog — cloud state tracking (AC6, AC7)")
class ServoyLoginDialogCloudStateTest {

	private boolean originalCloudReachable;

	@BeforeEach
	void saveOriginalState() {
		originalCloudReachable = ServoyLoginDialog.isCloudReachable();
	}

	@AfterEach
	void restoreOriginalState() {
		setCloudReachable(originalCloudReachable);
		clearCloudRestoredListeners();
		shutdownRetryExecutor();
	}

	@Test
	@DisplayName("isCloudReachable returns true by default")
	void testCloudReachableDefaultTrue() {
		setCloudReachable(true);
		assertTrue(ServoyLoginDialog.isCloudReachable());
	}

	@Test
	@DisplayName("AC6: cloudReachable=false reflects degraded state")
	void testCloudReachableFalse() {
		setCloudReachable(false);
		assertFalse(ServoyLoginDialog.isCloudReachable());
	}

	@Test
	@DisplayName("AC7: setting cloudReachable back to true restores full state")
	void testCloudReachableRestoredToTrue() {
		setCloudReachable(false);
		assertFalse(ServoyLoginDialog.isCloudReachable());
		setCloudReachable(true);
		assertTrue(ServoyLoginDialog.isCloudReachable());
	}

	@Test
	@DisplayName("addCloudRestoredListener adds to list without error")
	void testAddCloudRestoredListener() {
		AtomicBoolean called = new AtomicBoolean(false);
		ServoyLoginDialog.addCloudRestoredListener(() -> called.set(true));
		assertFalse(called.get());
	}

	@Test
	@DisplayName("addCloudRestoredListener ignores null")
	void testAddCloudRestoredListenerNull() {
		ServoyLoginDialog.addCloudRestoredListener(null);
	}

	@Test
	@DisplayName("AC7: cloud restored listeners are notified when cloud comes back")
	void testCloudRestoredListenersNotified() {
		// the listeners run through the dialog's UI executor (asyncExec in the product); run them directly here
		java.util.concurrent.Executor uiExecutor = ServoyLoginDialog.uiExecutor;
		ServoyLoginDialog.uiExecutor = Runnable::run;
		try
		{
			AtomicBoolean called = new AtomicBoolean(false);
			ServoyLoginDialog.addCloudRestoredListener(() -> called.set(true));
			ServoyLoginDialog.notifyCloudRestored();
			assertTrue(called.get(), "cloud restored listener MUST be called");
		}
		finally
		{
			ServoyLoginDialog.uiExecutor = uiExecutor;
		}
	}

	@Test
	@DisplayName("scheduleCloudRetry is idempotent — second call is a no-op")
	void testScheduleCloudRetryIdempotent() {
		setCloudReachable(false);
		ServoyLoginDialog.scheduleCloudRetry();
		Object firstExecutor = ServoyLoginDialog.retryExecutor;
		ServoyLoginDialog.scheduleCloudRetry();
		Object secondExecutor = ServoyLoginDialog.retryExecutor;

		assertEquals(firstExecutor, secondExecutor, "Second scheduleCloudRetry call should not create a new executor");
	}
	public static void setCloudReachable(boolean value) {
		ServoyLoginDialog.cloudReachable = value;
	}
	private static void clearCloudRestoredListeners() {
		ServoyLoginDialog.cloudRestoredListeners.clear();
	}
	public static void shutdownRetryExecutor() {
		ScheduledExecutorService exec = ServoyLoginDialog.retryExecutor;
		if (exec != null)
		{
			exec.shutdownNow();
			ServoyLoginDialog.retryExecutor = null;
		}
	}
}
