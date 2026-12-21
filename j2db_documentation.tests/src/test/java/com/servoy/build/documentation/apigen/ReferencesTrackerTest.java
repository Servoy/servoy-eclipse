package com.servoy.build.documentation.apigen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.build.documentation.DocumentationManager;

/**
 * {@link ReferencesTracker}: resolving the .md links in descriptions against
 * the gitbook SUMMARY paths.
 */
class ReferencesTrackerTest {
	private static final Set<String> SUMMARY = Set.of("reference/servoycore/dev-api/application/README.md",
			"reference/servoycore/dev-api/forms/form.md", "reference/a/dup.md", "reference/b/dup.md");

	private static final String LINKS = "<a href=\"../application/README.md\">app</a> <a href=\"form.md#onshow\">f</a> "
			+ "<a href=\"https://x.example/a.md\">ext</a> <a href=\"dup.md\">d</a> <a href=\"b/dup.md\">bd</a> <a href=\"missing.md\">m</a>";

	@TempDir
	Path tempDir;

	@BeforeEach
	void resetTheTracker() {
		ReferencesTracker.init(SUMMARY);
	}

	private static DocumentationManager manager(String objectsXml) {
		String xml = "<servoydoc><runtime>" + objectsXml + "</runtime></servoydoc>";
		return DocumentationManager.fromXML(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), null);
	}

	private static String object(String qualifiedName, String attributes, String description, String functions) {
		return "<object qualifiedName=\"" + qualifiedName + "\" publicName=\"" + qualifiedName + "\" " + attributes
				+ "><description><![CDATA[" + description + "]]></description>" + functions + "</object>";
	}

	private JSONArray track(DocumentationManager manager, boolean ngOnly) throws IOException {
		ReferencesTracker.getInstance().trackReferences(manager, SUMMARY, new HashMap<>(), ngOnly, Map.of());
		Path out = tempDir.resolve("references.json");
		ReferencesTracker.getInstance().writeResults(out.toString());
		return new JSONArray(Files.readString(out));
	}

	private static Map<String, String> links(JSONArray results, String key) {
		Map<String, String> map = new HashMap<>();
		for (int i = 0; i < results.length(); i++) {
			JSONObject entry = results.getJSONObject(i);
			if (key.equals(entry.getString("key"))) {
				JSONArray links = entry.getJSONArray("links");
				for (int j = 0; j < links.length(); j++) {
					map.put(links.getJSONObject(j).getString("originalHref"),
							links.getJSONObject(j).getString("resolvedUrl"));
				}
			}
		}
		return map;
	}

	@Test
	void linksAreResolvedByFileNameOrByTheirPathAndUnclearOnesAreReported() throws IOException {
		String function = "<functions><function name=\"run\" clientSupport=\"ng\"><descriptions><description clientSupport=\"ng\">"
				+ "<![CDATA[See <a href=\"form.md\">form</a>]]></description></descriptions></function></functions>";
		JSONArray results = track(manager(object("q.A", "clientSupport=\"ng\"", LINKS, function)), false);

		assertEquals(
				Map.of("../application/README.md", "https://docs.servoy.com/reference/servoycore/dev-api/application",
						"form.md#onshow", "https://docs.servoy.com/reference/servoycore/dev-api/forms/form#onshow",
						"b/dup.md", "https://docs.servoy.com/reference/b/dup"),
				links(results, "q.A"));
		assertEquals(Map.of("form.md", "https://docs.servoy.com/reference/servoycore/dev-api/forms/form"),
				links(results, "q.A->run"));
		assertEquals(7, ReferencesTracker.getTotalLinksFound(), "the external link is found but not resolved");
		assertEquals(4, ReferencesTracker.getTotalLinksResolved());
		assertEquals(2, ReferencesTracker.getTotalLinksUnresolved(),
				"dup.md is ambiguous and missing.md is not in the summary");
	}

	@Test
	void deprecatedObjectsAndNonNgObjectsInNgOnlyMode_areSkipped() throws IOException {
		String xml = object("q.Old", "deprecated=\"true\" clientSupport=\"ng\"", LINKS, "")
				+ object("q.Mobile", "clientSupport=\"mc\"", "<a href=\"form.md\">f</a>", "");
		JSONArray ngOnly = track(manager(xml), true);
		assertEquals(0, ngOnly.length());
		assertEquals(0, ReferencesTracker.getTotalLinksFound());

		ReferencesTracker.init(SUMMARY);
		JSONArray all = track(manager(xml), false);
		assertEquals(List.of("q.Mobile"), List.of(all.getJSONObject(0).getString("key")),
				"without ngOnly only the deprecated object is skipped");
		assertEquals(1, all.length());
	}

	@Test
	void init_resetsTheCountersAndTheCollectedReferences() throws IOException {
		track(manager(object("q.A", "clientSupport=\"ng\"", LINKS, "")), false);
		assertTrue(ReferencesTracker.getTotalLinksFound() > 0);
		ReferencesTracker.init(SUMMARY);
		assertEquals(0, ReferencesTracker.getTotalLinksFound());
		assertEquals(0, ReferencesTracker.getTotalLinksResolved());
		assertEquals(0, ReferencesTracker.getTotalLinksUnresolved());
		Path out = tempDir.resolve("empty.json");
		ReferencesTracker.getInstance().writeResults(out.toString());
		assertEquals(0, new JSONArray(Files.readString(out)).length());
	}
}
