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

package com.servoy.eclipse.designer.webpackage.tests.plainjunit.endpoint;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;

import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.osgi.service.prefs.Preferences;

import com.servoy.eclipse.designer.webpackage.endpoint.GetAllInstalledPackages;
import com.servoy.eclipse.designer.webpackage.endpoint.HandleRepositories;

/**
 * {@link HandleRepositories}: the repositories of the web package manager. The Servoy default index is always listed first, added repositories
 * are kept in the "wpm" preferences node, and selecting, adding or removing one switches the package list. The preferences are a map, the
 * package list service is a mock.
 */
class HandleRepositoriesTest
{
	private final Map<String, String> stored = new HashMap<>();
	private IEclipsePreferences preferences;
	private GetAllInstalledPackages packages;
	private HandleRepositories repositories;

	@BeforeEach
	void setUp()
	{
		Preferences wpm = mock(Preferences.class);
		when(wpm.get(anyString(), org.mockito.ArgumentMatchers.any())).thenAnswer(i -> stored.getOrDefault(i.getArgument(0), i.getArgument(1)));
		org.mockito.Mockito.doAnswer(i -> stored.put(i.getArgument(0), i.getArgument(1))).when(wpm).put(anyString(), anyString());
		preferences = mock(IEclipsePreferences.class);
		when(preferences.node("wpm")).thenReturn(wpm);
		packages = mock(GetAllInstalledPackages.class);
		repositories = new HandleRepositories(packages)
		{
			@Override
			protected IEclipsePreferences getPreferences()
			{
				return preferences;
			}
		};
	}

	private Object call(String method, JSONObject extra)
	{
		JSONObject message = new JSONObject().put("method", method);
		for (String key : extra.keySet())
		{
			message.put(key, extra.get(key));
		}
		return repositories.executeMethod(message);
	}

	private static JSONObject repo(String name, String url)
	{
		return new JSONObject().put("name", name).put("url", url);
	}

	@Test
	@DisplayName("without added repositories only the selected Servoy default index is listed")
	void defaultOnly()
	{
		JSONArray list = (JSONArray)call(HandleRepositories.GET_REPOSITORIES, new JSONObject());

		assertAll(() -> assertEquals(1, list.length()), () -> assertEquals("Servoy Default", list.getJSONObject(0).getString("name")),
			() -> org.junit.jupiter.api.Assertions.assertTrue(list.getJSONObject(0).getBoolean("selected")));
	}

	@Test
	@DisplayName("an added repository is stored, listed after the default, and its packages are returned")
	void add() throws Exception
	{
		JSONArray its = new JSONArray().put(new JSONObject().put("name", "pkg"));
		when(packages.setSelectedWebPackageIndex("https://example.com/index.json")).thenReturn(its);

		JSONObject result = (JSONObject)call(HandleRepositories.ADD_REPOSITORY,
			new JSONObject().put("values", repo("Mine", "https://example.com/index.json")));

		JSONArray list = result.getJSONArray("repositories");
		assertAll(() -> assertSame(its, result.get("packages")), () -> assertEquals(2, list.length()),
			() -> assertEquals("Mine", list.getJSONObject(1).getString("name")),
			() -> assertEquals("https://example.com/index.json", new JSONArray(stored.get("indexes")).getJSONObject(0).getString("url")),
			() -> verify(preferences).flush());
	}

	@Test
	@DisplayName("selecting the default or an added repository switches to its index; an unknown name does nothing")
	void select()
	{
		stored.put("indexes", new JSONArray().put(repo("Mine", "https://example.com/index.json")).toString());
		JSONArray mine = new JSONArray().put("mine");
		JSONArray main = new JSONArray().put("main");
		when(packages.setSelectedWebPackageIndex("https://example.com/index.json")).thenReturn(mine);
		when(packages.setSelectedWebPackageIndex(GetAllInstalledPackages.MAIN_WEBPACKAGEINDEX)).thenReturn(main);

		assertAll(() -> assertSame(mine, call(HandleRepositories.SET_SELECTED_REPOSITORY, new JSONObject().put("name", "Mine"))),
			() -> assertSame(main, call(HandleRepositories.SET_SELECTED_REPOSITORY, new JSONObject().put("name", "Servoy Default"))),
			() -> assertNull(call(HandleRepositories.SET_SELECTED_REPOSITORY, new JSONObject().put("name", "Unknown"))),
			() -> assertNull(call("something else", new JSONObject())));
	}

	@Test
	@DisplayName("removing a repository takes it out of the stored list; an unknown name leaves the list as it is")
	void remove() throws Exception
	{
		stored.put("indexes", new JSONArray().put(repo("Mine", "https://example.com/a.json")).put(repo("Other", "https://example.com/b.json")).toString());

		JSONArray list = (JSONArray)call(HandleRepositories.REMOVE_REPOSITORY, new JSONObject().put("name", "Mine"));
		JSONArray unchanged = (JSONArray)call(HandleRepositories.REMOVE_REPOSITORY, new JSONObject().put("name", "Unknown"));

		assertAll(() -> assertEquals(2, list.length()), () -> assertEquals("Other", list.getJSONObject(1).getString("name")),
			() -> assertEquals(2, unchanged.length()), () -> assertEquals(1, new JSONArray(stored.get("indexes")).length()),
			() -> verify(packages, never()).setSelectedWebPackageIndex(anyString()));
	}
}
