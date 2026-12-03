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

package com.servoy.eclipse.designer.tests.plainjunit.editor;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.AddPartsCommand;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.Part;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link AddPartsCommand}: adding parts to an absolute form. A new part gets a height halfway between the parts around it in the part order (a
 * first only part gets 100, a last one 20 below the one before it), and undo removes the added parts again. The form and its parts are real.
 */
@SuppressWarnings("deprecation") // parts are what this command adds
class AddPartsCommandTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private Solution solution;
	private Form form;
	private final List<Part> fired = new ArrayList<>();

	@BeforeEach
	void setUp() throws Exception
	{
		solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 400));
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenAnswer(i -> DesignerTestSolution.flattened(solution));
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
	}

	private AddPartsCommand add(int... partTypes)
	{
		return new AddPartsCommand(form, partTypes)
		{
			@Override
			protected void firePersistChanged(Part part)
			{
				fired.add(part);
			}
		};
	}

	private List<Part> parts()
	{
		List<Part> parts = new ArrayList<>();
		form.getParts().forEachRemaining(parts::add);
		return parts;
	}

	@Test
	@DisplayName("the only part of a form ends at 100")
	void onlyPart()
	{
		AddPartsCommand command = add(Part.BODY);

		command.execute();

		assertAll(() -> assertEquals(1, parts().size()), () -> assertEquals(100, parts().get(0).getHeight()),
			() -> assertEquals(1, command.getModels().length), () -> assertEquals(1, fired.size()));
	}

	@Test
	@DisplayName("a header goes halfway up to the body below it, a footer 20 below the last part")
	void betweenAndAfter() throws Exception
	{
		form.createNewPart(Part.BODY, 200);

		add(Part.HEADER, Part.FOOTER).execute();

		List<Part> parts = parts();
		assertAll(() -> assertEquals(3, parts.size()), () -> assertEquals(Part.HEADER, parts.get(0).getPartType()),
			() -> assertEquals(100, parts.get(0).getHeight()), () -> assertEquals(Part.FOOTER, parts.get(2).getPartType()),
			() -> assertEquals(210, parts.get(2).getHeight()));
	}

	@Test
	@DisplayName("undo removes the added parts; before execute there is nothing to undo")
	void undo()
	{
		AddPartsCommand command = add(Part.BODY, Part.FOOTER);
		boolean couldUndoBefore = command.canUndo();

		command.execute();
		boolean canUndo = command.canUndo();
		command.undo();

		assertAll(() -> assertFalse(couldUndoBefore), () -> assertTrue(canUndo), () -> assertEquals(0, parts().size()),
			() -> assertNull(command.getModels()), () -> assertFalse(command.canUndo()), () -> assertEquals(4, fired.size()));
	}
}
