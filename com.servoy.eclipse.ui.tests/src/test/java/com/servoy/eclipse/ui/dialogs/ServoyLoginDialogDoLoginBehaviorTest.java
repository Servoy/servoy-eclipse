package com.servoy.eclipse.ui.dialogs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.equinox.security.storage.ISecurePreferences;
import org.eclipse.equinox.security.storage.StorageException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.ui.dialogs.ServoyLoginDialog.LoginTokenResponse;

@DisplayName("ServoyLoginDialog — doLogin response handling logic")
public class ServoyLoginDialogDoLoginBehaviorTest {

	private TestableServoyLoginDialog dialog;

	@BeforeEach
	void setUp() {
		dialog = new TestableServoyLoginDialog();
		setCloudReachable(true);
	}

	@AfterEach
	void cleanup() {
		setCloudReachable(true);
		shutdownRetryExecutor();
	}

	@Test
	@DisplayName("AC1: ERROR status during first login sets cloudReachable=false")
	void testErrorDuringFirstLoginSetsCloudUnreachable() {
		LoginTokenResponse response = new LoginTokenResponse(LoginTokenResponse.Status.ERROR, "server down");
		dialog.handleLoginTokenResponse(response, "user@test.com", "pass", true, token -> { }, new StubSecurePreferences());
		assertFalse(ServoyLoginDialog.isCloudReachable());
	}

	@Test
	@DisplayName("AC5: ERROR status during background refresh (not first login) sets cloudReachable=false")
	void testErrorDuringBackgroundRefreshSetsCloudUnreachable() {
		LoginTokenResponse response = new LoginTokenResponse(LoginTokenResponse.Status.ERROR, "server down");
		dialog.handleLoginTokenResponse(response, "user@test.com", "pass", false, token -> { }, new StubSecurePreferences());
		assertFalse(ServoyLoginDialog.isCloudReachable());
	}

	@Test
	@DisplayName("AC1/AC4: ERROR during first login passes null token to onLogin consumer")
	void testErrorDuringFirstLoginPassesNullToken() {
		AtomicReference<String> receivedToken = new AtomicReference<>("NOT_CALLED");
		LoginTokenResponse response = new LoginTokenResponse(LoginTokenResponse.Status.ERROR, "server down");
		dialog.handleLoginTokenResponse(response, "user@test.com", "pass", true, receivedToken::set, new StubSecurePreferences());
		assertNull(receivedToken.get());
	}

	@Test
	@DisplayName("AC5: ERROR during background refresh passes null token to onLogin consumer")
	void testErrorDuringBackgroundRefreshPassesNullToken() {
		AtomicReference<String> receivedToken = new AtomicReference<>("NOT_CALLED");
		LoginTokenResponse response = new LoginTokenResponse(LoginTokenResponse.Status.ERROR, "server down");
		dialog.handleLoginTokenResponse(response, "user@test.com", "pass", false, receivedToken::set, new StubSecurePreferences());
		assertNull(receivedToken.get());
	}

	@Test
	@DisplayName("OK status sets cloudReachable=true and passes token to consumer")
	void testOkStatusSetsCloudReachableAndPassesToken() {
		setCloudReachable(false);
		AtomicReference<String> receivedToken = new AtomicReference<>(null);
		LoginTokenResponse response = new LoginTokenResponse(LoginTokenResponse.Status.OK, "my-token");
		dialog.handleLoginTokenResponse(response, "user@test.com", "pass", false, receivedToken::set, new StubSecurePreferences());
		assertTrue(ServoyLoginDialog.isCloudReachable());
		assertEquals("my-token", receivedToken.get());
	}

	@Test
	@DisplayName("AC7: After ERROR then OK, cloudReachable is restored to true")
	void testCloudRestoredAfterErrorThenOk() {
		LoginTokenResponse errorResp = new LoginTokenResponse(LoginTokenResponse.Status.ERROR, "server down");
		dialog.handleLoginTokenResponse(errorResp, "user@test.com", "pass", false, token -> { }, new StubSecurePreferences());
		assertFalse(ServoyLoginDialog.isCloudReachable());

		AtomicReference<String> receivedToken = new AtomicReference<>(null);
		LoginTokenResponse okResp = new LoginTokenResponse(LoginTokenResponse.Status.OK, "restored-token");
		dialog.handleLoginTokenResponse(okResp, "user@test.com", "pass", false, receivedToken::set, new StubSecurePreferences());
		assertTrue(ServoyLoginDialog.isCloudReachable());
		assertEquals("restored-token", receivedToken.get());
	}

