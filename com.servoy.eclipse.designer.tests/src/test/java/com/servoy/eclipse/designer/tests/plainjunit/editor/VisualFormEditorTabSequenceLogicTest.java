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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;
import java.awt.Point;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.editor.VisualFormEditorTabSequenceLogic;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.ISupportTabSeq;
import com.servoy.j2db.persistence.ScriptNameValidator;

/**
 * {@link VisualFormEditorTabSequenceLogic}: the rules of the tab sequence tab of the form editor. The sequence is an array with first the available
 * elements (skip) and then the elements in the sequence (1, 2, 3...). Adding puts elements at the end of the sequence, removing takes them out and
 * numbers the rest again, moving flips an element with the ones it passes, and nothing changes when a move would leave the sequence. The available
 * elements are sorted by name and data provider.
 */
class VisualFormEditorTabSequenceLogicTest
{
	private static final int SKIP = ISupportTabSeq.SKIP;

	private Form form;

	@BeforeEach
	void setUp() throws Exception
	{
		form = DesignerTestSolution.newSolution("sol").createNewForm(new ScriptNameValidator(), null, "f1", null, false, new Dimension(300, 200));
	}

	@Test
	@DisplayName("the base sequence has the available elements skipped and the others numbered from 1; the default has every element on default")
	void baseAndDefault()
	{
		assertAll(() -> assertArrayEquals(new int[] { SKIP, SKIP, 1, 2, 3 }, VisualFormEditorTabSequenceLogic.baseTabIndexes(2, 3)),
			() -> assertArrayEquals(new int[] { }, VisualFormEditorTabSequenceLogic.baseTabIndexes(0, 0)),
			() -> assertArrayEquals(new int[] { ISupportTabSeq.DEFAULT, ISupportTabSeq.DEFAULT }, VisualFormEditorTabSequenceLogic.defaultTabIndexes(2)));
	}

	@Test
	@DisplayName("adding available elements puts them at the end of the sequence in the order of the indices")
	void add()
	{
		int[] result = VisualFormEditorTabSequenceLogic.add(new int[] { SKIP, SKIP, SKIP, 1, 2 }, new int[] { 0, 2 });

		assertArrayEquals(new int[] { 3, SKIP, 4, 1, 2 }, result);
	}

	@Test
	@DisplayName("adding to an empty sequence starts at 1")
	void addToEmpty()
	{
		assertArrayEquals(new int[] { 1, SKIP }, VisualFormEditorTabSequenceLogic.add(new int[] { SKIP, SKIP }, new int[] { 0 }));
	}

	@Test
	@DisplayName("removing elements from the sequence takes them out and numbers the rest again from 1")
	void remove()
	{
		int[] result = VisualFormEditorTabSequenceLogic.remove(new int[] { SKIP, 1, 2, 3, 4 }, 1, new int[] { 0, 2 });

		assertArrayEquals(new int[] { SKIP, SKIP, 1, SKIP, 2 }, result);
	}

	@Test
	@DisplayName("moving an element up flips it with the one above; moving it down flips it with the one below")
	void moveOneStep()
	{
		int[] up = VisualFormEditorTabSequenceLogic.move(new int[] { SKIP, 1, 2, 3 }, 1, 3, 1, -1);
		int[] down = VisualFormEditorTabSequenceLogic.move(new int[] { SKIP, 1, 2, 3 }, 1, 3, 1, 1);

		assertAll(() -> assertArrayEquals(new int[] { SKIP, 2, 1, 3 }, up), () -> assertArrayEquals(new int[] { SKIP, 1, 3, 2 }, down));
	}

	@Test
	@DisplayName("moving an element several places moves the ones it passes one place the other way")
	void moveSeveralSteps()
	{
		int[] down = VisualFormEditorTabSequenceLogic.move(new int[] { 1, 2, 3, 4 }, 0, 4, 0, 2);
		int[] up = VisualFormEditorTabSequenceLogic.move(new int[] { 1, 2, 3, 4 }, 0, 4, 3, -2);

		assertAll(() -> assertArrayEquals(new int[] { 3, 1, 2, 4 }, down), () -> assertArrayEquals(new int[] { 1, 3, 4, 2 }, up));
	}

	@Test
	@DisplayName("a move out of the sequence or no move changes nothing")
	void moveOutside()
	{
		int[] first = { 1, 2, 3 };

		assertAll(() -> assertArrayEquals(new int[] { 1, 2, 3 }, VisualFormEditorTabSequenceLogic.move(first.clone(), 0, 3, 0, -1)),
			() -> assertArrayEquals(new int[] { 1, 2, 3 }, VisualFormEditorTabSequenceLogic.move(first.clone(), 0, 3, 2, 1)),
			() -> assertArrayEquals(new int[] { 1, 2, 3 }, VisualFormEditorTabSequenceLogic.move(first.clone(), 0, 3, 1, 0)));
	}

	@Test
	@DisplayName("the available elements are sorted by name and then data provider")
	void compare() throws Exception
	{
		GraphicalComponent a = form.createNewGraphicalComponent(new Point(0, 0));
		a.setName("a");
		Field fieldB = form.createNewField(new Point(0, 20));
		fieldB.setName("b");
		fieldB.setDataProviderID("x");
		Field fieldB2 = form.createNewField(new Point(0, 30));
		fieldB2.setName("b");
		fieldB2.setDataProviderID("y");

		assertAll(() -> assertTrue(VisualFormEditorTabSequenceLogic.compareByName(a, fieldB) < 0),
			() -> assertTrue(VisualFormEditorTabSequenceLogic.compareByName(fieldB, fieldB2) < 0), () -> assertEquals(0, VisualFormEditorTabSequenceLogic.compareByName(a, a)));
	}
}
