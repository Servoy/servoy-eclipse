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
package com.servoy.eclipse.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * IOFileAccess on a temporary folder: reading and writing files relative to its base folder.
 */
class IOFileAccessTest
{
	@TempDir
	File dir;

	@Test
	void textIsWrittenAsUtf8InNewFoldersAndReadBack() throws Exception
	{
		IOFileAccess access = new IOFileAccess(dir);

		access.setUTF8Contents("forms/orders.frm", "Größe €");

		assertTrue(new File(dir, "forms/orders.frm").exists());
		assertEquals("Größe €", access.getUTF8Contents("forms/orders.frm"));
		assertArrayEquals("Größe €".getBytes(StandardCharsets.UTF_8), access.getContents("forms/orders.frm"));
		assertEquals("Größe €".getBytes(StandardCharsets.UTF_8).length, access.getFileLength("forms/orders.frm"));
	}

	@Test
	void bytesAndStreamsAreWrittenInNewFolders() throws Exception
	{
		IOFileAccess access = new IOFileAccess(dir);

		access.setContents("media/logo.bin", new byte[] { 1, 2, 3 });
		OutputStream out = access.getOutputStream("out/stream.txt");
		out.write('x');
		access.closeOutputStream(out);
		access.closeOutputStream(null);

		assertArrayEquals(new byte[] { 1, 2, 3 }, access.getContents("media/logo.bin"));
		assertEquals("x", access.getUTF8Contents("out/stream.txt"));
	}

	@Test
	void filesAndFoldersCanBeCreatedMovedAndDeleted() throws Exception
	{
		IOFileAccess access = new IOFileAccess(dir);
		access.createFolder("a/b");
		access.createFolder("a/b");
		access.setUTF8Contents("a/b/c.txt", "c");
		access.setUTF8Contents("one.txt", "1");

		assertTrue(access.exists("a/b"));
		assertTrue(access.move("one.txt", "two.txt"));
		assertFalse(access.exists("one.txt"));
		access.delete("two.txt");
		assertFalse(access.exists("two.txt"));
		access.deleteAll("a");
		access.deleteAll("not-there");
		assertFalse(access.exists("a"));
	}

	@Test
	void theWorkspaceIsTheBaseFolder() throws Exception
	{
		IOFileAccess access = new IOFileAccess(dir);
		access.createFolder("crm");
		access.createFolder("resources");

		assertEquals(dir.getPath(), access.getWorkspaceOSPath("crm"));
		String[] list = access.list();
		Arrays.sort(list);
		assertArrayEquals(new String[] { "crm", "resources" }, list);
		assertEquals(new File(dir, "crm"), access.getProjectFile("crm"));
		assertNull(access.getProjectFile(null));
		assertEquals("IOFileAccess(" + dir + ")", access.toString());
	}
}
