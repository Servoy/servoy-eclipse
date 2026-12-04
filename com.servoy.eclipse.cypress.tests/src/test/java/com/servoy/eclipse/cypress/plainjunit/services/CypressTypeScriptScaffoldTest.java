package com.servoy.eclipse.cypress.plainjunit.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.servoy.eclipse.cypress.services.CypressTypeScriptScaffold;

/**
 * SVY-21802: covers {@link CypressTypeScriptScaffold#ensureTypeScriptSupport(Path)}. Acceptance criteria: a clean scripts folder gets a tsconfig.json
 * listing cypress in its types, a package.json with pinned typescript / @types/node and the typecheck script, a node_modules .gitignore entry and
 * cypress/support/index.d.ts; an existing package.json keeps its fields and only gains the missing entries; a malformed package.json is untouched;
 * a tsconfig that lists cypress is not rewritten while one that does not is; a second run changes nothing.
 */
@DisplayName("CypressTypeScriptScaffold")
class CypressTypeScriptScaffoldTest
{
	private static final ObjectMapper MAPPER = new ObjectMapper();

	private static String read(Path file) throws IOException
	{
		return Files.readString(file, StandardCharsets.UTF_8);
	}

	private static void write(Path file, String content) throws IOException
	{
		Files.writeString(file, content, StandardCharsets.UTF_8);
	}

	@Nested
	@DisplayName("clean directory")
	class CleanDirectory
	{
		@TempDir
		Path root;

		@Test
		@DisplayName("creates tsconfig.json with cypress in the types")
		void createsTsConfig() throws IOException
		{
			CypressTypeScriptScaffold.ensureTypeScriptSupport(root);

			JsonNode tsconfig = MAPPER.readTree(read(root.resolve("tsconfig.json")));
			JsonNode types = tsconfig.path("compilerOptions").path("types");
			assertTrue(types.toString().contains("\"cypress\""), "types must list cypress but was " + types);
			assertEquals("commonjs", tsconfig.path("compilerOptions").path("module").asText());
		}

		@Test
		@DisplayName("creates package.json with pinned typescript, @types/node, cypress and the typecheck script")
		void createsPackageJson() throws IOException
		{
			CypressTypeScriptScaffold.ensureTypeScriptSupport(root);

			JsonNode pkg = MAPPER.readTree(read(root.resolve("package.json")));
			JsonNode dev = pkg.path("devDependencies");
			assertEquals(CypressTypeScriptScaffold.TYPESCRIPT_VERSION, dev.path("typescript").asText());
			assertEquals(CypressTypeScriptScaffold.TYPES_NODE_VERSION, dev.path("@types/node").asText());
			assertTrue(dev.has("cypress"), "cypress devDependency expected");
			assertEquals("tsc --noEmit -p tsconfig.json", pkg.path("scripts").path("typecheck").asText());
		}

		@Test
		@DisplayName("pins typescript to an exact version, not a range")
		void typescriptPinIsExact()
		{
			assertTrue(CypressTypeScriptScaffold.TYPESCRIPT_VERSION.matches("\\d+\\.\\d+\\.\\d+"), CypressTypeScriptScaffold.TYPESCRIPT_VERSION);
			assertTrue(CypressTypeScriptScaffold.TYPES_NODE_VERSION.matches("\\d+\\.\\d+\\.\\d+"), CypressTypeScriptScaffold.TYPES_NODE_VERSION);
		}

		@Test
		@DisplayName("adds a node_modules entry to .gitignore")
		void createsGitignore() throws IOException
		{
			CypressTypeScriptScaffold.ensureTypeScriptSupport(root);

			assertEquals("node_modules/", read(root.resolve(".gitignore")).trim());
		}

		@Test
		@DisplayName("creates cypress/support/index.d.ts declaring the custom commands")
		void createsTypeDeclarations() throws IOException
		{
			CypressTypeScriptScaffold.ensureTypeScriptSupport(root);

			String dts = read(root.resolve("cypress").resolve("support").resolve("index.d.ts"));
			assertTrue(dts.contains("login("), dts);
			assertTrue(dts.contains("measureAtViewport("), dts);
			assertTrue(dts.contains("measureContainer("), dts);
		}

		@Test
		@DisplayName("a second run changes no file content")
		void secondRunIsIdempotent() throws IOException
		{
			CypressTypeScriptScaffold.ensureTypeScriptSupport(root);
			String tsconfig = read(root.resolve("tsconfig.json"));
			String pkg = read(root.resolve("package.json"));
			String ignore = read(root.resolve(".gitignore"));
			String dts = read(root.resolve("cypress").resolve("support").resolve("index.d.ts"));

			CypressTypeScriptScaffold.ensureTypeScriptSupport(root);

			assertEquals(tsconfig, read(root.resolve("tsconfig.json")));
			assertEquals(pkg, read(root.resolve("package.json")));
			assertEquals(ignore, read(root.resolve(".gitignore")));
			assertEquals(dts, read(root.resolve("cypress").resolve("support").resolve("index.d.ts")));
		}
	}

	@Nested
	@DisplayName("existing package.json")
	class ExistingPackageJson
	{
		@TempDir
		Path root;

