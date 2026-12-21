package com.servoy.build.documentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.CleanupMode;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.j2db.persistence.MethodTemplate;

/**
 * {@link XMLManualWriter}: writing the common method templates as text and as
 * XML.
 * <p>
 * The temp folder is not cleaned up: XMLManualWriter never closes the writer of
 * templates.xml, so on Windows the file stays locked.
 */
class XMLManualWriterTest {
	@TempDir(cleanup = CleanupMode.NEVER)
	Path tempDir;

	@Test
	void everyCommonTemplateIsWrittenToTheTextFile() throws IOException {
		new XMLManualWriter().writeTemplates(tempDir.toFile());

		String text = Files.readString(tempDir.resolve("templates.java.txt"), StandardCharsets.UTF_8);
		for (String name : MethodTemplate.COMMON_TEMPLATES.keySet()) {
			MethodTemplate mt = MethodTemplate.COMMON_TEMPLATES.get(name);
			assertTrue(text.contains("name: " + name + System.lineSeparator()), name);
			assertTrue(text.contains("\t * @templatename " + mt.getSignature().getName()), name);
			assertTrue(text.contains("\t * @templatedescription " + mt.getDescription()), name);
		}
		assertEquals(MethodTemplate.COMMON_TEMPLATES.size(), text.split("---------", -1).length - 1,
				"one block per template");
	}

	@Test
	void theXmlFileStaysEmpty_becauseDom4jCannotWriteAW3cDocument() throws IOException {
		// pins current behaviour: dom4j's XMLWriter.write(Object) rejects the
		// org.w3c.dom.Document, the exception is only logged
		new XMLManualWriter().writeTemplates(tempDir.toFile());

		assertEquals("", Files.readString(tempDir.resolve("templates.xml"), StandardCharsets.UTF_8));
	}
}
