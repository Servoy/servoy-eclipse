package com.servoy.build.documentation.apigen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.build.documentation.apigen.SpecMarkdownGenerator.Function;
import com.servoy.build.documentation.apigen.SpecMarkdownGenerator.Property;

/**
 * {@link SpecMarkdownGenerator} reading a web package from disk: the MANIFEST,
 * the .spec files, the _doc.js files and webpackage.json, and the model that it
 * hands to the doc generator. A capturing {@link INGPackageInfoGenerator}
 * records what the generator would write.
 */
class SpecMarkdownGeneratorPackageTest {
	@TempDir
	Path tempDir;

	/** Records the template models instead of writing Markdown. */
	private static final class CapturingGenerator extends SpecMarkdownGenerator.NGPackageInfoGenerator {
		final List<Map<String, Object>> components = new ArrayList<>();
		final List<String> packages = new ArrayList<>();
		int processedPackages;
		boolean markdown = true;

		@Override
		public void generateComponentOrServiceInfo(Map<String, Object> root, File userDir, String displayName,
				String categoryName, boolean service, String deprecationString, String replacementInCaseOfDeprecation)
				throws freemarker.template.TemplateException, IOException {
			super.generateComponentOrServiceInfo(root, userDir, displayName, categoryName, service, deprecationString,
					replacementInCaseOfDeprecation);
			Map<String, Object> copy = new HashMap<>(root);
			copy.put("test.displayName", displayName);
			copy.put("test.category", categoryName);
			copy.put("test.deprecated", deprecationString);
			copy.put("test.replacement", replacementInCaseOfDeprecation);
			components.add(copy);
		}

		@Override
		public void generateNGPackageInfo(String packageName, String packageDisplayName, String packageDescription,
				String packageType, Map<String, Object> root) {
			packages.add(packageName + "|" + packageDisplayName + "|" + packageDescription + "|" + packageType + "|"
					+ allWebObjectsOfCurrentPackage.size());
		}

		@Override
		public void currentPackageWasProcessed() {
			super.currentPackageWasProcessed();
			processedPackages++;
		}

		@Override
		public boolean shouldTurnAPIDocsIntoMarkdown() {
			return markdown;
		}

		@Override
		public boolean shouldSetJSDocGeneratedFromSpecEvenIfThereIsNoDescriptionInIt() {
			return false;
		}
	}

	private Path packageDir(String name, String displayName, String type) throws IOException {
		Path dir = Files.createDirectories(tempDir.resolve(name));
		Files.createDirectories(dir.resolve("META-INF"));
		Files.writeString(dir.resolve("META-INF").resolve("MANIFEST.MF"), "Manifest-Version: 1.0\nBundle-SymbolicName: "
				+ name + "\nBundle-Name: " + displayName + "\nPackage-Type: " + type + "\n\n");
		return dir;
	}

	private static final String COMPONENT_SPEC = """
			{
			  "name": "acme-button",
			  "displayName": "Acme Button",
			  "categoryName": "Input Controls",
			  "doc": "button_doc.js",
			  "model": {
			    "text": { "type": "string", "default": "Click" },
			    "size": { "type": "dimension" },
			    "secret": { "type": "string", "tags": { "scope": "private" } },
			    "styleClass": "styleclass",
			    "items": { "type": "item[]" },
			    "legacy": { "type": "string", "deprecated": "use text", "tags": { "doc": "The <b>old</b> text." } }
			  },
			  "handlers": {
			    "onAction": { "parameters": [ { "name": "event", "type": "JSEvent" } ] }
			  },
			  "api": {
			    "focus": { "parameters": [ { "name": "select", "type": "boolean", "optional": true } ], "returns": "boolean" },
			    "undocumented": { "parameters": [ { "name": "count", "type": "int" } ], "returns": "string", "doc": "From the spec." }
			  },
			  "types": {
			    "item": { "label": "string", "value": { "type": "object" } },
			    "hidden": { "tags": { "scope": "private" }, "model": { "x": "string" } }
			  }
			}
			""";

