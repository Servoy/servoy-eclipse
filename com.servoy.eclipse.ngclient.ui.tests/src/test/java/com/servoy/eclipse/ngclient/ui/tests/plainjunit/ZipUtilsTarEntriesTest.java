package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import com.servoy.eclipse.ngclient.ui.tests.utils.TestArchives;
import com.servoy.eclipse.ngclient.ui.tests.utils.TestArchives.TarItem;
import com.servoy.eclipse.ngclient.ui.utils.ZipUtils;

class ZipUtilsTarEntriesTest {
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

	@ParameterizedTest
	@ValueSource(longs = { 0700L, 0744L, 0755L })
	void filesWithTheOwnerExecuteBitAreExtractedExecutableWithTheirContent(long mode) throws Exception {
		byte[] tar = TestArchives.tar(TarItem.file("run.sh", "#!/bin/sh", mode));
		ZipUtils.extractTarGZ(tarGz(tar), destination.toFile());
		assertAll(() -> assertTrue(Files.isExecutable(destination.resolve("run.sh"))), () -> assertEquals("#!/bin/sh",
				Files.readString(destination.resolve("run.sh"), StandardCharsets.UTF_8)));
	}

	@Test
	void directoryEntryOfAnExistingFolderKeepsItsContentWhileNewFilesAreAdded() throws Exception {
		Path existing = Files.createDirectory(destination.resolve("pkg"));
		Files.writeString(existing.resolve("keep.txt"), "kept");
		byte[] tar = TestArchives.tar(TarItem.directory("pkg/"), TarItem.file("pkg/new.txt", "added"));

		ZipUtils.extractTarGZ(tarGz(tar), destination.toFile());

		assertAll(() -> assertEquals("kept", Files.readString(existing.resolve("keep.txt"))),
				() -> assertEquals("added", Files.readString(existing.resolve("new.txt"))));
	}

	@Test
	void hardLinkEntryCreatesTheParentFolderAndLinksToTheNamedTarget() throws Exception {
		byte[] tar = TestArchives.tar(new TarItem("bin/node2", null, '1', 0755, new byte[0], "bin/node"));
		URL url = tarGz(tar);
		try (MockedStatic<Files> files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
			files.when(() -> Files.createLink(any(Path.class), any(Path.class))).thenAnswer(i -> i.getArgument(0));

			ZipUtils.extractTarGZ(url, destination.toFile());

			files.verify(() -> Files.createLink(destination.resolve("bin").resolve("node2"), Paths.get("bin/node")));
		}
		assertTrue(Files.isDirectory(destination.resolve("bin")));
	}

	@Test
	void symbolicLinkEntryCreatesTheParentFolderAndPointsToTheNamedTarget() throws Exception {
		byte[] tar = TestArchives.tar(TarItem.symlink("sub/link", "target.txt"));
		URL url = tarGz(tar);
		try (MockedStatic<Files> files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
			files.when(() -> Files.createSymbolicLink(any(Path.class), any(Path.class)))
					.thenAnswer(i -> i.getArgument(0));

			ZipUtils.extractTarGZ(url, destination.toFile());

			files.verify(() -> Files.createSymbolicLink(destination.resolve("sub").resolve("link"),
					Paths.get("target.txt")));
		}
		assertTrue(Files.isDirectory(destination.resolve("sub")));
	}
}
