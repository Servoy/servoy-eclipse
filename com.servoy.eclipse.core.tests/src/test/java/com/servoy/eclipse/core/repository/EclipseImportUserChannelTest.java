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
import static com.servoy.j2db.util.xmlxport.IXMLImportUserChannel.SKIP_ACTION;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.util.ILogLevel;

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