	private static final String COMPONENT_DOC = """
			/**
			 * The Acme <b>button</b>.
			 */

			/**
			 * The text on the button.
			 */
			var text;

			var handlers = {
			    /**
			     * Fired when the button is clicked.
			     * @param {JSEvent} event the event
			     */
			    onAction: function() {}
			};

			var svy_types = {
			    /**
			     * One item.
			     */
			    item: {
			        /**
			         * The label of the item.
			         */
			        label: null
			    }
			};

			/**
			 * Gives the button the focus.
			 * @param {Boolean} [select] whether to select the text
			 * @return {Boolean} true when it got the focus
			 */
			function focus(select) {}
			""";

	@SuppressWarnings("unchecked")
	@Test
	void componentPackage_buildsTheTemplateModelFromTheSpecAndItsDocFile() throws Exception {
		Path dir = packageDir("acme", "Acme Components", "Web-Component");
		Path component = Files.createDirectories(dir.resolve("button"));
		Files.writeString(component.resolve("button.spec"), COMPONENT_SPEC);
		Files.writeString(component.resolve("button_doc.js"), COMPONENT_DOC);
		Files.writeString(dir.resolve("webpackage.json"), "{ \"description\": \"Buttons and more\" }");
		Files.createDirectories(dir.resolve("node_modules").resolve("x"));
		Files.writeString(dir.resolve("node_modules").resolve("x").resolve("ignored.spec"), "not json at all");

		CapturingGenerator generator = new CapturingGenerator();
		Map<String, Object> globals = Map.of("global.entry", "g");
		SpecMarkdownGenerator.generateNGComponentOrServicePackageContentForDir(true, false, List.of(dir.toString()),
				generator, globals);

		assertEquals(1, generator.components.size(), "the spec under node_modules is skipped");
		Map<String, Object> root = generator.components.get(0);
		assertEquals("acme", root.get("package_name"));
		assertEquals("Acme Components", root.get("package_display_name"));
		assertEquals("Web-Component", root.get("package_type"));
		assertEquals("Acme Button", root.get("componentname"));
		assertEquals("acme-button", root.get("componentinternalname"));
		assertEquals("Acme%20Button", root.get("componentname_nospace"));
		assertEquals("Input Controls", root.get("category_name"));
		assertEquals("g", root.get("global.entry"));
		assertEquals(Boolean.FALSE, root.get("service"));
		assertNotNull(root.get("designtimeExtends"), "components extend JSWebComponent");
		assertNotNull(root.get("runtimeExtends"));
		assertTrue(((String) root.get("overview")).contains("The Acme **button**"),
				String.valueOf(root.get("overview")));

		Map<String, Object> properties = (Map<String, Object>) root.get("properties");
		assertEquals(List.of("items", "legacy", "styleClass", "text"), List.copyOf(properties.keySet()),
				"size and private properties are left out");
		Property text = (Property) properties.get("text");
		assertEquals("string", text.type());
		assertEquals("\"Click\"", text.defaultValue());
		assertTrue(text.doc().contains("The text on the button"), text.doc());
		Property legacy = (Property) properties.get("legacy");
		assertEquals("use text", legacy.deprecationString());
		assertTrue(legacy.doc().contains("The **old** text"),
				"without jsDoc the spec doc tag is used: " + legacy.doc());
		assertEquals("styleclass", ((Property) properties.get("styleClass")).type());

		Map<String, Object> events = (Map<String, Object>) root.get("events");
		Function onAction = (Function) events.get("onAction(event)");
		assertNotNull(onAction, String.valueOf(events.keySet()));
		assertTrue(onAction.doc().contains("Fired when the button is clicked"), onAction.doc());

		Map<String, Object> api = (Map<String, Object>) root.get("api");
		Function focus = (Function) api.get("focus(select)");
		assertNotNull(focus, String.valueOf(api.keySet()));
		assertEquals("boolean", focus.returnType());
		assertEquals("True when it got the focus", focus.returnValue().getString("description"));
		assertEquals("Whether to select the text", focus.parameters().get(0).doc());
		assertTrue(focus.parameters().get(0).optional());
		Function undocumented = (Function) api.get("undocumented(count)");
		assertTrue(undocumented.doc().contains("From the spec"),
				"without jsDoc the spec doc is used: " + undocumented.doc());

		Map<String, Object> types = (Map<String, Object>) root.get("types");
		assertEquals(List.of("item"), List.copyOf(types.keySet()), "private types are left out");
		Map<String, Object> item = (Map<String, Object>) types.get("item");
		assertEquals("One item\\.", item.get("_doc"), "the type doc is turned into escaped Markdown");
		Map<String, Object> itemModel = (Map<String, Object>) item.get("model");
		assertEquals(List.of("label", "value"), List.copyOf(itemModel.keySet()));
		assertTrue(((Property) itemModel.get("label")).doc().contains("The label of the item"),
				String.valueOf(itemModel.get("label")));

		assertEquals(List.of("acme|Acme Components|Buttons and more|Web-Component|1"), generator.packages);
		assertEquals(1, generator.processedPackages);

		SpecMarkdownGenerator instance = (SpecMarkdownGenerator) root.get("instance");
		assertEquals("Acme Button", instance.getDisplayName());
		assertEquals("acme-button", instance.getComponentName());
		assertFalse(instance.isDeprecated());
		assertFalse(instance.isEmptyApi());
		assertEquals(component.resolve("button.spec").toFile(), instance.getSpecFile());
		assertEquals(component.resolve("button_doc.js").toFile(), instance.getDocFile());
		assertNotNull(instance.getTypes());
		assertEquals("../../packages/components/acme-components.md", instance.getPackagePath("Acme Components"));
	}

