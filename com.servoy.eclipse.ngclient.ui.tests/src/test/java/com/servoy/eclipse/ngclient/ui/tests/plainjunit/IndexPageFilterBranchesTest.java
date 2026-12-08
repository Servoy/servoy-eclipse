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

package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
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
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.osgi.framework.Bundle;
import org.sablo.security.ContentSecurityPolicyConfig;

import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.IndexPageFilter;
import com.servoy.j2db.server.ngclient.AngularIndexPageWriter;
import com.servoy.j2db.server.ngclient.StatelessLoginHandler;
import com.servoy.j2db.server.ngclient.auth.LoginResult;
import com.servoy.j2db.server.ngclient.auth.OAuthHandler;
import com.servoy.j2db.server.ngclient.auth.StatelessLoginUtils;

import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * SVY-21834 - the remaining branches of {@link IndexPageFilter}: lifecycle, the
 * default seams, form preview, the OAuth success redirect, the security policy
 * nonce and serving of the built files (locales, favicon, traversal).
 */
class IndexPageFilterBranchesTest {
	private static final String INDEX_HTML = "<html>built index</html>";

	@TempDir
	Path root;

	private HttpServletRequest request;
	private HttpServletResponse response;
	private FilterChain chain;
	private HttpSession session;
	private StringWriter body;
	private ByteArrayOutputStream served;
	private Path dist;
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

	private static class Exposed extends IndexPageFilter {
		File projectFolder() {
			return getSolutionProjectFolder();
		}

		URL bundleEntry(String path) {
			return getBundleEntry(path);
		}
	}

	@BeforeEach
	void setUp() throws Exception {
		request = mock(HttpServletRequest.class);
		response = mock(HttpServletResponse.class);
		chain = mock(FilterChain.class);
		session = mock(HttpSession.class);
		body = new StringWriter();
		served = new ByteArrayOutputStream();
		when(request.getContextPath()).thenReturn("");
		when(request.getSession()).thenReturn(session);
		when(response.getWriter()).thenReturn(new PrintWriter(body));
		when(response.getOutputStream()).thenReturn(new ServletOutputStream() {
			@Override
			public void write(int b) {
				served.write(b);
			}

			@Override
			public boolean isReady() {
				return true;
			}

			@Override
			public void setWriteListener(WriteListener writeListener) {
			}
		});
		dist = Files.createDirectories(root.resolve("project/dist/app/browser"));
		Files.writeString(dist.resolve("index.html"), INDEX_HTML);
		project = root.resolve("project").toFile();
	}

	private void request(String uri) {
		when(request.getRequestURI()).thenReturn(uri);
	}

	@Test
	void initInitializesTheLoginHandlerWithTheServletContextAndDestroyLeavesItAlone() throws Exception {
		FilterConfig config = mock(FilterConfig.class);
		ServletContext context = mock(ServletContext.class);
		when(config.getServletContext()).thenReturn(context);
		try (MockedStatic<StatelessLoginHandler> login = mockStatic(StatelessLoginHandler.class)) {
			IndexPageFilter filter = new TestFilter(project);

			filter.init(config);
			filter.destroy();

			login.verify(() -> StatelessLoginHandler.init(context));
			login.verifyNoMoreInteractions();
		}
	}

	@Test
	void theDefaultSeamsReadTheSolutionFolderAndTheBundleEntryOfTheActivator() throws Exception {
		Activator activator = mock(Activator.class);
		Bundle bundle = mock(Bundle.class);
		URL entry = root.resolve("loading.html").toUri().toURL();
		when(activator.getSolutionProjectFolder()).thenReturn(project);
		when(activator.getBundle()).thenReturn(bundle);
		when(bundle.getEntry("/resources/loadingclient.html")).thenReturn(entry);
		try (MockedStatic<Activator> statics = mockStatic(Activator.class)) {
			statics.when(Activator::getInstance).thenReturn(activator);
			Exposed filter = new Exposed();

			assertAll(() -> assertSame(project, filter.projectFolder()),
					() -> assertSame(entry, filter.bundleEntry("/resources/loadingclient.html")));
		}
	}

