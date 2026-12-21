package com.servoy.build.documentation.apigen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link MarkdownOutputAnalyzer}: turning duplicates.txt into the list of files
 * to delete and a CSV overview.
 */
class MarkdownOutputAnalyzerTest {
	@TempDir
	Path tempDir;

	@Test
	void keysWithMoreThanOneFile_areListedSortedByKeyInBothOutputs() throws IOException {
		Path big = Files.writeString(tempDir.resolve("big.md"), "12345");
		String bigPath = big.toString().replace('\\', '/');
		Files.write(tempDir.resolve("duplicates.txt"),
				List.of("zeta=/out/ng_generated/reference/a/zeta.md", "", "no separator here", "alpha=" + bigPath,
						"zeta=/out/ng_generated/reference/b/zeta.md", "alpha=/elsewhere/alpha.md",
						"single=/out/ng_generated/reference/single.md",
						"zeta=/out/ng_generated/reference/zeta/README.md"),
				StandardCharsets.UTF_8);
		Files.writeString(tempDir.resolve("filesToDelete.txt"), "old content");

		MarkdownOutputAnalyzer.analyze(tempDir);

		assertEquals(
				List.of("# DELETE: COMMENTS AFTER MANUAL PROCESSING",
						"# DELETE: KEEP THE LINES of which files you want to delete",
						"# DELETE: Rename the file to: filesToDelete_processed.txt", "alpha=" + bigPath,
						"alpha=/elsewhere/alpha.md", "zeta=/out/ng_generated/reference/a/zeta.md",
						"zeta=/out/ng_generated/reference/b/zeta.md"),
				Files.readAllLines(tempDir.resolve("filesToDelete.txt")),
				"README.md lines, lines without '=' and keys with one file are left out; the old file is replaced");
		assertEquals(
				List.of("Key,FileSize,RelativePath", "alpha,5,", "alpha,0,", "zeta,0,a zeta.md", "zeta,0,b zeta.md"),
				Files.readAllLines(tempDir.resolve("duplicates.csv")),
				"the size of a missing file is 0 and the path after ng_generated/reference is split on '/'");
	}
}
