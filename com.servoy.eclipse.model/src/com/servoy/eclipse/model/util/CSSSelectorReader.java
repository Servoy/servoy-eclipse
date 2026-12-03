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
package com.servoy.eclipse.model.util;

import java.io.InputStream;
import java.io.Reader;
import java.io.StringReader;
import java.net.URI;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import com.inet.lib.less.Formattable;
import com.inet.lib.less.LessParser;
import com.inet.lib.less.ReaderFactory;
import com.inet.lib.less.Rule;

/**
 * Reads the selectors of a (compiled) css text with the jlessc parser. The developer uses it to find the style classes that are defined in
 * the css (or less) files of a solution, see {@link ModelUtils#getStyleClasses}.
 * <p>
 * The rules inside conditional at-rules (&#64;media, &#64;supports, &#64;container, &#64;document) are read too; other at-rules (&#64;keyframes,
 * &#64;font-face, &#64;import, &#64;charset, ...) give no selectors. Pseudo classes, pseudo elements and attribute selectors are removed and the
 * combinators (&gt;, +, ~) become a space, so that only element, id and class parts are left. Escaped characters are unescaped.
 * A sheet that cannot be parsed gives an empty list.
 *
 * @author jcompagner
 */
public final class CSSSelectorReader
{
	/** a pseudo class or element (:hover, ::before, :not(.a)), not when the colon is escaped */
	private static final Pattern PSEUDO = Pattern.compile("(?<!\\\\)::?[A-Za-z_-][A-Za-z0-9_-]*(\\([^)]*\\))?");
	private static final Pattern ATTRIBUTE = Pattern.compile("\\[[^\\]]*\\]");
	private static final Pattern COMBINATOR = Pattern.compile("\\s*[>+~]\\s*");
	private static final Pattern WHITESPACE = Pattern.compile("\\s+");
	private static final Pattern ESCAPE = Pattern.compile("\\\\(.)");

	/**
	 * Never opens anything: the base url is only a dummy, a less @import (that jlessc would inline) must not do any (network) i/o.
	 * An import reads as an empty file; throwing an IOException here would make jlessc fail the whole sheet, so the other selectors would be lost.
	 */
	private static final ReaderFactory NO_IMPORTS = new ReaderFactory()
	{
		@Override
		public InputStream openStream(URL url)
		{
			return InputStream.nullInputStream();
		}

		@Override
		public InputStream openStream(URL baseURL, String urlStr, String relativeUrlStr)
		{
			return InputStream.nullInputStream();
		}

		@Override
		public Reader create(URL url)
		{
			return Reader.nullReader();
		}
	};

	private CSSSelectorReader()
	{
	}

	/**
	 * @return the selectors (like "label.big" or "form.x field") of all the rules in the css text, in order of appearance; never null.
	 */
	public static List<String> getSelectors(String cssContent)
	{
		List<String> list = new ArrayList<String>();
		if (cssContent == null || cssContent.isBlank()) return list;
		try
		{
			LessParser parser = new LessParser();
			parser.parse(URI.create("http://localhost").toURL(), new StringReader(cssContent), NO_IMPORTS);
			for (Formattable formattable : parser.getRules())
			{
				if (formattable instanceof Rule rule)
				{
					collect(rule, list);
				}
			}
		}
		catch (Exception e)
		{
			// invalid css, there are no selectors to offer
			ServoyLog.logInfo("Could not read the css selectors: " + e.getMessage()); //$NON-NLS-1$
			list.clear();
		}
		return list;
	}

	private static void collect(Rule rule, List<String> list)
	{
		String[] selectors = rule.getSelectors();
		if (selectors == null || selectors.length == 0) return;
		String first = selectors[0].trim();
		if (first.startsWith("@")) //$NON-NLS-1$
		{
			if (isConditionalAtRule(first))
			{
				for (Rule subrule : rule.getSubrules())
				{
					collect(subrule, list);
				}
			}
			return;
		}
		for (String selector : joinSplitFunctions(selectors))
		{
			String normalized = normalize(selector);
			if (!normalized.isEmpty()) list.add(normalized);
		}
	}

	/**
	 * jlessc splits a selector list on every comma, also on the commas inside a functional pseudo class like ":is(.a, .b)";
	 * put those parts back together.
	 */
	private static List<String> joinSplitFunctions(String[] selectors)
	{
		List<String> joined = new ArrayList<String>(selectors.length);
		StringBuilder pending = null;
		int depth = 0;
		for (String selector : selectors)
		{
			if (pending == null) pending = new StringBuilder(selector);
			else pending.append(", ").append(selector.trim()); //$NON-NLS-1$
			for (int i = 0; i < selector.length(); i++)
			{
				char ch = selector.charAt(i);
				if (ch == '\\') i++;
				else if (ch == '(') depth++;
				else if (ch == ')') depth--;
			}
			if (depth <= 0)
			{
				joined.add(pending.toString());
				pending = null;
				depth = 0;
			}
		}
		if (pending != null) joined.add(pending.toString());
		return joined;
	}

	private static boolean isConditionalAtRule(String atRule)
	{
		return atRule.startsWith("@media") || atRule.startsWith("@supports") || atRule.startsWith("@container") || atRule.startsWith("@document"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
	}

	private static String normalize(String selector)
	{
		String s = PSEUDO.matcher(selector).replaceAll(""); //$NON-NLS-1$
		s = ATTRIBUTE.matcher(s).replaceAll(""); //$NON-NLS-1$
		s = COMBINATOR.matcher(s).replaceAll(" "); //$NON-NLS-1$
		s = WHITESPACE.matcher(s).replaceAll(" ").trim(); //$NON-NLS-1$
		return ESCAPE.matcher(s).replaceAll("$1"); //$NON-NLS-1$
	}
}
