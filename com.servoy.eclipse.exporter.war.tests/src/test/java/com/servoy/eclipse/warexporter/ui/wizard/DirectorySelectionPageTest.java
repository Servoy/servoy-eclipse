package com.servoy.eclipse.warexporter.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DirectorySelectionPageTest
{
	@TempDir
	Path tmp;

	private DirectorySelectionPage page(File directory, String[] required, boolean includeSubdirectories)
	{
		return new DirectorySelectionPage("pluginpage", "Choose plugins", "Select the plugins", directory, new ArrayList<>(), required, true,
			includeSubdirectories, "export_war_plugins");
	}

	@Test
	void shortConstructorSetsTitleAndDescription()
	{
		DirectorySelectionPage page = new DirectorySelectionPage("driverpage", "Choose drivers", "Select the drivers", tmp.toFile(), new ArrayList<>(),
			null, false);
		assertAll(
			() -> assertEquals("driverpage", page.getName()),
			() -> assertEquals("Choose drivers", page.getTitle()),
			() -> assertEquals("Select the drivers", page.getDescription()));
	}

	@Test
	void requiredFilesAreLabelledAndPutFirstAndFoldersAreBracketed()
	{
		DirectorySelectionPage page = page(tmp.toFile(), new String[] { "h2.jar" }, false);
		assertArrayEquals(new String[] { "h2.jar (required)", "a.jar", "b.ZIP", "[folder]" },
			page.appendRequiredLabelAndFolderBrackets(new Object[] { "a.jar", "h2.jar", "b.ZIP", "folder" }));
	}

	@Test
	void withoutRequiredFilesOnlyFoldersChange()
	{
		DirectorySelectionPage page = page(tmp.toFile(), new String[0], false);
		assertArrayEquals(new String[] { "a.jar", "[folder]" }, page.appendRequiredLabelAndFolderBrackets(new Object[] { "a.jar", "folder" }));
	}

	@Test
	void labelsAndBracketsAreRemoved()
	{
		DirectorySelectionPage page = page(tmp.toFile(), new String[] { "h2.jar" }, false);
		assertArrayEquals(new String[] { "h2.jar", "a.jar", "folder", "other.jar (required)" },
			page.removeRequiredLabelAndFolderBrackets(new Object[] { "h2.jar (required)", "a.jar", "[folder]", "other.jar (required)" }));
	}

	@Test
	void withoutRequiredFilesTheLabelIsKept()
	{
		DirectorySelectionPage page = page(tmp.toFile(), null, false);
		assertArrayEquals(new String[] { "h2.jar (required)", "folder" },
			page.removeRequiredLabelAndFolderBrackets(new Object[] { "h2.jar (required)", "[folder]" }));
	}

	private void fillDirectory() throws IOException
	{
		Files.writeString(tmp.resolve("a.jar"), "");
		Files.writeString(tmp.resolve("b.zip"), "");
		Files.writeString(tmp.resolve("readme.txt"), "");
		Files.createDirectories(tmp.resolve("folderPlugin"));
		Files.createDirectories(tmp.resolve("a"));
	}

	@Test
	void contentProviderListsOnlyJarsAndZips() throws IOException
	{
		fillDirectory();
		DirectorySelectionPage page = page(tmp.toFile(), null, false);
		Object[] elements = page.new DirectoryContentProvider().getElements(tmp.toFile());
		assertEquals(Set.of("a.jar", "b.zip"), new TreeSet<>(Arrays.asList(elements)));
	}

	@Test
	void contentProviderAddsFoldersWithoutAJarOfTheSameName() throws IOException
	{
		fillDirectory();
		DirectorySelectionPage page = page(tmp.toFile(), null, true);
		Object[] elements = page.new DirectoryContentProvider().getElements(tmp.toFile());
		assertEquals(Set.of("a.jar", "b.zip", "[folderPlugin]"), new TreeSet<>(Arrays.asList(elements)));
	}

	@Test
	void contentProviderIgnoresOtherInput()
	{
		assertNull(page(tmp.toFile(), null, false).new DirectoryContentProvider().getElements("not a file"));
	}

	@Test
	void directoryWithAJarHasElements() throws IOException
	{
		Files.writeString(tmp.resolve("a.jar"), "");
		assertTrue(page(tmp.toFile(), null, false).hasElements());
	}

	@Test
	void directoryWithoutJarsHasNoElements() throws IOException
	{
		Files.writeString(tmp.resolve("readme.txt"), "");
		assertFalse(page(tmp.toFile(), null, false).hasElements());
	}
}
