package com.jamesmurty.utils;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The {@link Base64} variants and error paths that {@link Base64Test} does not
 * reach.
 */
class Base64OptionsTest {
	@TempDir
	Path tempDir;

	private static byte[] bytes(int length) {
		byte[] b = new byte[length];
		for (int i = 0; i < length; i++)
			b[i] = (byte) (i * 7 + 3);
		return b;
	}

	@Test
	void theShortOverloads_encodeWithoutOptions() throws IOException {
		byte[] data = bytes(10);
		String expected = java.util.Base64.getEncoder().encodeToString(data);
		assertEquals(expected, Base64.encodeBytes(data, 0, data.length));
		assertEquals(expected, new String(Base64.encodeBytesToBytes(data), StandardCharsets.US_ASCII));
		assertArrayEquals(data, Base64.decode(expected.getBytes(StandardCharsets.US_ASCII)));
	}

	@Test
	void breakLines_atExactlyTheLineLength_endsWithANewLine() throws IOException {
		for (int length : new int[] { 57, 114, 171 }) {
			byte[] data = bytes(length);
			byte[] encoded = Base64.encodeBytesToBytes(data, 0, data.length, Base64.DO_BREAK_LINES);
			String jdk = java.util.Base64.getMimeEncoder(76, new byte[] { '\n' }).encodeToString(data);
			assertEquals(jdk + "\n", new String(encoded, StandardCharsets.US_ASCII),
					"a full last line is followed by a new line, length " + length);
			assertArrayEquals(data, Base64.decode(encoded, 0, encoded.length, Base64.NO_OPTIONS));
		}
	}

	@Test
	void gzipOfARange_compressesOnlyThatRange() throws IOException {
		byte[] data = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaxyz".getBytes(StandardCharsets.US_ASCII);
		String zipped = Base64.encodeBytes(data, 0, 40, Base64.GZIP);
		assertArrayEquals("a".repeat(40).getBytes(StandardCharsets.US_ASCII), Base64.decode(zipped));
	}

	@Test
	void decodingDataThatOnlyLooksGzipped_returnsTheDecodedBytes() throws IOException {
		byte[] fakeGzip = new byte[] { (byte) 0x1f, (byte) 0x8b, 1, 2, 3, 4 };
		String encoded = java.util.Base64.getEncoder().encodeToString(fakeGzip);
		assertArrayEquals(fakeGzip, Base64.decode(encoded));
		assertArrayEquals(fakeGzip, Base64.decode(encoded, Base64.DONT_GUNZIP));
	}

	@Test
	void decodeOfNull_isRejected() {
		assertThrows(NullPointerException.class, () -> Base64.decode((byte[]) null, 0, 0, Base64.NO_OPTIONS));
	}

	@Test
	void decodeToObject_usesTheGivenClassLoaderAndRejectsNonObjectData() throws Exception {
		ArrayList<String> list = new ArrayList<>(List.of("a", "b"));
		String encoded = Base64.encodeObject(list);
		assertEquals(list, Base64.decodeToObject(encoded, Base64.NO_OPTIONS, Base64OptionsTest.class.getClassLoader()));
		assertThrows(IOException.class,
				() -> Base64.decodeToObject(Base64.encodeBytes("not an object".getBytes(StandardCharsets.US_ASCII))));
	}

	@Test
	void fileToFile_encodesAndDecodes() throws IOException {
		byte[] data = bytes(100);
		Path raw = Files.write(tempDir.resolve("raw.bin"), data);
		Path encoded = tempDir.resolve("encoded.txt");
		Path decoded = tempDir.resolve("decoded.bin");

		Base64.encodeFileToFile(raw.toString(), encoded.toString());
		Base64.decodeFileToFile(encoded.toString(), decoded.toString());

		assertEquals(java.util.Base64.getEncoder().encodeToString(data),
				Files.readString(encoded, StandardCharsets.US_ASCII), "encodeFromFile does not break lines");
		assertArrayEquals(data, Files.readAllBytes(decoded));
	}

	@Test
	void writingIntoAFolder_failsWithAnIOException() throws IOException {
		Path folder = Files.createDirectories(tempDir.resolve("folder"));
		Path raw = Files.write(tempDir.resolve("raw.bin"), bytes(3));
		Path encoded = Files.writeString(tempDir.resolve("enc.txt"), "AAEC");

		assertThrows(IOException.class, () -> Base64.encodeToFile(bytes(3), folder.toString()));
		assertThrows(IOException.class, () -> Base64.decodeToFile("AAEC", folder.toString()));
		assertThrows(IOException.class, () -> Base64.encodeFileToFile(raw.toString(), folder.toString()));
		assertThrows(IOException.class, () -> Base64.decodeFileToFile(encoded.toString(), folder.toString()));
	}

	@Test
	void inputStream_encodingWithBreakLines_insertsNewLines() throws IOException {
		byte[] data = bytes(60);
		try (Base64.InputStream in = new Base64.InputStream(new ByteArrayInputStream(data),
				Base64.ENCODE | Base64.DO_BREAK_LINES)) {
			String encoded = new String(in.readAllBytes(), StandardCharsets.US_ASCII);
			assertEquals(java.util.Base64.getMimeEncoder(76, new byte[] { '\n' }).encodeToString(data), encoded);
		}
	}

	@Test
	void inputStream_decodingBadlyPaddedData_fails() throws IOException {
		try (Base64.InputStream in = new Base64.InputStream(
				new ByteArrayInputStream("QUJD=Q".getBytes(StandardCharsets.US_ASCII)), Base64.DECODE)) {
			assertThrows(IOException.class, in::readAllBytes);
		}
	}

	@Test
	void outputStream_encodingWithBreakLines_insertsNewLines() throws IOException {
		byte[] data = bytes(60);
		ByteArrayOutputStream target = new ByteArrayOutputStream();
		try (Base64.OutputStream out = new Base64.OutputStream(target, Base64.ENCODE | Base64.DO_BREAK_LINES)) {
			for (byte b : data)
				out.write(b);
		}
		String encoded = target.toString(StandardCharsets.US_ASCII);
		assertEquals(java.util.Base64.getMimeEncoder(76, new byte[] { '\n' }).encodeToString(data), encoded.trim());
		assertTrue(encoded.indexOf('\n') == 76, encoded);
	}

	@Test
	void outputStream_decodingRejectsInvalidCharactersAndMissingPadding() throws IOException {
		Base64.OutputStream invalid = new Base64.OutputStream(new ByteArrayOutputStream(), Base64.DECODE);
		assertThrows(IOException.class, () -> invalid.write('*'));

		Base64.OutputStream unpadded = new Base64.OutputStream(new ByteArrayOutputStream(), Base64.DECODE);
		unpadded.write("QUJ".getBytes(StandardCharsets.US_ASCII));
		assertThrows(IOException.class, unpadded::close);
	}

	@Test
	void outputStream_whileSuspended_writesSingleBytesUnchanged() throws IOException {
		ByteArrayOutputStream target = new ByteArrayOutputStream();
		Base64.OutputStream out = new Base64.OutputStream(target, Base64.ENCODE);
		out.suspendEncoding();
		out.write('x');
		out.resumeEncoding();
		out.write("ABC".getBytes(StandardCharsets.US_ASCII));
		out.close();
		assertEquals("xQUJD", target.toString(StandardCharsets.US_ASCII));
		assertFalse(target.toString(StandardCharsets.US_ASCII).contains("\n"));
	}
}
