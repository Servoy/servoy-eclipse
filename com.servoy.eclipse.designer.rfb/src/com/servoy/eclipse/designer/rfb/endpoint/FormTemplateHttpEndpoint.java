/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2025 Servoy BV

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

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.apache.commons.text.StringEscapeUtils;

import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.j2db.util.Debug;
import com.servoy.j2db.util.HTTPUtils;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Stateless HTTP filter for the form-template render route (SVY-21460).
 *
 * <p>Serves the form-template page statelessly (no clientnr, no solution in the URL, no websocket,
 * no session); the active editing flattened solution is always used and form names are unique:
 * <ul>
 * <li><b>{@code /formtemplate/<formname>.html}</b> - the compiled Angular {@code index.html} with the
 * form-state JSON and the component client-side specs JSON injected inline as
 * {@code <script type="application/json">} blobs, one {@code <link rel="stylesheet">} per solution/module
 * stylesheet (the same relative resource URLs, in the same order, the runtime NG client and the form
 * designer use - so the browser applies the identical cascade and {@code @import} rules keep working),
 * and a {@code window.formtemplateName} marker so the Angular route knows which form to render.</li>
 * </ul>
 *
 * @author Servoy
 */
@WebFilter(urlPatterns = { "/formtemplate/*" })
@SuppressWarnings("nls")
public class FormTemplateHttpEndpoint implements Filter
{
	private static final String FORM_TEMPLATE_PATH = "/formtemplate/";

	private final HeadlessFormTemplateContent content;

	public FormTemplateHttpEndpoint()
	{
		this(new HeadlessFormTemplateContent());
	}

	/**
	 * An endpoint that takes its form state, specs and style sheets from the given content (a plain unit test passes a stub).
	 */
	FormTemplateHttpEndpoint(HeadlessFormTemplateContent content)
	{
		this.content = content;
	}

	@Override
	public void init(FilterConfig filterConfig) throws ServletException
	{
	}

	@Override
	public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException
	{
		HttpServletRequest httpServletRequest = (HttpServletRequest)request;
		HttpServletResponse httpServletResponse = (HttpServletResponse)response;
		String requestURI = httpServletRequest.getRequestURI();

		int idx = requestURI.indexOf(FORM_TEMPLATE_PATH);
		if (idx < 0)
		{
			chain.doFilter(request, response);
			return;
		}

		String resource = requestURI.substring(idx + FORM_TEMPLATE_PATH.length());
		HTTPUtils.setNoCacheHeaders(httpServletResponse);

		if (resource.endsWith(".html"))
		{
			String formName = resource.substring(0, resource.length() - ".html".length());
			// SVY-21610: sample data is ON by default - a render of an empty form is rarely what the caller wants.
			// Pass ?sampleData=false to inspect the bare component chrome instead.
			boolean sampleData = !"false".equalsIgnoreCase(httpServletRequest.getParameter("sampleData"));
			writeFormTemplatePage(httpServletResponse, formName, sampleData);
			return;
		}

		chain.doFilter(request, response);
	}

	private void writeFormTemplatePage(HttpServletResponse response, String formName, boolean sampleData) throws IOException
	{
		File indexFile = getAngularIndexFile();
		if (indexFile == null || !indexFile.exists())
		{
			response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Angular resources are not built yet");
			return;
		}

		String indexHtml;
		try
		{
			String formState = content.getFormDataJS(formName, sampleData);
			if (formState == null)
			{
				response.sendError(HttpServletResponse.SC_NOT_FOUND, "Form not found: " + formName);
				return;
			}
			// spec assembly is best-effort: a component with a missing/unavailable spec must not turn into an HTTP 500
			String specs = content.getComponentSpecsJSON(formName);

			indexHtml = new String(Files.readAllBytes(indexFile.toPath()), StandardCharsets.UTF_8);
			String injected = buildInjection(formName, formState, specs, sampleData);
			indexHtml = insertBeforeBodyEnd(indexHtml, injected);
		}
		catch (IOException | RuntimeException e)
		{
			Debug.error("Can't generate form template page for form '" + formName + "'", e);
			// SVY-21670: put the cause in the response so a caller (the getFormLayout MCP tool, an AI agent) can report
			// the real failure instead of waiting for a page that will never render
			response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Can't render form template: " + formName + " - " + describeFailure(e));
			return;
		}

		response.setContentType("text/html");
		response.setCharacterEncoding("UTF-8");
		PrintWriter w = response.getWriter();
		w.write(indexHtml);
		w.flush();
	}

