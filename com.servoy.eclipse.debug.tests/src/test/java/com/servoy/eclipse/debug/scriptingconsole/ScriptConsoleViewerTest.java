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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.eclipse.dltk.console.ui.AnsiColorHelper;
import org.eclipse.dltk.console.ui.ScriptConsolePartitioner;
import org.eclipse.jface.text.ITextOperationTarget;
import org.eclipse.jface.text.TextUtilities;
import org.eclipse.jface.text.source.SourceViewerConfiguration;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.custom.VerifyKeyListener;
import org.eclipse.swt.events.FocusEvent;
import org.eclipse.swt.events.FocusListener;
import org.eclipse.swt.events.VerifyEvent;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Event;
import org.eclipse.ui.IMemento;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;

import com.servoy.eclipse.core.util.UIUtils;

@Timeout(30)
class ScriptConsoleViewerTest
{
	private ConsoleViewerFixture fx;
	private final List<String> commands = new ArrayList<>();
	private IScriptExecResult nextResult;

	@BeforeEach
	void setUp()
	{
		fx = new ConsoleViewerFixture();
	}

	@AfterEach
	void tearDown()
	{
		fx.close();
	}

	private static IScriptExecResult result(String output, boolean error)
	{
		IScriptExecResult result = mock(IScriptExecResult.class);
		doReturn(output).when(result).getOutput();
		doReturn(Boolean.valueOf(error)).when(result).isError();
		return result;
	}

	private ScriptConsoleViewer viewer()
	{
		return fx.viewer(command -> {
			commands.add(command);
			return nextResult;
		});
	}

	/** Types the text at the end of the document, as the user does, and runs the result of a handled command line. */
	private void type(String text) throws Exception
	{
		fx.runAsync();
		fx.document.replace(fx.document.getLength(), 0, text);
		if (text.contains("\n"))
		{
			Runnable processResult = fx.async.poll(10, TimeUnit.SECONDS);
			assertNotNull(processResult, "the command handler thread hands the result to the display");
			processResult.run();
		}
		fx.runAsync();
	}

	@Test
	@DisplayName("a new viewer clears the console, shows the prompt and puts the caret after it")
	void prompt()
	{
		ScriptConsoleViewer viewer = viewer();
		fx.runAsync();
		assertAll(() -> assertEquals("=>", fx.document.get()), () -> assertEquals(2, viewer.getCommandLineOffset()),
			() -> assertEquals("", viewer.getCommandLine()), () -> assertEquals(List.of(fx.parent, Integer.valueOf(SWT.V_SCROLL | SWT.H_SCROLL | SWT.BORDER)),
				fx.widgetArguments.get(0).subList(1, 3), "a bordered styled text in the parent"));
		verify(fx.widget(), atLeastOnce()).setCaretOffset(2);
		verify(fx.widget()).setKeyBinding('X' | SWT.MOD1, org.eclipse.swt.custom.ST.COPY);
	}

	@Nested
	class Commands
	{
		@Test
		@DisplayName("a typed line is handled as a command; its output, a new line and a new prompt follow it")
		void command() throws Exception
		{
			ScriptConsoleViewer viewer = viewer();
			nextResult = result("2", false);
			type("1+1\n");
			String nl = TextUtilities.getDefaultLineDelimiter(fx.document);
			assertAll(() -> assertEquals(List.of("1+1"), commands), () -> assertEquals("=>1+1" + nl + "2" + nl + "=>", fx.document.get()),
				() -> assertEquals(fx.document.getLength(), viewer.getCommandLineOffset()), () -> assertEquals("", viewer.getCommandLine()));
		}

		@Test
		@DisplayName("text after the handled line stays on the new command line; a command without output only gets a new prompt")
		void leftOver() throws Exception
		{
			ScriptConsoleViewer viewer = viewer();
			nextResult = result("", false);
			type("a\nb");
			String nl = TextUtilities.getDefaultLineDelimiter(fx.document);
			assertAll(() -> assertEquals(List.of("a"), commands), () -> assertEquals("=>a" + nl + "=>b", fx.document.get()),
				() -> assertEquals("b", viewer.getCommandLine()));
		}

