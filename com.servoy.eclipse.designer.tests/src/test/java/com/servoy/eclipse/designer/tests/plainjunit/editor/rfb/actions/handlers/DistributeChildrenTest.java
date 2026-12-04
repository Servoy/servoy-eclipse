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

package com.servoy.eclipse.designer.tests.plainjunit.editor.rfb.actions.handlers;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.awt.Dimension;
import java.awt.Point;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.editor.rfb.actions.handlers.DistributeChildren;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.DistributeChildren.Distribution;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.ISupportBounds;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link DistributeChildren}: the moves of horizontal and vertical spacing,
 * centers and pack. Spacing keeps the outer elements and makes the gaps equal,
 * centers puts the centers at equal distances, pack moves the elements against
 * the first one with a gap (the small step of the designer preferences) between
 * them; the moves are in the order of the position of the elements. The
 * elements are real labels.
 */
class DistributeChildrenTest {
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private Form form;

	@BeforeEach
	void setUp() throws Exception {
		Solution solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(600, 400));
	}

	private GraphicalComponent label(int x, int y, int width, int height) throws Exception {
		GraphicalComponent label = form.createNewGraphicalComponent(new Point(x, y));
		label.setSize(new Dimension(width, height));
		return label;
	}

	private static List<Point> deltas(Distribution distribution, ISupportBounds... elements) {
		return DistributeChildren.getDeltas(List.of(elements), distribution, 7);
	}

	@Test
	@DisplayName("horizontal spacing keeps the leftmost and rightmost element and makes the gaps equal, in left to right order")
	void horizontalSpacing() throws Exception {
		// bbox 0..200, widths 20+40+20 = 80, gap (200-80)/2 = 60
		GraphicalComponent right = label(180, 0, 20, 10);
		GraphicalComponent left = label(0, 0, 20, 10);
		GraphicalComponent middle = label(30, 50, 40, 10);

		assertEquals(List.of(new Point(0, 0), new Point(50, 0), new Point(0, 0)),
				deltas(Distribution.HORIZONTAL_SPACING, right, left, middle));
	}

	@Test
	@DisplayName("vertical spacing makes the vertical gaps equal, in top to bottom order")
	void verticalSpacing() throws Exception {
		// bbox 0..100, heights 10+20+10 = 40, gap (100-40)/2 = 30
		GraphicalComponent top = label(0, 0, 10, 10);
		GraphicalComponent middle = label(50, 20, 10, 20);
		GraphicalComponent bottom = label(0, 90, 10, 10);

		assertEquals(List.of(new Point(0, 0), new Point(0, 20), new Point(0, 0)),
				deltas(Distribution.VERTICAL_SPACING, bottom, middle, top));
	}

	@Test
	@DisplayName("horizontal and vertical centers put the centers at equal distances between the outer centers")
	void centers() throws Exception {
		// centers x: 10, 40, 110 -> step (110-10)/2 = 50 -> 10, 60, 110
		GraphicalComponent a = label(0, 0, 20, 20);
		GraphicalComponent b = label(30, 30, 20, 20);
		GraphicalComponent c = label(100, 100, 20, 20);

		assertAll(
				() -> assertEquals(List.of(new Point(0, 0), new Point(20, 0), new Point(0, 0)),
						deltas(Distribution.HORIZONTAL_CENTERS, c, a, b)),
				() -> assertEquals(List.of(new Point(0, 0), new Point(0, 20), new Point(0, 0)),
						deltas(Distribution.VERTICAL_CENTERS, b, c, a)));
	}

	@Test
	@DisplayName("pack moves the elements against the first one with the given gap between them")
	void pack() throws Exception {
		// 10 + 20 + 7 = 37 for the second (at 100), 37 + 30 + 7 = 74 for the third (at
		// 200)
		GraphicalComponent first = label(10, 10, 20, 20);
		GraphicalComponent second = label(100, 100, 30, 30);
		GraphicalComponent third = label(200, 200, 10, 10);

		assertAll(
				() -> assertEquals(List.of(new Point(0, 0), new Point(-63, 0), new Point(-126, 0)),
						deltas(Distribution.HORIZONTAL_PACK, third, first, second)),
				() -> assertEquals(List.of(new Point(0, 0), new Point(0, -63), new Point(0, -126)),
						deltas(Distribution.VERTICAL_PACK, first, second, third)));
	}

	@Test
	@DisplayName("with fewer than three elements nothing is distributed")
	void tooFew() throws Exception {
		assertAll(() -> assertNull(deltas(Distribution.HORIZONTAL_SPACING, label(0, 0, 10, 10), label(50, 0, 10, 10))),
				() -> assertNull(DistributeChildren.getDeltas(null, Distribution.VERTICAL_PACK)), () -> assertNull(
						DistributeChildren.getDeltas(List.of(label(0, 0, 1, 1)), Distribution.VERTICAL_PACK, 7)));
	}

	@Test
	@DisplayName("an element without size does not widen the bounds of the others")
	void emptyElement() throws Exception {
		// the empty element at 500 is not part of the bounds 0..100: gap
		// (100-20-0-20)/2 = 30, so right goes to 50 and the empty one to 100
		GraphicalComponent left = label(0, 0, 20, 10);
		GraphicalComponent empty = label(500, 0, 0, 0);
		GraphicalComponent right = label(80, 0, 20, 10);

		assertEquals(List.of(new Point(0, 0), new Point(-30, 0), new Point(-400, 0)),
				deltas(Distribution.HORIZONTAL_SPACING, left, empty, right));
	}
}
