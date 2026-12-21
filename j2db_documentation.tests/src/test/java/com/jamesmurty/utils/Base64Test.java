package com.jamesmurty.utils;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@link Base64}, checked against the JDK's java.util.Base64 for the plain and
 * URL-safe alphabets.
 */
class Base64Test {
	@TempDir
	Path tempDir;

	private static byte[] bytes(int length) {
		byte[] data = new byte[length];
		new Random(length).nextBytes(data);
		return data;
	}

	@ParameterizedTest
	@ValueSource(ints = { 0, 1, 2, 3, 4, 5, 57, 58, 100 })
	void encodeBytes_matchesTheJdkEncoder(int length) {
		byte[] data = bytes(length);
		assertEquals(java.util.Base64.getEncoder().encodeToString(data), Base64.encodeBytes(data));
	}

	@ParameterizedTest
	@ValueSource(ints = { 1, 2, 3, 10, 100 })
	void decode_ofAnEncodedString_givesTheBytesBack(int length) throws IOException {
		byte[] data = bytes(length);
		assertArrayEquals(data, Base64.decode(java.util.Base64.getEncoder().encodeToString(data)));
	}

	@Test
	void urlSafe_usesTheUrlAlphabetBothWays() throws IOException {
		byte[] data = { (byte) 0xfb, (byte) 0xff, (byte) 0xbf, 0x3e, 0x3f };
		String encoded = Base64.encodeBytes(data, Base64.URL_SAFE);
		assertEquals(java.util.Base64.getUrlEncoder().encodeToString(data), encoded);
		assertArrayEquals(data, Base64.decode(encoded, Base64.URL_SAFE));
	}

	@Test
	void ordered_roundTrips() throws IOException {
		byte[] data = bytes(40);
		String encoded = Base64.encodeBytes(data, Base64.ORDERED);
		assertFalse(encoded.equals(Base64.encodeBytes(data)), "the ordered alphabet differs from the standard one");
		assertArrayEquals(data, Base64.decode(encoded, Base64.ORDERED));
	}

	@Test
	void breakLines_wrapsEvery76Characters() throws IOException {
		byte[] data = bytes(120);
		String encoded = Base64.encodeBytes(data, Base64.DO_BREAK_LINES);
		String[] lines = encoded.split("\n");
		assertEquals(76, lines[0].length());
		assertEquals(java.util.Base64.getEncoder().encodeToString(data), encoded.replace("\n", ""));
		assertArrayEquals(data, Base64.decode(encoded));
	}

	@Test
	void gzip_compressesAndDecodeUnzipsAutomatically() throws IOException {
		byte[] data = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
				.getBytes(StandardCharsets.US_ASCII);
		String zipped = Base64.encodeBytes(data, Base64.GZIP);
		assertTrue(zipped.length() < Base64.encodeBytes(data).length(), "gzip makes repetitive data shorter");
		assertArrayEquals(data, Base64.decode(zipped));
		byte[] raw = Base64.decode(zipped, Base64.DONT_GUNZIP);
		assertEquals(0x1f, raw[0] & 0xff, "without unzipping the gzip magic number stays");
	}

	@Test
	void encodeBytes_ofARange_encodesOnlyThatRange() throws IOException {
		byte[] data = "xxHelloyy".getBytes(StandardCharsets.US_ASCII);
		assertEquals(java.util.Base64.getEncoder().encodeToString("Hello".getBytes(StandardCharsets.US_ASCII)),
				Base64.encodeBytes(data, 2, 5));
		assertArrayEquals(java.util.Base64.getEncoder().encode("Hello".getBytes(StandardCharsets.US_ASCII)),
				Base64.encodeBytesToBytes(data, 2, 5, Base64.NO_OPTIONS));
		assertArrayEquals(java.util.Base64.getEncoder().encode(data), Base64.encodeBytesToBytes(data));
	}

	@Test
	void encode_rejectsBadArguments() {
		assertThrows(NullPointerException.class, () -> Base64.encodeBytes(null));
		assertThrows(IllegalArgumentException.class, () -> Base64.encodeBytes(new byte[3], -1, 2));
		assertThrows(IllegalArgumentException.class, () -> Base64.encodeBytes(new byte[3], 2, 5));
		assertThrows(NullPointerException.class, () -> Base64.encodeBytesToBytes(null, 0, 0, Base64.NO_OPTIONS));
	}

	@Test
	void decode_rejectsInvalidInput() throws IOException {
		assertThrows(IOException.class, () -> Base64.decode("ab!d"));
		assertThrows(NullPointerException.class, () -> Base64.decode((byte[]) null));
		assertThrows(NullPointerException.class, () -> Base64.decode((String) null));
		assertThrows(IllegalArgumentException.class, () -> Base64.decode(new byte[4], 2, 4, Base64.NO_OPTIONS));
		assertThrows(IllegalArgumentException.class, () -> Base64.decode(new byte[4], 0, 3, Base64.NO_OPTIONS));
		assertEquals(0, Base64.decode(new byte[4], 0, 0, Base64.NO_OPTIONS).length);
	}

