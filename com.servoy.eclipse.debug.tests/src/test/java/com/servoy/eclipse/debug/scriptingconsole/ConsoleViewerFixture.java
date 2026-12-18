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
package com.servoy.eclipse.debug.scriptingconsole;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import org.eclipse.jface.resource.ColorRegistry;
import org.eclipse.jface.resource.FontRegistry;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.jface.text.Document;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.ScrollBar;
import org.eclipse.ui.console.TextConsole;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.util.UIUtils;

/**
 * Builds a real {@link ScriptConsoleViewer} on SWT mocks: the styled text widget it creates is a mock (its construction is
 * intercepted), {@link Display} and the JFace registries are mocked statics of the test's thread, and the console is a mocked
 * {@link TextConsole} around a real {@link Document}. Runnables given to the display are queued in {@link #async}, so a test
 * runs them on its own thread; a runnable queued by another thread (the viewer's command line handler) can be waited for with
 * {@link BlockingQueue#poll(long, java.util.concurrent.TimeUnit)}. Close it after the test; it closes its static mocks first.
 */
final class ConsoleViewerFixture implements AutoCloseable
{
	final Display display = mock(Display.class);
	final BlockingQueue<Runnable> async = new LinkedBlockingQueue<>();
	final Composite parent = mock(Composite.class);
	final TextConsole console = mock(TextConsole.class);
	final Document document = new Document();
	final MockedStatic<Display> displays;
	final MockedStatic<JFaceResources> jface;
	final MockedStatic<UIUtils> ui;
	final MockedConstruction<ScriptConsoleViewer.ScriptConsoleStyledText> widgets;
	final List<List< ? >> widgetArguments = new ArrayList<>();

	ConsoleViewerFixture()
	{
		List<AutoCloseable> opened = new ArrayList<>();
		try
		{
			displays = mockStatic(Display.class);
			opened.add(displays);
			displays.when(Display::getCurrent).thenReturn(display);
			displays.when(Display::getDefault).thenReturn(display);
			jface = mockStatic(JFaceResources.class);
			opened.add(jface);
			jface.when(JFaceResources::getColorRegistry).thenReturn(mock(ColorRegistry.class));
			jface.when(JFaceResources::getFontRegistry).thenReturn(mock(FontRegistry.class));
			ui = mockStatic(UIUtils.class);
			opened.add(ui);
			widgets = mockConstruction(ScriptConsoleViewer.ScriptConsoleStyledText.class, (widget, context) -> {
				widgetArguments.add(context.arguments());
				doReturn(new Rectangle(0, 0, 0, 0)).when(widget).computeTrim(0, 0, 0, 0);
				doReturn(mock(ScrollBar.class)).when(widget).getVerticalBar();
				doReturn(display).when(widget).getDisplay();
				doReturn(Boolean.TRUE).when(widget).getEditable();
				org.eclipse.swt.widgets.Shell shell = mock(org.eclipse.swt.widgets.Shell.class);
				doReturn(display).when(shell).getDisplay();
				doReturn(shell).when(widget).getShell();
			});
		}
		catch (RuntimeException | Error e)
		{
			closeAll(opened);
			throw e;
		}
		doAnswer(invocation -> async.add(invocation.getArgument(0))).when(display).asyncExec(any());
		doReturn(display).when(parent).getDisplay();
		doReturn(document).when(console).getDocument();
	}

	ScriptConsoleViewer viewer(ICommandHandler handler)
	{
		return new ScriptConsoleViewer(parent, console, handler);
	}

	/** The mocked text widget of the last viewer that was built. */
	StyledText widget()
	{
		return widgets.constructed().get(widgets.constructed().size() - 1);
	}

	/** Runs the queued display runnables on this thread, also those they queue. */
	void runAsync()
	{
		Runnable runnable;
		while ((runnable = async.poll()) != null)
		{
			runnable.run();
		}
	}

	/** Closes these in reverse order; a failing close does not stop the others, its failure is thrown after all were tried. */
	private static void closeAll(List< ? extends AutoCloseable> opened)
	{
		RuntimeException failure = null;
		for (int i = opened.size() - 1; i >= 0; i--)
		{
			try
			{
				opened.get(i).close();
			}
			catch (Exception e)
			{
				if (failure == null) failure = new IllegalStateException(e);
				else failure.addSuppressed(e);
			}
		}
		if (failure != null) throw failure;
	}

	@Override
	public void close()
	{
		closeAll(List.of(displays, jface, ui, widgets));
	}
}
