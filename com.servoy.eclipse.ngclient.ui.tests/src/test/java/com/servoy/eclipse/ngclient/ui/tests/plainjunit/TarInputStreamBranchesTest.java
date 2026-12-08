package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

import com.servoy.eclipse.ngclient.ui.tests.utils.TestArchives;
import com.servoy.eclipse.ngclient.ui.tests.utils.TestArchives.TarItem;
import com.servoy.eclipse.ngclient.ui.utils.TarEntry;
import com.servoy.eclipse.ngclient.ui.utils.TarException;
import com.servoy.eclipse.ngclient.ui.utils.TarInputStream;

class TarInputStreamBranchesTest {
	private static TarInputStream open(byte[] tar) throws TarException, IOException {
		return new TarInputStream(new ByteArrayInputStream(tar));
	}

	private static byte[] withValidChecksum(byte[] header) {
		for (int i = 148; i < 156; i++) {
			header[i] = ' ';
		}
		long sum = 0;
		for (byte b : header) {
			sum += b & 0xff;
		}
		byte[] checksum = String.format("%06o", sum).getBytes(StandardCharsets.US_ASCII);
		System.arraycopy(checksum, 0, header, 148, 6);
		header[154] = 0;
		return header;
	}

	private static byte[] singleHeaderArchive(byte[] header) {
		byte[] tar = new byte[header.length + 1024];
		System.arraycopy(header, 0, tar, 0, header.length);
		return tar;
	}

	@Test
	void hardLinkEntryCarriesItsTargetAndIsNotASymbolicLink() throws Exception {
		TarItem hardLink = new TarItem("bin/node2", null, '1', 0755, new byte[0], "bin/node");
		try (TarInputStream in = open(TestArchives.tar(hardLink))) {
			TarEntry entry = in.getNextEntry();
			assertAll(() -> assertTrue(entry.isLink()), () -> assertEquals(false, entry.isSymbolicLink()),
					() -> assertEquals("bin/node", entry.getLinkName()));
		}
	}

	@Test
	void linkTargetSpacesAreDroppedWhenReadingTheLinkName() throws Exception {
		try (TarInputStream in = open(TestArchives.tar(TarItem.symlink("l", "a b/c")))) {
			assertEquals("ab/c", in.getNextEntry().getLinkName());
		}
	}

	@Test
	void invalidSizeFieldIsATarException() {
		byte[] header = TestArchives.header(TarItem.file("file", "data"));
		header[124] = '9';
		header[125] = '9';
		TarException e = assertThrows(TarException.class, () -> open(singleHeaderArchive(withValidChecksum(header))));
		assertEquals("Not a valid tar format", e.getMessage());
	}

	@Test
	void headerWithoutAChecksumIsNotInTarFormat() {
		byte[] header = TestArchives.header(TarItem.file("file", "data"));
		Arrays.fill(header, 148, 156, (byte) ' ');
		TarException e = assertThrows(TarException.class, () -> open(singleHeaderArchive(header)));
		assertEquals("not in tar format", e.getMessage());
	}

	@Test
	void truncatedGnuLongNameIsAnEarlyEndOfStream() {
		byte[] full = TestArchives.tar(TarItem.gnuLongName("a/".repeat(80) + "file.txt"));
		byte[] truncated = Arrays.copyOf(full, 512 + 50);
		IOException e = assertThrows(IOException.class, () -> open(truncated));
		assertEquals("early end of stream", e.getMessage());
	}

	@Test
	void readingPartOfAnEntryThenTheRestReturnsTheContentInOrder() throws Exception {
		try (TarInputStream in = open(TestArchives.tar(TarItem.file("f", "abcdefghij")))) {
			in.getNextEntry();
			byte[] first = new byte[4];
			assertEquals(4, in.read(first, 0, 4));
			assertEquals("abcd", new String(first, StandardCharsets.UTF_8));
			assertEquals("efghij", new String(in.readNBytes(100), StandardCharsets.UTF_8));
			assertEquals(-1, in.read());
		}
	}
}
