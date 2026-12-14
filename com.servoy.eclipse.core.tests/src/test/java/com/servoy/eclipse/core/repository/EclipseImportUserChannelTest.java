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
package com.servoy.eclipse.core.repository;

import static com.servoy.j2db.util.xmlxport.IXMLImportUserChannel.CANCEL_ACTION;
import static com.servoy.j2db.util.xmlxport.IXMLImportUserChannel.OK_ACTION;
import static com.servoy.j2db.util.xmlxport.IXMLImportUserChannel.OVERWRITE_ACTION;
import static com.servoy.j2db.util.xmlxport.IXMLImportUserChannel.RENAME_ACTION;
import static com.servoy.j2db.util.xmlxport.IXMLImportUserChannel.RETRY_ACTION;
import static com.servoy.j2db.util.xmlxport.IXMLImportUserChannel.SKIP_ACTION;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.sql.PreparedStatement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.ServerConfig;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.ILogLevel;
import com.servoy.j2db.util.ITransactionConnection;

/**
 * The decisions of the import user channel of the developer: which answer of the user leads to which import action, and
 * which answers are remembered for the rest of the import. The dialogs are replaced by scripted answers.
 */
class EclipseImportUserChannelTest
{
	/** the scripted answer of a name dialog that the user cancels (a deque holds no null) */
	private static final Object NO_NAME = new Object();

	/** a channel whose dialogs give the scripted answers, in order, and record what they were asked */
	private static final class ScriptedChannel extends EclipseImportUserChannel
	{
		final Deque<Object> answers = new ArrayDeque<>();
		final List<String> asked = new ArrayList<>();

		ScriptedChannel(Object... answers)
		{
			super(true, null);
			for (Object answer : answers)
			{
				this.answers.add(answer);
			}
		}

		@Override
		protected boolean askConfirmation(String title, String message)
		{
			asked.add(title);
			return ((Boolean)answers.pop()).booleanValue();
		}

		@Override
		protected boolean askQuestion(String title, String message)
		{
			asked.add(title);
			return ((Boolean)answers.pop()).booleanValue();
		}

		@Override
		protected int openMessageDialog(String title, String message, int imageType, String[] buttons, int defaultIndex)
		{
			asked.add(title);
			return ((Integer)answers.pop()).intValue();
		}

		/** the answer of an option dialog: the pressed button and the picked option */
		record Picked(int button, int option)
		{
		}

		final List<String[]> offered = new ArrayList<>();

		@Override
		protected int openOptionDialog(String title, String message, int imageType, String[] buttons, int defaultIndex, String[] options,
			int defaultOption, int[] selectedOption)
		{
			asked.add(title);
			offered.add(buttons);
			Picked picked = (Picked)answers.pop();
			selectedOption[0] = picked.option();
			return picked.button();
		}

		@Override
		protected String askNewRootObjectName(String objectType, String name)
		{
			asked.add(objectType + " exists");
			Object answer = answers.pop();
			return answer instanceof String s ? s : null;
		}
	}

	@Test
	void sqlKeywordsAreAskedOnceAndTheAnswerIsKept()
	{
		ScriptedChannel channel = new ScriptedChannel(Boolean.TRUE);

		assertEquals(OK_ACTION, channel.askAllowSQLKeywords());
		assertEquals(OK_ACTION, channel.askAllowSQLKeywords());
		assertEquals(List.of("SQL Keywords"), channel.asked);
		assertEquals(CANCEL_ACTION, new ScriptedChannel(Boolean.FALSE).askAllowSQLKeywords());
	}

	@Test
	void existingGroupsAreUpdatedOrSkippedForTheWholeImport()
	{
		ScriptedChannel yes = new ScriptedChannel(Integer.valueOf(0));
		ScriptedChannel no = new ScriptedChannel(Integer.valueOf(1));

		assertEquals(OVERWRITE_ACTION, yes.askGroupAlreadyExistsAction("Administrators"));
		assertEquals(OVERWRITE_ACTION, yes.askGroupAlreadyExistsAction("Editors"));
		assertEquals(CANCEL_ACTION, no.askGroupAlreadyExistsAction("Administrators"));
		assertEquals(CANCEL_ACTION, no.askGroupAlreadyExistsAction("Editors"));
		assertEquals(1, yes.asked.size());
		assertEquals(1, no.asked.size());
	}

	@Test
	void databaseViewsAreSkippedWhenTheUserDoesNotWantThemAsTables()
	{
		ScriptedChannel channel = new ScriptedChannel(Boolean.FALSE);

		assertTrue(channel.getSkipDatabaseViewsUpdate());
		assertTrue(channel.getSkipDatabaseViewsUpdate());
		assertEquals(1, channel.asked.size());
		assertFalse(new ScriptedChannel(Boolean.TRUE).getSkipDatabaseViewsUpdate());
	}

