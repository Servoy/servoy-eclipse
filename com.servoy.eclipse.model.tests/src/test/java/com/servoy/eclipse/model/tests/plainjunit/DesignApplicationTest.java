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

package com.servoy.eclipse.model.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.DesignApplication;
import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.IApplication;
import com.servoy.j2db.IDebugClientHandler;
import com.servoy.j2db.IDebugJ2DBClient;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.SolutionMetaData;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.Settings;

/**
 * {@link DesignApplication}: the application the designers use. It runs on the debug smart client that the application server hands out (created
 * once, when it is first needed) and forwards almost everything to it; what it decides itself is the solution and flattened solution (the editing
 * ones of the active project), the built in style for mobile solutions, and the settings based locale. The application server, the debug client
 * and the model are mocks.
 */
class DesignApplicationTest
{
	private IServoyModel model;
	private IDebugJ2DBClient client;
	private IApplicationServerSingleton server;
	private DesignApplication application;

	@BeforeEach
	void setUp()
	{
		model = ModelTestAccess.installMockServoyModel();
		server = ModelTestAccess.installMockApplicationServer();
		client = mock(IDebugJ2DBClient.class);
		IDebugClientHandler handler = mock(IDebugClientHandler.class);
		when(handler.getDebugSmartClient()).thenReturn(client);
		when(server.getDebugClientHandler()).thenReturn(handler);
		application = new DesignApplication();
	}

	@AfterEach
	void tearDown()
	{
		Settings.getInstance().remove("locale.default");
		ModelTestAccess.reset();
	}

	@Test
	@DisplayName("the debug client is asked for once and then reused")
	void clientIsCreatedOnce()
	{
		application.getClientID();
		application.getUserName();

		verify(server.getDebugClientHandler(), times(1)).getDebugSmartClient();
	}

	@Test
	@DisplayName("values that the client knows are given back as the client has them")
	void clientValues()
	{
		when(client.getClientID()).thenReturn("client-1");
		when(client.getUserName()).thenReturn("john");
		when(client.getUserUID()).thenReturn("uid-1");
		when(client.getSolutionName()).thenReturn("mysol");
		when(client.getUserProperty("color")).thenReturn("red");
		when(client.getUserPropertyNames()).thenReturn(new String[] { "color" });
		when(client.isShutDown()).thenReturn(Boolean.TRUE);
		when(client.getClientProperty("key")).thenReturn("value");
		when(client.putClientProperty("key", "value")).thenReturn(Boolean.TRUE);
		when(client.showURL("http://x", "_blank", "opts", 5, true)).thenReturn(Boolean.TRUE);
		when(client.getI18NMessage("key", new Object[0], "nl", "NL")).thenReturn("translated");

		assertAll(() -> assertEquals("client-1", application.getClientID()), () -> assertEquals("john", application.getUserName()),
			() -> assertEquals("uid-1", application.getUserUID()), () -> assertEquals("mysol", application.getSolutionName()),
			() -> assertEquals("red", application.getUserProperty("color")), () -> assertEquals(1, application.getUserPropertyNames().length),
			() -> assertTrue(application.isShutDown()), () -> assertEquals("value", application.getClientProperty("key")),
			() -> assertTrue(application.putClientProperty("key", "value")),
			() -> assertTrue(application.showURL("http://x", "_blank", "opts", 5, true)));
	}

	@Test
	@DisplayName("services and managers are the ones of the client")
	void clientServices()
	{
		com.servoy.j2db.IMenuManager menuManager = mock(com.servoy.j2db.IMenuManager.class);
		com.servoy.j2db.dataprocessing.IDataServer dataServer = mock(com.servoy.j2db.dataprocessing.IDataServer.class);
		com.servoy.j2db.IModeManager modeManager = mock(com.servoy.j2db.IModeManager.class);
		com.servoy.j2db.server.shared.IApplicationServerAccess access = mock(com.servoy.j2db.server.shared.IApplicationServerAccess.class);
		com.servoy.j2db.persistence.IRepository repository = mock(com.servoy.j2db.persistence.IRepository.class);
		com.servoy.j2db.scripting.IExecutingEnviroment engine = mock(com.servoy.j2db.scripting.IExecutingEnviroment.class);
		java.util.concurrent.ScheduledExecutorService executor = mock(java.util.concurrent.ScheduledExecutorService.class);
		when(client.getMenuManager()).thenReturn(menuManager);
		when(client.getDataServer()).thenReturn(dataServer);
		when(client.getModeManager()).thenReturn(modeManager);
		when(client.getApplicationServerAccess()).thenReturn(access);
		when(client.getRepository()).thenReturn(repository);
		when(client.getScriptEngine()).thenReturn(engine);
		when(client.getScheduledExecutor()).thenReturn(executor);

		assertAll(() -> assertSame(menuManager, application.getMenuManager()), () -> assertSame(dataServer, application.getDataServer()),
			() -> assertSame(modeManager, application.getModeManager()), () -> assertSame(access, application.getApplicationServerAccess()),
			() -> assertSame(repository, application.getRepository()), () -> assertSame(engine, application.getScriptEngine()),
			() -> assertSame(executor, application.getScheduledExecutor()));
	}

