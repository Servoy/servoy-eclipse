package com.servoy.build.documentation.apigen;

import static org.junit.jupiter.api.Assertions.assertEquals;

/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2024 Servoy BV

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

import org.junit.jupiter.api.Test;


/**
 * @author acostescu
 */
class SpecMarkdownGeneratorTest
{

	// in this class what is an arg of turnAPIJSDocIntoMarkdown
	// is supposed to be the JSDoc of an api or property with /** * */ removed
	// and we check how that ends up translated to gitbook markdown for docs.servoy.com -> references

	@Test
	public void testBasicHTMLToGitbookMarkdown()
	{
		assertEquals("*Gitbook markdown* is **certainly** `limited...`",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown("<i>Gitbook markdown</i> is <b>certainly</b> <code>limited...</code>"));

		assertEquals("*Gitbook markdown* is **certainly**\n```js\nlimited...\n```\n",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown("<i>Gitbook markdown</i> is <b>certainly</b> <pre>limited...</pre>"));

		assertEquals("*Gitbook  \nmarkdown* is certainly limited\\.\\.\\.",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown("<i>Gitbook<br>markdown</i> is certainly limited..."));

		assertEquals("*Gitbook  \nmarkdown* is certainly limited\\.\\.\\.", SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(
			SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions("<i>Gitbook<br/>markdown</i> is certainly limited...")));

		assertEquals("*Gitbook  \nmarkdown* is certainly limited\\.\\.\\.\n\nBut let's take advantage of these basics\\.\\.\\.",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(
				"<p><i>Gitbook<br>markdown</i> is certainly limited...</p>But let's take advantage of these basics..."));

		// now play a bit with white spaces, multiple paragraphs or not
		assertEquals("*Gitbook markdown* is **certainly** `limited...`",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(" <i>Gitbook markdown</i> is <b>certainly</b> <code>limited...</code>"));

		assertEquals("*Gitbook markdown* is **certainly** `limited... `",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown("<i>  Gitbook markdown</i> is <b>certainly</b> <code>limited... </code> "));

		assertEquals("*Gitbook markdown* is **certainly** `limited... `\n\nAha\\!",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"<p><i>  Gitbook markdown</i> is <b>certainly</b> <code>limited... </code><p> \n<p>Aha!</p>")));

		assertEquals("*Gitbook markdown* is **certainly** `limited... `\n\nAha\\!\n\nLast line\\.", SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(
			"<p><i>  Gitbook markdown</i> is <b>certainly</b> <code>limited... </code><p> \n<p>Aha!</p>Last line. "));
	}

	@Test
	public void testHTMLListsToGitbookMarkdown()
	{
		assertEquals("*Gitbook markdown* is **certainly**:\n - `limited... `\n - unlimited\\!\n\nReally?\\!",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(
				"<p><i>  Gitbook markdown</i> is <b>certainly</b>:\n<ul>\n  <li> <code>limited... </code></li>\n  <li>unlimited!</li>\n</ul><p> \n<p>Really?!</p>"));

		assertEquals("*Gitbook markdown* is **certainly**:\n         - `limited... `\n         - unlimited\\!\n        \n        Really?\\!",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(
				"<p><i>  Gitbook markdown</i> is <b>certainly</b>:\n<ul>\n  <li> <code>limited... </code></li>\n  <li>unlimited!</li>\n</ul><p> \n<p>Really?!</p>",
				2));

		assertEquals(
			"Let's test some nested lists:\n - `first item()`\n - unordered second item\n    1. ordered it 1\n    1. ordered it 2  \n        some content in ordered it 2 but after first line\n\nReally?\\!",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(
				"<p>Let's test some nested lists:\n<ul>\n  <li> <code>first item()</code></li>\n  <li>unordered second item\n    <ol>\n      <li>ordered it 1</li>\n      <li>ordered it 2<br/>some content in ordered it 2 but after first line</li>\n    </ol></li>\n</ul><p> \nReally?!</p>"));

		assertEquals(
			"Let's test some nested lists:\n - `first item()`\n - unordered second item\n    1. ordered it 1\n    1. ordered it 2  \n        some content in ordered it 2 but after first line\nReally?\\!",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(
				"<p>Let's test some nested lists:\n<ul>\n  <li> <code>first item()</code></li>\n  <li>unordered second item\n    <ol>\n      <li>ordered it 1</li>\n      <li>ordered it 2<br/>some content in ordered it 2 but after first line</li>\n    </ol></li>\n</ul> \nReally?!"));

		assertEquals(
			"Let's test some nested lists:\n - `first item()`\n - unordered second item\n    1. ordered it 1\n    1. ordered it 2  \n        some content in ordered it 2 but after first line\n - third unordered item\nReally?\\!",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(
				"<p>Let's test some nested lists:\n<ul>\n  <li> <code>first item()</code></li>\n  <li>unordered second item\n    <ol>\n      <li>ordered it 1</li>\n      <li>ordered it 2<br/>some content in ordered it 2 but after first line</li>\n    </ol></li>\n  <li>third unordered item</li>\n</ul> \nReally?!"));

		assertEquals(
			"Let's test some nested lists:\n - `first item()`\n - unordered **second** item\n    1. ordered *it* 1\n    1. ordered it 2  \n        some content in `ordered it 2` but after first line\n - third unordered item\nReally?\\!",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(
				"<p>Let's test some nested lists:\n<ul>\n  <li> <code>first item()</code></li>\n  <li>unordered <b>second</b> item\n    <ol>\n      <li>ordered <i>it</i> 1</li>\n      <li>ordered it 2<br/>some content in <code>ordered it 2</code> but after first line</li>\n    </ol></li>\n  <li>third unordered item</li>\n</ul> \nReally?!"));
	}

	@Test
	public void testHTMLExampleAndParamsAndReturnValueAndDeprecatedToGitbookMarkdown()
	{
		assertEquals(
			"This is some random method doc\n\n**@example**\n```js\ni + 1 == 2;\n```\n**@param** p1 p1's description  \n**@return** returns something  \n**@deprecated** please use something else",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"<p>This is some random method doc</p>\n@example i + 1 == 2;\n@param p1 p1's description\n@return returns something\n@deprecated please use something else")));

		assertEquals(
			"This is some random method doc\n\n**@example**\n```js\n    i = i + 2;\n    callMe(i);\n```\n**@param** p1 p1's description  \n**@return** returns something  \n**@deprecated** please use something else",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"<p>This is some random method doc</p>\n@example \n    i = i + 2;\n    callMe(i);\n@param p1 p1's description\n@return returns something\n@deprecated please use something else")));

		assertEquals(
			"This is some random method doc\n\n**@example** \n```js\n    i = i + 2;\n    callMe(i);\n```\n**@param** p1 p1's description  \n**@return** returns something  \n**@deprecated** please use something else",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"<p>This is some random method doc</p>\n@example <code>\n    i = i + 2;\n    callMe(i);\n</code>\n@param p1 p1's description\n@return returns something\n@deprecated please use something else")));

		assertEquals(
			"This is some random method doc\n\n**@example** \n```js\n    i = i + 2;\n    callMe(i);\n```\n**@param** p1 p1's description  \n**@return** returns something  \n**@deprecated** please use something else",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"<p>This is some random method doc</p>\n@example <code>    i = i + 2;\n    callMe(i);</code>\n@param p1 p1's description\n@return returns something\n@deprecated please use something else")));

		assertEquals(
			"This is some random method doc\n\n**@example** \n```js\n    i = i + 2;\n    callMe(i);\n```\n**@param** p1 p1's description  \n**@return** returns something  \n**@deprecated** please use something else",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"<p>This is some random method doc</p>\n@example\n <code>    i = i + 2;\n    callMe(i);</code>\n@param p1 p1's description\n@return returns something\n@deprecated please use something else")));

		assertEquals(
			"Return the column index for the given column id\\.\n\n**@return** \\{Number\\}  \n**@example** \n```js\n// get the state\nvar state = elements.table.getColumnState();\n```\n**@public**",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"Return the column index for the given column id.\n\n@return {Number}\n@example <pre>\n// get the state\nvar state = elements.table.getColumnState();\n</pre>\n@public")));
	}

	@Test
	public void testNonHTMLJSDocToGitbookMarkdown()
	{
		assertEquals(
			"This is some random method doc\n\n**@example**\n```js\ni + 1 == 2;\n```\n**@param** p1 p1's description  \n**@return** returns something  \n**@deprecated** please use something else",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"This is some random method doc\n@example i + 1 == 2;\n@param p1 p1's description\n@return returns something\n@deprecated please use something else")));

		assertEquals(
			"This is some random method doc\n\n    **@example**\n    ```js\ni + 1 == 2;\n```\n    **@param** p1 p1's description  \n    **@return** returns something  \n    **@deprecated** please use something else",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"This is some random method doc\n@example i + 1 == 2;\n@param p1 p1's description\n@return returns something\n@deprecated please use something else"),
				1));

		assertEquals(
			"This is some random method doc that is written on multiple lines but without HTML\\.\n\n**@example**\n```js\ni + 1 == 2;\n```\n**@param** p1 p1's description  \n**@return** returns something  \n**@deprecated** please use something else",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"This is some random method doc\nthat is written on multiple lines but without HTML.\n\n@example i + 1 == 2;\n@param p1 p1's description\n@return returns something\n@deprecated please use something else")));
	}

	@Test
	public void testAtExampleOnSingleOrMultipleLines()
	{
		assertEquals(
			"This is some random method doc\n\n**@example**\n```js\ni + 1 == 2;\n```\n**@param** p1 p1's description  \n**@return** returns something  \n**@deprecated** please use something else",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"This is some random method doc\n@example i + 1 == 2;\n@param p1 p1's description\n@return returns something\n@deprecated please use something else")));
		assertEquals(
			"This is some random method doc\n\n**@example**\n```js\ni + 1 == 2;\n```\n**@param** p1 p1's description  \n**@return** returns something  \n**@deprecated** please use something else",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(
				"This is some random method doc\n@example   i + 1 == 2;\n@param p1 p1's description\n@return returns something\n@deprecated please use something else"));
		assertEquals(
			"This is some random method doc\n\n**@example**\n```js\ni + 1 == 2;\n```\n**@param** p1 p1's description  \n**@return** returns something  \n**@deprecated** please use something else",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(
				"This is some random method doc\n@example i + 1 == 2;\n@param p1 p1's description\n@return returns something\n@deprecated please use something else"));
		assertEquals(
			"This is some random method doc\n\n**@example**\n```js\ni + 1 == 2;\n```\n**@param** p1 p1's description  \n**@return** returns something  \n**@deprecated** please use something else",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(
				"This is some random method doc\n@example i + 1 == 2;\n\n@param p1 p1's description\n@return returns something\n@deprecated please use something else"));
		assertEquals(
			"This is some random method doc\n\n**@example**\n```js\n    i + 1 == 2;\n    output(i);\n```\n**@param** p1 p1's description  \n**@return** returns something  \n**@deprecated** please use something else",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(
				"This is some random method doc\n@example     i + 1 == 2;\n    output(i);\n@param p1 p1's description\n@return returns something\n@deprecated please use something else"));
		assertEquals(
			"This is some random method doc\n\n**@example**\n```js\ni + 1 == 2;\n```\n**@param** p1 p1's description  \n**@return** returns something  \n**@deprecated** please use something else",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"This is some random method doc\n@example   i + 1 == 2;\n@param p1 p1's description\n@return returns something\n@deprecated please use something else")));
		assertEquals(
			"This is some random method doc\n\n**@example** \n```js\na\nb\nc\n```\n**@param** p1 p1's description  \n**@return** returns something  \n**@deprecated** please use something else",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"This is some random method doc\n@example <code>\na\nb\nc\n</code>\n@param p1 p1's description\n@return returns something\n@deprecated please use something else")));
		assertEquals(
			"This is some random method doc\n\n**@example** `a + b + c`  \n**@param** p1 p1's description  \n**@return** returns something  \n**@deprecated** please use something else",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"This is some random method doc\n@example <code>a + b + c</code>\n@param p1 p1's description\n@return returns something\n@deprecated please use something else")));
		assertEquals("This is some random method doc\n\n**@example**\n```js\n    a + b + c\n```\n", SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(
			SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions("This is some random method doc\n@example\n    a + b + c")));
	}

	@Test
	public void testEscapingMarkdown()
	{
		assertEquals("This is some random \\`method doc\\`", SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown("This is some random `method doc`"));
		assertEquals("This is some random **\\`method doc\\`**", SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(
			SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions("This is some random <b>`method doc`</b>")));

		assertEquals("This is some random `` `method doc` ``",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown("This is some random <code>`method doc`</code>"));
		assertEquals("This is some random `````method ```` doc`````",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown("This is some random <code>method ```` doc</code>"));

		assertEquals("This is some random  \n````js\n`method `` doc\n```\nor not?`\n````\n",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown("This is some random<br/>\n<pre>`method `` doc\n```\nor not?`</pre>"));
		assertEquals("This is some random  \n````js\nmethod `` doc\n```\nor not?\n````\n",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown("This is some random<br/>\n<pre>method `` doc\n```\nor not?</pre>"));
		assertEquals("This is some random  \n````js\nmethod `` doc\n```\nor not?\n````\n",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown("This is some random<br/>\n<pre>\nmethod `` doc\n```\nor not?\n</pre>"));
	}

	@Test
	public void testSpecialRawMarkupPreTagConversion()
	{
		// <pre data-puremarkdown> special tag testing

		// @formatter:off
		assertEquals(
			"**Example**: This example creates a relation between the *customers* and the *countries* table\\. A related foundset will only load *countries* records with a *code* equal \\(case insensitive\\) to the *countryCode* in the context of the source *customer* record\\.  \n" +
			"  \n" +
			"| Source (customers table) | Operator |     Modifier     | Destination (countries table) |\n" +
			"| ------------------------ | -------- | ---------------- | ----------------------------- |\n" +
			"|      countryCode         |    =     | case-insensitive |            code               |\n" +
			"**Data Providers**  \n" +
			"  \n",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"<b>Example</b>: This example creates a relation between the <i>customers</i> and the <i>countries</i> table. A related foundset will only load <i>countries</i> records with a <i>code</i> equal (case insensitive) to the <i>countryCode</i> in the context of the source <i>customer</i> record.<br/><br/>\n" +
				"\n" +
				"<pre data-puremarkdown>\n" +
				"| Source (customers table) | Operator |     Modifier     | Destination (countries table) |\n" +
				"| ------------------------ | -------- | ---------------- | ----------------------------- |\n" +
				"|      countryCode         |    =     | case-insensitive |            code               |\n" +
				"</pre>\n" +
				"\n" +
				"<b>Data Providers</b><br/><br/>")));
		// @formatter:on
	}

	@Test
	public void testHTMLUnescape()
	{
		assertEquals("This is greater then: \\>  \nand this is the @ sign: @",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown("This is greater then: &gt;<br/>and this is the @ sign: &#x40;"));
		assertEquals("This is greater then\n\n**@param** x \\{Array\\<String\\>\\} \\>  \nand this is the @ sign: @",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"This is greater then\n@param x {Array<String>} &gt;<br/>and this is the @ sign: &#x40;")));

		// make sure it does not unescape those special chars too soon - so they are not to be interpreted as actual HTML tags if they were escaped...
		assertEquals("This is not an actual html tag \\- it should not have special meaning: \\<br/\\> but this one is special:  \n",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(
				"This is not an actual html tag - it should not have special meaning: &lt;br/&gt; but this one is special: <br/>"));
	}

	@Test
	public void testEndOfPreTagTranslation()
	{
		assertEquals("```js\nsome sample\n```\n", SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown("<pre>some sample</pre>"));
	}

	@Test
	public void testPreTagWithTextNotCode()
	{
		assertEquals("```\nsome sample\n```\n", SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown("<pre text>some sample</pre>"));
	}

	@Test
	public void testAnchorsToLinks()
	{
		assertEquals("`some sample` for [Some text](https://bla?a=3&b=4) or not to text",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown("<code>some sample</code> for <a href=\"https://bla?a=3&b=4\"> Some   text </a> or not to text"));
		assertEquals("The following line has a link:  \n[**Push** me](https://bla?a=3&b=4)",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown("The following line has a link:<br/>\n<a href=\"https://bla?a=3&b=4\"><b>Push</b> me</a>\n"));
	}

	@Test
	public void testTrimNewLines()
	{
		assertEquals("The fox of fire This is a story about a fox that really wanted to become a browser\\.",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown("The fox of fire\n\nThis is a story about a fox that really wanted to become a browser."));
	}

	@Test
	public void testIndentedPreContent()
	{
		assertEquals(
			"```\n Text fields:\n      #c      (case insensitive condition)\n      = x     (equals a space and 'x')\n      ^=      (is null or empty)\n      %x%     (contains 'x')\n      %x_y%   (contains 'x' followed by any char and 'y')\n      \\%      (contains char '%')\n      \\_      (contains char '_')\n```\n",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(
				"<pre text> Text fields:\n      #c      (case insensitive condition)\n      = x     (equals a space and 'x')\n      ^=      (is null or empty)\n      %x%     (contains 'x')\n      %x_y%   (contains 'x' followed by any char and 'y')\n      \\%      (contains char '%')\n      \\_      (contains char '_')</pre>"));
	}

	@Test
	public void testHTMLConversionForRandomAtTags()
	{
		assertEquals(
			"This is the main description\\.  \nA two liner that seems on purpose, with no other\n\n**@things** after it\\. @things below should be treated special because it is at the beginning of a line, but the latter should not\\.\\.\\.",
			SpecMarkdownGenerator.turnHTMLJSDocIntoMarkdown(SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"This is the main description.\nA two liner that seems on purpose, with no other\n @things after it. @things below should be treated special because it is at the beginning of a line, but the latter should not...")));
	}

	@Test
	public void testApplyMagicOnMultipleDescriptions()
	{
		assertEquals(null, SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(null));
		assertEquals("", SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(""));

		assertEquals("This is the main description.<br/>A two liner that seems on purpose, with no other @things after it.",
			SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"This is the main description.\nA two liner that seems on purpose, with no other @things after it."));
		assertEquals("@deprecated", SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions("@deprecated"));
		assertEquals("@deprecated bla<br/><br/>bla", SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions("@deprecated bla\n\nbla"));

		assertEquals("@public", SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions("@public"));
		assertEquals("Description\n\n@public", SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions("Description\n\n@public"));
		assertEquals("@return null\n@public", SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions("@return null\n@public"));

		assertEquals(
			"This is the main description, containing plain one-line text.\n\n@param param1 this is simple desc param1\n@return this is a simple ret description\n@deprecated",
			SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"This is the main description, containing plain one-line text.\n\n\n   @param\t param1 this is simple desc param1 \n@return this is a simple ret description\n@deprecated"));
		assertEquals(
			"This is the main description, containing HTML.<br/>\n\nRight?\n\n@param param1 this <b>is</b> html.\nDesc param1.\n@return this is a <i>HTML</i> too so it should\n\nnot be changed!\n@deprecated for a<br/>\n\n\n\ngood reason!",
			SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"This is the main description, containing HTML.<br/>\n\nRight?\n\n\n   @param\t param1 this <b>is</b> html.\nDesc param1. \n@return this is a <i>HTML</i> too so it should\n\nnot be changed!\n@deprecated for a<br/>\n\n\n\ngood reason!"));

		// @formatter:off
		assertEquals(
			"<pre text>This is the main description, that hints that it's supposed to use monospaced font:\n" +
			"   a  b  c are letters\n" + // that double space that is not at the start of the line hints it's supposed to be a pre, like they would be columns in a table
			"       but only b is the second one\n" +
			"       and only c is the third one\n" +
			"   z is a letter as well...</pre>\n" +
			"\n" +
			"@param p1 parameter  1 plain html containing plain text\n" +
			"@return a return desc that hints that.<br/>It wants multiple lines\n" +
			"@deprecated <b>and</b>real\n html in deprecated",
			SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"This is the main description, that hints that it's supposed to use monospaced font:\n" +
					"   a  b  c are letters\n" + // that double space that is not at the start of the line hints it's supposed to be a pre, like they are in a table...
					"       but only b is the second one\n" +
					"       and only c is the third one\n" +
					"   z is a letter as well...\n" +
					"@param p1 parameter  1 plain html containing plain text\n" +
					"@return a return desc that hints that.\nIt wants multiple lines\n" +
					"@deprecated <b>and</b>real\n html in deprecated"));
		// @formatter:on

		// make sure that the type part {Array<String>} is not looked at as if it was a description (it should not thing it is HTML and do nothing, but rather 'magically' turn the \n into a <br/>)
		assertEquals(
			"This is the main description, containing plain one-line text.\n\n@param\t param1 {Array<String>} this is not html.<br/>So it should not be seen as such...",
			SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"This is the main description, containing plain one-line text.\n\n\n   @param\t param1 {Array<String>} this is not html.\nSo it should not be seen as such..."));

		// some docs use unsupported @ in docs, such as @public; code should treat random @... in the same way (make sure they keep new lines in the end result, so they are not seen as some HTML content and end up at the end of a previous line)
		assertEquals(
			"This is the main description, containing plain one-line text.\n\n@param\t param1 {Array<String>} this is not html.<br/>So it should not be seen as such...\n@pubblliic cice bersa\n@return {String} something",
			SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"This is the main description, containing plain one-line text.\n\n\n   @param\t param1 {Array<String>} this is not html.\nSo it should not be seen as such...\n\n@pubblliic cice bersa\n@return {String} something"));

		assertEquals(
			"This is some random method doc\n\n@example i + 1 == 2;\n@param p1 p1's description\n@return returns something\n@deprecated please use something else",
			SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"This is some random method doc\n@example i + 1 == 2;\n@param p1 p1's description\n@return returns something\n@deprecated please use something else"));

		assertEquals(
			"Returns currently expanded groups as an object like:<br/>{expandedGroupName1:{}, expandedGroupName2:{expandedSubGroupName2_1:{}, expandedSubGroupName2_2:{}}}",
			SpecMarkdownGenerator.applyDescriptionMagicOnDescriptions(
				"Returns currently expanded groups as an object like:\n{expandedGroupName1:{}, expandedGroupName2:{expandedSubGroupName2_1:{}, expandedSubGroupName2_2:{}}}"));
	}
//
//	@Test
//	public void testTEmp()
//	{
//		String pattern = "^\\h*(\\@param|\\@return)(\\h+\\p{Alnum}*\\h*\\{.+\\})?\\h*";
//		String str = "This is the main description, containing plain one-line text.\n\n\n   @param\t param1 {Array<String>} this is not html.\nSo it should not be seen as such...";
//		Pattern x = Pattern.compile(pattern, Pattern.MULTILINE);
//		Matcher y = x.matcher(str);
//		assertTrue(y.find());
//		MatchResult matchResult = y.toMatchResult();
//		System.out.println("Specific param or return: " + matchResult.group(2));
////		System.out.println(matchResult.group(3));
//		assertEquals("   @param\t param1 {Array<String>} ", str.substring(matchResult.start(), matchResult.end()));
//	}

}
