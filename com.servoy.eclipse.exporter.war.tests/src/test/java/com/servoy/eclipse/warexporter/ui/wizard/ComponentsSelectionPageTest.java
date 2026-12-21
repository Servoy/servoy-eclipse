package com.servoy.eclipse.warexporter.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebObjectSpecification;

import com.servoy.eclipse.warexporter.export.ExportWarModel;

class ComponentsSelectionPageTest
{
	private final ExportWarModel model = mock(ExportWarModel.class);
	private final SpecProviderState specs = mock(SpecProviderState.class);
	private ComponentsSelectionPage page;

	@BeforeEach
	void setUp()
	{
		page = new ComponentsSelectionPage(model, specs, "componentspage", "Select components", "Pick them");
		page.webObjectsUsedExplicitlyBySolution = new TreeSet<>(Set.of("used"));
		page.selectedWebObjectsForListCreation = new TreeSet<>(Set.of("used"));
	}

	static WebObjectSpecification spec(String name, String packageName)
	{
		WebObjectSpecification spec = mock(WebObjectSpecification.class);
		when(spec.getName()).thenReturn(name);
		when(spec.getPackageName()).thenReturn(packageName);
		return spec;
	}

	@Test
	void constructorSetsTitleAndDescription()
	{
		assertAll(
			() -> assertEquals("componentspage", page.getName()),
			() -> assertEquals("Select components", page.getTitle()),
			() -> assertEquals("Pick them", page.getDescription()));
	}

	@Test
	void explicitlyUsedComponentsComeFromTheModel()
	{
		Set<String> used = Set.of("a", "b");
		when(model.getComponentsUsedExplicitlyBySolution()).thenReturn(used);
		assertSame(used, page.getWebObjectsExplicitlyUsedBySolution());
	}

	@Test
	void noLastUsedComponentsAddNothing()
	{
		page.joinWithLastUsed();
		assertEquals(Set.of("used"), page.selectedWebObjectsForListCreation);
	}

	@Test
	void lastUsedComponentsAllUsedBySolutionAddNothing()
	{
		when(model.getComponentsToExportWithoutUnderTheHoodOnes()).thenReturn(Set.of("used"));
		page.joinWithLastUsed();
		assertEquals(Set.of("used"), page.selectedWebObjectsForListCreation);
		verify(specs, never()).getWebObjectSpecification("used");
	}

	@Test
	void lastUsedComponentsThatStillExistAreAdded()
	{
		when(model.getComponentsToExportWithoutUnderTheHoodOnes()).thenReturn(new TreeSet<>(Set.of("used", "extra", "removed")));
		WebObjectSpecification extra = spec("extra", "pkg");
		when(specs.getWebObjectSpecification("extra")).thenReturn(extra);
		page.joinWithLastUsed();
		assertEquals(Set.of("used", "extra"), page.selectedWebObjectsForListCreation);
	}

	private void allSpecs()
	{
		WebObjectSpecification[] all = { spec("used", "pkg"), spec("free", "pkg"), spec("excluded", "excludedPkg"), spec("hood", "pkg") };
		when(specs.getAllWebObjectSpecifications()).thenReturn(all);
		when(model.getPreferencesExcludedDefaultComponentPackages()).thenReturn(List.of("excludedPkg"));
		when(model.getComponentsNeededUnderTheHood()).thenReturn(Set.of("hood"));
	}

	@Test
	void availableItemsLeaveOutExcludedUnderTheHoodAndPicked()
	{
		allSpecs();
		assertEquals(Set.of("free"), page.getAvailableItems(false));
	}

	@Test
	void availableItemsCanIncludeThePickedOnes()
	{
		allSpecs();
		assertEquals(Set.of("free", "used"), page.getAvailableItems(true));
	}

	@Test
	void allPickableExportedIsDetected()
	{
		allSpecs();
		assertAll(
			() -> assertTrue(page.checkThatAllPickableArePresentIn(Set.of("free", "used", "hood"))),
			() -> assertFalse(page.checkThatAllPickableArePresentIn(Set.of("used"))));
	}
}
