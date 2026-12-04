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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.rfb.actions.handlers.ZOrderCalculator;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.ZOrderCalculator.OrderableElement;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.ISupportFormElement;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link ZOrderCalculator}: the new form indexes when the selection is brought
 * to the front or sent to the back, completely or one step. Only the selected
 * elements and the elements that overlap them get a new index, counted from 0
 * within that group. The form and labels are real; the model lookup of the
 * editing solution is a mock.
 */
class ZOrderCalculatorTest {
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private Form form;
	private GraphicalComponent a, b, c, apart;

	@BeforeEach
	void setUp() throws Exception {
		Solution solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(600, 400));
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		// a, b and c overlap each other, apart overlaps nothing
		a = label("a", 0, 0, 0);
		b = label("b", 10, 10, 1);
		c = label("c", 20, 20, 2);
		apart = label("apart", 400, 300, 3);
	}

	@AfterEach
	void tearDown() {
		finderStatic.close();
	}

	private GraphicalComponent label(String name, int x, int y, int formIndex) throws Exception {
		GraphicalComponent label = form.createNewGraphicalComponent(new Point(x, y));
		label.setName(name);
		label.setSize(new Dimension(50, 50));
		label.setFormIndex(formIndex);
		return label;
	}

	/** the new form index of each element that gets one, by name */
	private static Map<String, Integer> indexes(List<OrderableElement> elements) {
		Map<String, Integer> indexes = new LinkedHashMap<>();
		for (OrderableElement element : elements) {
			indexes.put(((ISupportFormElement) element.getFormElement()).getName(), Integer.valueOf(element.zIndex));
		}
		return indexes;
	}

	private Map<String, Integer> order(String zOrderId, Object... selection) {
		return indexes(ZOrderCalculator.calculateNewZOrder(form, List.of(selection), zOrderId));
	}

	@Test
	@DisplayName("bring to front puts the selected element above all elements it overlaps")
	void bringToFront() {
		assertEquals(Map.of("b", 0, "c", 1, "a", 2), order(ZOrderCalculator.ID_Z_ORDER_BRING_TO_FRONT, a));
	}

	@Test
	@DisplayName("send to back puts the selected element below the elements it overlaps")
	void sendToBack() {
		assertEquals(Map.of("c", 0, "a", 1, "b", 2), order(ZOrderCalculator.ID_Z_ORDER_SEND_TO_BACK, c));
	}

	@Test
	@DisplayName("one step forward swaps the selected element with the overlapping one just above it, one step back with the one just below")
	void oneStep() {
		assertAll(
				() -> assertEquals(Map.of("b", 0, "a", 1, "c", 2),
						order(ZOrderCalculator.ID_Z_ORDER_BRING_TO_FRONT_ONE_STEP, a)),
				() -> assertEquals(Map.of("a", 0, "c", 1, "b", 2),
						order(ZOrderCalculator.ID_Z_ORDER_SEND_TO_BACK_ONE_STEP, c)));
	}

	@Test
	@DisplayName("an element that overlaps nothing is ordered on its own and gets index 0; what is not a form element is ignored")
	void nothingToOrder() {
		assertAll(() -> assertEquals(Map.of("apart", 0), order(ZOrderCalculator.ID_Z_ORDER_BRING_TO_FRONT, apart)),
				() -> assertTrue(order(ZOrderCalculator.ID_Z_ORDER_BRING_TO_FRONT, "not a form element").isEmpty()));
	}
}
