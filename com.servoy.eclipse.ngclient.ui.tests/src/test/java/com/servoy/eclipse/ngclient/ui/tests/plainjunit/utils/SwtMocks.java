package com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;

import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;

/**
 * Replaces the construction of the SWT widgets used by the dialogs with mocks,
 * so that they can be driven without a native Display. The constructed mocks
 * are available per type, in construction order.
 */
public class SwtMocks implements AutoCloseable {
	public final MockedConstruction<Label> labels = mockConstruction(Label.class);
	public final MockedConstruction<Button> buttons = mockConstruction(Button.class);
	public final MockedConstruction<Composite> composites = mockConstruction(Composite.class);
	public final MockedConstruction<org.eclipse.swt.widgets.List> lists = mockConstruction(
			org.eclipse.swt.widgets.List.class);

	/**
	 * @return the SWT.Selection listener that was added to the given (mock) button
	 */
	public static Listener selectionListener(Button button) {
		ArgumentCaptor<Listener> captor = ArgumentCaptor.forClass(Listener.class);
		verify(button).addListener(eq(SWT.Selection), captor.capture());
		return captor.getValue();
	}

	@Override
	public void close() {
		lists.close();
		composites.close();
		buttons.close();
		labels.close();
	}
}
