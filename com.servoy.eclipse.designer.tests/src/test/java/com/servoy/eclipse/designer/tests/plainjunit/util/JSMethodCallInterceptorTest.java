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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.designer.util.JSMethodCallInterceptor;
import com.servoy.eclipse.developersolution.DeveloperNGClient;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.RectShape;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.scripting.solutionmodel.JSComponent;
import com.servoy.j2db.scripting.solutionmodel.JSForm;

/**
 * {@link JSMethodCallInterceptor}: the solution model objects a developer menu callback gets (a JSForm and its components) are proxies that tell
 * the listener which of them are about to be changed (a set, put, new or remove call), so the designer can save their state for undo. A read
 * does not notify. The forms and components are real persists; the developer client is a mock.
 */
class JSMethodCallInterceptorTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private final List<Object> changed = new ArrayList<>();
	private DeveloperNGClient previousClient;
	private FlattenedSolution flattened;
	private Form form;
	private GraphicalComponent label;

	@BeforeEach
	void setUp() throws Exception
	{
		Solution solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		label = form.createNewGraphicalComponent(new Point(10, 10));
		label.setName("label1");
		label.setText("Hello");
		JSMethodCallInterceptor.getInstance().setJSFormMethodCallListener(changed::add);
		JSMethodCallInterceptor.getInstance().setJSComponentMethodCallListener(changed::add);
		// the developer client the proxies are made for; a change only tells its flattened solution which form changed
		flattened = mock(FlattenedSolution.class);
		DeveloperNGClient client = mock(DeveloperNGClient.class);
		when(client.getFlattenedSolution()).thenReturn(flattened);
		previousClient = DeveloperNGClient.INSTANCE;
		DeveloperNGClient.INSTANCE = client;
	}

	@AfterEach
	void tearDown()
	{
		JSMethodCallInterceptor.getInstance().setJSFormMethodCallListener(null);
		JSMethodCallInterceptor.getInstance().setJSComponentMethodCallListener(null);
		DeveloperNGClient.INSTANCE = previousClient;
	}

	@Test
	@DisplayName("a setter on the form proxy notifies the form listener and changes the form; a getter does not notify")
	void formSetter() throws Exception
	{
		JSForm jsForm = JSMethodCallInterceptor.getInstance().createForm(form);

		String title = jsForm.getTitleText();
		int beforeSet = changed.size();
		jsForm.setTitleText("New title");

		assertAll(() -> assertNull(title), () -> assertEquals(0, beforeSet), () -> assertEquals(1, changed.size()),
			() -> assertSame(jsForm, changed.get(0)), () -> assertEquals("New title", form.getTitleText()),
			() -> assertTrue(jsForm.getClass() != JSForm.class && JSForm.class.isInstance(jsForm)), () -> verify(flattened).registerChangedForm(form));
	}

	@Test
	@DisplayName("a setter on a component proxy notifies the component listener, a getter does not; the proxy class is made once per type")
	void componentSetter() throws Exception
	{
		JSForm jsForm = JSMethodCallInterceptor.getInstance().createForm(form);
		JSComponent< ? > jsLabel = JSMethodCallInterceptor.getInstance().createComponent(jsForm, label);
		GraphicalComponent other = form.createNewGraphicalComponent(new Point(50, 50));
		JSComponent< ? > jsOther = JSMethodCallInterceptor.getInstance().createComponent(jsForm, other);

		String name = jsLabel.getName();
		jsLabel.setName("renamed");

		assertAll(() -> assertEquals("label1", name), () -> assertTrue(changed.contains(jsLabel), changed.toString()),
			() -> assertEquals("renamed", label.getName()), () -> assertSame(jsLabel.getClass(), jsOther.getClass()));
	}

	@Test
	@DisplayName("a component type without a solution model class gets no proxy, and without listeners a setter only changes the persist")
	@SuppressWarnings("deprecation") // a rectangle is a component type that has no solution model class here
	void unsupportedAndNoListener() throws Exception
	{
		RectShape shape = form.createNewRectangle(new Point(0, 0));
		JSForm jsForm = JSMethodCallInterceptor.getInstance().createForm(form);
		JSMethodCallInterceptor.getInstance().setJSFormMethodCallListener(null);

		jsForm.setTitleText("Quiet");

		assertAll(() -> assertNull(JSMethodCallInterceptor.getInstance().createComponent(jsForm, shape)), () -> assertEquals(0, changed.size()),
			() -> assertEquals("Quiet", form.getTitleText()));
	}
}
