package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.ngclient.ui.tests.utils.TestArchives;
import com.servoy.eclipse.ngclient.ui.tests.utils.TestArchives.TarItem;
import com.servoy.eclipse.ngclient.ui.utils.DeterministicTarball;
import com.servoy.eclipse.ngclient.ui.utils.TarEntry;
import com.servoy.eclipse.ngclient.ui.utils.TarException;
import com.servoy.eclipse.ngclient.ui.utils.TarInputStream;

class DeterministicTarballBranchesTest {
	@TempDir
	Path tmp;

	private int counter;

	private File tgz(TarItem... items) throws IOException {
		File file = tmp.resolve("in-" + (counter++) + ".tgz").toFile();
		Files.write(file.toPath(), TestArchives.gzip(TestArchives.tar(items)));
		return file;
	}

	private static Map<String, String> entries(File tgz) throws Exception {
		Map<String, String> result = new LinkedHashMap<>();
		try (InputStream in = new GZIPInputStream(Files.newInputStream(tgz.toPath()))) {
			TarInputStream tar = new TarInputStream(in);
			TarEntry entry;
			while ((entry = tar.getNextEntry()) != null) {
				result.put(entry.getName(), new String(tar.readAllBytes(), StandardCharsets.UTF_8));
			}
		}
		return result;
	}

	@Test
	void loneCarriageReturnsAreKeptWhileCrLfBecomesLf() {
		byte[] normalized = DeterministicTarball.normalizeContent("a\rb\r\nc\r".getBytes(StandardCharsets.UTF_8));
		assertEquals("a\rb\nc\r", new String(normalized, StandardCharsets.UTF_8));
	}

	@Test
	void directoriesLinksAndTheTimestampFileAreNotPacked() throws Exception {
		File file = tgz(TarItem.directory("package/"), TarItem.file("package/package.json", "{}"),
				TarItem.symlink("package/link", "package.json"), TarItem.file(".timestamp", "1"),
				TarItem.file("package/.timestamp", "2"));

		DeterministicTarball.normalize(file);

		assertEquals(Set.of("package/package.json"), entries(file).keySet());
	}

	@Test
	void invalidTarContentIsReportedAsIOExceptionWithTheTarExceptionAsCause() throws Exception {
		File file = tmp.resolve("bad.tgz").toFile();
		Files.write(file.toPath(), TestArchives.gzip(new byte[2048]));

		IOException normalizeFailure = assertThrows(IOException.class, () -> DeterministicTarball.normalize(file));
		IOException readFailure = assertThrows(IOException.class, () -> DeterministicTarball.readPackageJson(file));

		assertAll(() -> assertEquals("Not a valid tar archive: " + file, normalizeFailure.getMessage()),
				() -> assertInstanceOf(TarException.class, normalizeFailure.getCause()),
				() -> assertEquals("Not a valid tar archive: " + file, readFailure.getMessage()),
				() -> assertInstanceOf(TarException.class, readFailure.getCause()));
	}

	@Test
	void readPackageJsonSkipsOtherEntriesAndReturnsNullWhenThereIsNone() throws Exception {
		File with = tgz(TarItem.file("package/a.txt", "x"), TarItem.file("package/package.json", "{\"v\":1}"));
		File without = tgz(TarItem.file("package/a.txt", "x"), TarItem.file("other/package.json", "{}"));

		assertAll(() -> assertEquals("{\"v\":1}", DeterministicTarball.readPackageJson(with)),
				() -> assertNull(DeterministicTarball.readPackageJson(without)));
	}

	@Test
	void pathLongerThanTheNameFieldIsSplitIntoPrefixAndName() throws Exception {
		String path = "d".repeat(80) + "/" + "e".repeat(40);
		File file = tgz(TarItem.gnuLongName(path), TarItem.file("short", "content"));

		DeterministicTarball.normalize(file);

		assertEquals(Map.of(path, "content"), entries(file));
	}

	@Test
	void pathWhoseLastSplitHasATooLongPrefixIsSplitAtAnEarlierSlash() throws Exception {
		String path = "a".repeat(100) + "/" + "b".repeat(60) + "/" + "c".repeat(30);
		File file = tgz(TarItem.gnuLongName(path), TarItem.file("short", "content"));

		DeterministicTarball.normalize(file);

		assertEquals(Map.of(path, "content"), entries(file));
	}

	@Test
	void pathThatCannotBeSplitFailsAndLeavesTheArchiveUntouched() throws Exception {
		File file = tgz(TarItem.gnuLongName("x".repeat(300)), TarItem.file("short", "content"));
		byte[] before = Files.readAllBytes(file.toPath());

		IOException e = assertThrows(IOException.class, () -> DeterministicTarball.normalize(file));

		assertAll(() -> assertTrue(e.getMessage().startsWith("Path too long for a ustar tar entry"), e.getMessage()),
				() -> assertArrayEquals(before, Files.readAllBytes(file.toPath())));
	}

	@Test
	void contentLargerThanOneStoredBlockSurvivesTheRewrite() throws Exception {
		StringBuilder content = new StringBuilder();
		for (int i = 0; i < 70000; i++) {
			content.append((char) ('a' + i % 26));
		}
		File file = tgz(TarItem.file("package/big.txt", content.toString()));

		DeterministicTarball.normalize(file);

		assertEquals(Map.of("package/big.txt", content.toString()), entries(file));
	}
}
