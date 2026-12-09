package com.servoy.eclipse.cypress.services;

import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;

public class FormSpecGeneratorSolutionPrefixTest
{
	// NOTE: solution-prefixed path generation (getSpecFilePath/getSetupFilePath
	// with a solutionName) requires a real workspace + active Servoy solution
	// (ResourcesPlugin.getWorkspace()), so the behavioral assertions for those
	// live in FormSpecGeneratorSolutionPrefixIntegrationTest (PDE plug-in test,
	// package ...cypress.integrationpde) instead of here.

	@Test
	public void testFindExistingSpecFileReturnsNullWhenNothingExists()
	{
		FormSpecGenerator gen = new FormSpecGenerator();
		Path result = gen.findExistingSpecFile("nonExistentForm", "nonExistentSolution");
		assertNull(result, "findExistingSpecFile must return null when no file exists");
	}

	@Test
	public void testFindExistingSetupFileReturnsNullWhenNothingExists()
	{
		FormSpecGenerator gen = new FormSpecGenerator();
		Path result = gen.findExistingSetupFile("nonExistentForm", "nonExistentSolution");
		assertNull(result, "findExistingSetupFile must return null when no file exists");
	}

	// SVY-21514: FormSpecRunner resolves the owner solution of a (module) form to find its <owner>.<form> spec
	@Test
	public void testResolveOwnerSolutionNameReturnsNullWithoutActiveProject()
	{
		assertNull(new FormSpecGenerator().resolveOwnerSolutionName("nonExistentForm"),
			"resolveOwnerSolutionName must return null when the form cannot be resolved");
	}

}
