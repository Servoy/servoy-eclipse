package com.servoy.eclipse.exporter.mobile.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class MediaOrderPageLogicTest
{
	private static List<String> media()
	{
		return new ArrayList<>(List.of("a", "b", "c", "d"));
	}

	@Test
	void unsortedSelectionMovesUpTogether()
	{
		List<String> input = media();
		assertTrue(MediaOrderPageLogic.moveUp(input, new int[] { 3, 1 }));
		assertEquals(List.of("b", "a", "d", "c"), input);
	}

	@Test
	void selectionAtTheTopDoesNotMoveUp()
	{
		List<String> input = media();
		assertFalse(MediaOrderPageLogic.moveUp(input, new int[] { 2, 0 }));
		assertEquals(media(), input);
	}

	@Test
	void unsortedSelectionMovesDownTogether()
	{
		List<String> input = media();
		assertTrue(MediaOrderPageLogic.moveDown(input, new int[] { 2, 0 }));
		assertEquals(List.of("b", "a", "d", "c"), input);
	}

	@Test
	void selectionAtTheBottomDoesNotMoveDown()
	{
		List<String> input = media();
		assertFalse(MediaOrderPageLogic.moveDown(input, new int[] { 3, 1 }));
		assertAll(() -> assertEquals(media(), input));
	}
}
