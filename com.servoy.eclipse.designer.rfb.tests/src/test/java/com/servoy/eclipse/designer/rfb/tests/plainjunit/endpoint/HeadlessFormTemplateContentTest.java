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

package com.servoy.eclipse.designer.rfb.tests.plainjunit.endpoint;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.rfb.endpoint.HeadlessFormTemplateContent;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Media;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link HeadlessFormTemplateContent}: the style sheet urls of the active solution (one per solution and module sheet, parent last, the _ng2
 * variant when there is one) and the answer when there is no active solution or no such form. The flattened solution is a mock.
 */
class HeadlessFormTemplateContentTest
{
	private FlattenedSolution flattened;
	private Solution main;

	@BeforeEach
	void setUp()
	{
		flattened = mock(FlattenedSolution.class);
		main = mock(Solution.class);
		doReturn("main").when(main).getName();
		doReturn(main).when(flattened).getSolution();
	}

	private HeadlessFormTemplateContent content(FlattenedSolution fs)
	{
		return new HeadlessFormTemplateContent()
		{
			@Override
			protected FlattenedSolution getEditingFlattenedSolution()
			{
				return fs;
			}
		};
	}

	private void media(String name)
	{
		Media media = mock(Media.class);
		doReturn(name).when(media).getName();
		doReturn(media).when(flattened).getMedia(name);
	}

	@Test
	@DisplayName("the sheets of the solution and its modules are listed parent last, preferring the _ng2 variant, under the fs resource path")
	void styleSheets()
	{
		Solution module = mock(Solution.class);
		doReturn("mod").when(module).getName();
		doReturn("mod.css").when(module).getStyleSheetID();
		doReturn("mod").when(main).getModulesNames();
		doReturn("main.css").when(main).getStyleSheetID();
		doReturn(new Solution[] { main, module }).when(flattened).getModules();
		media("main.css");
		media("mod.css");
		media("main_ng2.css");

		String[] paths = content(flattened).getSolutionStyleSheetPaths();

		assertAll(() -> assertEquals(2, paths.length), () -> assertTrue(paths[0].startsWith("resources/fs/main/mod.css?t="), paths[0]),
			() -> assertTrue(paths[1].startsWith("resources/fs/main/main_ng2.css?t="), paths[1]));
	}

	@Test
	@DisplayName("no active solution or a solution without a sheet has no style sheets; no active solution or an unknown form has no content")
	void nothing() throws Exception
	{
		HeadlessFormTemplateContent none = content(null);
		HeadlessFormTemplateContent active = content(flattened);

		assertAll(() -> assertArrayEquals(new String[0], none.getSolutionStyleSheetPaths()),
			() -> assertArrayEquals(new String[0], active.getSolutionStyleSheetPaths()), () -> assertNull(none.getFormDataJS("orders")),
			() -> assertNull(none.getComponentSpecsJSON("orders")), () -> assertNull(active.getFormDataJS("orders", true)),
			() -> assertNull(active.getComponentSpecsJSON("orders")));
	}
}