	@Test
	void metaDataSampleDataAndDatasourcesAreImportedOnYes()
	{
		ScriptedChannel channel = new ScriptedChannel(Boolean.TRUE, Boolean.FALSE, Boolean.TRUE);

		assertEquals(OK_ACTION, channel.askImportMetaData());
		assertEquals(CANCEL_ACTION, channel.askImportSampleData());
		assertEquals(OK_ACTION, channel.askImportDatasources());
		assertEquals(List.of("Meta Data", "Sample Data", "Datasources"), channel.asked);
	}

	@Test
	void sequenceTypesAndDefaultValuesAreAskedOncePerServer()
	{
		ScriptedChannel channel = new ScriptedChannel(Boolean.TRUE, Boolean.FALSE, Boolean.FALSE, Boolean.TRUE);

		assertEquals(OK_ACTION, channel.askOverrideSequenceTypes("crm"));
		assertEquals(CANCEL_ACTION, channel.askOverrideSequenceTypes("example_data"));
		assertEquals(OK_ACTION, channel.askOverrideSequenceTypes("crm"));
		assertEquals(CANCEL_ACTION, channel.askOverrideDefaultValues("crm"));
		assertEquals(OK_ACTION, channel.askOverrideDefaultValues("example_data"));
		assertEquals(CANCEL_ACTION, channel.askOverrideDefaultValues("crm"));
		assertEquals(List.of("Sequence Types", "Sequence Types", "Auto Enter", "Auto Enter"), channel.asked);
	}

	@Test
	void anExistingRootObjectIsRenamedSkippedOrTheImportCancelled()
	{
		ScriptedChannel rename = new ScriptedChannel("crm_copy");
		ScriptedChannel skip = new ScriptedChannel(NO_NAME, Boolean.TRUE);
		ScriptedChannel cancel = new ScriptedChannel(NO_NAME, Boolean.FALSE);

		assertEquals(RENAME_ACTION, rename.askRenameRootObjectAction("crm", IRepository.SOLUTIONS));
		assertEquals("crm_copy", rename.getNewName());
		assertEquals(List.of("Solution exists"), rename.asked);
		assertEquals(SKIP_ACTION, skip.askRenameRootObjectAction("crm", IRepository.SOLUTIONS));
		assertNull(skip.getNewName());
		assertEquals(CANCEL_ACTION, cancel.askRenameRootObjectAction("crm", IRepository.STYLES));
		assertEquals("No new name specified for style 'crm'.", cancel.asked.get(1));
	}

	@Test
	void anExistingStyleIsOverwrittenOrSkippedAndTheAnswerIsKeptPerName()
	{
		ScriptedChannel channel = new ScriptedChannel(Integer.valueOf(0), Integer.valueOf(1));

		assertEquals(OVERWRITE_ACTION, channel.askStyleAlreadyExistsAction("a"));
		assertEquals(SKIP_ACTION, channel.askStyleAlreadyExistsAction("b"));
		assertEquals(OVERWRITE_ACTION, channel.askStyleAlreadyExistsAction("a"));
		assertEquals(SKIP_ACTION, channel.askStyleAlreadyExistsAction("b"));
		assertEquals(2, channel.asked.size());
	}

	@Test
	void overwriteAllOrSkipAllAnswersEveryLaterStyle()
	{
		ScriptedChannel overwriteAll = new ScriptedChannel(Integer.valueOf(2));
		ScriptedChannel skipAll = new ScriptedChannel(Integer.valueOf(3));

		assertEquals(OVERWRITE_ACTION, overwriteAll.askStyleAlreadyExistsAction("a"));
		assertEquals(OVERWRITE_ACTION, overwriteAll.askStyleAlreadyExistsAction("b"));
		assertEquals(SKIP_ACTION, skipAll.askStyleAlreadyExistsAction("a"));
		assertEquals(SKIP_ACTION, skipAll.askStyleAlreadyExistsAction("b"));
		assertEquals(1, overwriteAll.asked.size());
		assertEquals(1, skipAll.asked.size());
	}

