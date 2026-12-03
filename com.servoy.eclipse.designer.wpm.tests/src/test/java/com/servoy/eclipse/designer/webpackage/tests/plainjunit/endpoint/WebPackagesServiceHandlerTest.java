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

package com.servoy.eclipse.designer.webpackage.tests.plainjunit.endpoint;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.webpackage.endpoint.GetAllInstalledPackages;
import com.servoy.eclipse.designer.webpackage.endpoint.IDeveloperService;
import com.servoy.eclipse.designer.webpackage.endpoint.WebPackagesServiceHandler;
import com.servoy.eclipse.designer.webpackage.endpoint.WpmTestAccess;

/**
 * {@link WebPackagesServiceHandler}: a message from the web package manager page goes to the service of its method, and the answer is wrapped
 * for the page: the result under its method, an install error under installError, an empty package list as contentNotAvailable, and a
 * successful install reloads the packages.
 */
class WebPackagesServiceHandlerTest
{
	private GetAllInstalledPackages packages;
	private IDeveloperService install;
	private IDeveloperService other;
	private WebPackagesServiceHandler handler;

	@BeforeEach
	void setUp()
	{
		packages = mock(GetAllInstalledPackages.class);
		install = mock(IDeveloperService.class);
		other = mock(IDeveloperService.class);
		Map<String, IDeveloperService> services = new HashMap<>();
		services.put(GetAllInstalledPackages.CLIENT_SERVER_METHOD, packages);
		services.put("install", install);
		services.put("getRepositories", other);
		handler = WpmTestAccess.serviceHandler(services);
	}

	private static String message(String method)
	{
		return new JSONObject().put("method", method).put("name", "pkg").toString();
	}

	@Test
	@DisplayName("the result of a service is sent back under its method, and the service gets the whole message")
	void result()
	{
		when(other.executeMethod(any())).thenReturn(new JSONArray().put("Servoy Default"));

		JSONObject answer = new JSONObject(handler.handleMessage(message("getRepositories")));

		assertAll(() -> assertEquals("getRepositories", answer.getString("method")),
			() -> assertEquals("[\"Servoy Default\"]", answer.getJSONArray("result").toString()),
			() -> verify(other).executeMethod(org.mockito.ArgumentMatchers.argThat(m -> "pkg".equals(m.getString("name")))));
	}

	@Test
	@DisplayName("an install without an answer reloads the packages and sends nothing, an answer from install is an install error")
	void install()
	{
		String nothing = handler.handleMessage(message("install"));
		verify(packages).reloadPackages();

		when(install.executeMethod(any())).thenReturn("the zip is broken");
		JSONObject error = new JSONObject(handler.handleMessage(message("install")));

		assertAll(() -> assertNull(nothing), () -> assertEquals(GetAllInstalledPackages.INSTALL_ERROR_METHOD, error.getString("method")),
			() -> org.junit.jupiter.api.Assertions.assertFalse(error.has("result")));
	}

	@Test
	@DisplayName("an empty package list is sent as content not available, a full one as the list; other services without an answer send nothing")
	void packageList()
	{
		when(packages.executeMethod(any())).thenReturn(new JSONArray());
		JSONObject empty = new JSONObject(handler.handleMessage(message(GetAllInstalledPackages.CLIENT_SERVER_METHOD)));
		when(packages.executeMethod(any())).thenReturn(new JSONArray().put(new JSONObject().put("name", "pkg")));
		JSONObject full = new JSONObject(handler.handleMessage(message(GetAllInstalledPackages.CLIENT_SERVER_METHOD)));
		String fromOther = handler.handleMessage(message("getRepositories"));

		assertAll(() -> assertEquals(GetAllInstalledPackages.CONTENT_NOT_AVAILABLE_METHOD, empty.getString("method")),
			() -> assertEquals(GetAllInstalledPackages.CLIENT_SERVER_METHOD, full.getString("method")),
			() -> assertEquals("pkg", full.getJSONArray("result").getJSONObject(0).getString("name")), () -> assertNull(fromOther),
			() -> verify(packages, never()).reloadPackages());
	}

	@Test
	@DisplayName("dispose disposes every service")
	void dispose()
	{
		handler.dispose();

		assertAll(() -> verify(packages).dispose(), () -> verify(install).dispose(), () -> verify(other).dispose());
	}
}
