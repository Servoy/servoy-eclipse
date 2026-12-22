package com.servoy.eclipse.exporter.setuppipeline;

import java.io.File;

final class SetupPipelineJenkinsCustomPageLogic
{
	static final String[] REQUIRED_FAVICONS = { "favicon.ico", "favicon32x32.png", "favicon192x192.png" };

	record Result(boolean complete, String errorMessage)
	{
	}

	private SetupPipelineJenkinsCustomPageLogic()
	{
	}

	static Result validate(String faviconDirText, String servoyPropsText)
	{
		String faviconPath = faviconDirText.trim();
		if (faviconPath.isEmpty())
		{
			return new Result(false, "Favicons directory is required.");
		}

		File favDir = new File(faviconPath);
		if (!favDir.exists() || !favDir.isDirectory())
		{
			return new Result(false, "Favicons directory is invalid.");
		}

		for (String f : REQUIRED_FAVICONS)
		{
			if (!new File(favDir, f).exists())
			{
				return new Result(false, "Missing required favicon: " + f);
			}
		}

		String propsPath = servoyPropsText.trim();
		if (!propsPath.isEmpty())
		{
			if (!new File(propsPath).exists())
			{
				return new Result(false, "servoy.properties file does not exist.");
			}
			return new Result(false, null);
		}

		return new Result(true, null);
	}
}
