package com.servoy.build.documentation.apigen;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link MarkdownDeleteDuplicates}: deleting the files listed in
 * filesToDelete_processed.txt.
 */
class MarkdownDeleteDuplicatesTest {
	@TempDir
	Path tempDir;

	@Test
	void theListedFilesAreDeleted_alsoWithATrailingComma() throws IOException {
		Path a = Files.writeString(tempDir.resolve("a.md"), "a");
		Path b = Files.writeString(tempDir.resolve("b.md"), "b");
		Path keep = Files.writeString(tempDir.resolve("keep.md"), "k");
		Files.write(tempDir.resolve("filesToDelete_processed.txt"),
				List.of("a=" + a, "", "not an entry", "b = " + b + " ,", "gone=" + tempDir.resolve("never-there.md")));

		MarkdownDeleteDuplicates.deleteDuplicates(tempDir);

		assertFalse(Files.exists(a));
		assertFalse(Files.exists(b), "the trailing comma is not part of the path");
		assertTrue(Files.exists(keep), "files that are not listed stay");
	}

	@Test
	void aListThatStillHasTheInstructionComments_deletesNothing() throws IOException {
		Path a = Files.writeString(tempDir.resolve("a.md"), "a");
		Files.write(tempDir.resolve("filesToDelete_processed.txt"),
				List.of("# DELETE: COMMENTS AFTER MANUAL PROCESSING", "a=" + a));

		MarkdownDeleteDuplicates.deleteDuplicates(tempDir);

		assertTrue(Files.exists(a));
	}

	@Test
	void withoutTheProcessedList_nothingHappens() throws IOException {
		Path a = Files.writeString(tempDir.resolve("a.md"), "a");

		MarkdownDeleteDuplicates.deleteDuplicates(tempDir);

		assertTrue(Files.exists(a));
		assertFalse(Files.exists(tempDir.resolve("filesToDelete_processed.txt")));
	}
}
