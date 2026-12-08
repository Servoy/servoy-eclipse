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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.editor.VisualFormEditorPartsLogic;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.Part;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link VisualFormEditorPartsLogic}: the rules of the parts tab of the form editor. The forms and parts are real. Which part types can still be
 * added: all of them for a form without parts, not the ones that exist already unless they can be moved (the subsummaries), none above the last part of
 * a super form, and only the types an NG client has when the solution is NG only. The selection that survives a refresh, the part above and below,
 * the inherited parts that cannot be removed and the group-by data providers.
 */
class VisualFormEditorPartsLogicTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private Solution solution;
	private Form form;

	@BeforeEach
	void setUp() throws Exception
	{
		solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 400));
	}

	private static List<Integer> types(int... partTypes)
	{
		return java.util.Arrays.stream(partTypes).boxed().toList();
	}

	@Test
	@DisplayName("a form without parts can get every part type, in the order of the form; an NG client only solution gets header, body and footer types")
	void availableForEmptyForm()
	{
		List<Integer> all = VisualFormEditorPartsLogic.availablePartTypes(null, List.of(), false);
		List<Integer> ng = VisualFormEditorPartsLogic.availablePartTypes(null, List.of(), true);

		assertAll(
			() -> assertEquals(types(Part.TITLE_HEADER, Part.HEADER, Part.LEADING_GRAND_SUMMARY, Part.LEADING_SUBSUMMARY, Part.BODY, Part.TRAILING_SUBSUMMARY,
				Part.TRAILING_GRAND_SUMMARY, Part.FOOTER, Part.TITLE_FOOTER), all),
			() -> assertEquals(types(Part.TITLE_HEADER, Part.HEADER, Part.BODY, Part.FOOTER), ng));
	}

	@Test
	@DisplayName("a part type that is already on the form is not offered again, except the subsummaries that can be repeated")
	void availableWithParts() throws Exception
	{
		Part body = form.createNewPart(Part.BODY, 200);
		Part sub = form.createNewPart(Part.LEADING_SUBSUMMARY, 100);

		List<Integer> available = VisualFormEditorPartsLogic.availablePartTypes(null, List.of(sub, body), false);

		assertAll(() -> assertFalse(available.contains(Part.BODY)), () -> assertTrue(available.contains(Part.LEADING_SUBSUMMARY)),
			() -> assertTrue(available.contains(Part.HEADER)));
	}

	@Test
	@DisplayName("with a super form only the types below its last part are offered, and its last part type again only when it can be moved")
	void availableWithSuperForm() throws Exception
	{
		Form superForm = solution.createNewForm(VALIDATOR, null, "parentForm", null, false, new Dimension(300, 400));
		Part superBody = superForm.createNewPart(Part.BODY, 200);

		List<Integer> available = VisualFormEditorPartsLogic.availablePartTypes(superBody, List.of(), false);

		assertAll(() -> assertFalse(available.contains(Part.HEADER)), () -> assertFalse(available.contains(Part.BODY)),
			() -> assertTrue(available.contains(Part.TRAILING_SUBSUMMARY)), () -> assertTrue(available.contains(Part.FOOTER)));
	}

	@Test
	@DisplayName("the last part of a super form is its last part by height; none for no super form or one without parts")
	void lastPart() throws Exception
	{
		Form superForm = solution.createNewForm(VALIDATOR, null, "parentForm", null, false, new Dimension(300, 400));
		superForm.createNewPart(Part.HEADER, 50);
		Part body = superForm.createNewPart(Part.BODY, 200);

		assertAll(() -> assertSame(body, VisualFormEditorPartsLogic.lastPart(superForm)), () -> assertNull(VisualFormEditorPartsLogic.lastPart(null)),
			() -> assertNull(VisualFormEditorPartsLogic.lastPart(form)));
	}

	@Test
	@DisplayName("the current parts are the parts of the form")
	void currentParts() throws Exception
	{
		Part header = form.createNewPart(Part.HEADER, 50);
		Part body = form.createNewPart(Part.BODY, 200);

		assertEquals(List.of(header, body), VisualFormEditorPartsLogic.currentParts(form));
	}

	@Test
	@DisplayName("the siblings of a part are the part above and below it; the first has none above and the last none below")
	void siblings() throws Exception
	{
		Part header = form.createNewPart(Part.HEADER, 50);
		Part body = form.createNewPart(Part.BODY, 200);
		Part footer = form.createNewPart(Part.FOOTER, 250);

		assertAll(() -> assertSame(header, VisualFormEditorPartsLogic.getSiblingPart(form, body, true)),
			() -> assertSame(footer, VisualFormEditorPartsLogic.getSiblingPart(form, body, false)),
			() -> assertNull(VisualFormEditorPartsLogic.getSiblingPart(form, header, true)),
			() -> assertNull(VisualFormEditorPartsLogic.getSiblingPart(form, footer, false)));
	}

	@Test
	@DisplayName("a refresh keeps the selected parts: the same part stays, a part that is not there any more is dropped, anything else is ignored")
	void keepSelection() throws Exception
	{
		Part header = form.createNewPart(Part.HEADER, 50);
		Part body = form.createNewPart(Part.BODY, 200);

		List<Object> kept = VisualFormEditorPartsLogic.keepSelection(new Object[] { body, "text" }, List.of(header, body));
		List<Object> dropped = VisualFormEditorPartsLogic.keepSelection(new Object[] { body }, List.of(header));

		assertAll(() -> assertEquals(List.of(body), kept), () -> assertTrue(dropped.isEmpty()));
	}

	@Test
	@DisplayName("parts of the form itself are not inherited; a part of a super form is")
	void inherited() throws Exception
	{
		Part own = form.createNewPart(Part.BODY, 200);
		Form other = solution.createNewForm(VALIDATOR, null, "other", null, false, new Dimension(300, 400));
		Part foreign = other.createNewPart(Part.BODY, 200);

		assertAll(() -> assertFalse(VisualFormEditorPartsLogic.hasInheritedPart(form, List.of(own).iterator())),
			() -> assertTrue(VisualFormEditorPartsLogic.hasInheritedPart(form, List.of(own, foreign).iterator())));
	}

	@Test
	@DisplayName("new group-by data providers go after the selected one, or at the end when nothing is selected")
	void insertGroupBy()
	{
		String[] old = { "a", "b" };

		assertAll(() -> assertArrayEquals(new String[] { "a", "x", "b" }, VisualFormEditorPartsLogic.insertGroupBy(old, new String[] { "x" }, 0)),
			() -> assertArrayEquals(new String[] { "a", "b", "x", "y" }, VisualFormEditorPartsLogic.insertGroupBy(old, new String[] { "x", "y" }, -1)),
			() -> assertArrayEquals(new String[] { "a", "b", "x" }, VisualFormEditorPartsLogic.insertGroupBy(old, new String[] { "x" }, 1)));
	}

	@Test
	@DisplayName("removing group-by data providers drops those at the selected indices only")
	void removeGroupBy()
	{
		String[] ids = { "a", "b", "c", "d" };

		assertAll(() -> assertArrayEquals(new String[] { "a", "c" }, VisualFormEditorPartsLogic.removeGroupBy(ids, new int[] { 1, 3 })),
			() -> assertArrayEquals(ids, VisualFormEditorPartsLogic.removeGroupBy(ids, new int[] { })),
			() -> assertArrayEquals(new String[] { }, VisualFormEditorPartsLogic.removeGroupBy(new String[] { "a" }, new int[] { 0 })));
	}

	@Test
	@DisplayName("a number in a text is read, anything else gives the default")
	void parseInteger()
	{
		assertAll(() -> assertEquals(5, VisualFormEditorPartsLogic.parseInteger("5", 0)), () -> assertEquals(0, VisualFormEditorPartsLogic.parseInteger("x", 0)),
			() -> assertEquals(3, VisualFormEditorPartsLogic.parseInteger("", 3)), () -> assertEquals(7, VisualFormEditorPartsLogic.parseInteger(null, 7)));
	}
}
