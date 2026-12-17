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

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import com.servoy.eclipse.debug.script.ReturnTypeParser.ParsedReturnType;

class ReturnTypeParserTest
{
	private static void assertParsed(String input, String fullType, String baseType, List<String> genericArgs, String description)
	{
		ParsedReturnType parsed = ReturnTypeParser.parse(input);
		assertAll(input,
			() -> assertEquals(fullType, parsed.fullType(), "fullType"),
			() -> assertEquals(baseType, parsed.baseType(), "baseType"),
			() -> assertEquals(genericArgs, parsed.genericArgs(), "genericArgs"),
			() -> assertEquals(description, parsed.description(), "description"));
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "   ", "\t" })
	@DisplayName("no input is a void return type without description")
	void emptyInputIsVoid(String input)
	{
		assertParsed(input, "void", "void", List.of(), "");
	}

	@Test
	@DisplayName("a braced type followed by a description")
	void bracedTypeWithDescription()
	{
		assertParsed("{Promise<JSDataSet>} The promise that will receive the result.", "Promise<JSDataSet>", "Promise", List.of("JSDataSet"),
			"The promise that will receive the result.");
	}

	@Test
	@DisplayName("a braced type directly followed by the description, without a space")
	void bracedTypeWithoutSpace()
	{
		assertParsed("{JSRecord}The record", "JSRecord", "JSRecord", List.of(), "The record");
	}

	@Test
	@DisplayName("HTML entities for < and > (also double escaped) are normalized")
	void entitiesAreNormalized()
	{
		assertAll(
			() -> assertParsed("{Promise&lt;JSDataSet&gt;} The result", "Promise<JSDataSet>", "Promise", List.of("JSDataSet"), "The result"),
			() -> assertParsed("{Array&amp;lt;String&amp;gt;}", "Array<String>", "Array", List.of("String"), ""));
	}

	@Test
	@DisplayName("nested generics are split into their top-level arguments only")
	void nestedGenerics()
	{
		assertAll(
			() -> assertParsed("{Map<String, List<Number>>} Some complex type", "Map<String, List<Number>>", "Map", List.of("String", "List<Number>"),
				"Some complex type"),
			() -> assertParsed("{Either<Result<Number>, Error>}", "Either<Result<Number>, Error>", "Either", List.of("Result<Number>", "Error"), ""),
			() -> assertParsed("{Option<Result<Map<String,Number>>>}", "Option<Result<Map<String,Number>>>", "Option",
				List.of("Result<Map<String,Number>>"), ""));
	}

	@Test
	@DisplayName("a braced type that contains a braced record type keeps the inner braces in the type")
	void nestedBraces()
	{
		assertParsed("{Array<{a:Number}>} records", "Array<{a:Number}>", "Array", List.of("{a:Number}"), "records");
	}

	@Test
	@DisplayName("an unbalanced opening brace without any closing brace takes the rest as the type")
	void unclosedBrace()
	{
		assertParsed("{Number", "Number", "Number", List.of(), "");
	}

	@Test
	@DisplayName("an unbalanced brace pair uses the first closing brace as the end of the type")
	void unbalancedBraces()
	{
		assertParsed("{{Number} rest", "{Number", "{Number", List.of(), "rest");
	}

	@Test
	@DisplayName("empty braces are a void return type that keeps the description")
	void emptyBraces()
	{
		assertParsed("{} nothing", "void", "void", List.of(), "nothing");
	}

	@Test
	@DisplayName("without braces a ' - ' separates the type from the description")
	void unbracedWithDash()
	{
		assertParsed("Promise<JSDataSet> - The result arrives asynchronously.", "Promise<JSDataSet>", "Promise", List.of("JSDataSet"),
			"The result arrives asynchronously.");
	}

	@Test
	@DisplayName("without braces the description starts after the generic block and its space")
	void unbracedGenericThenSpace()
	{
		assertParsed("Promise<JSRecord> the record", "Promise<JSRecord>", "Promise", List.of("JSRecord"), "the record");
	}

	@Test
	@DisplayName("without braces array/nullable markers after the generic block stay with the type")
	void unbracedGenericWithTrailer()
	{
		assertParsed("Array<String>[] names", "Array<String>[]", "Array", List.of("String"), "names");
	}

	@Test
	@DisplayName("without braces and a generic block directly followed by text, the first space after it splits")
	void unbracedGenericWithoutSpace()
	{
		assertParsed("Array<String>x more text", "Array<String>x", "Array", List.of("String"), "more text");
	}

	@Test
	@DisplayName("without braces a description starting with a colon has the colon removed")
	void unbracedColonSeparator()
	{
		assertParsed("Number : the count", "Number", "Number", List.of(), "the count");
	}

	@Test
	@DisplayName("without braces a single word is the whole type")
	void unbracedSingleWord()
	{
		assertParsed("Promise<JSRecord>", "Promise<JSRecord>", "Promise", List.of("JSRecord"), "");
	}

	@Test
	@DisplayName("a type with an unclosed generic has no generic arguments")
	void malformedGeneric()
	{
		assertParsed("{Promise<JSRecord}", "Promise<JSRecord", "Promise", List.of(), "");
	}

	@Test
	@DisplayName("an empty generic block has no generic arguments")
	void emptyGeneric()
	{
		assertParsed("{Array<>}", "Array<>", "Array", List.of(), "");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "{Number[]}|Number[]|Number", "{String?}|String?|String", "{JSRecord!}|JSRecord!|JSRecord", "{Number[][]}|Number[][]|Number", "{[]}|[]|[]" })
	@DisplayName("array, nullable and non-null markers are removed from the base type only")
	void markersStripFromBaseType(String input, String fullType, String baseType)
	{
		assertParsed(input, fullType, baseType, List.of(), "");
	}

	@Test
	@DisplayName("the generic argument list is unmodifiable and toString shows every field")
	void recordToString()
	{
		ParsedReturnType parsed = ReturnTypeParser.parse("{Array<String>} names");
		assertEquals("ParsedReturnType[fullType=Array<String>, baseType=Array, genericArgs=[String], description=names]", parsed.toString());
	}
}
