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

package com.servoy.eclipse.designer.rfb.tests.plainjunit.startup;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Collections;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.rfb.endpoint.EditorContentEndpoint;
import com.servoy.eclipse.designer.rfb.endpoint.EditorEndpoint;
import com.servoy.eclipse.designer.rfb.endpoint.EditorHttpSession;
import com.servoy.eclipse.designer.rfb.endpoint.FormTemplateHttpEndpoint;
import com.servoy.eclipse.designer.rfb.startup.DesignerFilter;
import com.servoy.eclipse.designer.rfb.startup.EditorContentFilter;
import com.servoy.eclipse.designer.rfb.startup.ResourcesServlet;
import com.servoy.eclipse.designer.rfb.startup.ServicesProvider;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The web parts the designer registers in the developer's tomcat: which classes {@link ServicesProvider} reports, how {@link ResourcesServlet}
 * serves the rfb resources of the bundle, the global {@link EditorHttpSession} and the urls {@link EditorContentFilter} lets pass.
 */
class DesignerWebResourcesTest
{
	@Test
	@DisplayName("the servlets, filters and websocket endpoints are reported for the root context only")
	void servicesProvider()
	{
		Set<Class< ? >> root = new ServicesProvider().getAnnotatedClasses("");

		assertAll(() -> assertEquals(Set.of(ResourcesServlet.class, EditorContentFilter.class, EditorEndpoint.class, EditorContentEndpoint.class,
			FormTemplateHttpEndpoint.class, DesignerFilter.class), root), () -> assertNull(new ServicesProvider().getAnnotatedClasses("/solutions")));
	}

	/** collects what the servlet writes */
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

	private static final class TestServlet extends ResourcesServlet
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
		when(request.getServletPath()).thenReturn("/rfb");
		when(request.getPathInfo()).thenReturn(pathInfo);
		when(Long.valueOf(request.getDateHeader("If-Modified-Since"))).thenReturn(Long.valueOf(-1));
		return request;
	}

	@Test
	@DisplayName("a resource of the bundle is served with its type and content, the root is index.html, a missing one is a 404")
	void resourcesServlet() throws Exception
	{
		HttpServletResponse response = mock(HttpServletResponse.class);
		CollectingStream out = new CollectingStream();
		when(response.getOutputStream()).thenReturn(out);
		byte[] expected;
		try (InputStream in = ResourcesServlet.class.getResourceAsStream("/rfb/angular/index.html"))
		{
			expected = in.readAllBytes();
		}

		new TestServlet().get(request("/angular/index.html"), response);
		HttpServletResponse missing = mock(HttpServletResponse.class);
		new TestServlet().get(request("/angular/nothing-here.js"), missing);

		assertAll(() -> assertArrayEquals(expected, out.bytes.toByteArray()), () -> verify(response).setContentType("text/html"),
			() -> verify(response).setContentLength(expected.length), () -> verify(missing).sendError(HttpServletResponse.SC_NOT_FOUND));
	}

	@Test
	@DisplayName("a path that climbs out of rfb is not served")
	void resourcesServletOutside() throws Exception
	{
		HttpServletResponse response = mock(HttpServletResponse.class);

		new TestServlet().get(request("/../com/servoy/eclipse/designer/rfb/startup/ResourcesServlet.class"), response);

		assertAll(() -> verify(response, never()).getOutputStream(), () -> verify(response, never()).sendError(HttpServletResponse.SC_NOT_FOUND));
	}

	@Test
	@DisplayName("the editor session is one shared instance with attributes until it is invalidated, then a new one starts")
	void editorHttpSession()
	{
		EditorHttpSession session = EditorHttpSession.getInstance();
		session.setAttribute("a", "1");
		session.setAttribute("b", "2");
		session.removeAttribute("b");
		String id = session.getId();
		Set<String> names = Set.copyOf(Collections.list(session.getAttributeNames()));
		boolean same = session == EditorHttpSession.getInstance();

		session.invalidate();
		EditorHttpSession next = EditorHttpSession.getInstance();

		assertAll(() -> org.junit.jupiter.api.Assertions.assertTrue(same), () -> assertEquals("1", session.getAttribute("a")), () -> assertEquals(Set.of("a"), names),
			() -> org.junit.jupiter.api.Assertions.assertNotEquals(id, next.getId()), () -> assertNull(next.getAttribute("a")), () -> assertSame(next, EditorHttpSession.getInstance()));
		next.invalidate();
	}

	@Test
	@DisplayName("editor-content.html without a form name and any other url go on to the next filter")
	void editorContentFilterPasses() throws Exception
	{
		FilterChain chain = mock(FilterChain.class);
		HttpServletRequest noForm = mock(HttpServletRequest.class);
		when(noForm.getRequestURI()).thenReturn("/rfb/angular/content/editor-content.html");
		when(noForm.getParameter("s")).thenReturn("sol");
		HttpServletRequest other = mock(HttpServletRequest.class);
		when(other.getRequestURI()).thenReturn("/solutions/sol/index.html");
		HttpServletResponse response = mock(HttpServletResponse.class);

		new EditorContentFilter().doFilter(noForm, response, chain);
		new EditorContentFilter().doFilter(other, response, chain);

		assertAll(() -> verify(chain).doFilter(noForm, response), () -> verify(chain).doFilter(other, response),
			() -> verify(response, never()).getWriter(), () -> verify(chain, org.mockito.Mockito.times(2)).doFilter(any(), any()));
	}
}
