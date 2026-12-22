package com.servoy.eclipse.exporter.setuppipeline;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class SetupPipelineSolutionsPageLogicTest
{
	private static final Path PARENT = Path.of("repo");

	@Test
	void openSiblingSolutionIsSelectable()
	{
		assertTrue(SetupPipelineSolutionsPageLogic.isSelectableNonActiveSolution(true, "module", PARENT, "main", PARENT));
	}

	@Test
	void closedProjectIsNotSelectable()
	{
		assertFalse(SetupPipelineSolutionsPageLogic.isSelectableNonActiveSolution(false, "module", PARENT, "main", PARENT));
	}

	@Test
	void activeSolutionIsNotSelectable()
	{
		assertFalse(SetupPipelineSolutionsPageLogic.isSelectableNonActiveSolution(true, "main", PARENT, "main", PARENT));
	}

	@Test
	void projectInAnotherFolderIsNotSelectable()
	{
		assertFalse(SetupPipelineSolutionsPageLogic.isSelectableNonActiveSolution(true, "module", Path.of("other"), "main", PARENT));
	}

	@Test
	void resourcesProjectIsNotSelectable()
	{
		assertFalse(SetupPipelineSolutionsPageLogic.isSelectableNonActiveSolution(true, "resources", PARENT, "main", PARENT));
	}
}