	@Test
	@DisplayName("AC3: ERROR during first login triggers showCloudUnavailableDialog")
	void testErrorDuringFirstLoginTriggersInfoDialog() {
		LoginTokenResponse response = new LoginTokenResponse(LoginTokenResponse.Status.ERROR, "server down");
		dialog.handleLoginTokenResponse(response, "user@test.com", "pass", true, token -> { }, new StubSecurePreferences());
		assertTrue(dialog.cloudUnavailableDialogShown.get());
	}

	@Test
	@DisplayName("AC5: ERROR during background refresh does NOT trigger info dialog")
	void testErrorDuringBackgroundRefreshNoDialog() {
		LoginTokenResponse response = new LoginTokenResponse(LoginTokenResponse.Status.ERROR, "server down");
		dialog.handleLoginTokenResponse(response, "user@test.com", "pass", false, token -> { }, new StubSecurePreferences());
		assertFalse(dialog.cloudUnavailableDialogShown.get());
	}

	@Test
	@DisplayName("AC4: ERROR during first login persists credentials to secure storage")
	void testErrorDuringFirstLoginPersistsCredentials() {
		StubSecurePreferences node = new StubSecurePreferences();
		LoginTokenResponse response = new LoginTokenResponse(LoginTokenResponse.Status.ERROR, "server down");
		dialog.handleLoginTokenResponse(response, "testuser@example.com", "secret123", true, token -> { }, node);
		assertEquals("testuser@example.com", node.storedUsername);
		assertEquals("secret123", node.storedPassword);
	}

	@Test
	@DisplayName("AC4: OK status persists credentials and token to secure storage")
	void testOkStatusPersistsCredentialsAndToken() {
		StubSecurePreferences node = new StubSecurePreferences();
		LoginTokenResponse response = new LoginTokenResponse(LoginTokenResponse.Status.OK, "the-token");
		dialog.handleLoginTokenResponse(response, "user@test.com", "pass123", false, token -> { }, node);
		assertEquals("user@test.com", node.storedUsername);
		assertEquals("pass123", node.storedPassword);
		assertEquals("the-token", node.storedToken);
	}

	@Test
	@DisplayName("AC1: ERROR during first login does NOT re-open login dialog (no infinite loop)")
	void testErrorDuringFirstLoginDoesNotReopenDialog() {
		LoginTokenResponse response = new LoginTokenResponse(LoginTokenResponse.Status.ERROR, "server down");
		dialog.handleLoginTokenResponse(response, "user@test.com", "pass", true, token -> { }, new StubSecurePreferences());
		assertFalse(dialog.doLoginRecalled.get(), "doLogin must NOT be re-called on ERROR status (old infinite loop bug)");
	}
	@Test
	@DisplayName("AC8: LOGIN_ERROR does NOT change cloudReachable (stays true)")
	void testLoginErrorDoesNotChangeCloudReachable() {
		runUiDirectly(() -> {
			LoginTokenResponse response = new LoginTokenResponse(LoginTokenResponse.Status.LOGIN_ERROR, "401 Unauthorized");
			dialog.handleLoginTokenResponse(response, "user@test.com", "pass", false, token -> { }, new StubSecurePreferences());
		});
		assertTrue(ServoyLoginDialog.isCloudReachable());
	}

	@Test
	@DisplayName("AC8: LOGIN_ERROR triggers doLogin re-call (re-prompt for credentials)")
	void testLoginErrorTriggersDoLoginReCall() {
		runUiDirectly(() -> {
			LoginTokenResponse response = new LoginTokenResponse(LoginTokenResponse.Status.LOGIN_ERROR, "401 Unauthorized");
			dialog.handleLoginTokenResponse(response, "user@test.com", "pass", true, token -> { }, new StubSecurePreferences());
		});
		assertTrue(dialog.doLoginRecalled.get(), "doLogin MUST be re-called on LOGIN_ERROR (re-prompt)");
	}

	/** The re-prompt goes through the dialog's UI executor (asyncExec in the product); run it directly here. */
	private static void runUiDirectly(Runnable test) {
		java.util.concurrent.Executor uiExecutor = ServoyLoginDialog.uiExecutor;
		ServoyLoginDialog.uiExecutor = Runnable::run;
		try
		{
			test.run();
		}
		finally
		{
			ServoyLoginDialog.uiExecutor = uiExecutor;
		}
	}

	public static void setCloudReachable(boolean value) {
		ServoyLoginDialog.cloudReachable = value;
	}
	public static void shutdownRetryExecutor() {
		ScheduledExecutorService exec = ServoyLoginDialog.retryExecutor;
		if (exec != null)
		{
			exec.shutdownNow();
			ServoyLoginDialog.retryExecutor = null;
		}
	}

