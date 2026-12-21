package com.servoy.eclipse.cypress.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** {@link CypressToolchain#formatBinaryNotInstalled} and the proxy variable lookup it uses. */
class CypressToolchainBinaryNotInstalledTest
{
	private static final List<String> INSTALL = List.of("node", "cypress", "install");
	private static final List<String> VERIFY = List.of("node", "cypress", "verify");
	private static final Path CACHE = Path.of("cache-dir");

	@Test
	void reportsBothCommandsTheCacheAndBothOutputs()
	{
		String message = CypressToolchain.formatBinaryNotInstalled(INSTALL, "downloaded nothing", VERIFY, 7, CACHE, "binary missing", Map.of());
		assertTrue(message.startsWith("Error: Cypress binary install did not produce a usable binary."), message);
		assertTrue(message.contains("'cypress verify' still failed (exit code 7)"), message);
		assertTrue(message.contains("Install command: node cypress install\n"), message);
		assertTrue(message.contains("Verify command: node cypress verify\n"), message);
		assertTrue(message.contains("Cypress cache folder: cache-dir\n"), message);
		assertTrue(message.contains("Install output (last lines):\ndownloaded nothing"), message);
		assertTrue(message.contains("Verify output (last lines):\nbinary missing"), message);
		assertFalse(message.contains("Hint:"), message);
	}

	@Test
	void leavesOutEmptyOutputs()
	{
		String message = CypressToolchain.formatBinaryNotInstalled(INSTALL, null, VERIFY, 1, CACHE, "", Map.of());
		assertFalse(message.contains("Install output"), message);
		assertFalse(message.contains("Verify output"), message);
	}

	@Test
	void hintsWhenTheBinaryDownloadIsSwitchedOff()
	{
		String message = CypressToolchain.formatBinaryNotInstalled(INSTALL, "", VERIFY, 1, CACHE, "", Map.of("CYPRESS_INSTALL_BINARY", "0"));
		assertTrue(message.contains("Hint: CYPRESS_INSTALL_BINARY=0 is set"), message);
	}

	@Test
	void namesTheConfiguredProxyVariablesButNotTheirValues()
	{
		Map<String, String> env = new HashMap<>();
		env.put("HTTPS_PROXY", "http://user:secret@proxy:8080");
		String message = CypressToolchain.formatBinaryNotInstalled(INSTALL, "", VERIFY, 1, CACHE, "", env);
		assertTrue(message.contains("The proxy variable(s) HTTPS_PROXY are set for this run"), message);
		assertTrue(message.contains("Check your proxy settings"), message);
		assertFalse(message.contains("secret"), message);
	}

	@Test
	void hintsAtTheNetworkWhenTheOutputLooksLikeANetworkProblem()
	{
		String message = CypressToolchain.formatBinaryNotInstalled(INSTALL, "getaddrinfo ENOTFOUND download.cypress.io", VERIFY, 1, CACHE, "", Map.of());
		assertTrue(message.contains("Hint: the Cypress binary could not be downloaded. Check your proxy settings"), message);
		assertFalse(message.contains("The proxy variable(s)"), message);
	}

	@Test
	void configuredProxyVariables_ignoresBlankAndUnrelatedVariables()
	{
		Map<String, String> env = new HashMap<>();
		env.put("http_proxy", "http://p:1");
		env.put("HTTPS_PROXY", "  ");
		env.put("NO_PROXY", "localhost");
		env.put("PATH", "x");
		assertEquals(List.of("http_proxy"), CypressToolchain.configuredProxyVariables(env));
	}
}
