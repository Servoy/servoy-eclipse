package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import com.servoy.eclipse.ngclient.ui.IndexPageFilter;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener;
import com.servoy.j2db.server.ngclient.AngularIndexPageWriter;
import com.servoy.j2db.server.ngclient.StatelessLoginHandler;
import com.servoy.j2db.server.ngclient.auth.LoginResult;
import com.servoy.j2db.server.ngclient.auth.OAuthHandler;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The paths of {@link IndexPageFilter#doFilter} that serve the loading page
 * while a build runs and the built index page of the solution.
 */
class IndexPageFilterServingTest {
	private static final String INDEX_HTML = "<html>built index</html>";

	@TempDir
	Path root;

	private HttpServletRequest request;
	private HttpServletResponse response;
	private FilterChain chain;
	private StringWriter body;
	private File project;

	private class TestFilter extends IndexPageFilter {
		private final File projectFolder;

		TestFilter(File projectFolder) {
			this.projectFolder = projectFolder;
		}

		@Override
		protected File getSolutionProjectFolder() {
			return projectFolder;
		}

		@Override
		protected URL getBundleEntry(String path) {
			try {
				Path file = root.resolve("bundle" + path);
				Files.createDirectories(file.getParent());
				Files.writeString(file, "<html>" + path + "</html>");
				return file.toUri().toURL();
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
		}
	}

	@BeforeEach
	void setUp() throws Exception {
		request = mock(HttpServletRequest.class);
		response = mock(HttpServletResponse.class);
		chain = mock(FilterChain.class);
		body = new StringWriter();
		when(request.getContextPath()).thenReturn("");
		when(response.getWriter()).thenReturn(new PrintWriter(body));
		Path dist = Files.createDirectories(root.resolve("project/dist/app/browser"));
		Files.writeString(dist.resolve("index.html"), INDEX_HTML);
		project = root.resolve("project").toFile();
	}

	private void request(String uri) {
		when(request.getRequestURI()).thenReturn(uri);
	}

	@Test
	void indexRequestWhileABuildRunsServesTheLoadingPage() throws Exception {
		request("/solution/myapp/index.html");
		try (MockedStatic<WebPackagesListener> listener = mockStatic(WebPackagesListener.class);
				MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class)) {
			listener.when(WebPackagesListener::isBuildRunning).thenReturn(true);
			writer.when(() -> AngularIndexPageWriter.handleShortSolutionRequest(any(), any())).thenReturn(false);

			new TestFilter(project).doFilter(request, response, chain);

			writer.verify(() -> AngularIndexPageWriter.writeIndexPage(any(), any(), any(), any(), any()), never());
		}
		response.getWriter().flush();
		assertAll(() -> assertTrue(body.toString().contains("/resources/loadingclient.html"), body.toString()),
				() -> verify(response).setContentType("text/html"),
				() -> verify(response).setCharacterEncoding("UTF-8"),
				() -> verify(chain, never()).doFilter(any(), any()));
	}

	@Test
	void rfbDesignerIndexRequestWhileABuildRunsAlsoServesTheLoadingPage() throws Exception {
		request("/rfb/angular2/index.html");
		try (MockedStatic<WebPackagesListener> listener = mockStatic(WebPackagesListener.class);
				MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class)) {
			listener.when(WebPackagesListener::isBuildRunning).thenReturn(true);
			writer.when(() -> AngularIndexPageWriter.handleShortSolutionRequest(any(), any())).thenReturn(false);

			new TestFilter(project).doFilter(request, response, chain);
		}
		assertTrue(body.toString().contains("/resources/loadingclient.html"), body.toString());
	}

	@Test
	void nonIndexRequestWhileABuildRunsIsNotAnsweredWithTheLoadingPage() throws Exception {
		request("/other/app.js");
		try (MockedStatic<WebPackagesListener> listener = mockStatic(WebPackagesListener.class);
				MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class)) {
			listener.when(WebPackagesListener::isBuildRunning).thenReturn(true);
			writer.when(() -> AngularIndexPageWriter.handleShortSolutionRequest(any(), any())).thenReturn(false);

			new TestFilter(project).doFilter(request, response, chain);
		}
		assertAll(() -> assertFalse(body.toString().contains("loadingclient")),
				() -> verify(chain).doFilter(request, response));
	}

	@Test
	void shortSolutionRequestHandledByTheWriterStopsTheFilter() throws Exception {
		request("/solution/myapp/index.html");
		try (MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class)) {
			writer.when(() -> AngularIndexPageWriter.handleShortSolutionRequest(any(), any())).thenReturn(true);

			new TestFilter(project).doFilter(request, response, chain);
		}
		assertAll(() -> verify(chain, never()).doFilter(any(), any()), () -> assertEquals("", body.toString()));
	}

	@Test
	void formPreviewServesTheBuiltIndexFromTheProjectFolderWithoutAuthentication() throws Exception {
		request("/solution/myapp/index.html");
		when(request.getParameter("formpreview")).thenReturn("true");
		try (MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class);
				MockedStatic<StatelessLoginHandler> login = mockStatic(StatelessLoginHandler.class)) {
			writer.when(() -> AngularIndexPageWriter.addcontentSecurityPolicyHeader(any(), any(), anyBoolean()))
					.thenReturn(null);

			new TestFilter(project).doFilter(request, response, chain);

			writer.verify(() -> AngularIndexPageWriter.writeIndexPage(eq(INDEX_HTML), eq(request), eq(response),
					eq("myapp"), isNull()));
			login.verify(() -> StatelessLoginHandler.mustAuthenticate(any(), any(), anyString()), never());
		}
		verify(chain, never()).doFilter(any(), any());
	}

	@Test
	void formPreviewWithoutABuiltIndexFallsBackToTheBuildFailedPage() throws Exception {
		Files.delete(root.resolve("project/dist/app/browser/index.html"));
		request("/solution/myapp/index.html");
		when(request.getParameter("formpreview")).thenReturn("true");
		try (MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class)) {
			writer.when(() -> AngularIndexPageWriter.handleShortSolutionRequest(any(), any())).thenReturn(false);

			new TestFilter(project).doFilter(request, response, chain);

			writer.verify(() -> AngularIndexPageWriter.writeIndexPage(any(), any(), any(), any(), any()), never());
		}
		assertTrue(body.toString().contains("/resources/buildfailedclient.html"), body.toString());
	}

	@Test
	void authenticatedSolutionRequestIsAnsweredWithTheBuiltIndexAndStoresTheToken() throws Exception {
		request("/solution/myapp/index.html");
		jakarta.servlet.http.HttpSession session = mock(jakarta.servlet.http.HttpSession.class);
		when(request.getSession()).thenReturn(session);
		try (MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class);
				MockedStatic<OAuthHandler> oauth = mockStatic(OAuthHandler.class);
				MockedStatic<StatelessLoginHandler> login = mockStatic(StatelessLoginHandler.class)) {
			writer.when(() -> AngularIndexPageWriter.handleShortSolutionRequest(any(), any())).thenReturn(false);
			oauth.when(() -> OAuthHandler.isOAuthRequest(any())).thenReturn(false);
			login.when(() -> StatelessLoginHandler.mustAuthenticate(any(), any(), eq("myapp")))
					.thenReturn(LoginResult.authenticated("the-token"));

			new TestFilter(project).doFilter(request, response, chain);

			writer.verify(() -> AngularIndexPageWriter.writeIndexPage(eq(INDEX_HTML), eq(request), eq(response),
					eq("myapp"), isNull()));
		}
		assertAll(() -> verify(session).setAttribute(StatelessLoginHandler.ID_TOKEN, "the-token"),
				() -> verify(chain, never()).doFilter(any(), any()));
	}

	@Test
	void unauthenticatedSolutionRequestShowsTheLoginPageInsteadOfTheIndex() throws Exception {
		request("/solution/myapp/");
		LoginResult needsLogin = LoginResult.needsLogin();
		try (MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class);
				MockedStatic<OAuthHandler> oauth = mockStatic(OAuthHandler.class);
				MockedStatic<StatelessLoginHandler> login = mockStatic(StatelessLoginHandler.class)) {
			writer.when(() -> AngularIndexPageWriter.handleShortSolutionRequest(any(), any())).thenReturn(false);
			oauth.when(() -> OAuthHandler.isOAuthRequest(any())).thenReturn(false);
			login.when(() -> StatelessLoginHandler.mustAuthenticate(any(), any(), eq("myapp"))).thenReturn(needsLogin);

			new TestFilter(project).doFilter(request, response, chain);

			login.verify(() -> StatelessLoginHandler.writeLoginPage(request, response, "myapp", needsLogin));
			writer.verify(() -> AngularIndexPageWriter.writeIndexPage(any(), any(), any(), any(), any()), never());
		}
		verify(chain, never()).doFilter(any(), any());
	}

	@Test
	void oauthRequestAlreadyHandledByTheOauthHandlerEndsTheFilter() throws Exception {
		request("/solution/myapp/index.html");
		try (MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class);
				MockedStatic<OAuthHandler> oauth = mockStatic(OAuthHandler.class);
				MockedStatic<StatelessLoginHandler> login = mockStatic(StatelessLoginHandler.class)) {
			writer.when(() -> AngularIndexPageWriter.handleShortSolutionRequest(any(), any())).thenReturn(false);
			oauth.when(() -> OAuthHandler.isOAuthRequest(any())).thenReturn(true);
			oauth.when(() -> OAuthHandler.handleOauth(any(), any())).thenReturn(LoginResult.handled());

			new TestFilter(project).doFilter(request, response, chain);

			login.verify(() -> StatelessLoginHandler.mustAuthenticate(any(), any(), anyString()), never());
			writer.verify(() -> AngularIndexPageWriter.writeIndexPage(any(), any(), any(), any(), any()), never());
		}
		verify(chain, never()).doFilter(any(), any());
	}

	@Test
	void deeplinkHandledByTheWriterEndsTheFilterForANonIndexRequest() throws Exception {
		request("/solution/myapp/some/deep/link");
		try (MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class);
				MockedStatic<com.servoy.j2db.server.ngclient.auth.CloudStatelessAccessManager> cloud = mockStatic(
						com.servoy.j2db.server.ngclient.auth.CloudStatelessAccessManager.class)) {
			writer.when(() -> AngularIndexPageWriter.handleShortSolutionRequest(any(), any())).thenReturn(false);
			cloud.when(() -> com.servoy.j2db.server.ngclient.auth.CloudStatelessAccessManager
					.handlePossibleCloudRequest(any(), any(), anyString())).thenReturn(false);
			writer.when(() -> AngularIndexPageWriter.handleDeeplink(any(), any())).thenReturn(true);

			new TestFilter(project).doFilter(request, response, chain);
		}
		verify(chain, never()).doFilter(any(), any());
	}

	@Test
	void cloudRequestHandledByTheCloudAccessManagerEndsTheFilter() throws Exception {
		request("/solution/myapp/cloud/callback");
		try (MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class);
				MockedStatic<com.servoy.j2db.server.ngclient.auth.CloudStatelessAccessManager> cloud = mockStatic(
						com.servoy.j2db.server.ngclient.auth.CloudStatelessAccessManager.class)) {
			writer.when(() -> AngularIndexPageWriter.handleShortSolutionRequest(any(), any())).thenReturn(false);
			cloud.when(() -> com.servoy.j2db.server.ngclient.auth.CloudStatelessAccessManager
					.handlePossibleCloudRequest(any(), any(), eq("myapp"))).thenReturn(true);

			new TestFilter(project).doFilter(request, response, chain);

			writer.verify(() -> AngularIndexPageWriter.handleDeeplink(any(), any()), never());
		}
		verify(chain, never()).doFilter(any(), any());
	}
}
