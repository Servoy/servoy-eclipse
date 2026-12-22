package com.servoy.eclipse.exporter.setuppipeline;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SetupPipelineJenkinsCustomPageLogicTest
{
	@TempDir
	Path tmp;

	private Path favicons;

	@BeforeEach
	void createFaviconDir() throws IOException
	{
		favicons = Files.createDirectory(tmp.resolve("favicons"));
		for (String name : SetupPipelineJenkinsCustomPageLogic.REQUIRED_FAVICONS)
		{
			Files.writeString(favicons.resolve(name), "x");
		}
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "   " })
	void blankFaviconDirIsRequired(String dir)
	{
		assertIncomplete(SetupPipelineJenkinsCustomPageLogic.validate(dir, ""), "Favicons directory is required.");
	}

	@Test
	void missingFaviconDirIsInvalid()
	{
		assertIncomplete(SetupPipelineJenkinsCustomPageLogic.validate(tmp.resolve("nope").toString(), ""), "Favicons directory is invalid.");
	}

	@Test
	void faviconPathThatIsAFileIsInvalid()
	{
		String file = favicons.resolve("favicon.ico").toString();
		assertIncomplete(SetupPipelineJenkinsCustomPageLogic.validate(file, ""), "Favicons directory is invalid.");
	}

	@ParameterizedTest
	@ValueSource(strings = { "favicon.ico", "favicon32x32.png", "favicon192x192.png" })
	void eachRequiredFaviconMustExist(String missing) throws IOException
	{
		Files.delete(favicons.resolve(missing));
		assertIncomplete(SetupPipelineJenkinsCustomPageLogic.validate(favicons.toString(), ""), "Missing required favicon: " + missing);
	}

	@Test
	void firstMissingFaviconIsReported() throws IOException
	{
		Files.delete(favicons.resolve("favicon32x32.png"));
		Files.delete(favicons.resolve("favicon192x192.png"));
		assertIncomplete(SetupPipelineJenkinsCustomPageLogic.validate(favicons.toString(), ""), "Missing required favicon: favicon32x32.png");
	}

	@Test
	void faviconDirIsTrimmed()
	{
		SetupPipelineJenkinsCustomPageLogic.Result result = SetupPipelineJenkinsCustomPageLogic.validate("  " + favicons + "  ", "");
		assertAll(() -> assertTrue(result.complete()), () -> assertNull(result.errorMessage()));
	}

	@Test
	void completeWithFaviconsAndNoPropertiesFile()
	{
		SetupPipelineJenkinsCustomPageLogic.Result result = SetupPipelineJenkinsCustomPageLogic.validate(favicons.toString(), "   ");
		assertAll(() -> assertTrue(result.complete()), () -> assertNull(result.errorMessage()));
	}

	@Test
	void missingPropertiesFileIsReported()
	{
		assertIncomplete(SetupPipelineJenkinsCustomPageLogic.validate(favicons.toString(), tmp.resolve("servoy.properties").toString()),
			"servoy.properties file does not exist.");
	}

	@Test
	void existingPropertiesFileGivesNoErrorButDisablesNext() throws IOException
	{
		Path props = Files.writeString(tmp.resolve("servoy.properties"), "a=b");
		SetupPipelineJenkinsCustomPageLogic.Result result = SetupPipelineJenkinsCustomPageLogic.validate(favicons.toString(), " " + props + " ");
		assertAll(() -> assertFalse(result.complete()), () -> assertNull(result.errorMessage()));
	}

	private static void assertIncomplete(SetupPipelineJenkinsCustomPageLogic.Result result, String expectedMessage)
	{
		assertAll(() -> assertFalse(result.complete()), () -> assertEquals(expectedMessage, result.errorMessage()));
	}
}
