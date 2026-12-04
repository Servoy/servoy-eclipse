/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 2026 Servoy BV

 This program is free software; you can redistribute it and/or modify it under
 the terms of the GNU Affero General Public License as published by the Free
 Software Foundation; either version 3 of the License, or (at your option) any
 later version.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License for more details.

 You should have received a copy of the GNU Affero General Public License along
 with this program; if not, see http://www.gnu.org/licenses or write to the Free
 Software Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
*/
package com.servoy.eclipse.cypress.services;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.servoy.eclipse.model.util.ServoyLog;

/**
 * Scaffolds TypeScript support (SVY-21802) in the e2e-test-scripts folder so a generated <code>.cy.ts</code> spec runs without
 * <code>TsConfigNotFoundError</code> / <code>TypeScriptNotFoundError</code> and can be type-checked with <code>tsc --noEmit</code>.
 * <p>
 * Everything is idempotent and never clobbers user edits: <code>tsconfig.json</code> is only (re)written when missing or when it does not list
 * <code>cypress</code> in its types, <code>package.json</code> is only created or has missing entries merged in (existing fields and versions are
 * kept), and the <code>.gitignore</code> only gains a <code>node_modules/</code> line when absent.
 */
public final class CypressTypeScriptScaffold
{
	/** Exact TypeScript pin (conservative 5.9.x line; Cypress 15.x and 16.x support TS 5, 6 and 7). */
	public static final String TYPESCRIPT_VERSION = "5.9.3";

	/** Exact <code>@types/node</code> pin. */
	public static final String TYPES_NODE_VERSION = "22.20.7";

	/** Name of the npm script that runs the type check. */
	public static final String TYPECHECK_SCRIPT_NAME = "typecheck";

	/** Command line of the npm type-check script. */
	public static final String TYPECHECK_SCRIPT = "tsc --noEmit -p tsconfig.json";

	static final String TSCONFIG_FILE = "tsconfig.json";
	static final String PACKAGE_JSON_FILE = "package.json";
	static final String GITIGNORE_FILE = ".gitignore";
	static final String NODE_MODULES_IGNORE = "node_modules/";

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private CypressTypeScriptScaffold()
	{
	}

	/**
	 * Ensures tsconfig.json, package.json (with the typescript devDependencies and typecheck script), the .gitignore entry and the ambient custom
	 * command declarations exist under the given scripts root. Non-fatal: failures are logged and swallowed.
	 *
	 * @param scriptsRoot the e2e-test-scripts root
	 */
	public static void ensureTypeScriptSupport(Path scriptsRoot)
	{
		try
		{
			Files.createDirectories(scriptsRoot);
			ensureTsConfig(scriptsRoot);
			ensurePackageJson(scriptsRoot);
			ensureGitignoreNodeModules(scriptsRoot);
			CypressSupportScaffold.ensureTypeDeclarations(scriptsRoot.resolve("cypress").resolve("support"));
		}
		catch (IOException e)
		{
			ServoyLog.logError("Could not scaffold Cypress TypeScript support in " + scriptsRoot, e);
		}
	}

	/** The tsconfig.json content written to the scripts root. */
	static String tsConfigContent()
	{
		return "{\n" +
			"  \"compilerOptions\": {\n" +
			"    \"target\": \"es2020\",\n" +
			"    \"lib\": [\"es2020\", \"dom\"],\n" +
			"    \"module\": \"commonjs\",\n" +
			"    \"moduleResolution\": \"node\",\n" +
			"    \"strict\": true,\n" +
			"    \"noEmit\": true,\n" +
			"    \"skipLibCheck\": true,\n" +
			"    \"sourceMap\": true,\n" +
			"    \"types\": [\"cypress\", \"node\"]\n" +
			"  },\n" +
			"  \"include\": [\"cypress/**/*.ts\", \"cypress/support/**/*.d.ts\"]\n" +
			"}\n";
	}

	/** A tsconfig is stale when it does not list cypress. Text based on purpose: tsconfig may contain comments (JSONC). */
	static boolean isTsConfigStale(String existing)
	{
		return existing == null || !existing.contains("\"cypress\"");
	}

	private static void ensureTsConfig(Path scriptsRoot) throws IOException
	{
		Path tsconfig = scriptsRoot.resolve(TSCONFIG_FILE);
		boolean write = true;
		if (Files.exists(tsconfig))
		{
			try
			{
				write = isTsConfigStale(Files.readString(tsconfig, StandardCharsets.UTF_8));
			}
			catch (IOException e)
			{
				write = true; // unreadable -> regenerate
			}
		}
		if (write)
		{
			Files.writeString(tsconfig, tsConfigContent(), StandardCharsets.UTF_8);
		}
	}