	@SuppressWarnings("unchecked")
	@Test
	void templateHelpers_mapTypesToDocTypesAndPaths() throws Exception {
		Path dir = packageDir("acme", "Acme Components", "Web-Component");
		Files.writeString(dir.resolve("button.spec"), COMPONENT_SPEC);
		Files.writeString(dir.resolve("button_doc.js"), COMPONENT_DOC);
		CapturingGenerator generator = new CapturingGenerator();
		SpecMarkdownGenerator.generateNGComponentOrServicePackageContentForDir(false, false, List.of(dir.toString()),
				generator, null);
		Map<String, Object> root = generator.components.get(0);
		assertNull(root.get("designtimeExtends"), "without generateComponentExtendsAsWell there are no extends");
		SpecMarkdownGenerator instance = (SpecMarkdownGenerator) root.get("instance");
		Map<String, Object> types = (Map<String, Object>) root.get("types");
		Map<String, Object> properties = (Map<String, Object>) root.get("properties");
		Function focus = (Function) ((Map<String, Object>) root.get("api")).get("focus(select)");

		assertEquals("String", instance.getDocType(properties.get("text"), types, "acme-button"));
		assertEquals("Array<CustomType<acme-button.item>>",
				instance.getDocType(properties.get("items"), types, "acme-button"));
		// the template passes the return value object, not the function
		assertEquals("Boolean", instance.getDocType(focus.returnValue(), types, "acme-button"));
		assertEquals("Boolean", instance.getDocType(focus.parameters().get(0), types, "acme-button"));
		assertEquals("Number",
				instance.getDocType(new org.json.JSONObject("{\"type\": \"int\"}"), types, "acme-button"));
		assertEquals("MyDoc", instance.getDocType(
				new org.json.JSONObject("{\"docType\": \"MyDoc\", \"type\": \"int\"}"), types, "acme-button"));
		assertEquals("", instance.getDocType("not a type holder", types, "acme-button"));

		assertEquals("../../../servoycore/dev-api/js-lib/string.md",
				instance.getReturnTypePath((Property) properties.get("text")));
		assertEquals("#item", instance.getReturnTypePath((Property) properties.get("items")),
				"a custom type links to its own section");
		assertEquals("../../../servoycore/dev-api/js-lib/boolean.md", instance.getReturnTypePath(focus));
		assertEquals("../../../servoy-developer/component\\_and\\_service\\_property\\_types.md#styleclass",
				instance.getReturnTypePath((Property) properties.get("styleClass")));
		assertEquals("", instance.getReturnTypePath(new Property("x", "somethingUnknown", null, null, null)));
		assertEquals("", instance.getReturnTypePath(new Property("x", null, null, null, null)));
	}

