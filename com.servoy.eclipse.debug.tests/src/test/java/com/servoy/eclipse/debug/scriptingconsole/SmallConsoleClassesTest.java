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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.ITextViewer;
import org.eclipse.ui.IWorkbenchPartSite;
import org.eclipse.ui.console.IConsole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.servoy.j2db.debug.DebugNGClient;
import com.servoy.j2db.server.shared.IDebugHeadlessClient;

class SmallConsoleClassesTest
{
	@Nested
	class ClientsLabelProviderTest
	{
		@Test
		@DisplayName("headless and NG debug clients are labeled by their kind, other objects have no label")
		void labels()
		{
			ClientsLabelProvider provider = new ClientsLabelProvider();
			assertAll(() -> assertEquals("Headless Client", provider.getText(mock(IDebugHeadlessClient.class))),
				() -> assertEquals("NG Client", provider.getText(mock(DebugNGClient.class))), () -> assertNull(provider.getText("other")),
				() -> assertNull(provider.getImage(mock(DebugNGClient.class))), () -> assertFalse(provider.isLabelProperty("x", "text")));
		}

		@Test
		@DisplayName("the message bundle resolves the label of every client kind")
		void messages()
		{
			// NLS leaves a field null, or sets it to "NLS missing message: <key>", when the properties file lacks the key
			for (String label : new String[] { Messages.ScriptingConsole_activeClients, Messages.ScriptingConsole_testClientsJobName, Messages.ScriptingConsole_webClientName })
			{
				assertFalse(label == null || label.isBlank() || label.startsWith("NLS missing message"), String.valueOf(label));
			}
		}
	}

	@Test
	@DisplayName("the content provider uses the input array itself as the elements")
	void contentProvider()
	{
		Object[] input = { "a", "b" };
		assertSame(input, new ClientsContentProvider().getElements(input));
	}

	@Test
	@DisplayName("the console has no hover")
	void textHover()
	{
		TextHover hover = new TextHover();
		ITextViewer viewer = mock(ITextViewer.class);
		assertAll(() -> assertNull(hover.getHoverRegion(viewer, 3)), () -> assertNull(hover.getHoverInfo(viewer, mock(IRegion.class))));
	}

	@Nested
	class ConsoleWorkbenchPartTest
	{
		@Test
		@DisplayName("parts are equal, and hash, by their console only")
		void equalityByConsole()
		{
			IConsole console = mock(IConsole.class);
			IWorkbenchPartSite site = mock(IWorkbenchPartSite.class);
			ConsoleWorkbenchPart part = new ConsoleWorkbenchPart(console, site);
			ConsoleWorkbenchPart sameConsole = new ConsoleWorkbenchPart(console, mock(IWorkbenchPartSite.class));
			ConsoleWorkbenchPart otherConsole = new ConsoleWorkbenchPart(mock(IConsole.class), site);

			assertAll(() -> assertEquals(part, sameConsole), () -> assertEquals(console.hashCode(), part.hashCode()),
				() -> assertNotEquals(part, otherConsole), () -> assertFalse(part.equals(console)));
		}

		@Test
		@DisplayName("the fake part exposes its console and site and an empty title")
		void accessors()
		{
			IConsole console = mock(IConsole.class);
			IWorkbenchPartSite site = mock(IWorkbenchPartSite.class);
			ConsoleWorkbenchPart part = new ConsoleWorkbenchPart(console, site);
			assertAll(() -> assertSame(console, part.getConsole()), () -> assertSame(site, part.getSite()), () -> assertEquals("", part.getTitle()),
				() -> assertEquals("", part.getTitleToolTip()), () -> assertNull(part.getTitleImage()), () -> assertNull(part.getAdapter(Object.class)));
		}
	}

	@Nested
	class ScriptResultTest
	{
		@Test
		@DisplayName("an exception is an error result, its text is the output")
		void exception()
		{
			IllegalStateException failure = new IllegalStateException("boom");
			ScriptResult result = new ScriptResult(failure);
			assertAll(() -> assertTrue(result.isError()), () -> assertEquals(failure.toString(), result.getOutput()));
		}

		@Test
		@DisplayName("a plain value is printed with toString and no value has no output")
		void values()
		{
			assertAll(() -> assertFalse(new ScriptResult("x").isError()), () -> assertEquals("42", new ScriptResult(Integer.valueOf(42)).getOutput()),
				() -> assertNull(new ScriptResult(null).getOutput()));
		}

		@Test
		@DisplayName("an array is printed as a scriptable array")
		void array()
		{
			assertEquals("[1, two]", new ScriptResult(new Object[] { Integer.valueOf(1), "two" }).getOutput());
		}

		@Test
		@DisplayName("a scriptable is printed with its properties")
		void scriptable()
		{
			org.mozilla.javascript.NativeObject object = new org.mozilla.javascript.NativeObject();
			object.put("a", object, Integer.valueOf(1));
			assertEquals("{a:1}", new ScriptResult(object).getOutput());
		}
	}

	@Test
	@DisplayName("the content assist activates on a dot and has no context information")
	void contentAssistBasics()
	{
		ContentAssistProcessor processor = new ContentAssistProcessor(mock(IActiveClientProvider.class));
		assertAll(() -> assertArrayEquals(new char[] { '.' }, processor.getCompletionProposalAutoActivationCharacters()),
			() -> assertNull(processor.getContextInformationAutoActivationCharacters()), () -> assertNull(processor.getErrorMessage()),
			() -> assertNull(processor.getContextInformationValidator()), () -> assertNull(processor.computeContextInformation(null, 0)),
			() -> assertEquals(0, processor.computeCompletionProposals(mock(ITextViewer.class), 0).length, "no selected client, no proposals"));
	}
}
