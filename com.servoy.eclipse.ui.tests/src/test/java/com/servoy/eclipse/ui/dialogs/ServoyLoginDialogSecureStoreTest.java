package com.servoy.eclipse.ui.dialogs;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.equinox.security.storage.StorageException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.ui.dialogs.ServoyLoginDialog.LoginTokenResponse;
import com.servoy.eclipse.ui.dialogs.ServoyLoginDialog.StoredCredentials;
import com.servoy.eclipse.ui.dialogs.ServoyLoginDialogDoLoginBehaviorTest.StubSecurePreferences;
import com.servoy.eclipse.ui.dialogs.ServoyLoginDialogDoLoginBehaviorTest.TestableServoyLoginDialog;

/**
 * SVY-21451: the secure store writes of the login dialog are flushed to disk, and a failing (or broken, a JNA Win32Exception is a
 * RuntimeException) secure store never breaks the login flow.
 */
class ServoyLoginDialogSecureStoreTest
{
	private static final String NOT_CALLED = "NOT_CALLED";

	private TestableServoyLoginDialog dialog;
	private StubSecurePreferences node;
	private Executor originalUiExecutor;

	@BeforeEach
	void setUp()
	{
		dialog = new TestableServoyLoginDialog();
		node = new StubSecurePreferences();
		originalUiExecutor = ServoyLoginDialog.uiExecutor;
		// the re-prompt after invalid credentials goes through asyncExec in the product, run it directly
		ServoyLoginDialog.uiExecutor = Runnable::run;
		ServoyLoginDialog.cloudReachable = true;
	}

	@AfterEach
	void tearDown()
	{
		ServoyLoginDialog.uiExecutor = originalUiExecutor;
		ServoyLoginDialog.cloudReachable = true;
		ServoyLoginDialogDoLoginBehaviorTest.shutdownRetryExecutor();
	}

	private static LoginTokenResponse response(LoginTokenResponse.Status status, String text)
	{
		return new LoginTokenResponse(status, text);
	}

	@Nested
	class FlushAfterWrites
	{
		@Test
		@DisplayName("OK: flush() is called once, after all three puts, with username, password and token already stored")
		void okFlushesAfterAllPuts()
		{
			dialog.handleLoginTokenResponse(response(LoginTokenResponse.Status.OK, "the-token"), "user@test.com", "pass123", false, token -> { }, node);

			assertAll(
				() -> assertEquals(List.of("put:USERNAME", "put:PASSWORD", "put:TOKEN", "flush"), node.events),
				() -> assertEquals(1, node.flushCount),
				() -> assertEquals(List.of("user@test.com|pass123|the-token|null"), node.flushSnapshots));
		}

		@Test
		@DisplayName("ERROR on first login: flush() is called after the username and password puts")
		void errorFirstLoginFlushes()
		{
			dialog.handleLoginTokenResponse(response(LoginTokenResponse.Status.ERROR, "server down"), "user@test.com", "pass123", true, token -> { }, node);

			assertAll(
				() -> assertEquals(List.of("put:USERNAME", "put:PASSWORD", "flush"), node.events),
				() -> assertEquals(List.of("user@test.com|pass123|null|null"), node.flushSnapshots));
		}

		@Test
		@DisplayName("ERROR on a non-first login: nothing is written and flush() is not called")
		void errorNotFirstLoginDoesNotFlush()
		{
			dialog.handleLoginTokenResponse(response(LoginTokenResponse.Status.ERROR, "server down"), "user@test.com", "pass123", false, token -> { }, node);

			assertAll(
				() -> assertEquals(0, node.flushCount),
				() -> assertTrue(node.events.isEmpty(), "nothing may be written, was " + node.events));
		}

		@Test
		@DisplayName("LOGIN_ERROR: clear() is called, then flush(), in that order")
		void loginErrorClearsThenFlushes()
		{
			node.storedUsername = "old";
			node.storedPassword = "old";
			node.storedToken = "old";

			dialog.handleLoginTokenResponse(response(LoginTokenResponse.Status.LOGIN_ERROR, "401"), "user@test.com", "bad", false, token -> { }, node);

			assertAll(
				() -> assertEquals(List.of("clear", "flush"), node.events),
				() -> assertEquals(List.of("null|null|null|null"), node.flushSnapshots, "the flush must write the cleared state"));
		}