	@Test
	void dataModelChangesAreAllowedPerServerOrForAllServers()
	{
		ScriptedChannel perServer = new ScriptedChannel(Integer.valueOf(1), Integer.valueOf(2));

		assertEquals(OK_ACTION, perServer.getAllowDataModelChange("crm"));
		assertEquals(CANCEL_ACTION, perServer.getAllowDataModelChange("example_data"));
		assertEquals(OK_ACTION, perServer.getAllowDataModelChange("crm"));
		assertEquals(CANCEL_ACTION, perServer.getAllowDataModelChange("example_data"));
		assertEquals(2, perServer.asked.size());

		ScriptedChannel allYes = new ScriptedChannel(Integer.valueOf(0));
		assertEquals(OK_ACTION, allYes.getAllowDataModelChange("crm"));
		assertEquals(OK_ACTION, allYes.getAllowDataModelChange("other"));
		ScriptedChannel allNo = new ScriptedChannel(Integer.valueOf(3));
		assertEquals(CANCEL_ACTION, allNo.getAllowDataModelChange("crm"));
		assertEquals(CANCEL_ACTION, allNo.getAllowDataModelChange("other"));
		assertEquals(1, allNo.asked.size());
	}

	@Test
	void aRootObjectNameMismatchFailsTheImportWithAnErrorMessage()
	{
		ScriptedChannel channel = new ScriptedChannel();

		assertEquals(CANCEL_ACTION, channel.askImportRootObjectAsLocalName("crm", "CRM", IRepository.SOLUTIONS));
		assertEquals("ERROR: Solution name mismatch, import name 'crm', workspace name 'CRM'. Import failed.\n", channel.getAllImportantMSGes());
	}

	@Test
	void onlyMessagesAboveDebugAreKeptAsImportant()
	{
		ScriptedChannel channel = new ScriptedChannel();

		channel.info("details", ILogLevel.DEBUG);
		channel.info("imported", ILogLevel.INFO);
		channel.clientInfo("careful", ILogLevel.WARNING);

		assertEquals("INFO: imported\nWARNING: careful\n", channel.getAllImportantMSGes());
	}

	// ---- the servers of the import ----

	private final IServerManagerInternal serverManager = mock(IServerManagerInternal.class);

	@BeforeEach
	void servers()
	{
		IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
		when(appServer.getServerManager()).thenReturn(serverManager);
		ApplicationServerRegistry.destroy();
		ApplicationServerRegistry.setApplicationServerSingleton(appServer);
		ServoyModelManager.setModelForTests(mock(IDeveloperServoyModel.class));
		when(serverManager.getServerNames(false, true, true, false)).thenReturn(new String[] { "crm", "example_data" });
		when(serverManager.getServerNames(true, true, true, false)).thenReturn(new String[] { "crm", "example_data" });
	}

	@AfterEach
	void noServers()
	{
		ServoyModelManager.setModelForTests(null);
		ApplicationServerRegistry.destroy();
	}

	private static ServerConfig config(String name, String url, boolean enabled)
	{
		return new ServerConfig.Builder().setServerName(name).setServerUrl(url).setDriver("org.postgresql.Driver").setEnabled(enabled).build();
	}

	@Test
	void anUnknownServerIsReplacedByTheServerTheUserPicksForTheWholeImport()
	{
		when(serverManager.getServerConfigs()).thenReturn(new ServerConfig[0]);
		ScriptedChannel channel = new ScriptedChannel(new ScriptedChannel.Picked(0, 1));

		assertEquals(RENAME_ACTION, channel.askUnknownServerAction("hr"));
		assertEquals("example_data", channel.getNewName());
		assertEquals(RENAME_ACTION, channel.askUnknownServerAction("hr"), "asked once");
		assertEquals(List.of("Server 'hr'not found"), channel.asked);
		assertEquals(List.of("Replace Server", "Cancel"), List.of(channel.offered.get(0)), "no postgres server to create one with");
	}

	@Test
	void cancellingTheReplacementOfAnUnknownServerCancelsTheImport()
	{
		when(serverManager.getServerConfigs()).thenReturn(new ServerConfig[0]);

		assertEquals(CANCEL_ACTION, new ScriptedChannel(new ScriptedChannel.Picked(1, 0)).askUnknownServerAction("hr"));
	}

