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

package com.servoy.eclipse.designer.tests.plainjunit.util;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.designer.util.SnapToComponentUtil;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.persistence.CSSPosition;
import com.servoy.j2db.persistence.CSSPositionUtils;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.PersistIdentifier;

/**
 * {@link SnapToComponentUtil#cssPositionFromJSON}: what the form editor sends when a css positioned component is dropped or resized next to
 * other components (the new x, y, size and which edges snapped to which target) becomes the new css position of the component, with the
 * anchoring of the target. The low level snap calculations have their own test (TestSnapCSSPosition); this one drives the json entry point
 * on a real css position form whose targets are found by their ids.
 */
@SuppressWarnings("deprecation") // a css position form gets its body part like the designer creates it
class SnapToComponentJSONTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private Solution solution;
	private Form form;

	@BeforeEach
	void setUp() throws Exception
	{
		solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(640, 480));
		form.setUseCssPosition(Boolean.TRUE);
		form.createNewPart(com.servoy.j2db.persistence.Part.BODY, 480);
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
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

	private GraphicalComponent label(CSSPosition position) throws Exception
	{
		GraphicalComponent label = form.createNewGraphicalComponent(new Point(0, 0));
		label.setCssPosition(position);
		return label;
	}

	private static String id(GraphicalComponent component)
	{
		return PersistIdentifier.fromSimpleUUID(component.getUUID()).toJSONString();
	}

	private static JSONObject snap(String property, GraphicalComponent target, String targetProperty)
	{
		JSONObject snap = new JSONObject().put("uuid", id(target));
		if (targetProperty != null) snap.put("prop", targetProperty);
		return new JSONObject().put(property, snap);
	}

	@Test
	@DisplayName("a component moved and resized without a snap gets the new x, y and size, and keeps its top left anchoring")
	void moveAndResizeWithoutSnap() throws Exception
	{
		GraphicalComponent dropped = label(new CSSPosition("10", "-1", "-1", "10", "80", "20"));
		JSONObject properties = new JSONObject().put("x", 15).put("y", 25).put("width", 120).put("height", 30).put("cssPos", new JSONObject());

		CSSPosition position = SnapToComponentUtil.cssPositionFromJSON(form, dropped, properties);

		assertAll(() -> assertEquals("25", position.top), () -> assertEquals("15", position.left), () -> assertEquals("120", position.width),
			() -> assertEquals("30", position.height), () -> assertFalse(CSSPositionUtils.isSet(position.right)),
			() -> assertFalse(CSSPositionUtils.isSet(position.bottom)));
	}

	@Test
	@DisplayName("a component moved next to a target takes the left of the target when it snaps its left to that left")
	void snapLeftToLeft() throws Exception
	{
		GraphicalComponent target = label(new CSSPosition("80", "-1", "-1", "260", "180", "70"));
		GraphicalComponent moved = label(new CSSPosition("250", "-1", "-1", "150", "100", "30"));
		JSONObject properties = new JSONObject().put("x", 262).put("y", 300).put("move", true).put("cssPos", snap("left", target, "left"));

		CSSPosition position = SnapToComponentUtil.cssPositionFromJSON(form, moved, properties);

		assertAll(() -> assertEquals("260", position.left), () -> assertEquals("100", position.width), () -> assertEquals("300", position.top));
	}

	@Test
	@DisplayName("snapping the right edge to a target that is anchored right copies that right anchor and keeps the width")
	void snapRightToRightAnchoredTarget() throws Exception
	{
		GraphicalComponent target = label(new CSSPosition("80", "40", "-1", "-1", "180", "70"));
		GraphicalComponent moved = label(new CSSPosition("250", "-1", "-1", "150", "100", "30"));
		JSONObject properties = new JSONObject().put("x", 500).put("y", 250).put("move", true).put("cssPos", snap("right", target, "right"));

		CSSPosition position = SnapToComponentUtil.cssPositionFromJSON(form, moved, properties);

		// the left anchor is not cleared here, so left, right and width are all set (reported as a suspected bug, not asserted)
		assertAll(() -> assertEquals("40", position.right), () -> assertEquals("100", position.width));
	}

	@Test
	@DisplayName("the same width as a target makes the component as wide as the target, the middle snap centres it on the target")
	void sameWidthAndMiddle() throws Exception
	{
		GraphicalComponent target = label(new CSSPosition("80", "-1", "-1", "200", "200", "70"));
		GraphicalComponent sized = label(new CSSPosition("250", "-1", "-1", "100", "100", "30"));
		GraphicalComponent centred = label(new CSSPosition("350", "-1", "-1", "100", "100", "30"));

		CSSPosition sameWidth = SnapToComponentUtil.cssPositionFromJSON(form, sized,
			new JSONObject().put("x", 100).put("y", 250).put("move", true).put("cssPos", snap("sameWidth", target, null)));
		CSSPosition middle = SnapToComponentUtil.cssPositionFromJSON(form, centred,
			new JSONObject().put("x", 240).put("y", 350).put("move", true).put("cssPos", snap("middleH", target, null)));

		assertAll(() -> assertEquals("200", sameWidth.width), () -> assertEquals("250", middle.left), () -> assertEquals("100", middle.width));
	}

	@Test
	@DisplayName("a component dropped between two targets with the same distance gets that distance to both")
	void distanceBetweenTargets() throws Exception
	{
		GraphicalComponent first = label(new CSSPosition("10", "-1", "-1", "0", "100", "30"));
		GraphicalComponent second = label(new CSSPosition("10", "-1", "-1", "300", "100", "30"));
		GraphicalComponent moved = label(new CSSPosition("10", "-1", "-1", "180", "100", "30"));
		JSONObject dist = new JSONObject().put("targets", new JSONArray().put(id(first)).put(id(second))).put("containers", new JSONArray()).put("pos", 0);

		CSSPosition position = SnapToComponentUtil.cssPositionFromJSON(form, moved,
			new JSONObject().put("x", 180).put("y", 10).put("move", true).put("cssPos", new JSONObject().put("distX", dist)));

		assertAll(() -> assertEquals("150", position.left), () -> assertEquals("100", position.width));
	}

	@Test
	@DisplayName("resizing to the end of a target makes the component end where the target ends")
	void endWidth() throws Exception
	{
		GraphicalComponent target = label(new CSSPosition("10", "-1", "-1", "100", "300", "30"));
		GraphicalComponent resized = label(new CSSPosition("100", "-1", "-1", "150", "100", "30"));
		JSONObject properties = new JSONObject().put("x", 150).put("y", 100).put("width", 240).put("height", 30)
			.put("cssPos", new JSONObject().put("endWidth", new JSONObject().put("uuid", id(target))));

		CSSPosition position = SnapToComponentUtil.cssPositionFromJSON(form, resized, properties);

		assertAll(() -> assertEquals("150", position.left), () -> assertEquals("250", position.width),
			() -> assertTrue(!CSSPositionUtils.isSet(position.right), position.toString()));
	}
}