		@Test
		@DisplayName("clearSavedInfo(node): clear() is called, then flush(), in that order")
		void clearSavedInfoClearsThenFlushes()
		{
			node.storedUsername = "old";
			node.storedPassword = "old";
			node.storedToken = "old";

			ServoyLoginDialog.clearSavedInfo(node);

			assertAll(
				() -> assertEquals(List.of("clear", "flush"), node.events),
				() -> assertEquals(List.of("null|null|null|null"), node.flushSnapshots));
		}
	}

	@Nested
	class FlushFailure
	{
		@Test
		@DisplayName("flush() throwing IOException: nothing escapes and onLogin still receives the token")
		void ioExceptionFromFlush()
		{
			node.flushIOFailure = new IOException("disk full");
			AtomicReference<String> received = new AtomicReference<>(NOT_CALLED);

			assertDoesNotThrow(() -> dialog.handleLoginTokenResponse(response(LoginTokenResponse.Status.OK, "the-token"), "user@test.com", "pass123", false,
				received::set, node));

			assertAll(
				() -> assertEquals("the-token", received.get()),
				() -> assertEquals(1, node.flushCount));
		}

		@Test
		@DisplayName("flush() throwing RuntimeException: nothing escapes and onLogin still receives the token")
		void runtimeExceptionFromFlush()
		{
			node.flushRuntimeFailure = new RuntimeException("simulated Win32Exception");
			AtomicReference<String> received = new AtomicReference<>(NOT_CALLED);

			assertDoesNotThrow(() -> dialog.handleLoginTokenResponse(response(LoginTokenResponse.Status.OK, "the-token"), "user@test.com", "pass123", false,
				received::set, node));

			assertEquals("the-token", received.get());
		}

		@Test
		@DisplayName("flushSecureStore swallows both IOException and RuntimeException")
		void flushSecureStoreSwallowsFailures()
		{
			node.flushIOFailure = new IOException("disk full");
			assertDoesNotThrow(() -> ServoyLoginDialog.flushSecureStore(node));

			node.flushIOFailure = null;
			node.flushRuntimeFailure = new IllegalStateException("broken");
			assertDoesNotThrow(() -> ServoyLoginDialog.flushSecureStore(node));

			assertEquals(2, node.flushCount);
		}
	}

	@Nested
	class RuntimeFailureOnWrite
	{
		@Test
		@DisplayName("OK: put() throwing RuntimeException does not escape, onLogin still receives the token")
		void okPutFailure()
		{
			node.runtimeFailure = new RuntimeException("simulated Win32Exception");
			AtomicReference<String> received = new AtomicReference<>(NOT_CALLED);

			assertDoesNotThrow(() -> dialog.handleLoginTokenResponse(response(LoginTokenResponse.Status.OK, "the-token"), "user@test.com", "pass123", false,
				received::set, node));

			assertEquals("the-token", received.get());
		}

		@Test
		@DisplayName("ERROR on first login: put() throwing RuntimeException does not escape, onLogin receives null")
		void errorFirstLoginPutFailure()
		{
			node.runtimeFailure = new RuntimeException("simulated Win32Exception");
			AtomicReference<String> received = new AtomicReference<>(NOT_CALLED);

			assertDoesNotThrow(() -> dialog.handleLoginTokenResponse(response(LoginTokenResponse.Status.ERROR, "server down"), "user@test.com", "pass123", true,
				received::set, node));

			assertNull(received.get(), "onLogin must have been called, with null");
		}

		@Test
		@DisplayName("LOGIN_ERROR: clear() throwing RuntimeException does not escape, flush is still attempted and the re-prompt is scheduled")
		void loginErrorClearFailure()
		{
			node.runtimeFailure = new RuntimeException("simulated Win32Exception");

			assertDoesNotThrow(() -> dialog.handleLoginTokenResponse(response(LoginTokenResponse.Status.LOGIN_ERROR, "401"), "user@test.com", "bad", false,
				token -> { }, node));

			assertAll(
				() -> assertEquals(1, node.flushCount, "flush must still be attempted"),
				() -> assertTrue(dialog.doLoginRecalled.get(), "the re-prompt must still be scheduled"));
		}

		@Test
		@DisplayName("clearSecureStore: clear() throwing RuntimeException does not escape and flush is still attempted")
		void clearSecureStoreFailure()
		{
			node.runtimeFailure = new RuntimeException("simulated Win32Exception");

			assertDoesNotThrow(() -> ServoyLoginDialog.clearSecureStore(node));

			assertEquals(1, node.flushCount);
		}