	/** The package.json content written when none exists. */
	static String packageJsonContent()
	{
		return "{\n" +
			"  \"name\": \"servoy-e2e-test-scripts\",\n" +
			"  \"version\": \"1.0.0\",\n" +
			"  \"private\": true,\n" +
			"  \"scripts\": {\n" +
			"    \"" + TYPECHECK_SCRIPT_NAME + "\": \"" + TYPECHECK_SCRIPT + "\"\n" +
			"  },\n" +
			"  \"devDependencies\": {\n" +
			"    \"@types/node\": \"" + TYPES_NODE_VERSION + "\",\n" +
			"    \"cypress\": \"" + FormSpecRunner.DEFAULT_CYPRESS_VERSION + "\",\n" +
			"    \"typescript\": \"" + TYPESCRIPT_VERSION + "\"\n" +
			"  }\n" +
			"}\n";
	}

	/**
	 * Merges only the missing typescript / @types/node devDependencies and the typecheck script into an existing package.json.
	 *
	 * @return the new content, or <code>null</code> when nothing needs to change (or the content is not a JSON object)
	 */
	static String mergePackageJson(String existing) throws IOException
	{
		JsonNode root = MAPPER.readTree(existing);
		if (root == null || !root.isObject())
		{
			return null;
		}
		ObjectNode obj = (ObjectNode)root;
		boolean changed = false;

		JsonNode devDeps = obj.get("devDependencies");
		JsonNode deps = obj.get("dependencies");
		ObjectNode devDepsObj;
		if (devDeps != null && devDeps.isObject())
		{
			devDepsObj = (ObjectNode)devDeps;
		}
		else if (devDeps == null || devDeps.isNull())
		{
			devDepsObj = obj.putObject("devDependencies");
			changed = true;
		}
		else
		{
			return null;
		}
		if (!hasDependency(devDepsObj, deps, "typescript"))
		{
			devDepsObj.put("typescript", TYPESCRIPT_VERSION);
			changed = true;
		}
		if (!hasDependency(devDepsObj, deps, "@types/node"))
		{
			devDepsObj.put("@types/node", TYPES_NODE_VERSION);
			changed = true;
		}

		JsonNode scripts = obj.get("scripts");
		ObjectNode scriptsObj;
		if (scripts != null && scripts.isObject())
		{
			scriptsObj = (ObjectNode)scripts;
		}
		else if (scripts == null || scripts.isNull())
		{
			scriptsObj = obj.putObject("scripts");
			changed = true;
		}
		else
		{
			return changed ? MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(obj) + "\n" : null;
		}
		if (!scriptsObj.has(TYPECHECK_SCRIPT_NAME))
		{
			scriptsObj.put(TYPECHECK_SCRIPT_NAME, TYPECHECK_SCRIPT);
			changed = true;
		}
		return changed ? MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(obj) + "\n" : null;
	}

	private static boolean hasDependency(ObjectNode devDeps, JsonNode deps, String name)
	{
		return devDeps.has(name) || (deps != null && deps.isObject() && deps.has(name));
	}

	private static void ensurePackageJson(Path scriptsRoot) throws IOException
	{
		Path packageJson = scriptsRoot.resolve(PACKAGE_JSON_FILE);
		if (!Files.exists(packageJson))
		{
			Files.writeString(packageJson, packageJsonContent(), StandardCharsets.UTF_8);
			return;
		}
		try
		{
			String merged = mergePackageJson(Files.readString(packageJson, StandardCharsets.UTF_8));
			if (merged != null)
			{
				Files.writeString(packageJson, merged, StandardCharsets.UTF_8);
			}
		}
		catch (IOException e)
		{
			// unparsable user package.json: leave it untouched
			ServoyLog.logWarning("Could not merge TypeScript entries into " + packageJson + ": " + e.getMessage(), e);
		}
	}

	private static void ensureGitignoreNodeModules(Path scriptsRoot) throws IOException
	{
		Path gitignore = scriptsRoot.resolve(GITIGNORE_FILE);
		if (Files.exists(gitignore))
		{
			List<String> lines = Files.readAllLines(gitignore, StandardCharsets.UTF_8);
			for (String line : lines)
			{
				String trimmed = line.trim();
				if (trimmed.equals(NODE_MODULES_IGNORE) || trimmed.equals("node_modules") || trimmed.equals("/node_modules/"))
				{
					return;
				}
			}
			String content = Files.readString(gitignore, StandardCharsets.UTF_8);
			if (!content.isEmpty() && !content.endsWith("\n"))
			{
				content += "\n";
			}
			Files.writeString(gitignore, content + NODE_MODULES_IGNORE + "\n", StandardCharsets.UTF_8);
		}
		else
		{
			Files.writeString(gitignore, NODE_MODULES_IGNORE + "\n", StandardCharsets.UTF_8);
		}
	}
}
