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
package com.servoy.eclipse.core.tests.utils;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.jface.resource.FontRegistry;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Layout;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.Widget;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

/**
 * Replaces the SWT widgets that the dialogs of com.servoy.eclipse.core create, so that their dialog areas can be built and driven without a
 * native display (the same approach as the SwtMocks of com.servoy.eclipse.ngclient.ui.tests). A composite keeps the layout that is set on
 * it, as the JFace dialogs read it back; a text answers deep stubs, as an input dialog asks it for its display. The JFace font registry is
 * replaced too (it needs a display), every other JFaceResources method is the real one. The constructed mocks are available per type, in
 * construction order. Close it after each test: the mocks are thread-local.
 */
public class SwtWidgets implements AutoCloseable
{
	public final MockedConstruction<Composite> composites = mockConstruction(Composite.class, (composite, context) -> {
		AtomicReference<Layout> layout = new AtomicReference<>();
		doAnswer(invocation -> {
			layout.set(invocation.getArgument(0));
			return null;
		}).when(composite).setLayout(any());
		when(composite.getLayout()).thenAnswer(invocation -> layout.get());
	});
	public final MockedConstruction<Label> labels = mockConstruction(Label.class);
	public final MockedConstruction<Button> buttons = mockConstruction(Button.class);
	public final MockedConstruction<Combo> combos = mockConstruction(Combo.class);
	public final MockedConstruction<Text> texts = mockConstruction(Text.class, withSettings().defaultAnswer(RETURNS_DEEP_STUBS));
	public final MockedConstruction<Color> colors = mockConstruction(Color.class);
	private final FontRegistry fontRegistry = mock(FontRegistry.class);
	public final MockedStatic<JFaceResources> jfaceResources = mockStatic(JFaceResources.class,
		invocation -> "getFontRegistry".equals(invocation.getMethod().getName()) ? fontRegistry : invocation.callRealMethod());

	/**
	 * @return the selection listener that was added to the given (mock) widget, by addSelectionListener
	 */
	public static SelectionListener selectionListener(Button button)
	{
		ArgumentCaptor<SelectionListener> captor = ArgumentCaptor.forClass(SelectionListener.class);
		verify(button).addSelectionListener(captor.capture());
		return captor.getValue();
	}

	/**
	 * @return the selection listener that was added to the given (mock) combo, by addSelectionListener
	 */
	public static SelectionListener selectionListener(Combo combo)
	{
		ArgumentCaptor<SelectionListener> captor = ArgumentCaptor.forClass(SelectionListener.class);
		verify(combo).addSelectionListener(captor.capture());
		return captor.getValue();
	}

	/**
	 * @return a selection event of the given widget
	 */
	public static SelectionEvent selectionOf(Widget widget)
	{
		Event event = new Event();
		event.widget = widget;
		return new SelectionEvent(event);
	}

	@Override
	public void close()
	{
		jfaceResources.close();
		colors.close();
		texts.close();
		combos.close();
		buttons.close();
		labels.close();
		composites.close();
	}
}
