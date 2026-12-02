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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.model.builder.ErrorKeeper;
import com.servoy.eclipse.model.repository.SolutionDeserializer;
import com.servoy.eclipse.model.tests.plainjunit.utils.MemoryFileAccess;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.Media;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.SolutionMetaData;

/**
 * Updating an already read solution from the files that changed ({@link SolutionDeserializer#updateSolution}): only the changed files are
 * read, a method that is gone from a changed script file is returned as stray, and a changed form less file is applied to its form.
 */
class SolutionDeserializerUpdateTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	@TempDir
	Path dir;

	private final List<String> errors = new ArrayList<>();
	private final ErrorKeeper<File, String> keeper = new ErrorKeeper<File, String>()
	{
		@Override
		public void addError(File badObject, String error)
		{
			errors.add(badObject.getName() + ": " + error);
		}

		@Override
		public void removeError(File badObject)
		{
		}
	};

	/** copies one file of the written solution over the one on disk and returns it */
	private File overwrite(MemoryFileAccess written, String key) throws Exception
	{
		Path target = dir.resolve(key);
		Files.createDirectories(target.getParent());
		Files.writeString(target, written.contents().get(key));
		return target.toFile();
	}

	private List<IPersist> update(RepositoryFixture fixture, Solution read, File... changed) throws Exception
	{
		return update(fixture, read, false, changed);
	}

	private List<IPersist> update(RepositoryFixture fixture, Solution read, boolean testExisting, File... changed) throws Exception
	{
		List<IPersist> strays = new ArrayList<>();
		new SolutionDeserializer(fixture.repository(), keeper).updateSolution(dir.resolve("sol").toFile(), read, List.of(changed), strays, false, false, false,
			testExisting, false, null);
		return strays;
	}

	@Test
	@DisplayName("a method added to a changed form script file is read into the form, the other files are not read")
	void methodAdded() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution original = fixture.newSolution("sol");
			Form form = original.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
			form.createNewScriptMethod(VALIDATOR, "one");
			Solution read = fixture.roundTrip(original, dir);

			form.createNewScriptMethod(VALIDATOR, "two");
			File js = overwrite(fixture.write(original), "sol/forms/f1.js");
			List<IPersist> strays = update(fixture, read, js);

			Form readForm = read.getForm("f1");
			assertAll(() -> assertNotNull(readForm.getScriptMethod("one")), () -> assertNotNull(readForm.getScriptMethod("two")),
				() -> assertTrue(strays.stream().noneMatch(ScriptMethod.class::isInstance)), () -> assertEquals(List.of(), errors));
		}
	}

	@Test
	@DisplayName("a method that is gone from a changed form script file is removed from the form")
	void methodRemoved() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution original = fixture.newSolution("sol");
			Form form = original.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
			form.createNewScriptMethod(VALIDATOR, "one");
			ScriptMethod two = form.createNewScriptMethod(VALIDATOR, "two");
			Solution read = fixture.roundTrip(original, dir);

			form.removeChild(two);
			File js = overwrite(fixture.write(original), "sol/forms/f1.js");
			update(fixture, read, js);

			Form readForm = read.getForm("f1");
			assertAll(() -> assertNotNull(readForm.getScriptMethod("one")), () -> assertNull(readForm.getScriptMethod("two")), () -> assertEquals(List.of(), errors));
		}
	}

	@Test
	@DisplayName("a changed form less file is applied as the css of its form")
	void formCssChanged() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution original = fixture.newSolution("sol");
			Form form = original.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
			Solution read = fixture.roundTrip(original, dir);

			Path less = dir.resolve("sol/forms/f1.less");
			Files.writeString(less, ".a { color: red; }");
			update(fixture, read, less.toFile());

			assertEquals(".a { color: red; }", read.getForm("f1").getFormCss());
		}
	}

	@Test
	@DisplayName("a changed json file of a form is read again, so a changed property is picked up")
	void formChanged() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution original = fixture.newSolution("sol");
			Form form = original.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
			Solution read = fixture.roundTrip(original, dir);

			form.setSize(new Dimension(321, 100));
			File frm = overwrite(fixture.write(original), "sol/forms/f1.frm");
			update(fixture, read, frm);

			assertEquals(321, read.getForm("f1").getWidth());
		}
	}

	/** a solution with one media of which the content is on disk, read from the directory */
	private Solution readWithMedia(RepositoryFixture fixture, Solution original, byte[] content) throws Exception
	{
		Media media = original.createNewMedia(VALIDATOR, "pic.png");
		media.setMimeType("image/png");
		media.setPermMediaData(content);
		Solution read = fixture.roundTrip(original, dir);
		Path file = dir.resolve("sol/medias/pic.png");
		Files.createDirectories(file.getParent());
		Files.write(file, content);
		return read;
	}

	@Test
	@DisplayName("a changed media file gives the media its new content")
	void mediaContentChanged() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution original = fixture.newSolution("sol");
			Solution read = readWithMedia(fixture, original, new byte[] { 1, 2, 3 });

			Path file = dir.resolve("sol/medias/pic.png");
			Files.write(file, new byte[] { 9, 8, 7, 6 });
			update(fixture, read, true, file.toFile(), dir.resolve("sol/medias.obj").toFile());

			assertAll(() -> assertArrayEquals(new byte[] { 9, 8, 7, 6 }, read.getMedia("pic.png").getMediaData()),
				() -> assertEquals("image/png", read.getMedia("pic.png").getMimeType()));
		}
	}

	@Test
	@DisplayName("a media that is no longer listed in the medias file is removed from the solution and given back as stray")
	void mediaRemoved() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution original = fixture.newSolution("sol");
			Solution read = readWithMedia(fixture, original, new byte[] { 1, 2, 3 });
			Media media = read.getMedia("pic.png");

			File list = dir.resolve("sol/medias.obj").toFile();
			Files.delete(list.toPath());
			List<IPersist> strays = update(fixture, read, list);

			assertAll(() -> assertNull(read.getMedia("pic.png")), () -> assertTrue(strays.contains(media)));
		}
	}

	@Test
	@DisplayName("a form file with a new uuid replaces the form that was read from the same file, which is given back as stray")
	void uuidChangedInSameFile() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution original = fixture.newSolution("sol");
			Form form = original.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
			Solution read = fixture.roundTrip(original, dir);
			Form before = read.getForm("f1");

			Path frm = dir.resolve("sol/forms/f1.frm");
			String replacement = com.servoy.j2db.util.UUID.randomUUID().toString();
			Files.writeString(frm, Files.readString(frm).replace(form.getUUID().toString(), replacement));
			List<IPersist> strays = update(fixture, read, frm.toFile());

			Form after = read.getForm("f1");
			assertAll(() -> assertNotNull(after), () -> assertTrue(strays.contains(before)), () -> assertEquals(replacement, after.getUUID().toString()));
		}
	}

	@Test
	@DisplayName("a changed foundset methods file of a table is read into the table node of the solution")
	void tableNodeScript() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution original = fixture.newSolution("sol");
			Solution read = fixture.roundTrip(original, dir);

			Path js = dir.resolve("sol/datasources/srv/orders" + com.servoy.eclipse.model.repository.SolutionSerializer.FOUNDSET_POSTFIX);
			Files.createDirectories(js.getParent());
			Files.writeString(js, "/**\n * @properties={uuid:\"8B5D0A64-1C7A-4E5B-9E1B-0D3B7E3D7A11\"}\n */\nfunction byName() {\n}\n");
			update(fixture, read, js.toFile());

			assertTrue(read.getTableNodes("db:/srv/orders").hasNext());
		}
	}
}
