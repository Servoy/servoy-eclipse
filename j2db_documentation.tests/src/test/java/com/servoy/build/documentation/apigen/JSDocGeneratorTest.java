package com.servoy.build.documentation.apigen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link JSDocGenerator}: the _doc.js content it generates from a spec and
 * merges into the existing doc file. runGenerator() is switched off in the code
 * (ALLOW_EXECUTION), so the generation is tested through generateMergedContent.
 */
class JSDocGeneratorTest {
	@TempDir
	Path tempDir;

	private static String merge(String spec, String original) {
		return new JSDocGenerator(new JSONObject(spec), new File("unused_doc.js")).generateMergedContent(original);
	}

	@Test
	void emptySpec_leavesTheDocFileAsItIs() {
		assertEquals("function f() {}\n", merge("{}", "function f() {}"));
	}

	@Test
	void propertyDocs_goAfterTheOverviewComment() {
		String merged = merge(
				"{ \"model\": { \"text\": { \"type\": \"string\", \"tags\": { \"doc\": \"The text.\" } } } }",
				"/* header */\nvar existing;\n");
		assertEquals("/* header */\n/**\n * The text.\n */\nvar text;\n\n\nvar existing;\n\n", merged);
	}

	@Test
	void propertyDocs_goBeforeTheFileWhenTheCommentDocumentsAFunction() {
		String original = "/**\n * Overview.\n */\n\nfunction f() {}\n";
		assertEquals("var text;\n\n\n" + original + "\n", merge("{ \"model\": { \"text\": \"string\" } }", original));
	}

	@Test
	void properties_skipPrivateOnesAndWriteADeclarationForEveryOther() {
		String merged = merge("""
				{ "model": {
				    "documented": { "type": "string", "tags": { "doc": "Has a doc." } },
				    "secret": { "type": "string", "tags": { "scope": "private" } },
				    "plain": { "type": "int" },
				    "simple": "boolean"
				} }
				""", "");
		assertTrue(merged.contains("/**\n * Has a doc.\n */\nvar documented;\n\n"), merged);
		assertTrue(merged.contains("var plain;\n\n"), merged);
		assertTrue(merged.contains("var simple;\n\n"), merged);
		assertFalse(merged.contains("secret"), merged);
	}

	@Test
	void handlers_getTheirDocParametersAndReturnType() {
		String merged = merge(
				"""
						{ "name": "acme-button",
						  "types": { "item": { "label": "string" } },
						  "handlers": {
						    "doc": "All handlers.",
						    "onAction": {
						      "doc": "Fired on click.\\nTwice.",
						      "parameters": [ { "name": "event", "type": "JSEvent", "doc": "the event" }, { "name": "count", "type": "int[]", "optional": true } ],
						      "returns": { "type": "boolean", "doc": "handled" }
						    },
						    "onRet": { "returns": "item" },
						    "onBare": {},
						    "onHidden": { "private": true },
						    "onOld": { "deprecated": true }
						  } }
						""",
				"");
		assertTrue(merged.contains("var handlers = {\n/**\n * All handlers.\n */\n"), merged);
		assertTrue(merged.contains("    /**\n     * Fired on click.\n     * Twice.\n     *\n"
				+ "     * @param {JSEvent} event the event\n     * @param {Array<Number>} [count]\n     *\n     * @return {Boolean} handled\n     */\n"
				+ "    onAction: function() {}"), merged);
		assertTrue(
				merged.contains(
						"    /**\n     * @return {CustomType<acme-button.item>}\n     */\n    onRet: function() {}"),
				merged);
		assertTrue(merged.contains("\n    onBare: function() {}"),
				"a handler without docs gets only its declaration: " + merged);
		assertFalse(merged.contains("onHidden"), "private handlers are left out");
		assertFalse(merged.contains("onOld"), "deprecated handlers are left out");
		assertTrue(merged.contains("function() {}\n};\n"), "the last handler has no trailing comma: " + merged);
	}

	@Test
	void types_areWrittenAtTheEndWithoutPrivateOrEmptyTypes() {
		String merged = merge(
				"""
						{ "types": {
						    "item": { "label": { "type": "string", "tags": { "doc": "The label." } }, "value": "object", "count": 5, "tags": { "doc": "ignored" } },
						    "secretType": { "tags": { "scope": "private" }, "model": { "x": "string" } },
						    "emptyType": { "model": { "hidden": { "type": "string", "tags": { "scope": "private" } } } },
						    "notAnObject": "string"
						} }
						""",
				"var a;");
		assertTrue(merged.startsWith("var a;\nvar types = {\n\n    item: {\n\n"), merged);
		assertTrue(merged.contains("        /**\n         * The label.\n         */\n        label : null,\n\n"),
				merged);
		assertTrue(merged.contains("        value : null,\n\n"), merged);
		assertTrue(merged.contains("        count : null,\n\n"), merged);
		assertTrue(merged.endsWith("    }\n}\n"), "the trailing comma of the last type is removed: " + merged);
		assertFalse(merged.contains("secretType"), merged);
		assertFalse(merged.contains("emptyType"), merged);
		assertFalse(merged.contains("notAnObject"), merged);
		assertFalse(merged.contains("ignored"), "the tags of a type are not a property");
	}

	@Test
	void typesWithAModel_useTheModelProperties() {
		String merged = merge("{ \"types\": { \"row\": { \"model\": { \"id\": \"int\" } } } }", "");
		assertTrue(merged.contains("    row: {\n\n        id : null,\n\n    }\n}\n"), merged);
	}

	@Test
	void deprecatedSpecs_getADeprecationHeader() {
		assertEquals("/**\n * DEPRECATED: old\n * REPLACEMENT: new\n */\nvar a;\n",
				merge("{ \"deprecated\": \"old\", \"replacement\": \"new\" }", "var a;"));
		assertEquals("/**\n * DEPRECATED: true\n */\nvar a;\n", merge("{ \"deprecated\": true }", "var a;"));
	}

	@Test
	void runGenerator_isSwitchedOffAndLeavesTheFileAlone() throws IOException {
		Path doc = Files.writeString(tempDir.resolve("x_doc.js"), "var a;", StandardCharsets.UTF_8);
		new JSDocGenerator(new JSONObject("{ \"name\": \"servoycore-slider\", \"model\": { \"b\": \"int\" } }"),
				doc.toFile()).runGenerator();
		assertEquals("var a;", Files.readString(doc));
	}
}
