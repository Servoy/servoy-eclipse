package com.servoy.eclipse.cypress.headless;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CypressFormTestRunnerTest
{
	@TempDir
	Path tempDir;

	private final CypressFormTestRunner runner = new CypressFormTestRunner();

	private String captureStdout(Runnable action)
	{
		PrintStream original = System.out;
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
		try
		{
			action.run();
		}
		finally
		{
			System.setOut(original);
		}
		return buffer.toString(StandardCharsets.UTF_8);
	}

	@Test
	void mask_hidesAllButTheFirstFourCharacters()
	{
		assertEquals("ABCD-****-****-****", CypressFormTestRunner.mask("ABCD-1234-5678-9012"));
	}

	@Test
	void mask_hidesShortOrMissingCodesCompletely()
	{
		assertEquals("****", CypressFormTestRunner.mask(null));
		assertEquals("****", CypressFormTestRunner.mask("abc"));
	}

	@Test
	void printSummary_countsPassedFailedAndErroredResults()
	{
		List<FormTestResult> results = List.of(new FormTestResult("a", true, false, "o", "s", 1), new FormTestResult("b", true, false, "o", "s", 1),
			new FormTestResult("c", false, false, "o", "s", 1), new FormTestResult("d", false, true, "o", "s", 1));
		String printed = captureStdout(() -> runner.printSummary(results));
		assertTrue(printed.contains("Total:   4"), printed);
		assertTrue(printed.contains("Passed:  2"), printed);
		assertTrue(printed.contains("Failed:  1"), printed);
		assertTrue(printed.contains("Errors:  1"), printed);
	}

	@Test
	void writeReport_writesTheJUnitXmlIntoTheOutputDirectory()
	{
		Path outputDir = tempDir.resolve("results");
		CypressFormTestArgumentChest configuration = new CypressFormTestArgumentChest(new String[] { "-o", "out", "-outputDir", outputDir.toString() });
		String printed = captureStdout(() -> runner.writeReport(configuration, List.of(new FormTestResult("a", true, false, "o", "s", 1))));
		assertTrue(Files.isDirectory(outputDir));
		assertTrue(printed.contains("JUnit XML report written to: " + outputDir.toAbsolutePath()), printed);
		try (var files = Files.list(outputDir))
		{
			assertEquals(1, files.filter(p -> p.getFileName().toString().endsWith(".xml")).count());
		}
		catch (IOException e)
		{
			throw new AssertionError(e);
		}
	}

	@Test
	void isHttpServing_trueWhenAServerAnswers() throws Exception
	{
		try (ServerSocket server = new ServerSocket(0))
		{
			Thread responder = new Thread(() -> {
				try (Socket client = server.accept())
				{
					client.getInputStream().read(new byte[1024]);
					client.getOutputStream().write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
					client.getOutputStream().flush();
				}
				catch (IOException e)
				{
					// the assertion below reports the failure
				}
			});
			responder.setDaemon(true);
			responder.start();
			assertTrue(runner.isHttpServing(server.getLocalPort()));
			responder.join(5000);
		}
	}

	@Test
	void isHttpServing_falseWhenNothingListens() throws Exception
	{
		int freePort;
		try (ServerSocket socket = new ServerSocket(0))
		{
			freePort = socket.getLocalPort();
		}
		assertFalse(runner.isHttpServing(freePort));
	}
}