	@Test
	@DisplayName("actions are forwarded to the client with their arguments")
	void clientActions()
	{
		Runnable runnable = mock(Runnable.class);
		Exception exception = new Exception("boom");
		Object[] args = { "a" };

		application.blockGUI("busy");
		application.blockGUII18NMessage("key", "arg");
		application.updateUI(5);
		application.clearLoginForm();
		application.invokeLater(runnable);
		application.invokeLater(runnable, true);
		application.invokeAndWait(runnable);
		application.handleException("message", exception);
		application.handleClientUserUidChanged("before", "after");
		application.logout(args);
		application.output("text");
		application.output("text", 3);
		application.releaseGUI();
		application.reportError("error", "detail");
		application.reportInfo("info");
		application.reportWarning("warning");
		application.reportWarningInStatus("status");
		application.reportJSError("js", "detail");
		application.reportJSWarning("jswarn");
		application.reportJSWarning("jswarn", exception);
		application.reportJSInfo("jsinfo");
		application.setStatusProgress(40);
		application.setStatusText("text", "tip");
		application.setTitle("title");
		application.setUserProperty("name", "value");
		application.removeUserProperty("name");
		application.removeAllUserProperties();
		application.setLocale(Locale.GERMANY);
		application.setI18NMessagesFilter("column", new String[] { "x" });
		application.looseFocus();

		verify(client).blockGUI("busy");
		verify(client).blockGUII18NMessage("key", "arg");
		verify(client).updateUI(5);
		verify(client).clearLoginForm();
		verify(client).invokeLater(runnable);
		verify(client).invokeLater(runnable, true);
		verify(client).invokeAndWait(runnable);
		verify(client).handleException("message", exception);
		verify(client).handleClientUserUidChanged("before", "after");
		verify(client).logout(args);
		verify(client).output("text", IApplication.INFO);
		verify(client).output("text", 3);
		verify(client).releaseGUI();
		verify(client).reportError("error", "detail");
		verify(client).reportInfo("info");
		verify(client).reportWarning("warning");
		verify(client).reportWarningInStatus("status");
		verify(client).reportJSError("js", "detail");
		verify(client).reportJSWarning("jswarn");
		verify(client).reportJSWarning("jswarn", exception);
		verify(client).reportJSInfo("jsinfo");
		verify(client).setStatusProgress(40);
		verify(client).setStatusText("text", "tip");
		verify(client).setTitle("title");
		verify(client).setUserProperty("name", "value");
		verify(client).removeUserProperty("name");
		verify(client).removeAllUserProperties();
		verify(client).setLocale(Locale.GERMANY);
		verify(client).setI18NMessagesFilter(eq("column"), argThat((String[] values) -> values.length == 1 && "x".equals(values[0])));
		verify(client).looseFocus();
	}

	@Test
	@DisplayName("the design application describes itself, and has nothing to show in a window")
	void ownAnswers()
	{
		assertAll(() -> assertEquals("Servoy Client", application.getApplicationName()), () -> assertEquals(IApplication.CLIENT, application.getApplicationType()),
			() -> assertTrue(application.isInDeveloper()), () -> assertFalse(application.isRunningRemote()),
			() -> assertTrue(application.haveRepositoryAccess()), () -> assertTrue(application.closeSolution(false, null)),
			() -> assertEquals("function()", application.generateBrowserFunction("function()")),
			() -> assertEquals(System.getProperty("os.name"), application.getClientOSName()),
			() -> assertEquals(java.util.TimeZone.getDefault(), application.getTimeZone()), () -> assertNull(application.getMainApplicationFrame()),
			() -> assertNull(application.getExportMenu()), () -> assertNull(application.getImportMenu()), () -> assertNull(application.getToolbarPanel()),
			() -> assertNull(application.showI18NDialog("key", "nl")), () -> assertNull(application.showCalendar("dd", null)),
			() -> assertNull(application.showColorChooser("red")), () -> assertNull(application.showFontChooser("Arial")),
			() -> assertNull(application.getClipboardString()), () -> assertNull(application.getWindow("main")),
			() -> assertEquals(0, application.getPaintTableImmediately()), () -> assertTrue(application.getRuntimeProperties().isEmpty()),
			() -> assertTrue(application.isFormElementsEditableInFindMode()));
		application.setFormElementsEditableInFindMode(false);
		assertFalse(application.isFormElementsEditableInFindMode());
	}

	@Test
	@DisplayName("the solution and the flattened solution are the editing ones of the active project, none without a project")
	void solutions()
	{
		ServoyProject project = mock(ServoyProject.class);
		Solution solution = mock(Solution.class);
		FlattenedSolution flattened = mock(FlattenedSolution.class);
		when(project.getEditingSolution()).thenReturn(solution);
		when(project.getEditingFlattenedSolution()).thenReturn(flattened);

		assertNull(application.getSolution());
		assertFalse(application.isSolutionLoaded());
		assertNull(application.getFlattenedSolution());

		when(model.getActiveProject()).thenReturn(project);

		assertSame(solution, application.getSolution());
		assertTrue(application.isSolutionLoaded());
		assertSame(flattened, application.getFlattenedSolution());
	}

