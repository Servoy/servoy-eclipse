package com.servoy.build.documentation.apigen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.build.documentation.DescriptionDocumentation;
import com.servoy.build.documentation.DocumentationManager;
import com.servoy.build.documentation.FunctionDocumentation;
import com.servoy.build.documentation.ObjectDocumentation;
import com.servoy.build.documentation.ParameterDocumentation;
import com.servoy.build.documentation.SampleDocumentation;
import com.servoy.j2db.documentation.ClientSupport;
import com.servoy.j2db.documentation.IFunctionDocumentation;
import com.servoy.j2db.documentation.ServoyDocumented;
import com.servoy.j2db.scripting.IReturnedTypesProvider;

/**
 * {@link MarkdownGenerator} writing the Markdown of a small documentation model
 * into a temp folder: one object that returns another type, so the first
 * becomes a README in its own folder and the second goes inside it. Also the
 * server configuration page.
 */
class MarkdownGeneratorOutputTest {
	@TempDir
	static Path tempDir;

	private static Path generated;

	@BeforeAll
	static void generate() throws Exception {
		MarkdownGenerator.initTemplates(false);
		Path summary = Files.writeString(tempDir.resolve("SUMMARY.md"),
				"* [MdgThing](reference/servoycore/test/mdgthing/README.md)\n* [MdgPart](reference/servoycore/test/mdgthing/mdgpart.md)\n* [MdgBase](reference/servoycore/test/mdgbase.md)\n");
		MarkdownGenerator.summaryMdFilePath = summary.toString();
		MarkdownGenerator.loadSummary();
		MarkdownGenerator.targetInstallClassLoader = new URLClassLoader(new URL[0],
				MarkdownGeneratorOutputTest.class.getClassLoader());

		DocumentationManager manager = new DocumentationManager(null);
		ObjectDocumentation thing = new ObjectDocumentation(ServoyDocumented.RUNTIME, MdgThing.class.getName(),
				"MdgThing", "mdgThing", null, MdgBase.class.getName(), null, ClientSupport.ng);
		FunctionDocumentation run = new FunctionDocumentation("run", new Class<?>[] { String.class, int.class },
				IFunctionDocumentation.TYPE_FUNCTION, false, false, IFunctionDocumentation.STATE_DOCUMENTED);
		run.setDescriptions(
				List.of(new DescriptionDocumentation(ClientSupport.Default, "Runs the <b>thing</b>. Fast.")));
		run.addArgument(new ParameterDocumentation("name", String.class, null, "who runs it", false));
		run.addArgument(new ParameterDocumentation("times", int.class, null, null, true));
		run.setReturnedType(MdgPart.class);
		run.setReturnDescription("the part");
		run.addSample(new SampleDocumentation(ClientSupport.Default, "mdgThing.run('x', 2);"));
		thing.addFunction(run);
		FunctionDocumentation max = new FunctionDocumentation("MAX", null, IFunctionDocumentation.TYPE_CONSTANT, false,
				false, IFunctionDocumentation.STATE_DOCUMENTED);
		max.setReturnedType(int.class);
		max.setDescriptions(List.of(new DescriptionDocumentation(ClientSupport.Default, "The maximum.")));
		thing.addFunction(max);
		FunctionDocumentation label = new FunctionDocumentation("label", null, IFunctionDocumentation.TYPE_PROPERTY,
				false, false, IFunctionDocumentation.STATE_DOCUMENTED);
		label.setReturnedType(String.class);
		label.setDescriptions(List.of(new DescriptionDocumentation(ClientSupport.Default, "The label.")));
		thing.addFunction(label);
		FunctionDocumentation old = new FunctionDocumentation("old", null, IFunctionDocumentation.TYPE_FUNCTION, true,
				false, IFunctionDocumentation.STATE_DOCUMENTED);
		thing.addFunction(old);
		FunctionDocumentation onDone = new FunctionDocumentation("onDone", null, IFunctionDocumentation.TYPE_EVENT,
				false, false, IFunctionDocumentation.STATE_DOCUMENTED);
		onDone.setDescriptions(List.of(new DescriptionDocumentation(ClientSupport.Default, "When it is done.")));
		thing.addFunction(onDone);

		ObjectDocumentation part = new ObjectDocumentation(ServoyDocumented.RUNTIME, MdgPart.class.getName(), "MdgPart",
				null, null, null, null);
		part.addFunction(new FunctionDocumentation("size", null, IFunctionDocumentation.TYPE_PROPERTY, false, false,
				IFunctionDocumentation.STATE_DOCUMENTED));
		ObjectDocumentation base = new ObjectDocumentation(ServoyDocumented.RUNTIME, MdgBase.class.getName(), "MdgBase",
				null, null, null, null);
		base.addFunction(new FunctionDocumentation("baseFn", null, IFunctionDocumentation.TYPE_FUNCTION, false, false,
				IFunctionDocumentation.STATE_DOCUMENTED));
		ObjectDocumentation hidden = new ObjectDocumentation(ServoyDocumented.RUNTIME, MdgHidden.class.getName(),
				"MdgHidden", null, null, null, null);
		hidden.setDeprecated(true);
		hidden.addFunction(new FunctionDocumentation("x", null, IFunctionDocumentation.TYPE_FUNCTION, false, false,
				IFunctionDocumentation.STATE_DOCUMENTED));
		manager.addObject(thing);
		manager.addObject(part);
		manager.addObject(base);
		manager.addObject(hidden);

		MarkdownGenerator.MarkdownDocFromXMLGenerator docGenerator = new MarkdownGenerator.MarkdownDocFromXMLGenerator(
				false, tempDir.toFile());
		docGenerator.processDocObjectToPathAndOtherMaps(manager, "/reference/test", null);
		docGenerator.generateDocsFromXML(manager, "/reference/test", false);
		docGenerator.writeAggregatedOutput(false);
		generated = tempDir.resolve("generated").resolve("reference").resolve("test");
	}