	/**
	 * One-line description of why the form template could not be generated: the outermost exception and, when it
	 * differs, the root cause, each as {@code class: message}, plus where the root cause was thrown. Kept on a single
	 * line and capped, because it is sent as the HTTP status message.
	 */
	static String describeFailure(Throwable t)
	{
		StringBuilder sb = new StringBuilder(describeThrowable(t));
		Throwable root = t;
		while (root.getCause() != null && root.getCause() != root)
		{
			root = root.getCause();
		}
		if (root != t)
		{
			sb.append(" (caused by ").append(describeThrowable(root)).append(')');
		}
		StackTraceElement[] trace = root.getStackTrace();
		if (trace.length > 0)
		{
			sb.append(" at ").append(trace[0]);
		}
		String oneLine = sb.toString().replaceAll("[\\r\\n\\t]+", " ");
		return oneLine.length() > 500 ? oneLine.substring(0, 500) + "..." : oneLine;
	}

	private static String describeThrowable(Throwable t)
	{
		return t.getClass().getSimpleName() + (t.getMessage() != null ? ": " + t.getMessage() : "");
	}

	private String buildInjection(String formName, String formState, String specs, boolean sampleData)
	{
		StringBuilder sb = new StringBuilder(formState.length() + (specs != null ? specs.length() : 0) + 512);
		// Emit one <link rel="stylesheet"> per solution/module sheet, exactly like the runtime NG client
		// (ApplicationService.setStyleSheets) and the form designer (DesignerWebsocketSession.getSolutionStyleSheets)
		// do. Letting the browser load the separate sheets - instead of concatenating them server-side -
		// keeps the cascade identical and preserves @import rules, which are ignored unless they sit at the
		// top of their own stylesheet. The relative "resources/..." URLs resolve against the index's <base href="/">.
		for (String stylesheetPath : content.getSolutionStyleSheetPaths())
		{
			sb.append("<link rel=\"stylesheet\" svy-stylesheet=\"").append(StringEscapeUtils.escapeHtml4(stylesheetPath)).append("\" href=\"").append(
				StringEscapeUtils.escapeHtml4(stylesheetPath)).append("\">\n");
		}
		sb.append("<script>window.formtemplateName = \"").append(StringEscapeUtils.escapeEcmaScript(formName)).append("\";</script>\n");
		// SVY-21610: tells the Angular route that the models carry synthetic sample values, so components stop
		// fabricating their own design-time placeholders (ServoyApi.isInSampleDataMode()).
		sb.append("<script>window.formtemplateSampleData = ").append(sampleData).append(";</script>\n");
		sb.append("<script id=\"svy-formtemplate-formstate\" type=\"application/json\">").append(escapeForInlineJson(formState)).append("</script>\n");
		if (specs != null)
		{
			sb.append("<script id=\"svy-formtemplate-specs\" type=\"application/json\">").append(escapeForInlineJson(specs)).append("</script>\n");
		}
		return sb.toString();
	}

	/**
	 * Escapes a JSON string so it is safe to embed inside an inline
	 * {@code <script type="application/json">} block (only the {@code <} of a closing tag matters).
	 */
	private String escapeForInlineJson(String json)
	{
		return json.replace("<", "\\u003c");
	}

	private String insertBeforeBodyEnd(String html, String injected)
	{
		int bodyEnd = html.lastIndexOf("</body>");
		if (bodyEnd >= 0)
		{
			return html.substring(0, bodyEnd) + injected + html.substring(bodyEnd);
		}
		// no </body>: just append
		return html + injected;
	}

	/**
	 * The index.html of the built Angular client, or null when the solution project folder is not known yet. A plain unit test overrides this.
	 */
	protected File getAngularIndexFile()
	{
		File projectFolder = Activator.getInstance().getSolutionProjectFolder();
		if (projectFolder == null) return null;
		return new File(new File(projectFolder, "dist/app/browser"), "index.html");
	}

	@Override
	public void destroy()
	{
	}
}