		@Test
		@DisplayName("keeps other fields and existing versions and adds only the missing entries")
		void mergesOnlyMissing() throws IOException
		{
			write(root.resolve("package.json"),
				"{\"name\":\"mine\",\"scripts\":{\"test\":\"echo hi\"}," + "\"devDependencies\":{\"cypress\":\"^13.0.0\",\"typescript\":\"4.9.5\"}}");

			CypressTypeScriptScaffold.ensureTypeScriptSupport(root);

			JsonNode pkg = MAPPER.readTree(read(root.resolve("package.json")));
			assertEquals("mine", pkg.path("name").asText());
			assertEquals("echo hi", pkg.path("scripts").path("test").asText());
			assertEquals("^13.0.0", pkg.path("devDependencies").path("cypress").asText());
			assertEquals("4.9.5", pkg.path("devDependencies").path("typescript").asText(), "existing typescript version must be kept");
			assertEquals(CypressTypeScriptScaffold.TYPES_NODE_VERSION, pkg.path("devDependencies").path("@types/node").asText());
			assertEquals("tsc --noEmit -p tsconfig.json", pkg.path("scripts").path("typecheck").asText());
		}

		@Test
		@DisplayName("keeps a user defined typecheck script")
		void keepsUserTypecheckScript() throws IOException
		{
			write(root.resolve("package.json"), "{\"scripts\":{\"typecheck\":\"tsc -b\"}}");

			CypressTypeScriptScaffold.ensureTypeScriptSupport(root);

			JsonNode pkg = MAPPER.readTree(read(root.resolve("package.json")));
			assertEquals("tsc -b", pkg.path("scripts").path("typecheck").asText());
			assertEquals(CypressTypeScriptScaffold.TYPESCRIPT_VERSION, pkg.path("devDependencies").path("typescript").asText());
		}

		@Test
		@DisplayName("does not duplicate typescript when it is listed under dependencies")
		void respectsDependenciesSection() throws IOException
		{
			write(root.resolve("package.json"), "{\"dependencies\":{\"typescript\":\"5.0.0\"}}");

			CypressTypeScriptScaffold.ensureTypeScriptSupport(root);

			JsonNode pkg = MAPPER.readTree(read(root.resolve("package.json")));
			assertFalse(pkg.path("devDependencies").has("typescript"));
			assertEquals("5.0.0", pkg.path("dependencies").path("typescript").asText());
		}

		@Test
		@DisplayName("a malformed package.json is left byte for byte untouched")
		void malformedUntouched() throws IOException
		{
			String broken = "{ this is : not json,,";
			write(root.resolve("package.json"), broken);

			CypressTypeScriptScaffold.ensureTypeScriptSupport(root);

			assertEquals(broken, read(root.resolve("package.json")));
		}

		@Test
		@DisplayName("a package.json that already has everything is not rewritten")
		void completeNotRewritten() throws IOException
		{
			String complete = "{\"scripts\":{\"typecheck\":\"x\"},\"devDependencies\":{\"typescript\":\"1.0.0\",\"@types/node\":\"1.0.0\"}}";
			write(root.resolve("package.json"), complete);

			CypressTypeScriptScaffold.ensureTypeScriptSupport(root);

			assertEquals(complete, read(root.resolve("package.json")));
		}
	}

	@Nested
	@DisplayName("existing tsconfig.json")
	class ExistingTsConfig
	{
		@TempDir
		Path root;

		@Test
		@DisplayName("a tsconfig that lists cypress is not rewritten")
		void withCypressKept() throws IOException
		{
			String custom = "{ // user edit\n \"compilerOptions\": { \"types\": [\"cypress\"], \"strict\": false } }";
			write(root.resolve("tsconfig.json"), custom);

			CypressTypeScriptScaffold.ensureTypeScriptSupport(root);

			assertEquals(custom, read(root.resolve("tsconfig.json")));
		}

		@Test
		@DisplayName("a tsconfig without cypress is rewritten to list it")
		void withoutCypressRewritten() throws IOException
		{
			write(root.resolve("tsconfig.json"), "{ \"compilerOptions\": { \"types\": [\"node\"] } }");

			CypressTypeScriptScaffold.ensureTypeScriptSupport(root);

			assertTrue(read(root.resolve("tsconfig.json")).contains("\"cypress\""));
		}
	}

	@Nested
	@DisplayName(".gitignore")
	class Gitignore
	{
		@TempDir
		Path root;

		@Test
		@DisplayName("appends node_modules/ to an existing file without trailing newline and keeps its lines")
		void appendsEntry() throws IOException
		{
			write(root.resolve(".gitignore"), "dist/");

			CypressTypeScriptScaffold.ensureTypeScriptSupport(root);

			assertEquals("dist/\nnode_modules/\n", read(root.resolve(".gitignore")));
		}

		@Test
		@DisplayName("does not add a second entry when node_modules is already ignored")
		void noDuplicate() throws IOException
		{
			write(root.resolve(".gitignore"), "node_modules\n");

			CypressTypeScriptScaffold.ensureTypeScriptSupport(root);

			assertEquals("node_modules\n", read(root.resolve(".gitignore")));
		}
	}
}
