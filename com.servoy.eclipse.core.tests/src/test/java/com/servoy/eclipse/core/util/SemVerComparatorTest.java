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
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Comparing semantic versions of web packages: the numbers part by part (a missing part is 0), then a version without a qualifier after
 * the same version with one.
 */
class SemVerComparatorTest
{
	@Test
	void theNumbersAreComparedPartByPart()
	{
		assertTrue(SemVerComparator.compare("1.10.0", "1.9.0") > 0, "10 is more than 9, not less as text");
		assertTrue(SemVerComparator.compare("2.0.0", "10.0.0") < 0);
		assertEquals(0, SemVerComparator.compare("1.2", "1.2.0"), "a missing part is 0");
		assertTrue(SemVerComparator.compare("1.2.1", "1.2") > 0);
		assertTrue(SemVerComparator.compare("1.2", "1.2.1") < 0);
	}

	@Test
	void aReleaseComesAfterItsPrerelease()
	{
		assertTrue(SemVerComparator.compare("1.2.0", "1.2.0-beta") > 0);
		assertTrue(SemVerComparator.compare("1.2.0-beta", "1.2.0") < 0);
		assertTrue(SemVerComparator.compare("1.2.0-beta", "1.2.0-alpha") > 0);
		assertEquals(0, SemVerComparator.compare("1.2.0-rc1", "1.2.0-rc1"));
		assertTrue(SemVerComparator.compare("1.3.0-alpha", "1.2.0") > 0, "the numbers go first");
	}

	@Test
	void aPartThatIsNoNumberIsComparedAsText()
	{
		assertTrue(SemVerComparator.compare("1.x.0", "1.y.0") < 0);
		assertEquals(0, SemVerComparator.compare("1.x", "1.x"));
	}
}
