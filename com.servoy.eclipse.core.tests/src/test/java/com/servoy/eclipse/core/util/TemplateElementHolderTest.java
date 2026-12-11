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
package com.servoy.eclipse.core.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

import com.servoy.eclipse.core.tests.utils.CoreTestSolution;
import com.servoy.j2db.persistence.Template;

/**
 * A template, or one element of it, as it is placed from the palette.
 */
class TemplateElementHolderTest
{
	@Test
	void holdersAreEqualForTheSameTemplateAndElement() throws Exception
	{
		Template template = CoreTestSolution.newTemplate("pair", "{}");
		Template other = CoreTestSolution.newTemplate("other", "{}");
		TemplateElementHolder whole = new TemplateElementHolder(template);

		assertEquals(-1, whole.element);
		assertEquals(whole, new TemplateElementHolder(template, -1));
		assertEquals(whole.hashCode(), new TemplateElementHolder(template, -1).hashCode());
		assertNotEquals(whole, new TemplateElementHolder(template, 0));
		assertNotEquals(whole, new TemplateElementHolder(other));
		assertNotEquals(new TemplateElementHolder(null), whole);
		assertEquals(new TemplateElementHolder(null, 2), new TemplateElementHolder(null, 2));
		assertFalse(whole.equals(null));
		assertFalse(whole.equals(template));
	}
}
