package com.servoy.eclipse.warexporter.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.jface.dialogs.IMessageProvider;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InOrder;

import com.servoy.eclipse.model.export.IExportSolutionModel;
import com.servoy.eclipse.warexporter.export.ExportWarModel;

class FileSelectionPageLogicTest
{
	@TempDir
	Path tmp;

	@Nested
	class ValidateWarFileName
	{
		@Test
		void nonWarNameIsRejected()
		{
			assertEquals("Path must be a war file.", FileSelectionPageLogic.validateWarFileName(tmp.resolve("out.zip").toString()));
		}

		@Test
		void warNameIsAccepted()
		{
			assertNull(FileSelectionPageLogic.validateWarFileName(tmp.resolve("out.war").toString()));
		}

		@Test
		void pathThatCannotBeResolvedIsInvalid()
		{
			assertEquals("Invalid path.", FileSelectionPageLogic.validateWarFileName("bad\u0000name.war"));
		}
	}

	@Nested
	class BrowseStart
	{
		@Test
		void noFileNameGivesNoStart()
		{
			assertNull(FileSelectionPageLogic.browseStart(null));
		}

		@Test
		void directoryIsTheFilterPathWithoutFileName()
		{
			FileSelectionPageLogic.BrowseStart start = FileSelectionPageLogic.browseStart(tmp.toString());
			assertAll(
				() -> assertEquals(tmp.toFile().getAbsolutePath(), start.filterPath()),
				() -> assertNull(start.fileName()));
		}

		@Test
		void fileGivesItsParentAndName()
		{
			File war = tmp.resolve("app.war").toFile();
			FileSelectionPageLogic.BrowseStart start = FileSelectionPageLogic.browseStart(war.getPath());
			assertAll(
				() -> assertEquals(war.getParent(), start.filterPath()),
				() -> assertEquals("app.war", start.fileName()));
		}
	}

	@Nested
	class CanFlipToNextPage
	{
		@Test
		void newFileCanFlipWithoutMessage()
		{
			assertEquals(new FileSelectionPageLogic.FlipResult(true, null, IMessageProvider.NONE),
				FileSelectionPageLogic.canFlipToNextPage(tmp.resolve("new.war").toString(), false, "new.war"));
		}

		@Test
		void missingActiveSolutionWarns()
		{
			assertEquals(new FileSelectionPageLogic.FlipResult(false, "There is no active solution.", IMessageProvider.WARNING),
				FileSelectionPageLogic.canFlipToNextPage(tmp.resolve("new.war").toString(), true, "new.war"));
		}

		@Test
		void emptyTextCannotFlipAndKeepsTheActiveSolutionWarning()
		{
			assertEquals(new FileSelectionPageLogic.FlipResult(false, "There is no active solution.", IMessageProvider.WARNING),
				FileSelectionPageLogic.canFlipToNextPage(tmp.toString(), true, ""));
		}

		@Test
		void emptyTextWithActiveSolutionCannotFlipWithoutMessage()
		{
			assertEquals(new FileSelectionPageLogic.FlipResult(false, null, IMessageProvider.NONE),
				FileSelectionPageLogic.canFlipToNextPage(tmp.toString(), false, ""));
		}

		@Test
		void existingFolderWarns()
		{
			assertEquals(new FileSelectionPageLogic.FlipResult(false, "Specified path points to an existing folder.", IMessageProvider.WARNING),
				FileSelectionPageLogic.canFlipToNextPage(tmp.toString(), false, tmp.toString()));
		}

		@Test
		void existingFileInformsAndOverridesTheActiveSolutionWarning() throws IOException
		{
			Path war = Files.writeString(tmp.resolve("app.war"), "");
			assertEquals(new FileSelectionPageLogic.FlipResult(false, "Specified path points to an existing file.", IMessageProvider.INFORMATION),
				FileSelectionPageLogic.canFlipToNextPage(war.toString(), true, war.toString()));
		}

