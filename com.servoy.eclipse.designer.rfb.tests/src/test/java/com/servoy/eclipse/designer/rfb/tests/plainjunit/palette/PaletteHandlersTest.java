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

package com.servoy.eclipse.designer.rfb.tests.plainjunit.palette;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.runtime.jobs.Job;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.designer.rfb.palette.PaletteCommonsHandler;
import com.servoy.eclipse.designer.rfb.palette.PaletteFavoritesHandler;
import com.servoy.eclipse.designer.rfb.palette.PaletteTestAccess;
import com.servoy.eclipse.ui.preferences.DesignerPreferences;

/**
 * The "Favorites" and "Commonly Used" categories that {@link PaletteFavoritesHandler} and {@link PaletteCommonsHandler} put in front of the
 * palette packages: which components they hold, in which order, and that the choices survive a restart (they are saved in files of the
 * handler's directory, here a temporary one, by a background job that the tests wait for).
 */
class PaletteHandlersTest
{
	@TempDir
	File directory;

	private static JSONObject component(String name, String displayName)
	{
		return new JSONObject().put("name", name).put("displayName", displayName);
	}

	/** two packages and a "commons" package: a-grid and b-button in pkgA (b-button in a category), c-label in pkgB */
	private static JSONArray packages()
	{
		JSONObject pkgA = new JSONObject().put("packageName", "pkgA").put("components", new JSONArray().put(component("a-grid", "Grid")))
			.put("categories", new JSONObject().put("Buttons", new JSONArray().put(component("b-button", "Button"))));
		JSONObject pkgB = new JSONObject().put("packageName", "pkgB").put("components", new JSONArray().put(component("c-label", "Label")));
		JSONObject commons = new JSONObject().put("packageName", "commons").put("components", new JSONArray().put(component("x-in-commons", "X")));
		JSONObject propertyValues = new JSONObject().put("propertyValues", new JSONArray());
		return new JSONArray().put(commons).put(pkgA).put(pkgB).put(propertyValues);
	}

	private static void waitForSaving() throws InterruptedException
	{
		for (Job job : Job.getJobManager().find(null))
		{
			job.join();
		}
	}

	private static List<String> names(JSONArray components)
	{
		List<String> names = new ArrayList<>();
		for (int i = 0; i < components.length(); i++)
		{
			names.add(components.getJSONObject(i).getString("name"));
		}
		return names;
	}

	@Test
	@DisplayName("the favorites category comes first and holds the favorite components sorted by display name, also from categories")
	void favorites() throws Exception
	{
		PaletteFavoritesHandler handler = PaletteTestAccess.favorites(directory);
		handler.updateFavorite("c-label");
		handler.updateFavorite("b-button");
		handler.updateFavorite("x-in-commons");
		waitForSaving();

		JSONArray result = handler.insertFavoritesCategory(packages());

		JSONObject favorites = result.getJSONObject(0);
		JSONObject grid = result.getJSONObject(2).getJSONArray("components").getJSONObject(0);
		assertAll(() -> assertEquals("favorites", favorites.getString("packageName")),
			() -> assertEquals("Favorites Components", favorites.getString("packageDisplayname")),
			() -> assertEquals(List.of("b-button", "c-label"), names(favorites.getJSONArray("components"))),
			() -> assertTrue(favorites.getJSONArray("components").getJSONObject(0).getBoolean("isFav")),
			() -> assertFalse(grid.getBoolean("isFav")), () -> assertEquals(5, result.length()));
	}

	@Test
	@DisplayName("choosing a favorite again removes it, and the favorites are read back by a new handler on the same directory")
	void favoritesToggleAndSurvive() throws Exception
	{
		PaletteFavoritesHandler handler = PaletteTestAccess.favorites(directory);
		handler.updateFavorite("a-grid");
		handler.updateFavorite("c-label");
		handler.updateFavorite("a-grid");
		waitForSaving();

		JSONArray afterRestart = PaletteTestAccess.favorites(directory).insertFavoritesCategory(packages());
		JSONArray fresh = PaletteTestAccess.favorites(new File(directory, "other")).insertFavoritesCategory(packages());

		assertAll(() -> assertEquals(List.of("c-label"), names(afterRestart.getJSONObject(0).getJSONArray("components"))),
			() -> assertEquals(List.of(), names(fresh.getJSONObject(0).getJSONArray("components"))));
	}

	private DesignerPreferences size(int commonlyUsedSize)
	{
		DesignerPreferences preferences = mock(DesignerPreferences.class);
		when(Integer.valueOf(preferences.getCommonlyUsedSize())).thenReturn(Integer.valueOf(commonlyUsedSize));
		return preferences;
	}

	@Test
	@DisplayName("the commonly used category holds the components used most, up to the preferred size, sorted by display name")
	void commons() throws Exception
	{
		PaletteCommonsHandler handler = PaletteTestAccess.commons(directory, size(2));
		handler.updateComponentCounter("c-label");
		handler.updateComponentCounter("b-button");
		handler.updateComponentCounter("b-button");
		waitForSaving();

		JSONArray result = handler.insertcommonsCategory(packages());

		JSONObject commons = result.getJSONObject(0);
		assertAll(() -> assertEquals("commons", commons.getString("packageName")),
			() -> assertEquals("Commonly Used", commons.getString("packageDisplayname")),
			() -> assertEquals(List.of("b-button", "c-label"), names(commons.getJSONArray("components"))),
			() -> assertEquals(5, result.length()));
	}

	@Test
	@DisplayName("the use counts are read back by a new handler, the most used wins when there is room for one, and size 0 lists nothing")
	void commonsSurviveAndSize() throws Exception
	{
		PaletteCommonsHandler handler = PaletteTestAccess.commons(directory, size(2));
		handler.updateComponentCounter("c-label");
		handler.updateComponentCounter("b-button");
		handler.updateComponentCounter("b-button");
		handler.updateComponentCounter("b-button");
		waitForSaving();

		JSONArray one = PaletteTestAccess.commons(directory, size(1)).insertcommonsCategory(packages());
		JSONArray none = PaletteTestAccess.commons(directory, size(0)).insertcommonsCategory(packages());

		assertAll(() -> assertEquals(List.of("b-button"), names(one.getJSONObject(0).getJSONArray("components"))),
			() -> assertEquals(List.of(), names(none.getJSONObject(0).getJSONArray("components"))));
	}
}
