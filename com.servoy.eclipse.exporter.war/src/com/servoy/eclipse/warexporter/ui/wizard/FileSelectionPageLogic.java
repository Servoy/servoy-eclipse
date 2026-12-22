package com.servoy.eclipse.warexporter.ui.wizard;

import java.io.File;
import java.util.function.BooleanSupplier;

import org.eclipse.jface.dialogs.IMessageProvider;

import com.servoy.eclipse.model.export.IExportSolutionModel;
import com.servoy.eclipse.warexporter.export.ExportWarModel;

final class FileSelectionPageLogic
{
	record BrowseStart(String filterPath, String fileName)
	{
	}

	record FlipResult(boolean canFlip, String message, int messageType)
	{
	}

	private FileSelectionPageLogic()
	{
	}

	static String validateWarFileName(String potentialFileName)
	{
		if (!potentialFileName.endsWith(".war"))
		{
			return "Path must be a war file.";
		}
		try
		{
			new File(potentialFileName).getCanonicalPath();
		}
		catch (Exception ex)
		{
			return "Invalid path.";
		}
		return null;
	}

	static BrowseStart browseStart(String warFileName)
	{
		if (warFileName == null) return null;
		File f = new File(warFileName);
		if (f.isDirectory())
		{
			return new BrowseStart(f.getAbsolutePath(), null);
		}
		return new BrowseStart(f.getParent(), f.getName());
	}

	static FlipResult canFlipToNextPage(String warFileName, boolean activeSolutionMissing, String fileNameText)
	{
		boolean result = true;
		String message = null;
		int messageType = IMessageProvider.NONE;
		if (activeSolutionMissing)
		{
			message = "There is no active solution.";
			messageType = IMessageProvider.WARNING;
			result = false;
		}
		if (fileNameText.length() == 0)
		{
			result = false;
		}
		else
		{
			File f = new File(warFileName);
			if (f.exists())
			{
				if (f.isDirectory())
				{
					message = "Specified path points to an existing folder.";
					messageType = IMessageProvider.WARNING;
					result = false;
				}
				else
				{
					message = "Specified path points to an existing file.";
					messageType = IMessageProvider.INFORMATION;
				}
			}
		}
		return new FlipResult(result, message, messageType);
	}

	static boolean mayGoToNextPage(String warFileName, boolean exportActiveSolution, BooleanSupplier confirmWithoutActiveSolution,
		BooleanSupplier confirmOverwrite)
	{
		if (warFileName == null) return false;
		if (!exportActiveSolution && !confirmWithoutActiveSolution.getAsBoolean())
		{
			return false;
		}
		if (new File(warFileName).exists() && !confirmOverwrite.getAsBoolean())
		{
			return false;
		}
		return true;
	}

	static void restoreModelDefaults(ExportWarModel exportModel)
	{
		exportModel.setFileName(null);
		exportModel.setExportActiveSolution(true);
		exportModel.setExportSampleData(false);
		exportModel.setOverrideDefaultValues(false);
		exportModel.setExportMetaData(false);
		exportModel.setCheckMetadataTables(false);
		exportModel.setExportSampleData(false);
		exportModel.setNumberOfSampleDataExported(IExportSolutionModel.DEFAULT_NUMBER_OF_SAMPLE_DATA_ROWS_IF_DATA_IS_EXPORTED);
		exportModel.setExportI18NData(false);
		exportModel.setInsertNewI18NKeysOnly(false);
		exportModel.setImportUserPolicy(0);
	}
}
