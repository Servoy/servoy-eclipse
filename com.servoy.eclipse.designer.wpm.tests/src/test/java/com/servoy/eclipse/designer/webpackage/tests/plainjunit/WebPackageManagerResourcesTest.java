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

package com.servoy.eclipse.designer.webpackage.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.webpackage.ServicesProvider;
import com.servoy.eclipse.designer.webpackage.WebPackageManagerResourcesServlet;
import com.servoy.eclipse.designer.webpackage.endpoint.WebPackageManagerEndpoint;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The web parts of the web package manager in the developer's tomcat: the classes {@link ServicesProvider} reports and how
 * {@link WebPackageManagerResourcesServlet} serves the built page of the bundle.
 */
class WebPackageManagerResourcesTest
{
	private static final class CollectingStream extends ServletOutputStream
	{
		final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

		@Override
		public void write(int b)
		{
			bytes.write(b);
		}

		@Override
		public boolean isReady()
		{
			return true;
		}

		@Override
		public void setWriteListener(WriteListener writeListener)
		{
		}
	}

	private static final class TestServlet extends WebPackageManagerResourcesServlet
	{
		private static final long serialVersionUID = 1L;

		void get(HttpServletRequest request, HttpServletResponse response) throws Exception
		{
			doGet(request, response);
		}
	}

	private static HttpServletRequest request(String pathInfo)
	{
		HttpServletRequest request = mock(HttpServletRequest.class);
		when(request.getServletPath()).thenReturn("/wpm");
		when(request.getPathInfo()).thenReturn(pathInfo);
		return request;
	}

	@Test
	@DisplayName("the servlet and the websocket endpoint are reported for the root context only")
	void servicesProvider()
	{
		assertAll(() -> assertEquals(Set.of(WebPackageManagerResourcesServlet.class, WebPackageManagerEndpoint.class),
			new ServicesProvider().getAnnotatedClasses("")), () -> assertNull(new ServicesProvider().getAnnotatedClasses("/solutions")));
	}

	@Test
	@DisplayName("the root is the index.html of the bundle, served with its type and length; a missing file and a path outside wpm are a 404")
	void servesPage() throws Exception
	{
		HttpServletResponse response = mock(HttpServletResponse.class);
		CollectingStream out = new CollectingStream();
		when(response.getOutputStream()).thenReturn(out);
		byte[] expected;
		try (InputStream in = WebPackageManagerResourcesServlet.class.getResourceAsStream("/wpm/index.html"))
		{
			expected = in.readAllBytes();
		}
		HttpServletResponse missing = mock(HttpServletResponse.class);
		HttpServletResponse outside = mock(HttpServletResponse.class);

		new TestServlet().get(request("/"), response);
		new TestServlet().get(request("/nothing-here.js"), missing);
		new TestServlet().get(request("/../com/servoy/eclipse/designer/webpackage/ServicesProvider.class"), outside);

		assertAll(() -> assertArrayEquals(expected, out.bytes.toByteArray()), () -> verify(response).setContentType("text/html"),
			() -> verify(response).setContentLength(expected.length), () -> verify(missing).sendError(HttpServletResponse.SC_NOT_FOUND),
			() -> verify(outside).sendError(HttpServletResponse.SC_NOT_FOUND), () -> verify(outside, never()).getOutputStream());
	}
}