		@Test
		@DisplayName("a null result only gives a new prompt")
		void nullResult() throws Exception
		{
			viewer();
			nextResult = null;
			type("x\n");
			assertEquals("=>x" + TextUtilities.getDefaultLineDelimiter(fx.document) + "=>", fx.document.get());
		}

		@Test
		@DisplayName("typed text without a line end stays on the command line")
		void partial() throws Exception
		{
			ScriptConsoleViewer viewer = viewer();
			type("app");
			type("lication");
			assertAll(() -> assertEquals("application", viewer.getCommandLine()), () -> assertEquals(List.of(), commands));
		}

		@Test
		@DisplayName("with processing disabled a typed line is not handled and stays as typed")
		void disabled() throws Exception
		{
			ScriptConsoleViewer viewer = viewer();
			fx.runAsync();
			viewer.disableProcessing();
			fx.document.replace(fx.document.getLength(), 0, "1\r");
			assertAll(() -> assertEquals(List.of(), commands), () -> assertEquals("=>1\r", fx.document.get()), () -> assertTrue(fx.async.isEmpty()));
		}

		@Test
		@DisplayName("a failing command handler hands nothing to the display, so the console gets no output and no new prompt")
		void failingHandler() throws Exception
		{
			java.util.concurrent.BlockingQueue<Thread> handlerThreads = new java.util.concurrent.LinkedBlockingQueue<>();
			ScriptConsoleViewer viewer = fx.viewer(command -> {
				handlerThreads.add(Thread.currentThread());
				throw new IOException("down");
			});
			fx.runAsync();
			fx.document.replace(fx.document.getLength(), 0, "x\n");
			Thread handlerThread = handlerThreads.poll(10, TimeUnit.SECONDS);
			assertNotNull(handlerThread, "the command line is handled on a handler thread");
			handlerThread.join(10_000);
			String nl = TextUtilities.getDefaultLineDelimiter(fx.document);
			assertAll(() -> assertFalse(handlerThread.isAlive(), "the handler thread ended"),
				() -> assertTrue(fx.async.isEmpty(), "a successful command would queue its result for the display"),
				() -> assertEquals("=>x" + nl, fx.document.get()), () -> assertEquals(fx.document.getLength(), viewer.getCommandLineOffset()));
		}

		@Test
		@DisplayName("clear empties the console and shows the prompt again")
		void clear() throws Exception
		{
			ScriptConsoleViewer viewer = viewer();
			type("abc");
			viewer.clear();
			assertAll(() -> assertEquals("=>", fx.document.get()), () -> assertEquals("", viewer.getCommandLine()));
		}
	}

	@Nested
	class Styles
	{
		private ScriptConsolePartitioner partitioner;

		@BeforeEach
		void partitioner()
		{
			partitioner = new ScriptConsolePartitioner();
			fx.document.setDocumentPartitioner(partitioner);
			partitioner.connect(fx.document);
		}

		/** The style of the token at this offset and length; a range without foreground when no token has those bounds. */
		private StyleRange styleAt(int offset, int length)
		{
			return partitioner.getStyleRanges(offset, length)[0];
		}

		@Test
		@DisplayName("input is bold black, output gets the ansi color helper's output style, an error its error style")
		void light() throws Exception
		{
			viewer();
			nextResult = result("out", false);
			type("in\n");
			int out = fx.document.get().indexOf("out");
			nextResult = result("bad", true);
			type("x\n");
			int bad = fx.document.get().indexOf("bad");
			assertAll(() -> assertEquals(AnsiColorHelper.COLOR_BLACK, styleAt(2, 2).foreground),
				() -> assertEquals(SWT.BOLD, styleAt(2, 2).fontStyle), () -> assertEquals(AnsiColorHelper.COLOR_BLUE, styleAt(out, 3).foreground),
				() -> assertEquals(AnsiColorHelper.COLOR_RED, styleAt(bad, 3).foreground), () -> assertEquals(SWT.BOLD, styleAt(bad, 3).fontStyle));
		}

