package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import com.servoy.eclipse.ngclient.ui.tests.utils.TestArchives;
import com.servoy.eclipse.ngclient.ui.tests.utils.TestArchives.TarItem;
import com.servoy.eclipse.ngclient.ui.utils.ZipUtils;

class ZipUtilsTarExistingParentTest {
	@TempDir
	Path root;

	private Path destination;

	@BeforeEach
	void createDestination() throws IOException {
		destination = Files.createDirectory(root.resolve("dest"));
	}

	private URL tarGz(byte[] tar) throws IOException {
		byte[] content = TestArchives.gzip(tar);
		URLStreamHandler handler = new URLStreamHandler() {
			@Override
			protected URLConnection openConnection(URL u) {
				return new URLConnection(u) {
					@Override
					public void connect() {
					}

					@Override
					public InputStream getInputStream() {
						return new ByteArrayInputStream(content);
					}
				};
			}
		};
		return URL.of(URI.create("mem:/a.tar.gz"), handler);
	}

	@Test
	void hardLinkIntoAnExistingFolderIsLinkedToTheNamedTarget() throws Exception {
		Files.createDirectory(destination.resolve("bin"));
		URL url = tarGz(TestArchives.tar(new TarItem("bin/node2", null, '1', 0755, new byte[0], "bin/node")));
		try (MockedStatic<Files> files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
			files.when(() -> Files.createLink(any(Path.class), any(Path.class))).thenAnswer(i -> i.getArgument(0));

			ZipUtils.extractTarGZ(url, destination.toFile());

			files.verify(() -> Files.createLink(destination.resolve("bin").resolve("node2"), Paths.get("bin/node")));
		}
	}

	@Test
	void symbolicLinkIntoAnExistingFolderPointsToTheNamedTarget() throws Exception {
		Files.createDirectory(destination.resolve("sub"));
		URL url = tarGz(TestArchives.tar(TarItem.symlink("sub/link", "target.txt")));
		try (MockedStatic<Files> files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
			files.when(() -> Files.createSymbolicLink(any(Path.class), any(Path.class)))
					.thenAnswer(i -> i.getArgument(0));

			ZipUtils.extractTarGZ(url, destination.toFile());

			files.verify(() -> Files.createSymbolicLink(destination.resolve("sub").resolve("link"),
					Paths.get("target.txt")));
		}
	}

	@Test
	void entryTypesThatAreNotHandledAreSkippedWithoutStoppingTheExtraction() throws Exception {
		byte[] tar = TestArchives.tar(new TarItem("dev/tty", null, '3', 0644, new byte[0], null),
				TarItem.file("after.txt", "still extracted"));

		ZipUtils.extractTarGZ(tarGz(tar), destination.toFile());

		assertAll(() -> assertFalse(Files.exists(destination.resolve("dev"))),
				() -> assertEquals("still extracted", Files.readString(destination.resolve("after.txt"))));
	}
}
