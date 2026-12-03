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
package com.servoy.eclipse.model.tests.plainjunit.util;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.util.CSSSelectorReader;

/**
 * {@link CSSSelectorReader#getSelectors(String)} (jlessc parser). The cases are the characterization of the old Flying Saucer based reader of
 * servoy_shared; where the jlessc reader gives something else the old value is in a comment with the effect on the style classes that
 * {@link com.servoy.eclipse.model.util.ModelUtils#getStyleClasses} offers (it takes the parts after a '.' of the selectors).
 * Pseudo classes and attribute selectors are cut off, combinators become a space, an invalid sheet gives nothing.
 */
class CSSSelectorReaderTest
{
	private static List<String> read(String css)
	{
		return CSSSelectorReader.getSelectors(css);
	}

	@Test
	@DisplayName("element, class and element.class selectors are returned as they are, in order")
	void simpleSelectors()
	{
		assertEquals(List.of("label", ".big", "field.a"), read("label { color: red; } .big { color: blue; } field.a { x: y; }"));
	}

	@Test
	@DisplayName("a comma separated selector list gives one entry per selector, trimmed")
	void selectorList()
	{
		assertEquals(List.of("label.a", "button.b", ".c"), read("label.a, button.b , .c { color: red; }"));
	}

	@Test
	@DisplayName("descendant selectors keep their parts separated by one space, a child combinator becomes a space")
	void descendantSelectors()
	{
		assertEquals(List.of("form.x field", "label.big", "form.x label.qq", "div span.k"),
			read("form.x field { a: b; } label.big { a: b; } form.x  label.qq { a: b; } div > span.k { a: b; }"));
	}

	@Test
	@DisplayName("a compound selector keeps all its classes")
	void compoundSelectors()
	{
		// the old reader only kept the last simple selector: [.primary, label.b, .z, .p .q]; now btn, a, x and y are offered as style class too
		assertEquals(List.of(".btn.primary", "label.a.b", ".x.y.z", ".p .q"),
			read(".btn.primary { a: b; } label.a.b { a: b; } .x.y.z:hover { a: b; } .p:hover .q { a: b; }"));
	}

	@Test
	@DisplayName("pseudo classes and pseudo elements are cut off")
	void pseudoClasses()
	{
		// the old reader gave [label, .primary, a]: btn was not offered as style class
		assertEquals(List.of("label", ".btn.primary", "a"), read("label:hover { a: b; } .btn.primary:focus { a: b; } a::before { a: b; }"));
	}

	@Test
	@DisplayName("a functional pseudo class (:not, :nth-child, :is) is cut off with its arguments")
	void functionalPseudoClasses()
	{
		// the old reader lost the whole sheet ([]): h, j and k were not offered as style class
		assertEquals(List.of(".h", "li.j", ".k"), read(".h:not(.i) { a: b; } li:nth-child(2n+1).j { a: b; } .k:is(.l, .m) { a: b; }"));
	}

	@Test
	@DisplayName("the rules inside @media and @supports (also nested) are returned too")
	void mediaBlocks()
	{
		// the old reader lost the rules inside the at-rule ([.after] and []): m1, m2 and deep were not offered as style class
		assertEquals(List.of(".m1", "label.m2", ".after"), read("@media (max-width: 600px) { .m1 { a: b; } label.m2 { a: b; } } .after { a: b; }"));
		assertEquals(List.of(".deep"), read("@supports (display:grid) { @media print { .deep { a: b; } } }"));
	}

	@Test
	@DisplayName("@keyframes, @font-face, @import and @charset give no selectors")
	void otherAtRules()
	{
		assertEquals(List.of(".k"), read("@keyframes spin { from { a: b; } to { a: c; } } .k { a: b; }"));
		assertEquals(List.of(".f"), read("@font-face { font-family: x; } .f { a: b; }"));
		assertEquals(List.of(".after-import"), read("@import url(x.css); .after-import { a: b; }"));
		assertEquals(List.of(".after-charset"), read("@charset \"UTF-8\"; .after-charset { a: b; }"));
	}

	@Test
	@DisplayName("a less @import is never opened (no file or network i/o), it reads as an empty file so the other selectors are kept")
	void lessImportIsNotOpened()
	{
		assertEquals(List.of(".other"), read("@import 'missing.less'; .other { a: b; }"));
	}

	@Test
	@DisplayName("comments are skipped, a // line is not a css comment and swallows the rule after it")
	void comments()
	{
		assertEquals(List.of(".real"), read("/* .commented { a: b; } */ .real { a: b; } // .notcomment { a: b; }"));
	}

	@Test
	@DisplayName("attribute selectors are cut off")
	void attributeSelectors()
	{
		assertEquals(List.of("input", ".y"), read("input[type=text] { a: b; } [data-x=\"1\"].y { a: b; }"));
	}

	@Test
	@DisplayName("universal and id selectors are kept as they are")
	void universalAndIdSelectors()
	{
		// the old reader gave [null, .u] and [.n, null]; the style classes are the same (u and n), there is no class in "*" or "#only"
		assertEquals(List.of("*", "*.u"), read("* { a: b; } *.u { a: b; }"));
		assertEquals(List.of("#main.n", "#only"), read("#main.n { a: b; } #only { a: b; }"));
	}

	@Test
	@DisplayName("case, dashes, underscores, !important and escapes are kept (escapes unescaped)")
	void namesAndValues()
	{
		assertEquals(List.of("LABEL.Big", ".CamelCase"), read("LABEL.Big { a: b; } .CamelCase { a: b; }"));
		assertEquals(List.of(".svy-button_x", ".a-b-c"), read(".svy-button_x { a: b; } .a-b-c { a: b; }"));
		assertEquals(List.of(".imp"), read(".imp { color: red !important; }"));
		assertEquals(List.of(".a:b", ".c.d"), read(".a\\:b { a: b; } .c\\.d { a: b; }"));
	}

	@Test
	@DisplayName("an empty string or null gives an empty list")
	void emptyAndNull()
	{
		assertEquals(List.of(), read(""));
		assertEquals(List.of(), read(null));
	}

	@Test
	@DisplayName("invalid css does not throw, the whole sheet is lost")
	void invalidCss()
	{
		assertEquals(List.of(), assertDoesNotThrow(() -> read(".a { color: red; .b {{ } } .c { a: b; }")));
		assertEquals(List.of(), assertDoesNotThrow(() -> read("}}} .z { a: b; ")));
	}
}
