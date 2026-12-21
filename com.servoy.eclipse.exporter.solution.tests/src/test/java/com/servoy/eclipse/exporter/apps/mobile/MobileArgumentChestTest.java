package com.servoy.eclipse.exporter.apps.mobile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.mobile.exporter.MobileExporter;

class MobileArgumentChestTest
{
	private final ByteArrayOutputStream out = new ByteArrayOutputStream();
	private PrintStream originalOut;

	@BeforeEach
	void captureOut()
	{
		originalOut = System.out;
		System.setOut(new PrintStream(out, true));
	}

	@AfterEach
	void restoreOut()
	{
		System.setOut(originalOut);
	}

	@Test
	void defaults()
	{
		MobileArgumentChest c = new MobileArgumentChest(new String[] { "-s", "sol", "-o", "out" });
		assertFalse(c.isInvalid());
		assertEquals(MobileExporter.DEFAULT_SYNC_TIMEOUT, c.getSyncTimeout());
		assertNull(c.getServiceSolutionName());
		assertTrue(c.shouldExportUsingDbiFileInfoOnly());
	}

	@Test
	void serverUrlServiceSolutionAndTimeoutAreRead()
	{
		MobileArgumentChest c = new MobileArgumentChest(
			new String[] { "-s", "sol", "-o", "out", "-server_url", "http://host:8080", "-service_solution", "svc", "-sync_timeout", "99" });
		assertFalse(c.isInvalid());
		assertEquals("http://host:8080", c.getServerURL());
		assertEquals("svc", c.getServiceSolutionName());
		assertEquals(99, c.getSyncTimeout());
	}

	@Test
	void timeoutBelowOneIsCorrected()
	{
		MobileArgumentChest c = new MobileArgumentChest(new String[] { "-s", "sol", "-o", "out", "-sync_timeout", "0" });
		assertEquals(1, c.getSyncTimeout());
		assertTrue(out.toString().contains("Sync timeout < 1. Corrected to 1."));
	}

	@Test
	void timeoutNotANumberIsInvalid()
	{
		MobileArgumentChest c = new MobileArgumentChest(new String[] { "-s", "sol", "-o", "out", "-sync_timeout", "abc" });
		assertTrue(c.isInvalid());
		assertTrue(out.toString().contains("is not an integer value"));
	}

	@Test
	void timeoutWithoutValueIsInvalid()
	{
		MobileArgumentChest c = new MobileArgumentChest(new String[] { "-s", "sol", "-o", "out", "-sync_timeout" });
		assertTrue(c.isInvalid());
		assertTrue(out.toString().contains("Sync timeout was not specified"));
	}

	@Test
	void serverUrlWithoutValueIsInvalid()
	{
		MobileArgumentChest c = new MobileArgumentChest(new String[] { "-s", "sol", "-o", "out", "-server_url" });
		assertTrue(c.isInvalid());
	}

	@Test
	void helpMessageListsMobileOptionsWithoutDbi()
	{
		String help = new MobileArgumentChest(new String[0]).getHelpMessage();
		assertTrue(help.contains("-server_url <url>"));
		assertTrue(help.contains("-service_solution"));
		assertTrue(help.contains("-sync_timeout <seconds>"));
		assertFalse(help.contains("-dbi"));
	}
}
