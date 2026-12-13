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
package com.servoy.eclipse.core.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.dltk.compiler.problem.IProblemReporter;
import org.eclipse.dltk.javascript.parser.JavaScriptParserUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.core.tests.utils.ScriptParserPreferences;

/**
 * The description of a component or service is the first comment of its client side script, when that comment does not belong to the first
 * function or variable.
 */
class DocumentationUtilsTest
{
	private ScriptParserPreferences preferences;

	@BeforeEach
	void preferences()
	{
		preferences = new ScriptParserPreferences();
	}

	@AfterEach
	void close()
	{
		preferences.close();
	}

	private static List<String> description(String source) throws Exception
	{
		List<String> found = new ArrayList<>();
		DocumentationUtils.extractWebObjectLevelDoc(JavaScriptParserUtil.parse(source, mock(IProblemReporter.class)), found::add);
		return found;
	}

	@Test
	void aCommentAtTheStartIsTheDescription() throws Exception
	{
		assertEquals(List.of("/* Shows the orders. */"), description("/* Shows the orders. */\nfunction show() {}\n"));
		assertEquals(List.of("// Shows the orders."), description("// Shows the orders.\nfunction show() {}\n"));
	}

	@Test
	void aDocCommentBeforeTheDocCommentOfTheFirstFunctionIsTheDescription() throws Exception
	{
		assertEquals(List.of("/** Shows the orders. */"), description("/** Shows the orders. */\n\n/** Shows it. */\nfunction show() {}\n"));
	}

	@Test
	void theDocCommentOfTheFirstFunctionOrVariableIsNoDescription() throws Exception
	{
		assertEquals(List.of(), description("/** Shows it. */\nfunction show() {}\n"));
		assertEquals(List.of(), description("/** The count. */\nvar count = 0;\n"));
	}

	@Test
	void aScriptWithOnlyACommentHasThatCommentAsDescription() throws Exception
	{
		// SVY-21451: a doc comment without any statement used to throw a NullPointerException
		assertEquals(List.of("/** Shows the orders. */"), description("/** Shows the orders. */\n"));
		assertEquals(List.of("/* Shows the orders. */"), description("/* Shows the orders. */\n"));
	}

	@Test
	void anEmptyScriptHasNoDescription() throws Exception
	{
		assertEquals(List.of(), description(""));
	}

	@Test
	void aScriptWithoutACommentAtTheStartHasNoDescription() throws Exception
	{
		assertEquals(List.of(), description("function show() {}\n"));
		assertEquals(List.of(), description("function show() {}\n/* at the end */\n"));
	}
}
