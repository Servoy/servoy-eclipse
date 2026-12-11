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
package com.servoy.eclipse.core.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.servoy.j2db.util.UUID;

/**
 * The editor input of the Servoy Package Manager: there is one package manager editor, whatever the solution.
 */
class WebPackageManagerEditorInputTest
{
	@Test
	void thePackageManagerIsOneEditorForAllSolutions()
	{
		WebPackageManagerEditorInput input = new WebPackageManagerEditorInput("crm");

		assertEquals("crm", input.getSolutionName());
		assertEquals("Servoy Package Manager", input.getName());
		assertEquals("Servoy Package Manager", input.getToolTipText());
		assertTrue(input.exists());
		assertNull(input.getPersistable());
		assertNull(input.getImageDescriptor());
		assertNull(input.getAdapter(String.class));
		assertTrue(input.equals(new WebPackageManagerEditorInput("other")));
		assertFalse(input.equals(new PersistEditorInput("orders", "crm", UUID.randomUUID())));
		assertFalse(input.equals("Servoy Package Manager"));
	}
}
