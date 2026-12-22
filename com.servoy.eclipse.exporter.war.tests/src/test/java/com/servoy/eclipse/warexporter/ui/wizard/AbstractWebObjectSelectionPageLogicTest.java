package com.servoy.eclipse.warexporter.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class AbstractWebObjectSelectionPageLogicTest
{
	private final Set<String> used = Set.of("used");

	@Test
	void selectionWithoutSolutionObjectsCanBeRemoved()
	{
		assertTrue(AbstractWebObjectSelectionPageLogic.canRemove(new String[] { "extra" }, used));
	}

	@Test
	void selectionWithASolutionObjectCannotBeRemoved()
	{
		assertFalse(AbstractWebObjectSelectionPageLogic.canRemove(new String[] { "extra", "used" }, used));
	}

	@Test
	void emptySelectionCannotBeRemoved()
	{
		assertFalse(AbstractWebObjectSelectionPageLogic.canRemove(new String[0], used));
	}

	@Test
	void removableSelectionLeavesOutSolutionObjects()
	{
		assertEquals(List.of("b", "a"), AbstractWebObjectSelectionPageLogic.removableSelection(new String[] { "b", "used", "a" }, used));
	}

	@Test
	void sortedReturnsASortedCopy()
	{
		String[] items = { "c", "a", "b" };
		assertArrayEquals(new String[] { "a", "b", "c" }, AbstractWebObjectSelectionPageLogic.sorted(items));
		assertArrayEquals(new String[] { "c", "a", "b" }, items);
	}

	@Test
	void mergeSortedJoinsBothLists()
	{
		assertArrayEquals(new String[] { "a", "b", "c", "d" },
			AbstractWebObjectSelectionPageLogic.mergeSorted(new String[] { "d", "b" }, new String[] { "c", "a" }));
	}

	@Test
	void allPickablePresentIsDetected()
	{
		assertTrue(AbstractWebObjectSelectionPageLogic.allPickablePresentIn(Set.of("a", "b"), Set.of("a", "b", "c")));
		assertFalse(AbstractWebObjectSelectionPageLogic.allPickablePresentIn(Set.of("a", "x"), Set.of("a", "b")));
	}
}
