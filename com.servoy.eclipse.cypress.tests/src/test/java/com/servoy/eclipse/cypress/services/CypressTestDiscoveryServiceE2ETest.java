package com.servoy.eclipse.cypress.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.eclipse.core.resources.IProject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.cypress.services.CypressTestDiscoveryService.TestType;
import com.servoy.eclipse.model.nature.ServoyProject;

/** The E2E side of {@link CypressTestDiscoveryService}, with the e2e folder and the active project replaced through the test seams. */
class CypressTestDiscoveryServiceE2ETest
{
	@TempDir
	Path tempDir;

	private Path formsDir;
	private Path e2eDir;
	private ServoyProject activeProject;

	private final CypressTestDiscoveryService service = new CypressTestDiscoveryService(new FormSpecGenerator()
	{
		@Override
		public Path getFormSpecDir()
		{
			return formsDir;
		}
	})
	{
		@Override
		Path resolveE2EDir()
		{
			return e2eDir;
		}

		@Override
		ServoyProject getActiveProject()
		{
			return activeProject;
		}
	};

	private Path spec(String relative) throws IOException
	{
		Path file = e2eDir.resolve(relative);
		Files.createDirectories(file.getParent());
		return Files.writeString(file, "// spec");
	}

	private static ServoyProject projectNamed(String name)
	{
		IProject project = (IProject)Proxy.newProxyInstance(IProject.class.getClassLoader(), new Class< ? >[] { IProject.class },
			(proxy, method, args) -> "getName".equals(method.getName()) ? name : null);
		return new ServoyProject()
		{
			@Override
			public IProject getProject()
			{
				return project;
			}
		};
	}

	private void useDirs()
	{
		formsDir = tempDir.resolve("cy-form");
		e2eDir = tempDir.resolve("e2e");
	}

	@Test
	void hasE2ETest_findsTopLevelAndNestedSpecs() throws IOException
	{
		useDirs();
		spec("login.cy.js");
		spec("appB/orders.cy.ts");
		assertTrue(service.hasE2ETest("login"));
		assertTrue(service.hasE2ETest("orders"));
		assertFalse(service.hasE2ETest("missing"));
	}

	@Test
	void hasE2ETest_falseWithoutTheFolder()
	{
		useDirs();
		assertFalse(service.hasE2ETest("login"));
		e2eDir = null;
		assertFalse(service.hasE2ETest("login"));
	}

	@Test
	void getTestType_prefersFormOverE2EAndReportsNone() throws IOException
	{
		useDirs();
		Files.createDirectories(formsDir);
		Files.writeString(formsDir.resolve("both.spec.cy.js"), "// form");
		spec("both.cy.js");
		spec("onlye2e.cy.ts");
		assertEquals(TestType.FORM, service.getTestType("both"));
		assertEquals(TestType.E2E, service.getTestType("onlye2e"));
		assertEquals(TestType.NONE, service.getTestType("nothing"));
		assertTrue(service.hasTest("onlye2e"));
		assertFalse(service.hasTest("nothing"));
	}

	@Test
	void discoverAllE2ETests_listsEverySpecRelativeToTheE2EFolder() throws IOException
	{
		useDirs();
		spec("login.cy.js");
		spec("appB/orders.cy.ts");
		assertEquals(List.of("appB/orders", "login"), service.discoverAllE2ETests().stream().sorted().toList());
	}

	@Test
	void discoverAllE2ETests_emptyWithoutTheFolder()
	{
		useDirs();
		assertTrue(service.discoverAllE2ETests().isEmpty());
	}

	@Test
	void discoverSolutionE2ETests_listsOnlyTheActiveSolutionsSpecs() throws IOException
	{
		useDirs();
		spec("mysol/a.cy.js");
		spec("mysol/sub/b.cy.ts");
		spec("other/c.cy.js");
		activeProject = projectNamed("mysol");
		assertEquals(List.of("a", "sub/b"), service.discoverSolutionE2ETests().stream().sorted().toList());
	}

	@Test
	void discoverSolutionE2ETests_emptyWithoutActiveProjectOrSolutionFolder() throws IOException
	{
		useDirs();
		spec("other/c.cy.js");
		assertTrue(service.discoverSolutionE2ETests().isEmpty(), "no active project");
		activeProject = projectNamed("mysol");
		assertTrue(service.discoverSolutionE2ETests().isEmpty(), "no folder for the active solution");
	}

	@Test
	void hasAnyTest_findsATopLevelE2ESpecWhenThereAreNoFormSpecs() throws IOException
	{
		useDirs();
		assertFalse(service.hasAnyTest());
		spec("login.cy.ts");
		assertTrue(service.hasAnyTest());
	}
}
