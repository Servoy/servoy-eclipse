package com.servoy.build.documentation.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.core.ai.shared.SharedStaticContent;

/**
 * The AI generators ({@link FullPineconeEmbeddingsGenerator},
 * {@link FineTuningDatasetGeneratorForJavaBasedApiAndWebPackages}) on a small
 * service package: the texts they build from the FreeMarker templates and the
 * files they write.
 */
class AIInfoGeneratorsTest {
	@TempDir
	Path tempDir;

	private Path packageList() throws IOException {
		return packageList("");
	}

	/**
	 * A service package with one service; extraSpec is added to the spec of the
	 * service.
	 */
	private Path packageList(String extraSpec) throws IOException {
		Path dir = Files.createDirectories(tempDir.resolve("acmeservices"));
		Files.createDirectories(dir.resolve("META-INF"));
		Files.writeString(dir.resolve("META-INF").resolve("MANIFEST.MF"),
				"Manifest-Version: 1.0\nBundle-SymbolicName: acmeservices\nBundle-Name: Acme Services\nPackage-Type: Web-Service\n\n");
		Files.writeString(dir.resolve("webpackage.json"), "{ \"description\": \"Notifications\" }");
		Files.writeString(dir.resolve("notify.spec"),
				"""
						{ "name": "acme-notify", "displayName": "Notify", "deprecated": "too old", "replacement": "betterNotify",
						  "model": { "timeout": { "type": "int", "tags": { "doc": "The timeout." } } },
						  "handlers": { "onShown": { "doc": "When shown." } },
						  "api": { "show": { "doc": "Shows it.", "parameters": [ { "name": "message", "type": "string" } ] } }
						"""
						+ extraSpec + "}");
		return Files.write(tempDir.resolve("packages.txt"), List.of(dir.toString()));
	}

	@Test
	void pinecone_failsBeforeWritingAnything_becauseItPassesNoTemplateUtilities() throws Exception {
		// pins current behaviour: generate() puts the null utility object into
		// Map.of(...), which rejects null values
		Path list = packageList();
		Path out = Files.createDirectories(tempDir.resolve("out"));

		assertThrows(NullPointerException.class, () -> new FullPineconeEmbeddingsGenerator().generateAndWrite(null,
				null, null, null, list.toString(), out.toFile()));
		assertFalse(Files.exists(out.resolve(SharedStaticContent.STORED_ALL_UNEMBEDDED_PINECONE_ITEMS)));
	}

	@Test
	void customTypes_breakTheTypeTemplate() throws Exception {
		// pins current behaviour: the AI type templates list types[typeName] as
		// sub-properties, but SpecMarkdownGenerator
		// puts a map with "_doc" and "model" there, so FreeMarker fails on the "_doc"
		// string
		Path list = packageList(", \"types\": { \"option\": { \"label\": \"string\" } }");
		Path out = Files.createDirectories(tempDir.resolve("out"));

		RuntimeException e = assertThrows(RuntimeException.class,
				() -> new FineTuningDatasetGeneratorForJavaBasedApiAndWebPackages().generateAndWrite(null, null, null,
						null, list.toString(), out.toFile()));
		Throwable cause = e;
		while (cause.getCause() != null)
			cause = cause.getCause();
		assertTrue(cause.getMessage().contains("fine_tuning_ng_webobject_type_template.md"), cause.getMessage());
		assertFalse(Files.exists(out.resolve(SharedStaticContent.STORED_DOC_FINE_TUNING_ITEMS)));
	}

	@Test
	void fineTuning_writesThreePassesOfChatMessagesWithThePackageFirst() throws Exception {
		Path list = packageList();
		Path out = Files.createDirectories(tempDir.resolve("out"));

		new FineTuningDatasetGeneratorForJavaBasedApiAndWebPackages().generateAndWrite(null, null, null, null,
				list.toString(), out.toFile());

		String jsonl = Files.readString(out.resolve(SharedStaticContent.STORED_DOC_FINE_TUNING_ITEMS),
				StandardCharsets.UTF_8);
		List<String> chats = List.of(jsonl.split("\n(?=\\{\"messages\")"));
		assertTrue(chats.get(0).startsWith(
				"{\"messages\": [{\"role\": \"system\", \"content\": \"Let's talk about Servoy, using up-to-date information from Jan 1, 2025.\"},\n"
						+ "{\"role\": \"user\", \"content\": \"What's the display name of NG Web-Service Package internally known as 'acmeservices'?\"}"),
				"the first entry is the package, without a leading empty line: " + chats.get(0));
		assertTrue(chats.get(0).contains("description: Notifications. Part of training batch ftpt531."), chats.get(0));
		assertEquals(3,
				chats.stream()
						.filter(c -> c.contains("'Acme Services'") && c.contains("acmeservices")
								&& !c.contains("'Notify'") && !c.contains("plugins.acmeNotify"))
						.count(),
				"one package entry per pass");
		assertTrue(jsonl.contains(
				"It is marked as @deprecated too old\\n           it should be replaced with 'betterNotify'. (ftpt531)."),
				jsonl);
		assertTrue(jsonl.contains("NG Web-Service \\\"Notify\\\"'s API methods are: show(message), ftpt531."), jsonl);
		assertTrue(jsonl.contains(
				"{\"role\": \"user\", \"content\": \"timeout\"},\n{\"role\": \"assistant\", \"content\": \"The timeout.\\nType: int\"}"),
				jsonl);
		// pins current behaviour: the method keys already hold the parameters, so the
		// template repeats them
		assertTrue(jsonl.contains("function show(message)(message)"), jsonl);
		// the entries without the properties block are valid JSON
		for (String chat : chats) {
			if (!chat.contains("Waiting for the first property name.")) {
				assertTrue(new JSONObject(chat).getJSONArray("messages").length() >= 2, chat);
			}
		}
	}

	@Test
	void fineTuning_propertiesEntry_missesACommaAfterTheFirstAnswer() throws Exception {
		// pins current behaviour:
		// fine_tuning_ng_webobject_properties_prefix_template.md has no comma after its
		// last message
		Path list = packageList();
		Path out = Files.createDirectories(tempDir.resolve("out"));
		new FineTuningDatasetGeneratorForJavaBasedApiAndWebPackages().generateAndWrite(null, null, null, null,
				list.toString(), out.toFile());

		String jsonl = Files.readString(out.resolve(SharedStaticContent.STORED_DOC_FINE_TUNING_ITEMS),
				StandardCharsets.UTF_8);
		assertTrue(jsonl.contains("\"OK. Waiting for the first property name.\"}\n{\"role\": \"user\""), jsonl);
	}

	@Test
	void asJSONValue_escapesForUseInsideAJsonString() {
		FineTuningDatasetGeneratorForJavaBasedApiAndWebPackages generator = new FineTuningDatasetGeneratorForJavaBasedApiAndWebPackages();
		assertEquals("say \\\"hi\\\"\\nnow", generator.asJSONValue("say \"hi\"\nnow"));
		assertEquals("12", generator.asJSONValue(Integer.valueOf(12)));
		assertTrue(generator.getSystemMessage().contains("Jan 1, 2025"), generator.getSystemMessage());
	}
}