		@Test
		@DisplayName("in the dark theme input is white, output cyan and errors red")
		void dark() throws Exception
		{
			fx.ui.when(() -> UIUtils.isDarkThemeSelected(false)).thenReturn(Boolean.TRUE);
			viewer();
			nextResult = result("out", false);
			type("in\n");
			int out = fx.document.get().indexOf("out");
			nextResult = result("bad", true);
			type("x\n");
			int bad = fx.document.get().indexOf("bad");
			assertAll(() -> assertEquals(AnsiColorHelper.COLOR_WHITE, styleAt(2, 2).foreground),
				() -> assertEquals(AnsiColorHelper.COLOR_CYAN, styleAt(out, 3).foreground),
				() -> assertEquals(AnsiColorHelper.COLOR_RED, styleAt(bad, 3).foreground));
		}

		@Test
		@DisplayName("clear removes the style ranges of the partitioner")
		void clearRanges() throws Exception
		{
			ScriptConsoleViewer viewer = viewer();
			type("abc");
			StyleRange before = styleAt(2, 3);
			viewer.clear();
			assertAll(() -> assertEquals(AnsiColorHelper.COLOR_BLACK, before.foreground),
				() -> assertNull(styleAt(2, 3).foreground, "the typed text's style is gone"),
				() -> assertEquals(AnsiColorHelper.COLOR_BLACK, styleAt(0, 1).foreground, "the new prompt is styled"));
		}
	}

	@Nested
	class Widget
	{
		@Test
		@DisplayName("the caret position is the widget's caret offset; insertText appends to the widget")
		void caretAndInsert()
		{
			ScriptConsoleViewer viewer = viewer();
			doReturn(Integer.valueOf(7)).when(fx.widget()).getCaretOffset();
			viewer.insertText("hello");
			assertEquals(7, viewer.getCaretPosition());
			verify(fx.widget()).append("hello");
		}

		@Test
		@DisplayName("the first focus moves the caret to the end of the document, once")
		void focus()
		{
			viewer();
			fx.runAsync();
			ArgumentCaptor<FocusListener> listener = ArgumentCaptor.forClass(FocusListener.class);
			verify(fx.widget()).addFocusListener(listener.capture());
			fx.document.set("=>abc");
			listener.getValue().focusGained(mock(FocusEvent.class));
			listener.getValue().focusLost(mock(FocusEvent.class));
			fx.runAsync();
			verify(fx.widget()).setCaretOffset(5);
			verify(fx.widget()).removeFocusListener(listener.getValue());
		}

		@Test
		@DisplayName("cut and delete are only possible with the caret on the last line; select all always")
		void operations() throws Exception
		{
			ScriptConsoleViewer viewer = viewer();
			doReturn(Boolean.TRUE).when(fx.widget()).isTextSelected();
			fx.runAsync();
			boolean onLastLine = viewer.canDoOperation(ITextOperationTarget.DELETE);
			viewer.disableProcessing();
			fx.document.replace(0, 0, "old\n");
			doReturn(Integer.valueOf(0)).when(fx.widget()).getCaretOffset();
			boolean onFirstLine = viewer.canDoOperation(ITextOperationTarget.CUT);
			doReturn(Integer.valueOf(999)).when(fx.widget()).getCaretOffset();
			boolean badCaret = viewer.canDoOperation(ITextOperationTarget.DELETE);
			assertAll(() -> assertTrue(onLastLine), () -> assertFalse(onFirstLine),
				() -> assertFalse(badCaret, "a caret outside the document is not on the last line"),
				() -> assertTrue(viewer.canDoOperation(ITextOperationTarget.SELECT_ALL)));
		}