	@Test
	@DisplayName("a mobile solution gets the built in mobile style once")
	void mobileStyleIsInstalled()
	{
		FlattenedSolution flattened = mock(FlattenedSolution.class);
		SolutionMetaData metaData = mock(SolutionMetaData.class);
		when(metaData.getSolutionType()).thenReturn(SolutionMetaData.MOBILE);
		when(flattened.getMainSolutionMetaData()).thenReturn(metaData);

		DesignApplication.installServoyMobileInternalStyle(flattened);

		verify(flattened).createStyle(eq("_servoy_mobile"), argThat((String css) -> css.contains("headertext.b") && css.contains("button.e") && css.contains("#262626")));
		verify(flattened, never()).removeStyle("_servoy_mobile");
	}

	@Test
	@DisplayName("a mobile solution that already has the style keeps it")
	void mobileStyleIsNotInstalledTwice()
	{
		FlattenedSolution flattened = mock(FlattenedSolution.class);
		SolutionMetaData metaData = mock(SolutionMetaData.class);
		when(metaData.getSolutionType()).thenReturn(SolutionMetaData.MOBILE);
		when(flattened.getMainSolutionMetaData()).thenReturn(metaData);
		when(flattened.getStyle("_servoy_mobile")).thenReturn(mock(com.servoy.j2db.persistence.Style.class));

		DesignApplication.installServoyMobileInternalStyle(flattened);

		verify(flattened, never()).createStyle(eq("_servoy_mobile"), argThat((String css) -> true));
	}

	@Test
	@DisplayName("a solution that is not mobile has the mobile style removed, no solution is left alone")
	void mobileStyleIsRemovedForOtherSolutions()
	{
		FlattenedSolution flattened = mock(FlattenedSolution.class);
		SolutionMetaData metaData = mock(SolutionMetaData.class);
		when(metaData.getSolutionType()).thenReturn(SolutionMetaData.SOLUTION);
		when(flattened.getMainSolutionMetaData()).thenReturn(metaData);

		DesignApplication.installServoyMobileInternalStyle(flattened);
		DesignApplication.installServoyMobileInternalStyle(null);

		verify(flattened).removeStyle("_servoy_mobile");
	}

	@Test
	@DisplayName("the locale is the default one of the settings when it is valid, else the jvm default")
	void locale()
	{
		assertEquals(Locale.getDefault(), application.getLocale());

		Settings.getInstance().setProperty("locale.default", "nl,NL");

		assertEquals("nl", application.getLocale().getLanguage());
		assertEquals("NL", application.getLocale().getCountry());
	}

	@Test
	@DisplayName("a message key without a language or country, an empty key and a key without the i18n prefix are returned as they are")
	void i18nKeysThatNeedNoLookup()
	{
		assertAll(() -> assertEquals("my.key", application.getI18NMessage("my.key", null, null, "NL")),
			() -> assertEquals("my.key", application.getI18NMessage("my.key", "nl", null)), () -> assertEquals("", application.getI18NMessage("")),
			() -> assertNull(application.getI18NMessage((String)null)), () -> assertEquals("plain", application.getI18NMessageIfPrefixed("plain")),
			() -> assertNull(application.getI18NMessageIfPrefixed(null)));
	}

	@Test
	@DisplayName("the page format comes from the settings or is the default one, and is kept")
	void pageFormat()
	{
		java.awt.print.PageFormat format = application.getPageFormat();

		assertSame(format, application.getPageFormat());
		assertEquals(new java.awt.print.PageFormat().getWidth(), format.getWidth());
	}

	@Test
	@DisplayName("loading messages again clears the messages that were loaded")
	void messagesLoadedRefreshes()
	{
		application.messagesLoaded();
		application.refreshI18NMessages();

		assertNull(application.getI18NColumnNameFilter());
		assertNull(application.getI18NColumnValueFilter());
	}

	@Test
	@DisplayName("the i18n column filters are those of the client when it keeps them")
	void i18nFilters()
	{
		com.servoy.j2db.IMessagesCallback callback = mock(com.servoy.j2db.IMessagesCallback.class, org.mockito.Mockito.withSettings().extraInterfaces(IDebugJ2DBClient.class));
		IDebugJ2DBClient messagesClient = (IDebugJ2DBClient)callback;
		when(callback.getI18NColumnNameFilter()).thenReturn("language");
		when(callback.getI18NColumnValueFilter()).thenReturn(new String[] { "nl" });
		IDebugClientHandler handler = mock(IDebugClientHandler.class);
		when(handler.getDebugSmartClient()).thenReturn(messagesClient);
		when(server.getDebugClientHandler()).thenReturn(handler);

		DesignApplication other = new DesignApplication();

		assertEquals("language", other.getI18NColumnNameFilter());
		assertEquals("nl", other.getI18NColumnValueFilter()[0]);
	}
}
