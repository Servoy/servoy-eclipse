package com.servoy.eclipse.exporter.ngdesktop.ui.wizard;

import java.io.File;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.List;
import java.util.function.Supplier;

import org.eclipse.jface.dialogs.IDialogSettings;

import com.servoy.eclipse.core.util.SemVerComparator;

final class ExportPageLogic
{
	static final String FIRST_VERSION_THAT_SUPPORTS_UPDATES = "2020.12";

	record IncludeUpdateState(boolean visible, String text, boolean clearSelection)
	{
	}

	record PageValues(String appUrl, String versionText, boolean includeUpdateVisible, boolean includeUpdateSelected, String iconPath,
		String imagePath, String copyright, String height, String width, String appName, String updateUrl, String email, boolean storeData)
	{
	}

	private ExportPageLogic()
	{
	}

	static boolean isDeprecatedVersion(String versionText)
	{
		return versionText.startsWith("*");
	}

	static boolean isUpdatableVersion(List<String> selectedPlatforms, String versionText)
	{
		if (selectedPlatforms.size() == 0) return false;
		final int result = SemVerComparator.compare(versionText, FIRST_VERSION_THAT_SUPPORTS_UPDATES);
		if (result >= 0)
			return true;
		return false;
	}

	static void togglePlatform(List<String> selectedPlatforms, String selectedPlatform)
	{
		final int index = selectedPlatforms.indexOf(selectedPlatform);

		if (index >= 0) selectedPlatforms.remove(index);
		else selectedPlatforms.add(selectedPlatform);
	}

	static IncludeUpdateState includeUpdateState(List<String> selectedPlatforms, String versionText, boolean currentSelection)
	{
		if (!selectedPlatforms.contains(ExportPage.WINDOWS_PLATFORM)) return new IncludeUpdateState(false, null, false);
		if (!isUpdatableVersion(selectedPlatforms, versionText)) return new IncludeUpdateState(false, null, false);
		final String text = selectedPlatforms.size() > 1 ? "Include update (Windows)" : "Include update";
		final boolean keepSelection = currentSelection == true && isUpdatableVersion(selectedPlatforms, versionText);
		return new IncludeUpdateState(true, text, !keepSelection);
	}

	static String updateUrl(String storedUpdateUrl, String applicationUrlText, Supplier<String> applicationUrl)
	{
		String urlStr = storedUpdateUrl;
		if (urlStr == null || urlStr.trim().length() == 0)
		{
			urlStr = applicationUrlText.trim();
			URL myUrl = null;
			try
			{
				myUrl = new URL(urlStr);
			}
			catch (final MalformedURLException e)
			{
				urlStr = applicationUrl.get();
				try
				{
					myUrl = new URL(urlStr);
				}
				catch (final MalformedURLException e1)
				{
					//nothing to do
				}
			}
			if (myUrl != null) urlStr = myUrl.getProtocol() + "://" + myUrl.getAuthority() + "/updates";
		}
		return urlStr;
	}

	static String appName(String storedAppName)
	{
		String appName = storedAppName;
		if (appName == null || appName.trim().length() == 0) appName = "ngdesktop";
		return appName;
	}

	static int versionIndex(List<String> remoteVersions, String storedVersion)
	{
		final int result = remoteVersions.indexOf(storedVersion);
		return result < 0 ? -1 : result;
	}

	static String dlgInitPath(String value, String userHome, Supplier<String> initialImportPath)
	{
		if (value != null && value.trim().length() > 0 && new File(value).exists()) return value;
		if (userHome != null) return userHome;
		return initialImportPath.get();
	}

	static String browseFilterPath(String dlgInitPath)
	{
		final File myFile = new File(dlgInitPath);
		return myFile.isDirectory() ? myFile.getAbsolutePath() : myFile.getParent();
	}

	static void saveState(IDialogSettings settings, List<String> selectedPlatforms, PageValues values)
	{
		String ngdesktop_version = values.versionText();
		if (ngdesktop_version.startsWith("*")) ngdesktop_version = ngdesktop_version.substring(1).trim();

		settings.put("win_export", selectedPlatforms.indexOf(ExportPage.WINDOWS_PLATFORM) != -1);
		settings.put("osx_export", selectedPlatforms.indexOf(ExportPage.MACOS_PLATFORM) != -1);
		settings.put("linux_export", selectedPlatforms.indexOf(ExportPage.LINUX_PLATFORM) != -1);
		settings.put("app_url", values.appUrl().trim());
		settings.put("ngdesktop_version", ngdesktop_version);
		settings.put("include_update", values.includeUpdateVisible() && values.includeUpdateSelected());
		settings.put("icon_path", values.iconPath().trim());
		settings.put("image_path", values.imagePath().trim());
		settings.put("copyright", values.copyright());
		settings.put("ngdesktop_height", values.height().trim());
		settings.put("ngdesktop_width", values.width().trim());
		settings.put("application_name", values.appName().trim());
		settings.put("update_url", values.updateUrl().trim());
		settings.put("email_address", values.email().trim());
		settings.put("store_data", values.storeData());
	}
}
