package com.servoy.build.documentation.apigen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.CleanupMode;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link SpecMarkdownGenerator#generateDocs}: the Markdown pages that the
 * generator writes into a gitbook repository for a component package and a
 * service package.
 * <p>
 * The temp folder is not cleaned up: NGPackageMarkdownDocGenerator never closes
 * the FileWriter of the pages it writes, so on Windows the files stay locked.
 */
class SpecMarkdownGeneratorDocsTest {
	@TempDir(cleanup = CleanupMode.NEVER)
	Path tempDir;

	private Path packageDir(String name, String displayName, String type, String description) throws IOException {
		Path dir = Files.createDirectories(tempDir.resolve("packages").resolve(name));
		Files.createDirectories(dir.resolve("META-INF"));
		Files.writeString(dir.resolve("META-INF").resolve("MANIFEST.MF"), "Manifest-Version: 1.0\nBundle-SymbolicName: "
				+ name + "\nBundle-Name: " + displayName + "\nPackage-Type: " + type + "\n\n");
		if (description != null)
			Files.writeString(dir.resolve("webpackage.json"), "{ \"description\": \"" + description + "\" }");
		return dir;
	}

	private Path repoWithPackages() throws IOException {
		Path components = packageDir("acme", "Acme Components", "Web-Component", "Buttons <b>and</b> more");
		Files.writeString(components.resolve("button.spec"),
				"""
						{ "name": "acme-button", "displayName": "Acme Button", "categoryName": "Input Controls",
						  "model": { "text": { "type": "string", "tags": { "doc": "The text." } } },
						  "handlers": { "onAction": { "doc": "On click.", "parameters": [ { "name": "event", "type": "JSEvent" } ] } },
						  "api": { "focus": { "doc": "Focuses it.", "returns": "boolean" } } }
						""");
		Files.writeString(components.resolve("old.spec"),
				"{ \"name\": \"acme-old\", \"displayName\": \"Old One\", \"deprecated\": true }");
		Path services = packageDir("acmeservices", "Acme Services", "Web-Service", null);
		Files.writeString(services.resolve("notify.spec"), """
				{ "name": "acme-notify", "displayName": "Notify",
				  "api": { "show": { "doc": "Shows it.", "parameters": [ { "name": "message", "type": "string" } ] } } }
				""");
		Path repo = Files.createDirectories(tempDir.resolve("gitbook"));
		Files.writeString(repo.resolve("SUMMARY.md"),
				"* [Acme Button](reference/servoyextensions/ui-components/input-controls/acme-button.md)\n");
		return repo;
	}

	private Path packageList() throws IOException {
		return Files.write(tempDir.resolve("packages.txt"),
				List.of(tempDir.resolve("packages").resolve("acme").toString(),
						tempDir.resolve("packages").resolve("acmeservices").toString()));
	}

	private static String read(Path file) throws IOException {
		return Files.readString(file, StandardCharsets.UTF_8);
	}

	@Test
	void componentsAndServices_getAPageInTheirCategoryFolder() throws Exception {
		Path repo = repoWithPackages();

		assertNull(SpecMarkdownGenerator.generateDocs(repo.toFile(), packageList().toString(), true, false, false));

		Path ext = repo.resolve("reference").resolve("servoyextensions");
		String button = read(ext.resolve("ui-components").resolve("input-controls").resolve("acme-button.md"));
		assertTrue(button.contains("# Acme Button"), button);
		assertTrue(
				button.contains("(part of package '[Acme Components](../../packages/components/acme-components.md)')"),
				button);
		assertTrue(button.contains("The text\\."), "the property doc is in the page: " + button);
		assertTrue(button.contains("On click\\."), button);
		assertTrue(button.contains("Focuses it\\."), button);
		assertTrue(button.contains("Extends designtime/SolutionModel:"),
				"with generateExtent the extends lines are written: " + button);

		String notify = read(ext.resolve("browser-plugins").resolve("acme-services").resolve("notify.md"));
		assertTrue(notify.contains("# Notify (ref)"), notify);
		assertTrue(notify.contains("**plugins\\.acmeNotify**"), notify);
		assertTrue(notify.contains("Shows it\\."), notify);
	}

	@Test
	void deprecatedWebObjects_getNoPage() throws Exception {
		Path repo = repoWithPackages();
		SpecMarkdownGenerator.generateDocs(repo.toFile(), packageList().toString(), false, false, false);

		Path category = repo.resolve("reference").resolve("servoyextensions").resolve("ui-components");
		try (var files = Files.walk(category)) {
			assertEquals(List.of("acme-button.md"),
					files.filter(Files::isRegularFile).map(p -> p.getFileName().toString()).toList());
		}
		String button = read(category.resolve("input-controls").resolve("acme-button.md"));
		assertFalse(button.contains("Extends designtime/SolutionModel:"), button);
	}

	@Test
	void aPackageWithAWebpackageJson_getsAPackagePageListingItsWebObjects() throws Exception {
		Path repo = repoWithPackages();
		SpecMarkdownGenerator.generateDocs(repo.toFile(), packageList().toString(), true, false, false);

		Path packages = repo.resolve("reference").resolve("servoyextensions").resolve("packages");
		String page = read(packages.resolve("components").resolve("acme-components.md"));
		assertTrue(page.contains("# Web-Component package \"Acme Components\""), page);
		assertTrue(page.contains("Buttons **and** more"), "the description is turned into Markdown: " + page);
		assertTrue(page.contains("- [Acme Button](../../ui-components/input-controls/acme-button.md)"), page);
		assertFalse(Files.exists(packages.resolve("services")),
				"the service package has no webpackage.json, so no package page");
	}

	@Test
	void clearDirs_removesGeneratedFoldersButKeepsHomeFoldersAndLooseFiles() throws Exception {
		Path repo = repoWithPackages();
		Path components = Files.createDirectories(repo.resolve("reference/servoyextensions/ui-components"));
		Path services = Files.createDirectories(repo.resolve("reference/servoyextensions/browser-plugins"));
		Path stale = Files.createDirectories(components.resolve("stale-category"));
		Files.writeString(stale.resolve("gone.md"), "x");
		Path home = Files.createDirectories(components.resolve("home-manual"));
		Path manual = Files.writeString(components.resolve("manual.md"), "kept");
		Path stalePackage = Files.writeString(Files
				.createDirectories(repo.resolve("reference/servoyextensions/packages/components")).resolve("old.md"),
				"x");

		assertNull(SpecMarkdownGenerator.generateDocs(repo.toFile(), packageList().toString(), true, true, false));

		assertFalse(Files.exists(stale));
		assertFalse(Files.exists(stalePackage));
		assertTrue(Files.exists(home));
		assertTrue(Files.exists(manual));
		assertTrue(Files.exists(services));
		assertTrue(Files.exists(components.resolve("input-controls").resolve("acme-button.md")),
				"the pages are written again");
	}

	@Test
	void clearDirs_needsTheWebObjectFoldersToExist() throws Exception {
		Path repo = repoWithPackages();
		String err = SpecMarkdownGenerator.generateDocs(repo.toFile(), packageList().toString(), true, true, false);
		assertTrue(err != null && err.endsWith("dir has to exist and be a directory."), err);
		assertTrue(err.contains("browser-plugins"), err);
	}

	@Test
	void aMissingRepositoryFolder_isAnError() throws Exception {
		String err = SpecMarkdownGenerator.generateDocs(tempDir.resolve("no-repo").toFile(), packageList().toString(),
				true, false, false);
		assertTrue(err != null && err.contains("gitbook repository dir (first arg) has to exist and be a directory."),
				err);
	}
}
