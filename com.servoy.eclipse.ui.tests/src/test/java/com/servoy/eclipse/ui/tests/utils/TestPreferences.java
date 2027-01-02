/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2027 Servoy BV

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

package com.servoy.eclipse.ui.tests.utils;

import static org.mockito.Mockito.mock;

import java.util.HashMap;
import java.util.Map;

import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.mockito.Mockito;
import org.mockito.invocation.InvocationOnMock;

/**
 * A preference node that lives in memory only, for code that reads or writes {@link IEclipsePreferences} (the real instance scope needs
 * the OSGi preferences service). Built on the public interface only: the internal EclipsePreferences class is not API, and Tycho fails
 * the build on that access restriction (Eclipse only warns).
 * <p>
 * The typed getters parse the stored string like the real node does and fall back to the given default; every other method does nothing
 * and answers the Mockito default (flush, sync, listeners, child nodes).
 */
public final class TestPreferences
{
	private TestPreferences()
	{
	}

	public static IEclipsePreferences create()
	{
		Map<String, String> values = new HashMap<>();
		return mock(IEclipsePreferences.class, invocation -> answer(values, invocation));
	}

	private static Object answer(Map<String, String> values, InvocationOnMock invocation) throws Throwable
	{
		Object[] args = invocation.getArguments();
		String name = invocation.getMethod().getName();
		synchronized (values)
		{
			switch (name)
			{
				case "get" :
				{
					String value = values.get(args[0]);
					return value != null ? value : args[1];
				}
				case "put" :
				case "putBoolean" :
				case "putInt" :
				case "putLong" :
				case "putFloat" :
				case "putDouble" :
					values.put((String)args[0], String.valueOf(args[1]));
					return null;
				case "getBoolean" :
				{
					String value = values.get(args[0]);
					if ("true".equalsIgnoreCase(value)) return Boolean.TRUE;
					if ("false".equalsIgnoreCase(value)) return Boolean.FALSE;
					return args[1];
				}
				case "getInt" :
					return parse(values.get(args[0]), args[1], Integer::valueOf);
				case "getLong" :
					return parse(values.get(args[0]), args[1], Long::valueOf);
				case "getFloat" :
					return parse(values.get(args[0]), args[1], Float::valueOf);
				case "getDouble" :
					return parse(values.get(args[0]), args[1], Double::valueOf);
				case "remove" :
					values.remove(args[0]);
					return null;
				case "clear" :
					values.clear();
					return null;
				case "keys" :
					return values.keySet().toArray(new String[0]);
				case "name" :
					return "test";
				case "absolutePath" :
					return "/test";
				default :
					return Mockito.RETURNS_DEFAULTS.answer(invocation);
			}
		}
	}

	private static Object parse(String value, Object defaultValue, java.util.function.Function<String, Object> parser)
	{
		if (value == null) return defaultValue;
		try
		{
			return parser.apply(value.trim());
		}
		catch (NumberFormatException e)
		{
			return defaultValue;
		}
	}
}