	@Test
	void anUnknownServerIsCreatedAsADatabaseNextToAValidPostgresServer() throws Exception
	{
		ServerConfig crm = config("crm", "jdbc:postgresql://localhost:5432/crm?ssl=false", true);
		when(serverManager.getServerConfigs()).thenReturn(new ServerConfig[] { config("old", "jdbc:postgresql://localhost/old", false), crm });
		IServerInternal crmServer = mock(IServerInternal.class, withSettings().extraInterfaces(IServer.class));
		when(serverManager.getServer("crm")).thenReturn((IServer)crmServer);
		when(Boolean.valueOf(crmServer.isValid())).thenReturn(Boolean.TRUE);
		ITransactionConnection connection = mock(ITransactionConnection.class);
		PreparedStatement statement = mock(PreparedStatement.class);
		when(crmServer.getUnmanagedConnection()).thenReturn(connection);
		when(connection.prepareStatement("CREATE DATABASE \"hr\" WITH ENCODING 'UNICODE';")).thenReturn(statement);
		ScriptedChannel channel = new ScriptedChannel(new ScriptedChannel.Picked(1, 0));

		assertEquals(RETRY_ACTION, channel.askUnknownServerAction("hr"), "the import tries again with the new server");

		assertEquals(List.of("Replace Server", "Create Server", "Cancel"), List.of(channel.offered.get(0)));
		verify(statement).execute();
		verify(connection).close();
		ArgumentCaptor<ServerConfig> saved = ArgumentCaptor.forClass(ServerConfig.class);
		verify(serverManager).saveServerConfig(isNull(), saved.capture());
		assertEquals("hr", saved.getValue().getServerName());
		assertEquals("jdbc:postgresql://localhost:5432/hr?ssl=false", saved.getValue().getServerUrl());
		assertTrue(saved.getValue().isEnabled());
		verify(serverManager).testServerConfigConnection(saved.getValue(), 0);
	}

	@Test
	void aDisabledServerIsEnabledWhenTheUserAgrees() throws Exception
	{
		when(serverManager.getServerConfig("hr")).thenReturn(config("hr", "jdbc:postgresql://localhost/hr", false));

		assertEquals(CANCEL_ACTION, new ScriptedChannel(Boolean.FALSE).askUnknownServerAction("hr"));
		verify(serverManager, never()).saveServerConfig(any(), any());

		ScriptedChannel agrees = new ScriptedChannel(Boolean.TRUE);
		assertEquals(RETRY_ACTION, agrees.askUnknownServerAction("hr"));
		assertEquals(List.of("Server found"), agrees.asked);
		ArgumentCaptor<ServerConfig> saved = ArgumentCaptor.forClass(ServerConfig.class);
		verify(serverManager).saveServerConfig(eq("hr"), saved.capture());
		assertTrue(saved.getValue().isEnabled());
	}

	@Test
	void anEnabledServerThatIsKnownIsNotAskedFor()
	{
		when(serverManager.getServerConfig("crm")).thenReturn(config("crm", "jdbc:postgresql://localhost/crm", true));
		ScriptedChannel channel = new ScriptedChannel();

		assertEquals(CANCEL_ACTION, channel.askUnknownServerAction("crm"), "nothing to rename to");
		assertTrue(channel.asked.isEmpty());
	}

	@Test
	void theUserDataInTheRepositoryServerGoesToThePickedServerAndIsAskedOnce()
	{
		ScriptedChannel channel = new ScriptedChannel(new ScriptedChannel.Picked(0, 1));

		assertEquals("example_data", channel.askServerForRepositoryUserData());
		assertEquals("example_data", channel.askServerForRepositoryUserData());
		assertEquals(List.of("User data in Repository Server"), channel.asked);

		assertNull(new ScriptedChannel(new ScriptedChannel.Picked(1, 0)).askServerForRepositoryUserData(), "skipped");
	}

	@Test
	void theFixedAnswersOfTheDeveloperImport()
	{
		ScriptedChannel channel = new ScriptedChannel();

		assertEquals(OK_ACTION, channel.askForImportPolicy("crm", IRepository.SOLUTIONS, true));
		assertEquals(CANCEL_ACTION, channel.askMediaChangedAction("logo.png"));
		assertEquals(CANCEL_ACTION, channel.askMediaNameCollisionAction("logo.png"));
		assertEquals(CANCEL_ACTION, channel.askUpdateSequences());
		assertFalse(channel.getDeleteEnabled());
		assertFalse(channel.getMergeEnabled());
		assertFalse(channel.getOverwriteEnabled());
		assertFalse(channel.getUseLocalOnMergeConflict());
		assertFalse(channel.compactSolutions());
		assertTrue(channel.allowImportEmptySolution());
		assertTrue(channel.getMustAuthenticate(true));
		assertFalse(channel.getMustAuthenticate(false));
		assertTrue(channel.getInsertNewI18NKeysOnly());
		assertFalse(channel.getAddUsersToAdministratorGroup());
		assertNull(channel.getImporterUsername());
		assertTrue(channel.getDisplayDataModelChange());
		assertFalse(new EclipseImportUserChannel(false, null).getDisplayDataModelChange());
		assertTrue(channel.asked.isEmpty());
	}
}
