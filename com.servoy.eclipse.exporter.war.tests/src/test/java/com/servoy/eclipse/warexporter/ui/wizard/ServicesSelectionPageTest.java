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

class ServicesSelectionPageTest
{
	private final ExportWarModel model = mock(ExportWarModel.class);
	private final SpecProviderState specs = mock(SpecProviderState.class);
	private ServicesSelectionPage page;

	@BeforeEach
	void setUp()
	{
		page = new ServicesSelectionPage(model, specs, "servicespage", "Select services", "Pick them");
		page.webObjectsUsedExplicitlyBySolution = new TreeSet<>(Set.of("used"));
		page.selectedWebObjectsForListCreation = new TreeSet<>(Set.of("used"));
	}

	@Test
	void constructorSetsTitleAndDescription()
	{
		assertAll(
			() -> assertEquals("servicespage", page.getName()),
			() -> assertEquals("Select services", page.getTitle()),
			() -> assertEquals("Pick them", page.getDescription()));
	}

	@Test
	void explicitlyUsedServicesComeFromTheModel()
	{
		Set<String> used = Set.of("s1");
		when(model.getServicesUsedExplicitlyBySolution()).thenReturn(used);
		assertSame(used, page.getWebObjectsExplicitlyUsedBySolution());
	}

	@Test
	void noLastUsedServicesAddNothing()
	{
		page.joinWithLastUsed();
		assertEquals(Set.of("used"), page.selectedWebObjectsForListCreation);
	}

	@Test
	void lastUsedServicesAllUsedBySolutionAddNothing()
	{
		when(model.getServicesToExportWithoutUnderTheHoodOnes()).thenReturn(Set.of("used"));
		page.joinWithLastUsed();
		assertEquals(Set.of("used"), page.selectedWebObjectsForListCreation);
		verify(specs, never()).getWebObjectSpecification("used");
	}

	@Test
	void lastUsedServicesThatStillExistAreAdded()
	{
		when(model.getServicesToExportWithoutUnderTheHoodOnes()).thenReturn(new TreeSet<>(Set.of("used", "extra", "removed")));
		WebObjectSpecification extra = ComponentsSelectionPageTest.spec("extra", "pkg");
		when(specs.getWebObjectSpecification("extra")).thenReturn(extra);
		page.joinWithLastUsed();
		assertEquals(Set.of("used", "extra"), page.selectedWebObjectsForListCreation);
	}

	private void allSpecs()
	{
		WebObjectSpecification[] all = { ComponentsSelectionPageTest.spec("used", "pkg"), ComponentsSelectionPageTest.spec("free",
			"pkg"), ComponentsSelectionPageTest.spec("excluded", "excludedPkg"), ComponentsSelectionPageTest.spec("hood",
				"pkg"), ComponentsSelectionPageTest.spec("$sablo", "sablo"), ComponentsSelectionPageTest.spec("$windowService", "servoyservices") };
		when(specs.getAllWebObjectSpecifications()).thenReturn(all);
		when(model.getPreferencesExcludedDefaultServicePackages()).thenReturn(List.of("excludedPkg"));
		when(model.getServicesNeededUnderTheHoodWithoutSabloServices()).thenReturn(Set.of("hood"));
	}

	@Test
	void availableItemsLeaveOutSabloExcludedUnderTheHoodAndPicked()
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
			() -> assertTrue(page.checkThatAllPickableArePresentIn(Set.of("free", "used"))),
			() -> assertFalse(page.checkThatAllPickableArePresentIn(Set.of("free"))));
	}
}