	@SuppressWarnings("unchecked")
	@Test
	void servicePackage_isAServiceWithAScriptingNameAndWithoutExtends() throws Exception {
		Path dir = packageDir("acmeservices", "Acme Services", "Web-Service");
		Files.writeString(dir.resolve("notify.spec"), """
				{
				  "name": "acme-notify",
				  "displayName": "Notify",
				  "deprecated": true,
				  "replacement": "betterNotify",
				  "api": { "show": { "parameters": [ { "name": "message", "type": "string" } ] } }
				}
				""");
		CapturingGenerator generator = new CapturingGenerator();
		SpecMarkdownGenerator.generateNGComponentOrServicePackageContentForDir(true, false, List.of(dir.toString()),
				generator, null);

		Map<String, Object> root = generator.components.get(0);
		assertEquals(Boolean.TRUE, root.get("service"));
		assertEquals("acmeNotify", root.get("service_scripting_name"));
		assertNull(root.get("designtimeExtends"));
		assertEquals("true", root.get("test.deprecated"));
		assertEquals("betterNotify", root.get("test.replacement"));
		assertTrue(((SpecMarkdownGenerator) root.get("instance")).isDeprecated());
		assertTrue(generator.packages.isEmpty(), "without webpackage.json there is no package info");
		assertEquals(1, generator.processedPackages);
		assertEquals("../../packages/services/acme-services.md",
				((SpecMarkdownGenerator) root.get("instance")).getPackagePath("Acme Services"));
	}

	@Test
	void specWithoutApiOrDocFile_isAnEmptyApiWithoutDocumentation() throws Exception {
		Path dir = packageDir("acme", "Acme", "Web-Component");
		Files.writeString(dir.resolve("label.spec"),
				"{ \"name\": \"acme-label\", \"displayName\": \"Label\", \"doc\": \"missing_doc.js\" }");
		CapturingGenerator generator = new CapturingGenerator();
		generator.markdown = false;
		SpecMarkdownGenerator.generateNGComponentOrServicePackageContentForDir(true, false, List.of(dir.toString()),
				generator, null);
		SpecMarkdownGenerator instance = (SpecMarkdownGenerator) generator.components.get(0).get("instance");
		assertTrue(instance.isEmptyApi());
		assertNull(instance.getDocFile(), "a doc file that cannot be found is left out");
		assertNull(generator.components.get(0).get("properties"));
	}

	@Test
	void packageDirsThatAreMissingOrHaveNoManifest_areRejected() throws IOException {
		CapturingGenerator generator = new CapturingGenerator();
		RuntimeException missing = assertThrows(RuntimeException.class,
				() -> SpecMarkdownGenerator.generateNGComponentOrServicePackageContentForDir(true, false,
						List.of(tempDir.resolve("nope").toString()), generator, null));
		assertTrue(missing.getMessage().contains("doesn't exist"), missing.getMessage());

		Path noManifest = Files.createDirectories(tempDir.resolve("bare"));
		RuntimeException noMf = assertThrows(RuntimeException.class,
				() -> SpecMarkdownGenerator.generateNGComponentOrServicePackageContentForDir(true, false,
						List.of(noManifest.toString()), generator, null));
		assertTrue(noMf.getMessage().contains("META-INF/MANIFEST.MF"), noMf.getMessage());
	}
}