	@Test
	void decode_ignoresWhitespace() throws IOException {
		assertArrayEquals("Man".getBytes(StandardCharsets.US_ASCII), Base64.decode(" TW\nFu "));
	}

	@Test
	void byteBuffers_encodeToBytesAndToChars() {
		byte[] data = "Hello!".getBytes(StandardCharsets.US_ASCII);
		ByteBuffer encoded = ByteBuffer.allocate(16);
		Base64.encode(ByteBuffer.wrap(data), encoded);
		assertEquals("SGVsbG8h", new String(encoded.array(), 0, encoded.position(), StandardCharsets.US_ASCII));
		CharBuffer chars = CharBuffer.allocate(16);
		Base64.encode(ByteBuffer.wrap(data), chars);
		chars.flip();
		assertEquals("SGVsbG8h", chars.toString());
	}

	@Test
	void serializableObjects_roundTripPlainAndZipped() throws Exception {
		ArrayList<String> list = new ArrayList<>(List.of("a", "b"));
		assertEquals(list, Base64.decodeToObject(Base64.encodeObject(list)));
		assertEquals(list, Base64.decodeToObject(Base64.encodeObject(list, Base64.GZIP)));
		assertEquals(list,
				Base64.decodeToObject(Base64.encodeObject(list), Base64.NO_OPTIONS, getClass().getClassLoader()));
		assertThrows(NullPointerException.class, () -> Base64.encodeObject(null));
	}

	@Test
	void files_encodeAndDecode() throws IOException {
		byte[] data = bytes(300);
		Path raw = Files.write(tempDir.resolve("raw.bin"), data);
		String encoded = Base64.encodeFromFile(raw.toString());
		assertEquals(java.util.Base64.getEncoder().encodeToString(data), encoded.replaceAll("\\s", ""));

		Path encodedFile = tempDir.resolve("enc.txt");
		Base64.encodeToFile(data, encodedFile.toString());
		assertArrayEquals(data, Base64.decodeFromFile(encodedFile.toString()));

		Path decodedFile = tempDir.resolve("dec.bin");
		Base64.decodeToFile(Base64.encodeBytes(data), decodedFile.toString());
		assertArrayEquals(data, Files.readAllBytes(decodedFile));

		Path encodedCopy = tempDir.resolve("enc2.txt");
		Base64.encodeFileToFile(raw.toString(), encodedCopy.toString());
		Path decodedCopy = tempDir.resolve("dec2.bin");
		Base64.decodeFileToFile(encodedCopy.toString(), decodedCopy.toString());
		assertArrayEquals(data, Files.readAllBytes(decodedCopy));

		assertThrows(IOException.class, () -> Base64.decodeFromFile(tempDir.resolve("missing").toString()));
		assertThrows(IOException.class, () -> Base64.encodeFromFile(tempDir.resolve("missing").toString()));
		assertThrows(NullPointerException.class, () -> Base64.encodeToFile(null, encodedFile.toString()));
	}

	@Test
	void streams_encodeAndDecode() throws IOException {
		byte[] data = bytes(200);
		ByteArrayOutputStream encodedOut = new ByteArrayOutputStream();
		try (Base64.OutputStream out = new Base64.OutputStream(encodedOut)) {
			out.write(data, 0, 100);
			for (int i = 100; i < data.length; i++) {
				out.write(data[i]);
			}
		}
		String encoded = encodedOut.toString(StandardCharsets.US_ASCII);
		assertArrayEquals(data, Base64.decode(encoded));

		try (Base64.InputStream in = new Base64.InputStream(new ByteArrayInputStream(encodedOut.toByteArray()))) {
			assertArrayEquals(data, in.readAllBytes());
		}

		try (Base64.InputStream in = new Base64.InputStream(new ByteArrayInputStream(data), Base64.ENCODE)) {
			assertEquals(java.util.Base64.getEncoder().encodeToString(data),
					new String(in.readAllBytes(), StandardCharsets.US_ASCII).replace("\n", ""));
		}

		ByteArrayOutputStream decodedOut = new ByteArrayOutputStream();
		try (Base64.OutputStream out = new Base64.OutputStream(decodedOut, Base64.DECODE)) {
			out.write(Base64.encodeBytes(data).getBytes(StandardCharsets.US_ASCII));
		}
		assertArrayEquals(data, decodedOut.toByteArray());
	}

	@Test
	void outputStream_canSuspendEncoding() throws IOException {
		ByteArrayOutputStream target = new ByteArrayOutputStream();
		try (Base64.OutputStream out = new Base64.OutputStream(target)) {
			out.write("Man".getBytes(StandardCharsets.US_ASCII));
			out.suspendEncoding();
			out.write("<raw>".getBytes(StandardCharsets.US_ASCII));
			out.resumeEncoding();
			out.write("Man".getBytes(StandardCharsets.US_ASCII));
		}
		assertEquals("TWFu<raw>TWFu", target.toString(StandardCharsets.US_ASCII));
	}
}
