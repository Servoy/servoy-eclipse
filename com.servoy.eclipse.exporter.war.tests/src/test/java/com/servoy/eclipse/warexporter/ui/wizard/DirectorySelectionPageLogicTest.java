package com.servoy.eclipse.warexporter.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DirectorySelectionPageLogicTest
{
	@TempDir
	Path tmp;

	@ParameterizedTest
	@ValueSource(strings = { "a.jar", "B.JAR", "c.zip", "d.Zip" })
	void jarsAndZipsAreAccepted(String name)
	{
		assertTrue(DirectorySelectionPageLogic.isAcceptedFileType(name));
	}

	@ParameterizedTest
	@ValueSource(strings = { "readme.txt", "folder", "jar" })
	void otherNamesAreNotAccepted(String name)
	{
		assertFalse(DirectorySelectionPageLogic.isAcceptedFileType(name));
	}

	@Test
	void requiredFilesAreLabelledFirstAndFoldersBracketed()
	{
		assertArrayEquals(new String[] { "h2.jar (required)", "a.jar", "[folder]" },
			DirectorySelectionPageLogic.appendRequiredLabelAndFolderBrackets(new Object[] { "a.jar", "h2.jar", "folder" }, new String[] { "h2.jar" }));
	}

	@Test
	void bracketsAndLabelsAreRemoved()
	{
		assertArrayEquals(new String[] { "h2.jar", "folder", "x.jar (required)" },
			DirectorySelectionPageLogic.removeRequiredLabelAndFolderBrackets(new Object[] { "h2.jar (required)", "[folder]", "x.jar (required)" },
				new String[] { "h2.jar" }));
	}

	@Test
	void withoutRequiredArrayNothingIsLabelled()
	{
		assertArrayEquals(new String[] { "h2.jar" }, DirectorySelectionPageLogic.appendRequiredLabelAndFolderBrackets(new Object[] { "h2.jar" }, null));
	}

	@Test
	void halfBracketedNameIsKept()
	{
		assertArrayEquals(new String[] { "[folder", "folder]" },
			DirectorySelectionPageLogic.removeRequiredLabelAndFolderBrackets(new Object[] { "[folder", "folder]" }, null));
	}

	@Test
	void withoutRequiredFilesALabelIsKeptAndBracketsRemoved()
	{
		assertArrayEquals(new String[] { "h2.jar (required)", "folder" },
			DirectorySelectionPageLogic.removeRequiredLabelAndFolderBrackets(new Object[] { "h2.jar (required)", "[folder]" }, new String[0]));
	}

	private void fill() throws IOException
	{
		Files.writeString(tmp.resolve("a.jar"), "");
		Files.writeString(tmp.resolve("readme.txt"), "");
		Files.createDirectories(tmp.resolve("a"));
		Files.createDirectories(tmp.resolve("plugin"));
	}

	@Test
	void listingWithoutSubdirectoriesHasOnlyArchives() throws IOException
	{
		fill();
		assertEquals(Set.of("a.jar (required)"),
			new TreeSet<>(Arrays.asList(DirectorySelectionPageLogic.listElements(tmp.toFile(), false, new String[] { "a.jar" }))));
	}

	@Test
	void listingWithSubdirectoriesSkipsFoldersNamedLikeAnArchive() throws IOException
	{
		fill();
		assertEquals(Set.of("a.jar", "[plugin]"), new TreeSet<>(Arrays.asList(DirectorySelectionPageLogic.listElements(tmp.toFile(), true, null))));
	}

	@Test
	void listingOfANonFileIsNull()
	{
		assertNull(DirectorySelectionPageLogic.listElements("x", true, null));
	}

	@Test
	void requiredLabelsIncludeNullEntriesUnlessFiltered()
	{
		String[] required = { "h2.jar", null };
		assertEquals(List.of("h2.jar (required)", "null (required)"), DirectorySelectionPageLogic.requiredLabelsToCheck(required, false));
		assertEquals(List.of("h2.jar (required)"), DirectorySelectionPageLogic.requiredLabelsToCheck(required, true));
	}

	@Test
	void noRequiredFilesGiveNoLabels()
	{
		assertEquals(List.of(), DirectorySelectionPageLogic.requiredLabelsToCheck(null, false));
	}

	@Test
	void uncheckedItemsAreDetected()
	{
		assertTrue(DirectorySelectionPageLogic.hasUncheckedItems(1, 2));
		assertFalse(DirectorySelectionPageLogic.hasUncheckedItems(2, 2));
	}
}
