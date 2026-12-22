package com.servoy.eclipse.exporter.setuppipeline;

import java.nio.file.Path;

final class SetupPipelineSolutionsPageLogic
{
	static final String RESOURCES_PROJECT = "resources";

	private SetupPipelineSolutionsPageLogic()
	{
	}

	static boolean isSelectableNonActiveSolution(boolean open, String projectName, Path projectParentDir, String activeSolutionName,
		Path activeSolutionParentDir)
	{
		return open && !projectName.equals(activeSolutionName) && activeSolutionParentDir.equals(projectParentDir) &&
			!projectName.equals(RESOURCES_PROJECT);
	}
}