		@Test
		@DisplayName("a RuntimeException that does not come from the secure store (the onLogin consumer) is not swallowed")
		void consumerExceptionIsNotSwallowed()
		{
			RuntimeException boom = new IllegalStateException("from the consumer");

			RuntimeException thrown = assertThrows(RuntimeException.class,
				() -> dialog.handleLoginTokenResponse(response(LoginTokenResponse.Status.OK, "the-token"), "user@test.com", "pass123", false, token -> {
					throw boom;
				}, node));

			assertSame(boom, thrown);
		}
	}

	@Nested
	class SaveSvyAiKey
	{
		@Test
		@DisplayName("saveSvyAiKey stores the key and then flushes")
		void storesAndFlushes()
		{
			ServoyLoginDialog.saveSvyAiKey(node, "ai-key");

			assertAll(
				() -> assertEquals("ai-key", node.storedAiKey),
				() -> assertEquals(List.of("put:SVY_AI_KEY", "flush"), node.events),
				() -> assertEquals(List.of("null|null|null|ai-key"), node.flushSnapshots));
		}

		@Test
		@DisplayName("saveSvyAiKey: put() throwing RuntimeException does not escape (otherwise onLogin would never be called)")
		void runtimeFailureDoesNotEscape()
		{
			node.runtimeFailure = new RuntimeException("simulated Win32Exception");

			assertDoesNotThrow(() -> ServoyLoginDialog.saveSvyAiKey(node, "ai-key"));

			assertNull(node.storedAiKey);
		}
	}

	@Nested
	class ReadStoredCredentials
	{
		@Test
		@DisplayName("a working store returns the stored username and password")
		void returnsStoredValues()
		{
			node.storedUsername = "user@test.com";
			node.storedPassword = "pass123";

			assertEquals(new StoredCredentials("user@test.com", "pass123"), ServoyLoginDialog.readStoredCredentials(node));
		}

		@Test
		@DisplayName("RuntimeException from get() returns both values null and nothing escapes")
		void runtimeFailureReturnsNulls()
		{
			node.runtimeFailure = new RuntimeException("simulated Win32Exception");

			assertEquals(new StoredCredentials(null, null), assertDoesNotThrow(() -> ServoyLoginDialog.readStoredCredentials(node)));
		}

		@Test
		@DisplayName("StorageException from get() returns both values null")
		void storageFailureReturnsNulls()
		{
			node.storageFailure = new StorageException(StorageException.DECRYPTION_ERROR, "cannot decrypt");

			assertEquals(new StoredCredentials(null, null), ServoyLoginDialog.readStoredCredentials(node));
		}

		@Test
		@DisplayName("username read fine but password read fails: both values are null")
		void passwordFailureReturnsBothNull()
		{
			StubSecurePreferences failingOnPassword = new StubSecurePreferences()
			{
				@Override
				public String get(String key, String def) throws StorageException
				{
					if (ServoyLoginDialog.SERVOY_LOGIN_PASSWORD.equals(key)) throw new RuntimeException("simulated Win32Exception");
					return super.get(key, def);
				}
			};
			failingOnPassword.storedUsername = "user@test.com";
			failingOnPassword.storedPassword = "pass123";

			assertEquals(new StoredCredentials(null, null), ServoyLoginDialog.readStoredCredentials(failingOnPassword));
		}
	}

	@Nested
	class ReadStoredToken
	{
		@Test
		@DisplayName("a working store returns the stored token")
		void returnsStoredToken()
		{
			node.storedToken = "the-token";

			assertEquals("the-token", ServoyLoginDialog.readStoredToken(node));
		}

		@Test
		@DisplayName("RuntimeException from get() returns null and nothing escapes")
		void runtimeFailureReturnsNull()
		{
			node.runtimeFailure = new RuntimeException("simulated Win32Exception");

			assertNull(assertDoesNotThrow(() -> ServoyLoginDialog.readStoredToken(node)));
		}

		@Test
		@DisplayName("StorageException from get() returns null")
		void storageFailureReturnsNull()
		{
			node.storageFailure = new StorageException(StorageException.DECRYPTION_ERROR, "cannot decrypt");

			assertNull(ServoyLoginDialog.readStoredToken(node));
		}
	}
}
