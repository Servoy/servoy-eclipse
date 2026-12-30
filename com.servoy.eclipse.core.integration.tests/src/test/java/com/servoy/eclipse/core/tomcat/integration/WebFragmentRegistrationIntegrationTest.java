/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2026 Servoy BV

 This program is free software; you can redistribute it and/or modify it under
 the terms of the GNU Affero General Public License as published by the Free
 Software Foundation; either version 3 of the License, or (at your option) any
 later version.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License for more details.

 You should have received a copy of the GNU Affero General Public License along
 with this program; if not, see http://www.gnu.org/licenses or write to the Free
 Software Foundation,Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301
*/

package com.servoy.eclipse.core.tomcat.integration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.integration.support.TestUtilitiesClass;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;

/**
 * The servlets and filters that the Developer Tomcat registers from the
 * META-INF/web-fragment.xml files of j2db_server, servoy_ngclient
 * and servoy_mcp (SVY-22029): com.servoy.eclipse.core.tomcat.BundlesProvider
 * names the bundles, org.apache.tomcat.starter.TomcatStartStop
 * reads their fragments and registers what they declare in the ROOT context.
 * Each request below reaches a servlet or filter that is only
 * declared in such a fragment (no annotation, no IServicesProvider entry, and
 * the Developer ROOT web.xml of the test install has no
 * servlets or still declares servoy_web_services with the same class), and
 * asserts an answer that only that servlet or filter gives, so
 * a missing registration shows as the container's 404 of an unmapped path
 * instead.
 */
@SuppressWarnings("nls")
class WebFragmentRegistrationIntegrationTest {
	private static final long WAIT_MS = 60_000;

	private static HttpClient client;
	private static String base;

	@BeforeAll
	static void waitForTheDeveloperTomcat() throws Exception {
		TestUtilitiesClass.waitForAppServer();
		int port = ApplicationServerRegistry.get().getWebServerPort();
		assertTrue(port > 0, "the developer has no web server port: " + port);
		base = "http://localhost:" + port;
		client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
				.followRedirects(HttpClient.Redirect.NEVER).build();
		// the ROOT context gets the fragment registrations after the host has started:
		// wait until the web services servlet answers
		TestUtilitiesClass.pumpEventsUntil(WAIT_MS,
				() -> assertEquals(200, send("GET", "/servoy-service/").statusCode(), "Tomcat is not serving yet"));
	}

	private static HttpResponse<String> send(String method, String path) {
		try {
			return client.send(HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(30))
					.method(method, HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
		} catch (IOException e) {
			throw new AssertionError(method + " " + path + " failed: " + e, e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return fail("interrupted");
		}
	}

	private static String contentType(HttpResponse<String> response) {
		return response.headers().firstValue("Content-Type").orElse("");
	}

	@Test
	void theAdminApiWithoutATokenIs401_fromTheFragmentFilterInFrontOfTheFragmentServlet() {
		HttpResponse<String> response = send("GET", "/servoy-admin/api/server");

		assertAll(() -> assertEquals(401, response.statusCode(), response.body()),
				() -> assertTrue(response.headers().firstValue("WWW-Authenticate").orElse("").startsWith("Bearer"),
						response.headers().toString()),
				() -> assertTrue(response.body().contains("\"unauthorized\""), response.body()));
	}

	@Test
	void theWebServicesServletOfTheJ2dbServerFragmentServesServoyService() {
		// not 404 (unmapped) and not 500 (an old ROOT web.xml entry whose class cannot
		// be loaded): the fragment's servlet answers
		HttpResponse<String> response = send("GET", "/servoy-service/");

		assertAll(() -> assertEquals(200, response.statusCode(), response.body()),
				() -> assertTrue(contentType(response).startsWith("text/html"), contentType(response)),
				() -> assertTrue(response.body().contains("Servoy web services"), response.body()));
	}

	@Test
	void theComponentsModuleGeneratorOfTheNgclientFragmentServesItsScript() {
		HttpResponse<String> response = send("GET", "/js/servoy-components.js");

		assertAll(() -> assertEquals(200, response.statusCode(), response.body()),
				() -> assertTrue(contentType(response).startsWith("text/javascript"), contentType(response)));
	}

	@Test
	void theClientFunctionsServletOfTheNgclientFragmentIsMapped() {
		// a GET without a client in the session answers 404 from the servlet itself,
		// which looks like an unmapped path. The servlet only
		// implements GET, so a POST is 405 from HttpServlet; on an unmapped path the
		// default servlet would answer the POST with 404.
		HttpResponse<String> response = send("POST", "/clientfunctions.js");

		assertEquals(405, response.statusCode(), response.body());
	}

	@Test
	void theMcpServletOfTheMcpFragmentAsksForTheSolution() {
		HttpResponse<String> response = send("GET", "/mcp/");

		assertAll(() -> assertEquals(404, response.statusCode(), response.body()),
				() -> assertTrue(contentType(response).startsWith("application/json"), contentType(response)),
				() -> assertTrue(response.body().contains("Name the solution"), response.body()));
	}
}
