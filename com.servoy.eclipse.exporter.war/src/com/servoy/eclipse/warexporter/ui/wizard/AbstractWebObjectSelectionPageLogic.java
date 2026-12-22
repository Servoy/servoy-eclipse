package com.servoy.eclipse.warexporter.ui.wizard;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

final class AbstractWebObjectSelectionPageLogic
{
	private AbstractWebObjectSelectionPageLogic()
	{
	}

	static boolean canRemove(String[] selection, Set<String> webObjectsUsedExplicitlyBySolution)
	{
		return selection.length > 0 && Collections.disjoint(webObjectsUsedExplicitlyBySolution, Arrays.asList(selection));
	}

	static List<String> removableSelection(String[] selection, Set<String> webObjectsUsedExplicitlyBySolution)
	{
		return Arrays.stream(selection).filter(name -> !webObjectsUsedExplicitlyBySolution.contains(name)).collect(Collectors.toList());
	}

	static String[] sorted(String[] items)
	{
		String[] copy = items.clone();
		Arrays.sort(copy);
		return copy;
	}

	static String[] mergeSorted(String[] selected, String[] available)
	{
		String[] merged = Arrays.copyOf(selected, selected.length + available.length);
		System.arraycopy(available, 0, merged, selected.length, available.length);
		Arrays.sort(merged);
		return merged;
	}

	static boolean allPickablePresentIn(Set<String> pickable, Set<String> exportedList)
	{
		return pickable.stream().noneMatch((item) -> !exportedList.contains(item));
	}
}
