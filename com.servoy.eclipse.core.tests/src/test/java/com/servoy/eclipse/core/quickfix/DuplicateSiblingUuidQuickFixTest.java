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
package com.servoy.eclipse.core.quickfix;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.core.resources.IMarker;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.IOFileAccess;
import com.servoy.eclipse.model.util.IFileAccess;

/**
 * The quick fix for two sibling persists with the same uuid gives the persist of the file a new uuid and keeps the rest of the file.
 */
class DuplicateSiblingUuidQuickFixTest
{
	private static final String UUID = "6C2B1D9E-8A1F-4E0C-9B57-3D2A1E4F5A6B";

	@TempDir
	Path workspace;

	private final Shell shell = mock(Shell.class);
	private MockedStatic<Display> displays;
	private MockedStatic<MessageDialog> messageDialogs;

	@BeforeEach
	void setUp()
	{
		Display display = mock(Display.class);
		when(display.getActiveShell()).thenReturn(shell);
		displays = mockStatic(Display.class);
		displays.when(Display::getCurrent).thenReturn(display);
		messageDialogs = mockStatic(MessageDialog.class);
	}

	@AfterEach
	void tearDown()
	{
		messageDialogs.close();
		displays.close();
	}

	private DuplicateSiblingUuidQuickFix fix(String relativePath)
	{
		return new DuplicateSiblingUuidQuickFix(relativePath)
		{
			@Override
			protected IFileAccess createFileAccess()
			{
				return new IOFileAccess(workspace.toFile());
			}
		};
	}

	@Test
	void thePersistOfTheFileGetsANewUuid() throws Exception
	{
		Path file = workspace.resolve("crm/forms/orders/button.obj");
		Files.createDirectories(file.getParent());
		Files.writeString(file, "{\n\"name\":\"button\",\n\"uuid\":\"" + UUID + "\"\n}", StandardCharsets.UTF_8);
		DuplicateSiblingUuidQuickFix fix = fix("crm/forms/orders/button.obj");

		fix.run(mock(IMarker.class));

		JSONObject written = new JSONObject(Files.readString(file, StandardCharsets.UTF_8));
		assertEquals("button", written.getString("name"));
		assertNotEquals(UUID, written.getString("uuid"));
		assertEquals(36, written.getString("uuid").length());
		assertEquals("Generate new uuid for persist: 'crm/forms/orders/button.obj'.", fix.getLabel());
		messageDialogs.verify(() -> MessageDialog.openInformation(shell, "UUID generated sucessfully",
			"Restart application in order for the change to be effective."));
	}

	@Test
	void aFileThatCannotBeReadIsLeftAlone()
	{
		fix("crm/forms/orders/missing.obj").run(mock(IMarker.class));

		messageDialogs.verify(() -> MessageDialog.openInformation(any(), anyString(), anyString()), never());
	}
}
