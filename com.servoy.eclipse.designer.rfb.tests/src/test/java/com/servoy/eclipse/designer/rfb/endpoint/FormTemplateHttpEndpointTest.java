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

package com.servoy.eclipse.designer.rfb.endpoint;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;


import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * {@link FormTemplateHttpEndpoint}: /formtemplate/&lt;form&gt;.html serves the built Angular index.html with the form state, the component specs
 * and the solution style sheets injected before &lt;/body&gt;, and answers 503, 404 or 500 (with the cause) when it cannot. The headless content
 * is a mock and the index.html is a temporary file.
 */
class FormTemplateHttpEndpointTest
{
	@TempDir
	File directory;

	private HeadlessFormTemplateContent content;
	private File index;
	private HttpServletResponse response;
	private StringWriter written;

	@BeforeEach
	void setUp() throws IOException
	{
		content = mock(HeadlessFormTemplateContent.class);
		doReturn(new String[0]).when(content).getSolutionStyleSheetPaths();
		index = new File(directory, "index.html");
		Files.writeString(index.toPath(), "<html><head><base href=\"/\"></head><body><app-root></app-root></body></html>", StandardCharsets.UTF_8);
		response = mock(HttpServletResponse.class);
		written = new StringWriter();
		when(response.getWriter()).thenReturn(new PrintWriter(written, true));
	}

	/** an endpoint that takes its content from the given object and its index.html from the test */
	private FormTemplateHttpEndpoint endpoint()
	{
		return new FormTemplateHttpEndpoint(content)
		{
			@Override
			protected File getAngularIndexFile()
			{
				return index;
			}
		};
	}

	private void get(String uri, String sampleData, FilterChain chain) throws Exception
	{
		HttpServletRequest request = mock(HttpServletRequest.class);
		when(request.getRequestURI()).thenReturn(uri);
		when(request.getParameter("sampleData")).thenReturn(sampleData);
		endpoint().doFilter(request, response, chain);
	}

	@Test
	@DisplayName("the page holds the form name, the sample data flag, the form state and specs as json blobs and a link per style sheet")
	void page() throws Exception
	{
		doReturn("{\"orders\":{\"text\":\"</script>\"}}").when(content).getFormDataJS("orders", true);
		doReturn("{\"pkg-grid\":{}}").when(content).getComponentSpecsJSON("orders");
		doReturn(new String[] { "resources/fs/sol/main.css?t=1", "resources/fs/sol/a&b.css" }).when(content).getSolutionStyleSheetPaths();

		get("/formtemplate/orders.html", null, mock(FilterChain.class));

		String page = written.toString();
		assertAll(() -> assertTrue(page.startsWith("<html><head><base href=\"/\"></head><body><app-root></app-root>"), page),
			() -> assertTrue(page.endsWith("</body></html>"), page),
			() -> assertTrue(page.contains("<script>window.formtemplateName = \"orders\";</script>"), page),
			() -> assertTrue(page.contains("<script>window.formtemplateSampleData = true;</script>"), page),
			() -> assertTrue(page.contains("<script id=\"svy-formtemplate-formstate\" type=\"application/json\">{\"orders\":{\"text\":\"\\u003c/script>\"}}</script>"), page),
			() -> assertTrue(page.contains("<script id=\"svy-formtemplate-specs\" type=\"application/json\">{\"pkg-grid\":{}}</script>"), page),
			() -> assertTrue(page.indexOf("main.css") < page.indexOf("a&amp;b.css"), page),
			() -> assertTrue(page.contains("<link rel=\"stylesheet\" svy-stylesheet=\"resources/fs/sol/a&amp;b.css\" href=\"resources/fs/sol/a&amp;b.css\">"), page),
			() -> verify(response).setContentType("text/html"), () -> verify(response).setHeader(eq("Cache-Control"), anyString()));
	}

	@Test
	@DisplayName("sampleData=false asks for the bare form state, a form without specs gets no specs blob, a quote in the name is escaped")
	void bareFormAndNoSpecs() throws Exception
	{
		doReturn("{}").when(content).getFormDataJS("o\"rders", false);

		get("/formtemplate/o\"rders.html", "FALSE", mock(FilterChain.class));

		String page = written.toString();
		assertAll(() -> assertTrue(page.contains("<script>window.formtemplateSampleData = false;</script>"), page),
			() -> assertTrue(page.contains("window.formtemplateName = \"o\\\"rders\";"), page),
			() -> org.junit.jupiter.api.Assertions.assertFalse(page.contains("svy-formtemplate-specs"), page));
	}

	@Test
	@DisplayName("an index without a body end gets the content appended")
	void noBodyEnd() throws Exception
	{
		Files.writeString(index.toPath(), "<app-root></app-root>", StandardCharsets.UTF_8);
		doReturn("{}").when(content).getFormDataJS("orders", true);

		get("/formtemplate/orders.html", null, mock(FilterChain.class));

		assertTrue(written.toString().startsWith("<app-root></app-root><script>window.formtemplateName"), written.toString());
	}

	@Test
	@DisplayName("a form that is not found is a 404, an Angular client that is not built is a 503")
	void notFoundAndNotBuilt() throws Exception
	{
		get("/formtemplate/missing.html", null, mock(FilterChain.class));
		verify(response).sendError(HttpServletResponse.SC_NOT_FOUND, "Form not found: missing");

		index.delete();
		get("/formtemplate/missing.html", null, mock(FilterChain.class));
		verify(response).sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Angular resources are not built yet");
	}

	@Test
	@DisplayName("a form state that fails is a 500 whose message names the form, the exception, its root cause and where it was thrown")
	void failure() throws Exception
	{
		IllegalStateException root = new IllegalStateException("no spec for pkg-grid");
		doThrow(new IOException("generation failed\nline two", root)).when(content).getFormDataJS("orders", true);

		get("/formtemplate/orders.html", null, mock(FilterChain.class));

		ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
		verify(response).sendError(eq(HttpServletResponse.SC_INTERNAL_SERVER_ERROR), message.capture());
		String text = message.getValue();
		assertAll(
			() -> assertTrue(text.startsWith(
				"Can't render form template: orders - IOException: generation failed line two (caused by IllegalStateException: no spec for pkg-grid) at "),
				text),
			() -> assertTrue(text.contains(getClass().getName()), text), () -> org.junit.jupiter.api.Assertions.assertFalse(text.contains("\n"), text));
	}

	@Test
	@DisplayName("a very long failure message is cut at 500 characters")
	void longFailure() throws Exception
	{
		doThrow(new IllegalStateException("x".repeat(800))).when(content).getFormDataJS("orders", true);

		get("/formtemplate/orders.html", null, mock(FilterChain.class));

		ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
		verify(response).sendError(eq(HttpServletResponse.SC_INTERNAL_SERVER_ERROR), message.capture());
		assertEquals("Can't render form template: orders - ".length() + 503, message.getValue().length());
	}

	@Test
	@DisplayName("other urls, and other files under formtemplate, go on to the next filter")
	void otherUrls() throws Exception
	{
		FilterChain chain = mock(FilterChain.class);

		get("/designer/palette", null, chain);
		get("/formtemplate/main.js", null, chain);

		assertAll(() -> verify(chain, org.mockito.Mockito.times(2)).doFilter(org.mockito.ArgumentMatchers.any(), eq(response)),
			() -> verify(content, never()).getFormDataJS(anyString(), org.mockito.ArgumentMatchers.anyBoolean()),
			() -> assertEquals("", written.toString()));
	}
}
