package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;

import org.eclipse.core.runtime.ILog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.DirectorySync;

class DirectorySyncFailureHandlingTest {
	@TempDir
	Path root;

	private DirectorySync sync;

	@AfterEach
	void destroySync() {
		if (sync != null)
			sync.destroy();
	}

	private static boolean waitFor(BooleanSupplier condition) throws InterruptedException {
		long deadline = System.nanoTime() + 20_000_000_000L;
		while (System.nanoTime() < deadline) {
			if (condition.getAsBoolean())
				return true;
			Thread.sleep(25);
		}
		return condition.getAsBoolean();
	}

	private static boolean hasContent(Path file, String content) {
		try {
			return Files.exists(file) && Files.readString(file).equals(content);
		} catch (IOException e) {
			return false;
		}
	}

	@Test
	void sourceFolderThatDoesNotExistIsLoggedAsAWatchRegistrationFailure() {
		ILog log = mock(ILog.class);
		Activator activator = mock(Activator.class);
		when(activator.getLog()).thenReturn(log);
		Path missing = root.resolve("missing");

		try (MockedStatic<Activator> statics = mockStatic(Activator.class, CALLS_REAL_METHODS)) {
			statics.when(Activator::getInstance).thenReturn(activator);

			assertDoesNotThrow(() -> new DirectorySync(missing.toFile(), root.resolve("target").toFile(), null));

			verify(log).error(startsWith("Error registering a watch on dir "), any(IOException.class));
		}
	}

	@Test
	void constructorSwallowsFailuresOfTheWatchSetup() {
		Path missing = root.resolve("missing");
		assertDoesNotThrow(() -> new DirectorySync(missing.toFile(), root.resolve("target").toFile(), null));
	}

	@Test
	@Timeout(60)
	void removingAWatchedFolderDoesNotStopTheWatcher() throws Exception {
		Path src = Files.createDirectory(root.resolve("src"));
		Path target = Files.createDirectory(root.resolve("target"));
		Path sub = Files.createDirectory(src.resolve("sub"));
		Files.writeString(sub.resolve("inner.txt"), "inner");
		sync = new DirectorySync(src.toFile(), target.toFile(), null);

		Files.delete(sub.resolve("inner.txt"));
		Files.delete(sub);
		Files.writeString(src.resolve("after.txt"), "after");

		assertTrue(waitFor(() -> hasContent(target.resolve("after.txt"), "after")),
				"files created after a watched folder disappeared must still be copied");
	}

	@Test
	@Timeout(60)
	void ignoredSiblingAfterAWatchedFolderDoesNotHideTheWatchedOne() throws Exception {
		Path src = Files.createDirectory(root.resolve("src"));
		Path watched = Files.createDirectory(src.resolve("a_app"));
		Path ignored = Files.createDirectory(src.resolve("z_node_modules"));
		Path target = Files.createDirectory(root.resolve("target"));
		sync = new DirectorySync(src.toFile(), target.toFile(), name -> name.contains("z_node_modules"));

		Files.writeString(watched.resolve("seen.txt"), "yes");
		Files.writeString(ignored.resolve("hidden.txt"), "no");

		assertAll(() -> assertTrue(waitFor(() -> hasContent(target.resolve("a_app/seen.txt"), "yes"))),
				() -> assertFalse(Files.exists(target.resolve("z_node_modules/hidden.txt"))));
	}
}
