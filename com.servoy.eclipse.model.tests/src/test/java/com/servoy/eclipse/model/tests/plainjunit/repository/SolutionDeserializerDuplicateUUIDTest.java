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

package com.servoy.eclipse.model.tests.plainjunit.repository;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.model.repository.SolutionDeserializer;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.j2db.persistence.AbstractBase;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.UUID;

/**
 * SVY-21431 - the deserializer records, without the builder reading files
 * later, which two files declare the same uuid when a form file is copied next
 * to the original and the copy is read again while the solution is loaded.
 */
class SolutionDeserializerDuplicateUUIDTest {
	@TempDir
	Path dir;

	private static void reRead(RepositoryFixture fixture, File solutionDir, Solution solution, File changed)
			throws Exception {
		List<UUID> sameName = new ArrayList<>();
		new SolutionDeserializer(fixture.repository(), null).updateSolution(solutionDir, solution, List.of(changed),
				new ArrayList<IPersist>(), false, false, true, true, false, sameName);
	}

	@Test
	void copiedFormFileRecordsBothFiles() throws Exception {
		try (RepositoryFixture fixture = new RepositoryFixture()) {
			Solution solution = fixture.newSolution("sol");
			solution.createNewForm(new ScriptNameValidator(), null, "orig", null, true, new Dimension(100, 100));
			Solution read = fixture.roundTrip(solution, dir);
			File solutionDir = dir.resolve("sol").toFile();
			File orig = new File(solutionDir, "forms/orig.frm");
			File copy = new File(solutionDir, "forms/copy.frm");
			Files.copy(orig.toPath(), copy.toPath());

			reRead(fixture, solutionDir, read, copy);

			Form form = read.getForm("orig");
			assertNotNull(form);
			assertAll(
					() -> assertEquals(Boolean.TRUE,
							((AbstractBase) form).getRuntimeProperty(SolutionDeserializer.POSSIBLE_DUPLICATE_UUID)),
					() -> assertEquals(copy.getAbsolutePath(),
							((AbstractBase) form).getRuntimeProperty(SolutionDeserializer.DUPLICATE_UUID_OTHER_FILE)),
					() -> assertEquals(orig.getAbsolutePath(), ((AbstractBase) form)
							.getRuntimeProperty(SolutionDeserializer.DUPLICATE_UUID_PREVIOUS_FILE)));
		}
	}

	@Test
	void copyGivenANewUUIDClearsTheRecordedFiles() throws Exception {
		try (RepositoryFixture fixture = new RepositoryFixture()) {
			Solution solution = fixture.newSolution("sol");
			Form created = solution.createNewForm(new ScriptNameValidator(), null, "orig", null, true,
					new Dimension(100, 100));
			Solution read = fixture.roundTrip(solution, dir);
			File solutionDir = dir.resolve("sol").toFile();
			File orig = new File(solutionDir, "forms/orig.frm");
			File copy = new File(solutionDir, "forms/copy.frm");
			Files.copy(orig.toPath(), copy.toPath());
			reRead(fixture, solutionDir, read, copy);
			Form form = read.getForm("orig");
			assertNotNull(((AbstractBase) form).getRuntimeProperty(SolutionDeserializer.DUPLICATE_UUID_OTHER_FILE),
					"precondition: duplicate recorded");

			String json = Files.readString(copy.toPath());
			assertTrue(json.contains(created.getUUID().toString()));
			Files.writeString(copy.toPath(), json.replace(created.getUUID().toString(), UUID.randomUUID().toString())
					.replace("\"orig\"", "\"copy\""));
			reRead(fixture, solutionDir, read, copy);

			assertAll(
					() -> assertNull(
							((AbstractBase) form).getRuntimeProperty(SolutionDeserializer.DUPLICATE_UUID_OTHER_FILE)),
					() -> assertNull(((AbstractBase) form)
							.getRuntimeProperty(SolutionDeserializer.DUPLICATE_UUID_PREVIOUS_FILE)));
		}
	}
}
