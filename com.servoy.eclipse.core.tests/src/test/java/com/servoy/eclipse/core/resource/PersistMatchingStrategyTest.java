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
package com.servoy.eclipse.core.resource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.part.FileEditorInput;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.j2db.util.UUID;

/**
 * Opening a solution file that belongs to a persist that is already open in its editor (a form, for instance) activates that
 * editor instead of opening a text editor. The solution files are real files in a temporary folder.
 */
class PersistMatchingStrategyTest
{
	@TempDir
	Path workspace;

	private final UUID solutionUuid = UUID.randomUUID();
	private final UUID ordersUuid = UUID.randomUUID();
	private File project;
	private final PersistMatchingStrategy strategy = new PersistMatchingStrategy()
	{
		@Override
		protected File getProjectFile(String projectName)
		{
			return new File(workspace.toFile(), projectName);
		}
	};

	@BeforeEach
	void solutionFiles() throws Exception
	{
		project = workspace.resolve("crm").toFile();
		write("crm/solution_settings.obj", "{\n\"uuid\":\"" + solutionUuid + "\"\n}");
		write("crm/forms/orders.frm", "{\n\"name\":\"orders\",\n\"uuid\":\"" + ordersUuid + "\"\n}");
		write("crm/forms/orders.js", "function onShow() {}");
	}

	private void write(String path, String content) throws Exception
	{
		Path file = workspace.resolve(path);
		Files.createDirectories(file.getParent());
		Files.writeString(file, content, StandardCharsets.UTF_8);
	}

	private FileEditorInput fileInput(String relativePath, String extension)
	{
		IFile file = mock(IFile.class);
		IProject eclipseProject = mock(IProject.class);
		when(eclipseProject.getName()).thenReturn("crm");
		when(file.getProject()).thenReturn(eclipseProject);
		when(file.getFileExtension()).thenReturn(extension);
		when(file.getLocation()).thenReturn(org.eclipse.core.runtime.Path.fromOSString(new File(project, relativePath).getPath()));
		return new FileEditorInput(file);
	}

	private static IEditorReference editorOf(IEditorInput input) throws PartInitException
	{
		IEditorReference editor = mock(IEditorReference.class);
		when(editor.getEditorInput()).thenReturn(input);
		return editor;
	}

	@Test
	void theFileOfAnOpenPersistMatchesItsEditor() throws Exception
	{
		IEditorReference ordersEditor = editorOf(new PersistEditorInput("orders", "crm", ordersUuid));

		assertTrue(strategy.matches(ordersEditor, fileInput("forms/orders.frm", "frm")));
	}

	@Test
	void aFileMatchesTheEditorOfThePersistItBelongsTo() throws Exception
	{
		IEditorReference solutionEditor = editorOf(new PersistEditorInput("crm", "crm", solutionUuid));

		assertTrue(strategy.matches(solutionEditor, fileInput("forms/orders.frm", "frm")), "the form file is in the solution");
		assertFalse(strategy.matches(editorOf(new PersistEditorInput("orders", "crm", UUID.randomUUID())), fileInput("forms/orders.frm", "frm")));
	}

	@Test
	void aScriptFileOpensInItsOwnEditor() throws Exception
	{
		IEditorReference ordersEditor = editorOf(new PersistEditorInput("orders", "crm", ordersUuid));

		assertFalse(strategy.matches(ordersEditor, fileInput("forms/orders.js", "js")));
	}

	@Test
	void anyOtherInputOnlyMatchesAnEqualInput() throws Exception
	{
		PersistEditorInput orders = new PersistEditorInput("orders", "crm", ordersUuid);
		IEditorReference ordersEditor = editorOf(orders);
		IEditorReference broken = mock(IEditorReference.class);
		when(broken.getEditorInput()).thenThrow(new PartInitException("cannot restore"));

		assertTrue(strategy.matches(ordersEditor, new PersistEditorInput("orders", "crm", ordersUuid)));
		assertFalse(strategy.matches(ordersEditor, new PersistEditorInput("customers", "crm", UUID.randomUUID())));
		assertFalse(strategy.matches(ordersEditor, null));
		assertFalse(strategy.matches(broken, orders));
	}
}
