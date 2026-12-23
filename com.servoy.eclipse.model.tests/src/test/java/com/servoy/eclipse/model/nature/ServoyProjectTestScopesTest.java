/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2026 Servoy BV

 This program is free software; you can redistribute it and/or modify it under
 the terms of the GNU Affero General Public License as published by the Free
 Software Foundation; either version 3 of the License, or (at your option) any
 later version.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License for more details.

 You should have received a copy of the GNU Affero General Public License along
 with this program; if not, see http://www.gnu.org/licenses or write to the Free
 Software Foundation,Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301
 */

package com.servoy.eclipse.model.nature;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * SVY-21490: the test scope names of a {@link ServoyProject} (the js files of
 * its tests folder) and the global scope names that include them. The project,
 * its folders and files are mocks of the workspace API.
 */
class ServoyProjectTestScopesTest {
	private IProject project;
	private ServoyProject servoyProject;

	@BeforeEach
	void setUp() {
		project = mock(IProject.class);
		when(project.getName()).thenReturn("main");
		servoyProject = new ServoyProject();
		servoyProject.setProject(project);
	}

	private static IFile file(String name) {
		IFile file = mock(IFile.class);
		when(file.getName()).thenReturn(name);
		return file;
	}

	/**
	 * the root members of the project, and which root files exist for getFile(name)
	 */
	private void root(Set<String> existingRootFiles, IResource... members) throws CoreException {
		when(project.members()).thenReturn(members);
		when(project.getFile(org.mockito.ArgumentMatchers.anyString())).thenAnswer(invocation -> {
			String name = invocation.getArgument(0);
			IFile f = file(name);
			when(Boolean.valueOf(f.exists())).thenReturn(Boolean.valueOf(existingRootFiles.contains(name)));
			return f;
		});
	}

	private IFolder testsFolder(IResource... members) throws CoreException {
		IFolder tests = mock(IFolder.class);
		when(tests.getName()).thenReturn("tests");
		when(Boolean.valueOf(tests.exists())).thenReturn(Boolean.TRUE);
		when(tests.members()).thenReturn(members);
		when(project.findMember("tests")).thenReturn(tests);
		return tests;
	}

	@Test
	@DisplayName("the test scopes are the js files directly in tests/, sub folders and other files are not")
	void testScopeNames() throws Exception {
		root(Set.of());
		IFolder forms = mock(IFolder.class);
		when(forms.getName()).thenReturn("forms");
		testsFolder(file("t1.js"), file("readme.txt"), forms, file("t2.js"));

		assertEquals(List.of("t1", "t2"), servoyProject.getTestScopeNames());
	}

	@Test
	@DisplayName("a test scope that clashes with a root <name>.js is not a test scope")
	void clashIsExcluded() throws Exception {
		root(Set.of("t1.js"), file("t1.js"));
		testsFolder(file("t1.js"), file("t2.js"));

		assertEquals(List.of("t2"), servoyProject.getTestScopeNames());
	}

	@Test
	@DisplayName("without a tests folder, with a tests file instead of a folder or a folder that does not exist there are no test scopes")
	void noTestsFolder() throws Exception {
		root(Set.of());
		assertEquals(List.of(), servoyProject.getTestScopeNames());

		IFile testsFile = file("tests");
		when(project.findMember("tests")).thenReturn(testsFile);
		assertEquals(List.of(), servoyProject.getTestScopeNames());

		IFolder gone = testsFolder(file("t1.js"));
		when(Boolean.valueOf(gone.exists())).thenReturn(Boolean.FALSE);
		assertEquals(List.of(), servoyProject.getTestScopeNames());
	}

	@Test
	@DisplayName("a tests folder whose members cannot be listed gives no test scopes, and no project gives none either")
	void membersFail() throws Exception {
		root(Set.of());
		IFolder tests = testsFolder();
		when(tests.members()).thenThrow(new CoreException(Status.error("no members")));

		assertEquals(List.of(), servoyProject.getTestScopeNames());
		assertEquals(List.of(), new ServoyProject().getTestScopeNames());
	}

	@Test
	@DisplayName("the global scope names are the root scopes followed by the test scopes, a clash only once")
	void globalScopeNamesIncludeTestScopes() throws Exception {
		root(Set.of("globals.js", "shared.js"), file("globals.js"), file("shared.js"));
		testsFolder(file("shared.js"), file("t1.js"));

		assertEquals(List.of("globals", "shared", "t1"), servoyProject.getGlobalScopenames());
	}

	@Test
	@DisplayName("without a tests folder the global scope names are the root js files, as before")
	void globalScopeNamesWithoutTests() throws Exception {
		root(Set.of("globals.js", "scope2.js"), file("globals.js"), file("readme.txt"), file("scope2.js"));

		assertEquals(List.of("globals", "scope2"), servoyProject.getGlobalScopenames());
	}

	@Test
	@DisplayName("when the root members cannot be listed the test scopes are still listed")
	void rootMembersFail() throws Exception {
		when(project.members()).thenThrow(new CoreException(Status.error("no members")));
		when(project.getFile(org.mockito.ArgumentMatchers.anyString()))
				.thenAnswer(invocation -> file(invocation.getArgument(0)));
		testsFolder(file("t1.js"));

		assertEquals(List.of("t1"), servoyProject.getGlobalScopenames());
	}
}
