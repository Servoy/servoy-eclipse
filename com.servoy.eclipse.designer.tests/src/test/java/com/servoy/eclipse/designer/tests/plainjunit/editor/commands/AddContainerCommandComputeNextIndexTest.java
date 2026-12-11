/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2024 Servoy BV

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
package com.servoy.eclipse.designer.tests.plainjunit.editor.commands;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;
import java.awt.Point;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.editor.commands.AddContainerCommand;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.j2db.persistence.AbstractContainer;
import com.servoy.j2db.persistence.CSSPositionLayoutContainer;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * SVY-21386: verifies the ordering-counter helper
 * {@link AddContainerCommand#computeNextLayoutContainerIndex(com.servoy.j2db.FlattenedSolution, Form, com.servoy.j2db.persistence.IPersist)}
 * that both the Outline-add path and the palette bottom-drop path now share.
 *
 * The palette bottom-drop fix routes a no-right-sibling responsive drop through
 * this exact helper, so a new container receives
 * {@code new Point(index, index)} with {@code index == max(sibling x,y) + 1}
 * instead of a raw pixel coordinate. These tests pin that computation
 * (including the CSS-position-ancestor child-count branch) against the repro
 * coordinates.
 *
 * SVY-21854: the counter is computed over the flattened parent, so children
 * inherited from a super form count too.
 *
 * @author test-gen
 */
class AddContainerCommandComputeNextIndexTest {
	/** a layout container added to the given parent, at the given location */
	private static LayoutContainer newLayoutContainer(AbstractContainer parent, Point location) throws Exception {
		LayoutContainer lc = parent.createNewLayoutContainer();
		lc.setLocation(location);
		return lc;
	}

	private static CSSPositionLayoutContainer newCSSPositionLayoutContainer(Form form) throws Exception {
		return form.createNewCSSPositionLayoutContainer();
	}

	private static Form newForm(Solution solution, String name) throws Exception {
		return solution.createNewForm(new ScriptNameValidator(), null, name, null, false, new Dimension(300, 200));
	}

	/** the flattened solution is created here, after the persists are set up */
	private static int next(Solution solution, Form form, IPersist parent) throws Exception {
		return AddContainerCommand.computeNextLayoutContainerIndex(DesignerTestSolution.flattened(solution), form,
				parent);
	}

	@Nested
	class MaxPlusOneBranch {
		/**
		 * AC1/AC2/AC6: for the repro parent holding three rows with counters (400,364),
		 * (384,248), (392,98) the helper returns 401 = max(all x and y) + 1, and
		 * (index, index) is strictly greater than every sibling's x AND y so the new
		 * row sorts last under either X-first or Y-first ordering.
		 */
		@Test
		@DisplayName("returns max(sibling x,y)+1 for the repro rows and produces a counter above every sibling")
		void returnsMaxPlusOneOverReproRows() throws Exception {
			Solution solution = DesignerTestSolution.newSolution("s");
			Form form = newForm(solution, "f1");
			LayoutContainer[] rows = { newLayoutContainer(form, new Point(400, 364)),
					newLayoutContainer(form, new Point(384, 248)), newLayoutContainer(form, new Point(392, 98)) };

			int index = next(solution, form, form);

			assertEquals(401, index, "index must be max(400,364,384,248,392,98)+1 = 401");
			for (LayoutContainer row : rows) {
				Point loc = row.getLocation();
				assertAll("new counter (" + index + ") strictly above sibling " + loc,
						() -> assertTrue(index > loc.x, "index must exceed sibling x " + loc.x),
						() -> assertTrue(index > loc.y, "index must exceed sibling y " + loc.y));
			}
		}

		/**
		 * A single sibling at (10, 10) yields 11; proves the +1 and the max over both
		 * axes with one child.
		 */
		@Test
		@DisplayName("single sibling yields its max axis + 1")
		void singleSiblingYieldsMaxPlusOne() throws Exception {
			Solution solution = DesignerTestSolution.newSolution("s");
			Form form = newForm(solution, "f1");
			newLayoutContainer(form, new Point(7, 10));

			assertEquals(11, next(solution, form, form), "index must be max(7,10)+1 = 11");
		}

		/**
		 * An empty parent yields 1 (maxLocation stays 0, +1).
		 */
		@Test
		@DisplayName("empty parent yields 1")
		void emptyParentYieldsOne() throws Exception {
			Solution solution = DesignerTestSolution.newSolution("s");
			Form form = newForm(solution, "f1");
			assertEquals(1, next(solution, form, form), "an empty parent must yield 1");
		}
	}

	@Nested
	class CssPositionAncestorBranch {
		/**
		 * AC5: when the parent has a CSS-position-layout-container ancestor (here the
		 * parent itself is one) the helper returns the child count instead of max+1,
		 * matching the Outline path's CSS-position special case. The children carry
		 * deliberately large/small counters to prove the max+1 loop is NOT used here.
		 */
		@Test
		@DisplayName("CSS-position container parent returns child count, not max+1")
		void cssPositionParentReturnsChildCount() throws Exception {
			Solution solution = DesignerTestSolution.newSolution("s");
			Form form = newForm(solution, "f1");
			CSSPositionLayoutContainer parent = newCSSPositionLayoutContainer(form);
			newLayoutContainer(parent, new Point(900, 900));
			newLayoutContainer(parent, new Point(5, 5));

			int index = next(solution, form, parent);

			assertEquals(2, index, "CSS-position ancestor branch must return the child count (2), not max+1 (901)");
		}

		/**
		 * An empty CSS-position container returns 0 children (the first dropped child
		 * gets counter 0).
		 */
		@Test
		@DisplayName("empty CSS-position container returns 0")
		void emptyCssPositionParentReturnsZero() throws Exception {
			Solution solution = DesignerTestSolution.newSolution("s");
			Form form = newForm(solution, "f1");
			assertEquals(0, next(solution, form, newCSSPositionLayoutContainer(form)),
					"an empty CSS-position container must return a child count of 0");
		}
	}

	/**
	 * SVY-21854: children inherited from a super form count when the child form is
	 * edited
	 */
	@Nested
	class InheritedChildren {
		private Solution solution;
		private Form base;
		private Form sub;

		@BeforeEach
		void setUp() throws Exception {
			solution = DesignerTestSolution.newSolution("s");
			base = newForm(solution, "base");
			sub = newForm(solution, "sub");
			sub.setExtendsID(base.getUUID().toString());
			// the flattened solution of a real model sets this; the in-memory one does not
			sub.setExtendsForm(base);
		}

		@Test
		@DisplayName("child form without own children continues after the inherited rows (3 and 4 -> 5)")
		void childFormWithoutOwnChildren() throws Exception {
			newLayoutContainer(base, new Point(3, 3));
			newLayoutContainer(base, new Point(4, 4));

			assertEquals(5, next(solution, sub, sub), "inherited rows 3 and 4 must give 5, not 1");
		}

		@Test
		@DisplayName("own child below the inherited rows: max over inherited and own")
		void ownChildBelowInherited() throws Exception {
			newLayoutContainer(base, new Point(3, 3));
			newLayoutContainer(base, new Point(4, 4));
			newLayoutContainer(sub, new Point(2, 2));

			assertEquals(5, next(solution, sub, sub), "max(2, 3, 4) + 1");
		}

		@Test
		@DisplayName("own child above the inherited rows: its counter wins")
		void ownChildAboveInherited() throws Exception {
			newLayoutContainer(base, new Point(3, 3));
			newLayoutContainer(sub, new Point(9, 9));

			assertEquals(10, next(solution, sub, sub), "max(9, 3) + 1");
		}

		@Test
		@DisplayName("inherited container overridden on the child form: counts the inherited rows")
		void overriddenInheritedContainer() throws Exception {
			LayoutContainer container1 = base.createNewLayoutContainer();
			newLayoutContainer(container1, new Point(3, 3));
			newLayoutContainer(container1, new Point(4, 4));
			LayoutContainer override = sub.createNewLayoutContainer();
			override.setExtendsID(container1.getUUID().toString());

			assertEquals(5, next(solution, sub, override), "override has no own rows, inherited 3 and 4 give 5, not 1");
		}

		@Test
		@DisplayName("CSS-position container overridden on the child form: inherited plus own children are counted")
		void cssPositionOverrideCountsInheritedChildren() throws Exception {
			CSSPositionLayoutContainer inherited = newCSSPositionLayoutContainer(base);
			newLayoutContainer(inherited, new Point(900, 900));
			newLayoutContainer(inherited, new Point(5, 5));
			CSSPositionLayoutContainer override = newCSSPositionLayoutContainer(sub);
			override.setExtendsID(inherited.getUUID().toString());
			newLayoutContainer(override, new Point(1, 1));

			assertEquals(3, next(solution, sub, override), "2 inherited + 1 own child");
		}

		@Test
		@DisplayName("no flattened solution: falls back to the own children of the parent")
		void nullFlattenedSolutionFallsBackToOwnChildren() throws Exception {
			newLayoutContainer(base, new Point(3, 3));
			newLayoutContainer(sub, new Point(2, 2));

			assertEquals(3, AddContainerCommand.computeNextLayoutContainerIndex(null, sub, sub),
					"own child 2 only, +1");
		}

		@Test
		@DisplayName("no flattened solution: CSS-position parent counts its own children")
		void nullFlattenedSolutionCssPosition() throws Exception {
			CSSPositionLayoutContainer parent = newCSSPositionLayoutContainer(sub);
			newLayoutContainer(parent, new Point(1, 1));

			assertEquals(1, AddContainerCommand.computeNextLayoutContainerIndex(null, sub, parent));
		}
	}
}
