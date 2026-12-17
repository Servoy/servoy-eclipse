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
package com.servoy.eclipse.debug.script;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.servoy.eclipse.debug.script.FunctionTypeParser.ParsedFunctionDeclaration;
import com.servoy.eclipse.debug.script.FunctionTypeParser.ParsedParameter;
import com.servoy.eclipse.debug.script.FunctionTypeParser.ParsedParameterKind;

class FunctionTypeParserTest
{
	private static ParsedParameter normal(String name, String type, boolean optional)
	{
		return new ParsedParameter(name, type, optional, ParsedParameterKind.NORMAL);
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = { "", "Number", "{Number}", "(a:Number)" })
	@DisplayName("input that is not a function type is a void function without parameters")
	void notAFunctionType(String declaration)
	{
		ParsedFunctionDeclaration parsed = FunctionTypeParser.parseFunctionType(declaration);
		assertAll(() -> assertEquals("void", parsed.returnType()), () -> assertEquals(List.of(), parsed.parameters()));
	}

	@Test
	@DisplayName("parameters and the return type are parsed from a braced declaration")
	void bracedDeclaration()
	{
		ParsedFunctionDeclaration parsed = FunctionTypeParser.parseFunctionType("{(record:JSRecord,recordIndex:Number,foundset:JSFoundset)=>Object}");
		assertAll(() -> assertEquals("Object", parsed.returnType()),
			() -> assertEquals(List.of(normal("record", "JSRecord", false), normal("recordIndex", "Number", false), normal("foundset", "JSFoundset", false)),
				parsed.parameters()));
	}

	@Test
	@DisplayName("the HTML escaped arrow and surrounding text outside the braces are accepted")
	void escapedArrowAndSurroundingText()
	{
		ParsedFunctionDeclaration parsed = FunctionTypeParser
			.parseFunctionType("@param callback {(record:JSRecord, recordIndex?:Number, foundset:JSFoundSet?)=&gt;Object} The callback");
		assertAll(() -> assertEquals("Object", parsed.returnType()),
			() -> assertEquals(List.of(normal("record", "JSRecord", false), normal("recordIndex", "Number", true), normal("foundset", "JSFoundSet", true)),
				parsed.parameters()));
	}

	@Test
	@DisplayName("a declaration without braces is parsed as well")
	void withoutBraces()
	{
		ParsedFunctionDeclaration parsed = FunctionTypeParser.parseFunctionType("  (a:Number) => void  ");
		assertAll(() -> assertEquals("void", parsed.returnType()), () -> assertEquals(List.of(normal("a", "Number", false)), parsed.parameters()));
	}

	@Test
	@DisplayName("a type starting with ... is a varargs parameter of the type after the dots")
	void varargs()
	{
		ParsedFunctionDeclaration parsed = FunctionTypeParser.parseFunctionType("{(event:JSEvent,customArguments:...Object)=>Object}");
		assertEquals(List.of(normal("event", "JSEvent", false), new ParsedParameter("customArguments", "Object", false, ParsedParameterKind.VARARGS)),
			parsed.parameters());
	}

	@Test
	@DisplayName("a parameter without a type is of UnknownType, and empty parameter slots are skipped")
	void missingTypeAndEmptySlots()
	{
		ParsedFunctionDeclaration parsed = FunctionTypeParser.parseFunctionType("{(a, ,b:String)=>Number}");
		assertAll(() -> assertEquals("Number", parsed.returnType()),
			() -> assertEquals(List.of(normal("a", "UnknownType", false), normal("b", "String", false)), parsed.parameters()));
	}

	@Test
	@DisplayName("no parameters gives an empty, unmodifiable parameter list")
	void noParameters()
	{
		ParsedFunctionDeclaration parsed = FunctionTypeParser.parseFunctionType("{()=>String}");
		assertAll(() -> assertEquals("String", parsed.returnType()), () -> assertEquals(List.of(), parsed.parameters()),
			() -> assertThrows(UnsupportedOperationException.class, () -> parsed.parameters().add(normal("x", "y", false))));
	}

	@Test
	@DisplayName("a parameter created without kind is NORMAL, and toString shows every field")
	void parameterRecord()
	{
		ParsedParameter parameter = new ParsedParameter("n", null, true, null);
		assertAll(() -> assertEquals(ParsedParameterKind.NORMAL, parameter.kind()),
			() -> assertEquals("ParsedParameter[name=n, type=null, optional=true, kind=NORMAL]", parameter.toString()));
	}
}
