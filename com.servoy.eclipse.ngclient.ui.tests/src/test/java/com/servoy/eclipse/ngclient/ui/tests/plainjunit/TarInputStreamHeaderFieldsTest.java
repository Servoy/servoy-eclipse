package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.servoy.eclipse.ngclient.ui.tests.utils.TestArchives;
import com.servoy.eclipse.ngclient.ui.tests.utils.TestArchives.TarItem;
import com.servoy.eclipse.ngclient.ui.utils.TarEntry;
import com.servoy.eclipse.ngclient.ui.utils.TarException;
import com.servoy.eclipse.ngclient.ui.utils.TarInputStream;

class TarInputStreamHeaderFieldsTest {
	private static TarInputStream open(byte[] tar) throws TarException, IOException {
		return new TarInputStream(new ByteArrayInputStream(tar));
	}

	private static byte[] archiveOf(byte[] header, byte[] data) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.writeBytes(header);
		out.writeBytes(data);
		out.writeBytes(new byte[(512 - (data.length % 512)) % 512]);
		out.writeBytes(new byte[1024]);
		return out.toByteArray();
	}

	private static void patch(byte[] header, int offset, String value) {
		byte[] bytes = value.getBytes(StandardCharsets.ISO_8859_1);
		System.arraycopy(bytes, 0, header, offset, bytes.length);
	}

	private static TarEntry entryAt(byte[] tar, int index) throws Exception {
		try (TarInputStream in = open(tar)) {
			TarEntry entry = in.getNextEntry();
			for (int i = 0; i < index; i++) {
				entry = in.getNextEntry();
			}
			return entry;
		}
	}

	/** Reports every skip as a failure, like a stream that ended early. */
	private static final class NegativeSkipStream extends ByteArrayInputStream {
		NegativeSkipStream(byte[] bytes) {
			super(bytes);
		}

		@Override
		public synchronized long skip(long n) {
			return -1;
		}
	}

	/** Skips at most 100 bytes per call, like a network stream would. */
	private static final class ChunkedSkipStream extends ByteArrayInputStream {
		ChunkedSkipStream(byte[] bytes) {
			super(bytes);
		}

		@Override
		public synchronized long skip(long n) {
			return super.skip(Math.min(n, 100));
		}
	}

	@Test
	void fullLengthNameAndPrefixAreJoinedWithASlash() throws Exception {
		String name = "~".repeat(100);
		String prefix = "~".repeat(155);
		TarItem item = new TarItem(name, prefix, '0', 0644, "x".getBytes(StandardCharsets.UTF_8), null);
		byte[] header = TestArchives.header(item);
		assertNotEquals('0', header[148], "precondition: the checksum must not start with a zero digit");

		try (TarInputStream in = open(TestArchives.tar(item))) {
			assertEquals(prefix + "/" + name, in.getNextEntry().getName());
		}
	}

	@Test
	void entryTypeNulIsTreatedAsARegularFile() throws Exception {
		TarItem item = new TarItem("old.txt", null, 0, 0644, "legacy".getBytes(StandardCharsets.UTF_8), null);
		try (TarInputStream in = open(TestArchives.tar(item))) {
			TarEntry entry = in.getNextEntry();
			assertAll(() -> assertEquals(TarEntry.FILE, entry.getFileType()),
					() -> assertEquals("legacy", new String(in.readNBytes(100), StandardCharsets.UTF_8)));
		}
	}

	@Test
	void modeFieldWithSpacesAndNoLeadingZeroIsParsedAsOctal() throws Exception {
		byte[] header = TestArchives.header(TarItem.file("f", "d"));
		patch(header, 100, "  644 \0\0");
		TestArchives.fixChecksum(header);

		try (TarInputStream in = open(archiveOf(header, "d".getBytes(StandardCharsets.UTF_8)))) {
			assertEquals(0644, in.getNextEntry().getMode());
		}
	}

	@Test
	void emptyModeFieldIsNotInTarFormat() {
		byte[] header = TestArchives.header(TarItem.file("f", "d"));
		patch(header, 100, "\0\0\0\0\0\0\0\0");
		TestArchives.fixChecksum(header);

		TarException e = assertThrows(TarException.class,
				() -> open(archiveOf(header, "d".getBytes(StandardCharsets.UTF_8))));
		assertEquals("Not a valid tar format", e.getMessage());
	}

	@ParameterizedTest
	@ValueSource(strings = { "000000000005", "00000000005 ", "5           " })
	void sizeFieldWithoutNulTerminatorIsStillParsed(String sizeField) throws Exception {
		byte[] header = TestArchives.header(TarItem.file("f", "hello"));
		patch(header, 124, sizeField);
		TestArchives.fixChecksum(header);

		try (TarInputStream in = open(archiveOf(header, "hello".getBytes(StandardCharsets.UTF_8)))) {
			TarEntry entry = in.getNextEntry();
			assertAll(() -> assertEquals(5, entry.getSize()),
					() -> assertEquals("hello", new String(in.readNBytes(100), StandardCharsets.UTF_8)));
		}
	}

	@Test
	void linkNameOfFullFieldLengthIsRead() throws Exception {
		String target = "t".repeat(100);
		try (TarInputStream in = open(TestArchives.tar(TarItem.symlink("link", target)))) {
			assertEquals(target, in.getNextEntry().getLinkName());
		}
	}

	@Test
	void gnuLongNameWithoutNulTerminatorIsUsedForTheNextEntry() throws Exception {
		String longName = "dir/".repeat(30) + "file.txt";
		byte[] nameBytes = longName.getBytes(StandardCharsets.UTF_8);
		TarItem longLink = new TarItem("././@LongLink", null, 'L', 0644, nameBytes, null);

		try (TarInputStream in = open(TestArchives.tar(longLink, TarItem.file("short", "data")))) {
			assertEquals(longName, in.getNextEntry().getName());
		}
	}

	@Test
	void checksumWithDigitsThatAreNotOctalIsNotInTarFormat() {
		byte[] header = TestArchives.header(TarItem.file("f", "d"));
		patch(header, 148, "0899990\0");

		TarException e = assertThrows(TarException.class,
				() -> open(archiveOf(header, "d".getBytes(StandardCharsets.UTF_8))));
		assertEquals("not in tar format", e.getMessage());
	}

	@Test
	void checksumFieldWithAForeignCharacterIsNotInTarFormat() {
		byte[] header = TestArchives.header(TarItem.file("f", "d"));
		patch(header, 148, "01234x\0 ");

		TarException e = assertThrows(TarException.class,
				() -> open(archiveOf(header, "d".getBytes(StandardCharsets.UTF_8))));
		assertEquals("not in tar format", e.getMessage());
	}

	@Test
	void skippingToAnEntryOnConstructionPositionsTheStreamAtItsContent() throws Exception {
		byte[] tar = TestArchives.tar(TarItem.file("a", "AAA"), TarItem.file("b", "BBB"));
		TarEntry second = entryAt(tar, 1);

		try (TarInputStream in = new TarInputStream(new ByteArrayInputStream(tar), second)) {
			assertEquals("BBB", new String(in.readNBytes(100), StandardCharsets.UTF_8));
		}
	}

	@Test
	void skippingToAnEntryWorksWhenTheStreamSkipsInSmallChunks() throws Exception {
		byte[] tar = TestArchives.tar(TarItem.file("a", "AAA"), TarItem.file("b", "BBB"));
		TarEntry second = entryAt(tar, 1);

		try (TarInputStream in = new TarInputStream(new ChunkedSkipStream(tar), second)) {
			assertEquals("BBB", new String(in.readNBytes(100), StandardCharsets.UTF_8));
		}
	}

	@Test
	void skipToEntryOnAnOpenStreamReportsThatTheEntryIsStillAhead() throws Exception {
		byte[] tar = TestArchives.tar(TarItem.file("a", "AAA"), TarItem.file("b", "BBB"));
		TarEntry second = entryAt(tar, 1);

		try (TarInputStream in = open(tar)) {
			assertTrue(in.skipToEntry(second));
		}
	}

	@Test
	void skipToEntryReturnsFalseForAnEntryThatWasAlreadyPassed() throws Exception {
		byte[] tar = TestArchives.tar(TarItem.file("a", "AAA"), TarItem.file("b", "BBB"));
		TarEntry first = entryAt(tar, 0);

		try (TarInputStream in = open(tar)) {
			assertFalse(in.skipToEntry(first));
		}
	}

	@Test
	void skipToEntryOnAStreamThatCannotSkipIsAnEarlyEndOfStream() throws Exception {
		byte[] tar = TestArchives.tar(TarItem.file("a", "AAA"), TarItem.file("b", "BBB"));
		TarEntry second = entryAt(tar, 1);

		IOException e = assertThrows(IOException.class, () -> new TarInputStream(new NegativeSkipStream(tar), second));
		assertEquals("early end of stream", e.getMessage());
	}

	@Test
	void movingToTheNextEntryOnAStreamThatCannotSkipIsAnEarlyEndOfStream() throws Exception {
		byte[] tar = TestArchives.tar(TarItem.file("a", "AAA"), TarItem.file("b", "BBB"));

		try (TarInputStream in = new TarInputStream(new NegativeSkipStream(tar))) {
			assertEquals("a", in.getNextEntry().getName());
			IOException e = assertThrows(IOException.class, in::getNextEntry);
			assertEquals("early end of stream", e.getMessage());
		}
	}

	@Test
	void entriesAreFoundWhenTheStreamSkipsInSmallChunks() throws Exception {
		byte[] tar = TestArchives.tar(TarItem.file("a", "AAA"), TarItem.file("b", "BBB"));

		try (TarInputStream in = new TarInputStream(new ChunkedSkipStream(tar))) {
			assertEquals("a", in.getNextEntry().getName());
			assertEquals("b", in.getNextEntry().getName());
		}
	}
}
