package com.servoy.eclipse.warexporter.ui.wizard;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.servoy.j2db.util.Utils;

final class DirectorySelectionPageLogic
{
	private DirectorySelectionPageLogic()
	{
	}

	static boolean isAcceptedFileType(String fileName)
	{
		return fileName.toLowerCase().endsWith(".jar") || fileName.toLowerCase().endsWith(".zip");
	}

	static String[] appendRequiredLabelAndFolderBrackets(Object[] fileNames, String[] requiredFiles)
	{
		ArrayList<String> appendRequiredFileNames = new ArrayList<String>();
		List<String> requiredFilesAsList = requiredFiles != null && requiredFiles.length > 0 ? Arrays.asList(requiredFiles) : null;
		String sFileName;
		for (Object fileName : fileNames)
		{
			sFileName = fileName.toString();
			if (isAcceptedFileType(sFileName))
			{
				if (requiredFilesAsList != null && requiredFilesAsList.indexOf(sFileName) != -1)
					appendRequiredFileNames.add(0, sFileName + DirectorySelectionPage.REQUIRED_LABEL);
				else appendRequiredFileNames.add(sFileName);
			}
			else
			{
				appendRequiredFileNames.add('[' + sFileName + ']');
			}
		}
		return appendRequiredFileNames.toArray(new String[appendRequiredFileNames.size()]);
	}

	static String[] removeRequiredLabelAndFolderBrackets(Object[] fileNames, String[] requiredFiles)
	{
		ArrayList<String> removeRequiedFileNames = new ArrayList<String>();
		List<String> requiredFilesAsList = requiredFiles != null && requiredFiles.length > 0 ? Arrays.asList(requiredFiles) : null;
		String sFileName, requiredFileName;
		for (Object fileName : fileNames)
		{
			sFileName = fileName.toString();
			if (requiredFilesAsList != null && sFileName.endsWith(DirectorySelectionPage.REQUIRED_LABEL))
			{
				requiredFileName = sFileName.substring(0, sFileName.length() - DirectorySelectionPage.REQUIRED_LABEL.length());
				if (requiredFilesAsList.indexOf(requiredFileName) != -1) sFileName = requiredFileName;
			}
			else if (sFileName.startsWith("[") && sFileName.endsWith("]"))
			{
				sFileName = sFileName.substring(1, sFileName.length() - 1);
			}
			removeRequiedFileNames.add(sFileName);
		}
		return removeRequiedFileNames.toArray(new String[removeRequiedFileNames.size()]);
	}

	static Object[] listElements(Object inputElement, boolean includeSubdirectories, String[] requiredFiles)
	{
		if (inputElement instanceof File)
		{
			final String[] fileNames = ((File)inputElement).list((dir, name) -> isAcceptedFileType(name));
			if (includeSubdirectories)
			{
				String[] directoryNames = ((File)inputElement).list((dir, name) -> {
					for (String fileName : fileNames)
					{
						String fileNameNoExtension = fileName.substring(0, fileName.indexOf('.'));
						if (fileNameNoExtension.equalsIgnoreCase(name)) return false;
					}
					return new File(dir, name).isDirectory();
				});
				return appendRequiredLabelAndFolderBrackets(Utils.arrayJoin(fileNames, directoryNames), requiredFiles);
			}
			return appendRequiredLabelAndFolderBrackets(fileNames, requiredFiles);
		}
		return null;
	}

	static List<String> requiredLabelsToCheck(String[] requiredFiles, boolean onlyNonNull)
	{
		List<String> labels = new ArrayList<>();
		if (requiredFiles != null)
		{
			for (String requiredFile : requiredFiles)
			{
				if (!onlyNonNull || requiredFile != null) labels.add(requiredFile + DirectorySelectionPage.REQUIRED_LABEL);
			}
		}
		return labels;
	}

	static boolean hasUncheckedItems(int checkedCount, int itemCount)
	{
		return checkedCount < itemCount;
	}
}
