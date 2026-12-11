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
package com.servoy.eclipse.core.tests.utils;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.eclipse.core.internal.preferences.PreferencesService;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/**
 * Stands in for the Eclipse preferences while a plain unit test parses a script: the DLTK JavaScript parser reads which parser to use from
 * the instance preferences, and those fail outside OSGi. Every preference answers its default (so the old, non ES6 parser is used). Use in
 * try-with-resources or close it in an after-each: the static mock is thread-local.
 */
@SuppressWarnings("restriction")
public final class ScriptParserPreferences implements AutoCloseable
{
	private final MockedStatic<PreferencesService> preferencesService;

	public ScriptParserPreferences()
	{
		PreferencesService service = mock(PreferencesService.class);
		IEclipsePreferences node = mock(IEclipsePreferences.class);
		when(service.getRootNode()).thenReturn(node);
		when(node.node(anyString())).thenReturn(node);
		when(Boolean.valueOf(node.getBoolean(anyString(), anyBoolean()))).thenAnswer(invocation -> invocation.getArgument(1));
		when(node.get(anyString(), any())).thenAnswer(invocation -> invocation.getArgument(1));
		preferencesService = Mockito.mockStatic(PreferencesService.class);
		preferencesService.when(PreferencesService::getDefault).thenReturn(service);
	}

	@Override
	public void close()
	{
		preferencesService.close();
	}
}