	private static String read(Path file) throws IOException {
		return Files.readString(file, StandardCharsets.UTF_8);
	}

	@Test
	void anObjectWithReturnedTypes_isAReadmeInItsOwnFolder() throws IOException {
		String readme = read(generated.resolve("mdgthing").resolve("README.md"));
		assertTrue(readme.contains("# MdgThing"), readme);
		assertTrue(readme.contains("\\(mdgThing\\)"),
				"the scripting name follows the public name, escaped for Markdown: " + readme);
		assertTrue(readme.contains("## **Returned Types**"), readme);
		assertTrue(readme.contains("[MdgPart](./mdgpart.md)"), "the returned type sits next to the README: " + readme);
		assertTrue(readme.contains("## **Supported Clients**"), readme);
		assertTrue(readme.contains("NGClient"), readme);
	}

	@Test
	void theReadmeListsAndDetailsTheFunctionsByKind() throws IOException {
		String readme = read(generated.resolve("mdgthing").resolve("README.md"));
		assertTrue(readme.contains("## Constants Summarized"), readme);
		assertTrue(readme.contains("## Properties Summarized"), readme);
		assertTrue(readme.contains("## Events Summarized"), readme);
		assertTrue(readme.contains("## Methods Summarized"), readme);
		assertTrue(readme.contains("### run\\(name, times\\)"), readme);
		assertTrue(readme.contains("[run\\(name, times\\)](README.md#run-name-times)"),
				"the summary row links to the anchor of the details: " + readme);
		assertTrue(readme.contains("Runs the **thing**"), "the description is turned into Markdown: " + readme);
		assertTrue(readme.contains("* [String](../string.md) **name** who runs it"), readme);
		assertTrue(readme.contains("mdgThing.run('x', 2);"), "the sample is written: " + readme);
		assertTrue(readme.contains("[MdgPart](./mdgpart.md)"), readme);
		assertFalse(readme.contains("### old"), "deprecated functions are left out: " + readme);
	}

	@Test
	void theReturnedTypeIsWrittenInsideTheFolderOfItsParent() throws IOException {
		String part = read(generated.resolve("mdgthing").resolve("mdgpart.md"));
		assertTrue(part.contains("# MdgPart"), part);
	}

	@Test
	void extendsLinksPointFromTheChildToTheParentDocument() throws IOException {
		String readme = read(generated.resolve("mdgthing").resolve("README.md"));
		assertTrue(readme.contains("## **Extends**"), readme);
		// the relative path uses the platform's separator
		assertTrue(readme.contains("[MdgBase](" + Path.of("..", "mdgbase.md") + ")"), readme);
	}

	@Test
	void deprecatedObjectsGetNoPage() throws IOException {
		try (Stream<Path> files = Files.walk(tempDir.resolve("generated"))) {
			List<String> names = files.filter(Files::isRegularFile).map(p -> p.getFileName().toString()).sorted()
					.toList();
			assertEquals(List.of("README.md", "mdgbase.md", "mdgpart.md"), names);
		}
	}

	@Disabled("server configuration docs disabled, ConfigServlet removed in SVY-22002; restored by the follow-up case")
	@Test
	void serverConfigurationPage_listsTheSectionsAndProperties() throws Exception {
		File out = tempDir.resolve("config").toFile();
		MarkdownGenerator.generateConfigurationDocumentation(out.getPath());
		String readme = read(out.toPath().resolve("README.md"));
		assertTrue(readme.startsWith("# Server Configuration Properties"),
				readme.substring(0, Math.min(200, readme.length())));
		assertTrue(readme.contains("## Locale Settings"), "a section of ConfigServlet.generalProperties");
		assertTrue(readme.contains("| `locale.default` | *none* |"), "a property without a default value");
	}
}

/**
 * The documented object; it returns {@link MdgPart}. Top-level so that its
 * binary and canonical names are the same, as for real script objects.
 */
class MdgThing extends MdgBase implements IReturnedTypesProvider {
	public MdgThing() {
	}

	@Override
	public Class<?>[] getAllReturnedTypes() {
		return new Class<?>[] { MdgPart.class };
	}
}

class MdgPart {
}

class MdgBase {
}

class MdgHidden {
}
