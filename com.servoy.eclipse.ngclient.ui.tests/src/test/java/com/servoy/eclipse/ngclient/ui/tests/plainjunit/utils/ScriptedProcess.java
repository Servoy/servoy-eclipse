package com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Mock {@link Process} instances with a scripted output and exit code, so the
 * run commands can be tested without starting an OS process.
 */
public final class ScriptedProcess {
	private ScriptedProcess() {
	}

	/**
	 * A process that already printed {@code output} and ended with
	 * {@code exitCode}.
	 */
	public static Process finished(int exitCode, String output) {
		Process process = mock(Process.class);
		when(process.getInputStream()).thenReturn(new ByteArrayInputStream(output.getBytes(StandardCharsets.UTF_8)));
		try {
			when(process.waitFor()).thenReturn(exitCode);
			when(process.waitFor(anyLong(), any(TimeUnit.class))).thenReturn(true);
		} catch (InterruptedException e) {
			throw new IllegalStateException(e);
		}
		when(process.exitValue()).thenReturn(exitCode);
		return process;
	}

	/**
	 * An output stream that blocks on read until the latch is released and then
	 * reports end of stream.
	 */
	public static InputStream blockingUntil(CountDownLatch latch) {
		return new InputStream() {
			@Override
			public int read() throws IOException {
				try {
					if (!latch.await(30, TimeUnit.SECONDS)) {
						throw new IOException("the process output was never released");
					}
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					throw new IOException(e);
				}
				return -1;
			}
		};
	}
}