	@Test
	void formPreviewIndexIsWrittenWithTheNonceOfTheSecurityPolicy() throws Exception {
		request("/solution/myapp/index.html");
		when(request.getParameter("formpreview")).thenReturn("true");
		try (MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class)) {
			writer.when(() -> AngularIndexPageWriter.addcontentSecurityPolicyHeader(any(), any(), anyBoolean()))
					.thenReturn(new ContentSecurityPolicyConfig("n0nce"));

			new TestFilter(project).doFilter(request, response, chain);

			writer.verify(() -> AngularIndexPageWriter.writeIndexPage(eq(INDEX_HTML), eq(request), eq(response),
					eq("myapp"), eq("n0nce")));
		}
		verify(chain, never()).doFilter(any(), any());
	}

	@Test
	void formPreviewWithoutAProjectFolderAnswersWithTheBuildFailedPage() throws Exception {
		request("/solution/myapp/index.html");
		when(request.getParameter("formpreview")).thenReturn("true");
		try (MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class)) {
			new TestFilter(null).doFilter(request, response, chain);

			writer.verify(() -> AngularIndexPageWriter.writeIndexPage(any(), any(), any(), any(), any()), never());
		}
		assertTrue(body.toString().contains("/resources/buildfailedclient.html"), body.toString());
	}

	@Test
	void formPreviewOfASolutionUrlThatIsNotTheIndexIsServedWithoutAuthentication() throws Exception {
		request("/solution/myapp/");
		when(request.getParameter("formpreview")).thenReturn("true");
		try (MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class);
				MockedStatic<StatelessLoginHandler> login = mockStatic(StatelessLoginHandler.class)) {
			new TestFilter(project).doFilter(request, response, chain);

			writer.verify(() -> AngularIndexPageWriter.writeIndexPage(eq(INDEX_HTML), eq(request), eq(response),
					eq("myapp"), isNull()));
			login.verify(() -> StatelessLoginHandler.mustAuthenticate(any(), any(), anyString()), never());
		}
		verify(session, never()).setAttribute(any(), any());
	}

	@ParameterizedTest
	@ValueSource(strings = { "/solution/myapp", "/solution/myapp/", "/solution/myapp/INDEX.HTML" })
	void theSolutionRootAndItsNameAndTheIndexShowTheIndexAfterAuthentication(String uri) throws Exception {
		request(uri);
		try (MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class);
				MockedStatic<OAuthHandler> oauth = mockStatic(OAuthHandler.class);
				MockedStatic<StatelessLoginHandler> login = mockStatic(StatelessLoginHandler.class)) {
			oauth.when(() -> OAuthHandler.isOAuthRequest(any())).thenReturn(false);
			login.when(() -> StatelessLoginHandler.mustAuthenticate(any(), any(), eq("myapp")))
					.thenReturn(LoginResult.authenticated("tok"));
			writer.when(() -> AngularIndexPageWriter.addcontentSecurityPolicyHeader(any(), any(), anyBoolean()))
					.thenReturn(new ContentSecurityPolicyConfig("abc"));

			new TestFilter(project).doFilter(request, response, chain);

			writer.verify(() -> AngularIndexPageWriter.writeIndexPage(eq(INDEX_HTML), eq(request), eq(response),
					eq("myapp"), eq("abc")));
		}
		verify(session).setAttribute(StatelessLoginHandler.ID_TOKEN, "tok");
	}

	@Test
	void anAuthenticationWithoutATokenDoesNotStoreOneInTheSession() throws Exception {
		request("/solution/myapp/index.html");
		try (MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class);
				MockedStatic<OAuthHandler> oauth = mockStatic(OAuthHandler.class);
				MockedStatic<StatelessLoginHandler> login = mockStatic(StatelessLoginHandler.class)) {
			oauth.when(() -> OAuthHandler.isOAuthRequest(any())).thenReturn(false);
			login.when(() -> StatelessLoginHandler.mustAuthenticate(any(), any(), eq("myapp")))
					.thenReturn(LoginResult.authenticated(null));

			new TestFilter(project).doFilter(request, response, chain);

			writer.verify(
					() -> AngularIndexPageWriter.writeIndexPage(eq(INDEX_HTML), any(), any(), eq("myapp"), any()));
		}
		verify(session, never()).setAttribute(any(), any());
	}

	private void oauthSuccess(String uri, String savedQuery, String expectedRedirect) throws Exception {
		request(uri);
		try (MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class);
				MockedStatic<OAuthHandler> oauth = mockStatic(OAuthHandler.class);
				MockedStatic<StatelessLoginUtils> utils = mockStatic(StatelessLoginUtils.class);
				MockedStatic<StatelessLoginHandler> login = mockStatic(StatelessLoginHandler.class)) {
			oauth.when(() -> OAuthHandler.isOAuthRequest(any())).thenReturn(true);
			oauth.when(() -> OAuthHandler.handleOauth(any(), any())).thenReturn(LoginResult.authenticated("oauth-tok"));
			utils.when(() -> StatelessLoginUtils.checkForPossibleSavedDeeplink(request)).thenReturn(savedQuery);

			new TestFilter(project).doFilter(request, response, chain);

			writer.verify(() -> AngularIndexPageWriter.writeIndexPage(any(), any(), any(), any(), any()), never());
			login.verify(() -> StatelessLoginHandler.mustAuthenticate(any(), any(), anyString()), never());
		}
		assertAll(() -> verify(response).sendRedirect(expectedRedirect),
				() -> verify(session).setAttribute(StatelessLoginHandler.ID_TOKEN, "oauth-tok"),
				() -> verify(chain, never()).doFilter(any(), any()));
	}

	@Test
	void aSuccessfulOauthLoginRedirectsToTheSolutionWithTheSavedDeeplinkQuery() throws Exception {
		oauthSuccess("/solution/myapp/svy_oauth/", "form=a&id=3", "/solution/myapp/?form=a&id=3");
	}

	@Test
	void aSuccessfulOauthLoginWithoutASavedDeeplinkRedirectsToTheSolution() throws Exception {
		oauthSuccess("/solution/myapp/svy_oauth/", null, "/solution/myapp/");
	}

	@ParameterizedTest
	@ValueSource(strings = { "a=1\r\nSet-Cookie: x=y", "a=1\nb", "//evil.example/x", "http://evil.example",
			"redirect=https://evil.example" })
	void anUnsafeSavedDeeplinkQueryIsNotAppendedToTheRedirect(String query) throws Exception {
		oauthSuccess("/solution/myapp/svy_oauth/", query, "/solution/myapp/");
	}

	@ParameterizedTest
	@CsvSource({ "//host/share/svy_oauth/", "relative/svy_oauth/" })
	void aRedirectBaseThatIsNotAnAbsoluteLocalPathFallsBackToTheRoot(String uri) throws Exception {
		oauthSuccess(uri, "a=1", "/?a=1");
	}

	@Test
	void anOauthRequestThatIsNotAuthenticatedShowsTheLoginPage() throws Exception {
		request("/solution/myapp/svy_oauth/");
		LoginResult needsLogin = LoginResult.needsLogin();
		try (MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class);
				MockedStatic<OAuthHandler> oauth = mockStatic(OAuthHandler.class);
				MockedStatic<StatelessLoginHandler> login = mockStatic(StatelessLoginHandler.class)) {
			oauth.when(() -> OAuthHandler.isOAuthRequest(any())).thenReturn(true);
			oauth.when(() -> OAuthHandler.handleOauth(any(), any())).thenReturn(needsLogin);

			new TestFilter(project).doFilter(request, response, chain);

			login.verify(() -> StatelessLoginHandler.writeLoginPage(request, response, "myapp", needsLogin));
		}
		verify(response, never()).sendRedirect(anyString());
	}

	@Test
	void theLoadingPageIsNotShownForAnIndexRequestWhenNoBuildRuns() throws Exception {
		request("/solution/myapp/index.html");
		try (MockedStatic<com.servoy.eclipse.ngclient.ui.WebPackagesListener> listener = mockStatic(
				com.servoy.eclipse.ngclient.ui.WebPackagesListener.class);
				MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class);
				MockedStatic<OAuthHandler> oauth = mockStatic(OAuthHandler.class);
				MockedStatic<StatelessLoginHandler> login = mockStatic(StatelessLoginHandler.class)) {
			listener.when(com.servoy.eclipse.ngclient.ui.WebPackagesListener::isBuildRunning).thenReturn(false);
			login.when(() -> StatelessLoginHandler.mustAuthenticate(any(), any(), eq("myapp")))
					.thenReturn(LoginResult.authenticated(null));

			new TestFilter(project).doFilter(request, response, chain);

			writer.verify(
					() -> AngularIndexPageWriter.writeIndexPage(eq(INDEX_HTML), any(), any(), eq("myapp"), any()));
		}
		assertEquals("", body.toString());
	}

	private void serve(String uri, String localeId) throws Exception {
		request(uri);
		when(request.getParameter("localeid")).thenReturn(localeId);
		try (MockedStatic<AngularIndexPageWriter> writer = mockStatic(AngularIndexPageWriter.class)) {
			new TestFilter(project).doFilter(request, response, chain);
		}
	}

	@Test
	void aLocaleFileIsServedFromTheFirstCandidateLocaleThatExists() throws Exception {
		Files.createDirectories(dist.resolve("locales"));
		Files.writeString(dist.resolve("locales/en_US.json"), "{\"us\":1}");
		Files.writeString(dist.resolve("locales/en.json"), "{\"en\":1}");

		serve("/locales/en-US.json", "en-US");

		assertAll(() -> assertEquals("{\"us\":1}", served.toString(StandardCharsets.UTF_8)),
				() -> verify(chain, never()).doFilter(any(), any()));
	}

	@Test
	void aLocaleFileFallsBackToTheLanguageWhenTheCountryVariantIsMissing() throws Exception {
		Files.createDirectories(dist.resolve("locales"));
		Files.writeString(dist.resolve("locales/en.json"), "{\"en\":1}");

		serve("/locales/en-US.json", "en-US");

		assertAll(() -> assertEquals("{\"en\":1}", served.toString(StandardCharsets.UTF_8)),
				() -> verify(chain, never()).doFilter(any(), any()));
	}

	@Test
	void aLocaleFileThatExistsExactlyIsServedWithoutLookingForCandidates() throws Exception {
		Files.createDirectories(dist.resolve("locales"));
		Files.writeString(dist.resolve("locales/en-US.json"), "{\"exact\":1}");
		Files.writeString(dist.resolve("locales/en_US.json"), "{\"us\":1}");

		serve("/locales/en-US.json", "en-US");

		assertEquals("{\"exact\":1}", served.toString(StandardCharsets.UTF_8));
	}

	@Test
	void aMissingLocaleWithoutAnyCandidatePassesThrough() throws Exception {
		Files.createDirectories(dist.resolve("locales"));

		serve("/locales/de-DE.json", "de-DE");

		assertAll(() -> assertEquals(0, served.size()), () -> verify(chain).doFilter(request, response));
	}

	@Test
	void aMissingFileOutsideTheLocalesFolderIsNotLookedUpAsALocale() throws Exception {
		Files.createDirectories(dist.resolve("locales"));
		Files.writeString(dist.resolve("locales/en.json"), "{\"en\":1}");

		serve("/assets/en-US.json", "en-US");

		assertAll(() -> assertEquals(0, served.size()), () -> verify(chain).doFilter(request, response));
	}

	@Test
	void theFaviconOfTheBuildIsNeverServedFromTheBuildFolder() throws Exception {
		Files.writeString(dist.resolve("favicon.ico"), "icon");

		serve("/favicon.ico", null);

		assertAll(() -> assertEquals(0, served.size()), () -> verify(chain).doFilter(request, response));
	}

	@Test
	void aDirectoryOfTheBuildIsNotServed() throws Exception {
		Files.createDirectories(dist.resolve("assets"));

		serve("/assets", null);

		assertAll(() -> assertEquals(0, served.size()), () -> verify(chain).doFilter(request, response));
	}

	@Test
	void aFileWithoutAKnownContentTypeIsServedWithoutSettingOne() throws Exception {
		Files.writeString(dist.resolve("data.zzzunknown"), "raw");

		serve("/data.zzzunknown", null);

		assertAll(() -> assertEquals("raw", served.toString(StandardCharsets.UTF_8)),
				() -> verify(response, never()).setContentType(anyString()));
	}

	@Test
	void aRequestThatEscapesTheBuildFolderThroughARelativePathPassesThrough() throws Exception {
		Files.writeString(root.resolve("project/secret.txt"), "secret");

		serve("../../../../secret.txt", null);

		assertAll(() -> assertArrayEquals(new byte[0], served.toByteArray(), "the file must not be served"),
				() -> verify(chain).doFilter(request, response));
		verifyNoMoreInteractions(session);
	}
}