		@Test
		void existingFileCanFlip() throws IOException
		{
			Path war = Files.writeString(tmp.resolve("app.war"), "");
			assertEquals(new FileSelectionPageLogic.FlipResult(true, "Specified path points to an existing file.", IMessageProvider.INFORMATION),
				FileSelectionPageLogic.canFlipToNextPage(war.toString(), false, war.toString()));
		}
	}

	@Nested
	class MayGoToNextPage
	{
		private final AtomicInteger activeAsked = new AtomicInteger();
		private final AtomicInteger overwriteAsked = new AtomicInteger();

		private boolean go(String warFileName, boolean exportActiveSolution, boolean confirmActive, boolean confirmOverwrite)
		{
			return FileSelectionPageLogic.mayGoToNextPage(warFileName, exportActiveSolution, () -> {
				activeAsked.incrementAndGet();
				return confirmActive;
			}, () -> {
				overwriteAsked.incrementAndGet();
				return confirmOverwrite;
			});
		}

		@Test
		void noFileNameStopsWithoutAsking()
		{
			assertAll(
				() -> assertFalse(go(null, false, true, true)),
				() -> assertEquals(0, activeAsked.get()),
				() -> assertEquals(0, overwriteAsked.get()));
		}

		@Test
		void newFileWithActiveSolutionAsksNothing()
		{
			assertAll(
				() -> assertTrue(go(tmp.resolve("new.war").toString(), true, false, false)),
				() -> assertEquals(0, activeAsked.get()),
				() -> assertEquals(0, overwriteAsked.get()));
		}

		@Test
		void declinedExportWithoutActiveSolutionStopsBeforeTheOverwriteQuestion() throws IOException
		{
			Path war = Files.writeString(tmp.resolve("app.war"), "");
			assertAll(
				() -> assertFalse(go(war.toString(), false, false, true)),
				() -> assertEquals(1, activeAsked.get()),
				() -> assertEquals(0, overwriteAsked.get()));
		}

		@Test
		void confirmedExportWithoutActiveSolutionContinues()
		{
			assertAll(
				() -> assertTrue(go(tmp.resolve("new.war").toString(), false, true, false)),
				() -> assertEquals(1, activeAsked.get()),
				() -> assertEquals(0, overwriteAsked.get()));
		}

		@Test
		void declinedOverwriteStops() throws IOException
		{
			Path war = Files.writeString(tmp.resolve("app.war"), "");
			assertAll(
				() -> assertFalse(go(war.toString(), true, false, false)),
				() -> assertEquals(1, overwriteAsked.get()));
		}

		@Test
		void confirmedOverwriteContinues() throws IOException
		{
			Path war = Files.writeString(tmp.resolve("app.war"), "");
			assertTrue(go(war.toString(), true, false, true));
		}
	}

	@Test
	void restoreModelDefaultsResetsTheModelInTheOriginalOrder()
	{
		ExportWarModel model = mock(ExportWarModel.class);
		FileSelectionPageLogic.restoreModelDefaults(model);
		InOrder order = inOrder(model);
		order.verify(model).setFileName(null);
		order.verify(model).setExportActiveSolution(true);
		order.verify(model).setExportSampleData(false);
		order.verify(model).setOverrideDefaultValues(false);
		order.verify(model).setExportMetaData(false);
		order.verify(model).setCheckMetadataTables(false);
		order.verify(model).setExportSampleData(false);
		order.verify(model).setNumberOfSampleDataExported(IExportSolutionModel.DEFAULT_NUMBER_OF_SAMPLE_DATA_ROWS_IF_DATA_IS_EXPORTED);
		order.verify(model).setExportI18NData(false);
		order.verify(model).setInsertNewI18NKeysOnly(false);
		order.verify(model).setImportUserPolicy(0);
		verify(model, times(2)).setExportSampleData(false);
		verifyNoMoreInteractions(model);
	}
}