		@Test
		@DisplayName("the history is saved to and restored from the memento")
		void history() throws Exception
		{
			ScriptConsoleViewer viewer = viewer();
			nextResult = result("", false);
			type("first\n");
			IMemento memento = mock(IMemento.class);
			viewer.saveState(memento);
			ArgumentCaptor<String> saved = ArgumentCaptor.forClass(String.class);
			verify(memento).putString(eq("HISTORY"), saved.capture());

			fx.close();
			fx = new ConsoleViewerFixture();
			ScriptConsoleViewer restored = viewer();
			IMemento source = mock(IMemento.class);
			doReturn("a\nb\n").when(source).getString("HISTORY");
			restored.restoreState(source);
			IMemento target = mock(IMemento.class);
			restored.saveState(target);
			assertAll(() -> assertEquals("first\n\n", saved.getValue()));
			verify(target).putString("HISTORY", "a\nb\n\n");
		}

		@Test
		@DisplayName("after dispose the viewer no longer handles what is typed")
		void dispose() throws Exception
		{
			ScriptConsoleViewer viewer = viewer();
			fx.runAsync();
			viewer.dispose();
			fx.document.replace(fx.document.getLength(), 0, "x\r");
			assertAll(() -> assertEquals("=>x\r", fx.document.get(), "a processing viewer would replace the line end by the default delimiter"),
				() -> assertEquals(2, viewer.getCommandLineOffset(), "a handled line would move the command line to the document end"),
				() -> assertTrue(fx.async.isEmpty()));
		}
	}

	@Nested
	class Keys
	{
		private ScriptConsoleViewer viewer;
		private VerifyKeyListener keys;

		@BeforeEach
		void configure()
		{
			viewer = viewer();
			fx.runAsync();
			doReturn(new Point(0, 0)).when(fx.widget()).getSelectionRange();
			doReturn(new int[] { 2, 0 }).when(fx.widget()).getSelectionRanges();
			doReturn(Integer.valueOf(2)).when(fx.widget()).getCaretOffset();
			viewer.configure(new SourceViewerConfiguration());
			ArgumentCaptor<VerifyKeyListener> listener = ArgumentCaptor.forClass(VerifyKeyListener.class);
			verify(fx.widget()).addVerifyKeyListener(listener.capture());
			keys = listener.getValue();
			clearInvocations(fx.widget());
		}

		private VerifyEvent key(char character, int keyCode, int stateMask)
		{
			Event event = new Event();
			event.widget = fx.widget();
			event.character = character;
			event.keyCode = keyCode;
			event.stateMask = stateMask;
			event.doit = true;
			VerifyEvent verify = new VerifyEvent(event);
			keys.verifyKey(verify);
			return verify;
		}

		@Test
		@DisplayName("a printable key with the selection before the command line moves the selection to the end of the command line")
		void selectionBeforeCommandLine()
		{
			VerifyEvent event = key('a', 'a', 0);
			assertTrue(event.doit);
			verify(fx.widget()).setSelectionRanges(new int[] { 2, 0 });
		}

		@Test
		@DisplayName("a printable key with the caret before the command line is refused")
		void caretBeforeCommandLine()
		{
			doReturn(Integer.valueOf(1)).when(fx.widget()).getCaretOffset();
			assertFalse(key('a', 'a', 0).doit);
		}

		@Test
		@DisplayName("enter moves the caret to the end of the document")
		void enter()
		{
			VerifyEvent event = key(SWT.CR, SWT.CR, 0);
			assertTrue(event.doit);
			verify(fx.widget()).setCaretOffset(2);
		}

		@Test
		@DisplayName("ctrl+space and tab do not insert text; ctrl+other keys and the null character are left alone")
		void completionKeys()
		{
			assertAll(() -> assertFalse(key(' ', 32, SWT.CTRL).doit), () -> assertFalse(key('\t', SWT.TAB, 0).doit),
				() -> assertTrue(key('c', 'c', SWT.MOD1).doit), () -> assertTrue(key('\0', SWT.SHIFT, 0).doit));
		}
	}
}