	public static class TestableServoyLoginDialog extends ServoyLoginDialog {
		final AtomicBoolean cloudUnavailableDialogShown = new AtomicBoolean(false);
		public final AtomicBoolean doLoginRecalled = new AtomicBoolean(false);

		public TestableServoyLoginDialog() {
			super(null);
		}

		@Override
		protected void showCloudUnavailableDialog()
		{
			cloudUnavailableDialogShown.set(true);
		}

		@Override
		public void doLogin(java.util.function.Consumer<String> onLogin)
		{
			doLoginRecalled.set(true);
		}
	}

	public static class StubSecurePreferences implements ISecurePreferences {
		String storedUsername;
		String storedPassword;
		String storedToken;
		String storedAiKey;

		/** every put / clear / flush call, in call order, as "put:KEY", "clear" or "flush" */
		final List<String> events = new ArrayList<>();
		int flushCount;
		/** what was stored at the moment of each flush() call, as "username|password|token|aiKey" */
		final List<String> flushSnapshots = new ArrayList<>();
		/** thrown from flush() when set */
		IOException flushIOFailure;
		RuntimeException flushRuntimeFailure;
		/** thrown from get, put and clear when set (a JNA Win32Exception is a RuntimeException) */
		RuntimeException runtimeFailure;
		/** thrown from get when set */
		StorageException storageFailure;

		@Override
		public void put(String key, String value, boolean encrypt) throws StorageException
		{
			events.add("put:" + key);
			if (runtimeFailure != null) throw runtimeFailure;
			if (ServoyLoginDialog.SERVOY_LOGIN_USERNAME.equals(key)) storedUsername = value;
			else if (ServoyLoginDialog.SERVOY_LOGIN_PASSWORD.equals(key)) storedPassword = value;
			else if (ServoyLoginDialog.SERVOY_LOGIN_TOKEN.equals(key)) storedToken = value;
			else if (ServoyLoginDialog.SVY_AI_KEY.equals(key)) storedAiKey = value;
		}

		@Override
		public String get(String key, String def) throws StorageException
		{
			if (runtimeFailure != null) throw runtimeFailure;
			if (storageFailure != null) throw storageFailure;
			String value = null;
			if (ServoyLoginDialog.SERVOY_LOGIN_USERNAME.equals(key)) value = storedUsername;
			else if (ServoyLoginDialog.SERVOY_LOGIN_PASSWORD.equals(key)) value = storedPassword;
			else if (ServoyLoginDialog.SERVOY_LOGIN_TOKEN.equals(key)) value = storedToken;
			else if (ServoyLoginDialog.SVY_AI_KEY.equals(key)) value = storedAiKey;
			return value != null ? value : def;
		}

		@Override public void remove(String key) { }

		@Override
		public void clear()
		{
			events.add("clear");
			if (runtimeFailure != null) throw runtimeFailure;
			storedUsername = null;
			storedPassword = null;
			storedToken = null;
			storedAiKey = null;
		}
		@Override public boolean getBoolean(String key, boolean def) { return def; }
		@Override public void putBoolean(String key, boolean value, boolean encrypt) throws StorageException { }
		@Override public int getInt(String key, int def) { return def; }
		@Override public void putInt(String key, int value, boolean encrypt) throws StorageException { }
		@Override public float getFloat(String key, float def) { return def; }
		@Override public void putFloat(String key, float value, boolean encrypt) throws StorageException { }
		@Override public long getLong(String key, long def) { return def; }
		@Override public void putLong(String key, long value, boolean encrypt) throws StorageException { }
		@Override public double getDouble(String key, double def) { return def; }
		@Override public void putDouble(String key, double value, boolean encrypt) throws StorageException { }
		@Override public byte[] getByteArray(String key, byte[] def) { return def; }
		@Override public void putByteArray(String key, byte[] value, boolean encrypt) throws StorageException { }
		@Override public boolean isEncrypted(String key) throws StorageException { return false; }
		@Override public String[] keys() { return new String[0]; }
		@Override public String[] childrenNames() { return new String[0]; }
		@Override public ISecurePreferences parent() { return null; }
		@Override public ISecurePreferences node(String pathName) { return this; }
		@Override public boolean nodeExists(String pathName) { return false; }
		@Override public void removeNode() { }
		@Override public String name() { return "stub"; }
		@Override public String absolutePath() { return "/stub"; }

		@Override
		public void flush() throws IOException
		{
			events.add("flush");
			flushCount++;
			flushSnapshots.add(storedUsername + "|" + storedPassword + "|" + storedToken + "|" + storedAiKey);
			if (flushIOFailure != null) throw flushIOFailure;
			if (flushRuntimeFailure != null) throw flushRuntimeFailure;
		}
	}
}
