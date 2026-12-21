package com.servoy.build.documentation.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;

/**
 * {@link CoreAndJavaPluginsInfoGenerator}: the folder of a documented object
 * and the relative links to the types it returns.
 */
class CoreAndJavaPluginsInfoGeneratorTest {
	@Test
	void theGivenParentPathIsTheFolder() {
		assertEquals(Path.of("/runtime/application"),
				new CoreAndJavaPluginsInfoGenerator("Application", "/runtime/application").getPath());
		assertEquals(Path.of("/design-api"), new CoreAndJavaPluginsInfoGenerator("JSForm", "/design-api").getPath(),
				"a design-api object without a known parent stays in /design-api");
	}

	@Test
	void withoutAParentPath_specialTypesGoToTheMaintenancePluginAndOthersToTheRoot() {
		assertEquals(Path.of("/plugins/maintenance/"), new CoreAndJavaPluginsInfoGenerator("JSServer", null).getPath());
		assertEquals(Path.of("/"), new CoreAndJavaPluginsInfoGenerator("Some Type", null).getPath());
	}

	@Test
	void returnTypePaths_areRelativeToTheFolderAndLowerCase() {
		CoreAndJavaPluginsInfoGenerator root = new CoreAndJavaPluginsInfoGenerator("Some Type", null);
		assertEquals("plugins/maintenance/jsserver.md", root.getReturnTypePath("JSServer"));
		assertEquals("./string.md", root.getReturnTypePath("String"), "a type in the same folder");

		CoreAndJavaPluginsInfoGenerator nested = new CoreAndJavaPluginsInfoGenerator("Application",
				"/runtime/application");
		assertEquals("../../plugins/maintenance/jstableobject.md", nested.getReturnTypePath("JSTableObject"));
		assertEquals("../../string.md", nested.getReturnTypePath("String"));
	}
}
