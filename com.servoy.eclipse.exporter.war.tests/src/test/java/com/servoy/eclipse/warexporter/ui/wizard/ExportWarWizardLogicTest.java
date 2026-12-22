package com.servoy.eclipse.warexporter.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.model.war.exporter.AbstractWarExportModel.License;
import com.servoy.eclipse.warexporter.export.ExportWarModel;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.Pair;

class ExportWarWizardLogicTest
{
	@TempDir
	Path tmp;

	@Test
	void nonActiveSolutionsDialogOnlyWhenExportingThemAndNotAskedYet()
	{
		assertAll(
			() -> assertTrue(ExportWarWizardLogic.nonActiveSolutionsDialogPending(true, true)),
			() -> assertFalse(ExportWarWizardLogic.nonActiveSolutionsDialogPending(true, false)),
			() -> assertFalse(ExportWarWizardLogic.nonActiveSolutionsDialogPending(false, true)));
	}

	@Test
	void availableWebObjectsInEitherListAreDetected()
	{
		assertAll(
			() -> assertTrue(ExportWarWizardLogic.hasAvailableWebObjects(new String[] { "c" }, new String[0])),
			() -> assertTrue(ExportWarWizardLogic.hasAvailableWebObjects(new String[0], new String[] { "s" })),
			() -> assertFalse(ExportWarWizardLogic.hasAvailableWebObjects(new String[0], new String[0])));
	}

	@Nested
	class PropertiesLicense
	{
		@Test
		void noOrShortResultNeedsNothing()
		{
			assertAll(
				() -> assertEquals(ExportWarWizardLogic.PropertiesLicenseStep.NONE, ExportWarWizardLogic.propertiesLicenseStep(null)),
				() -> assertEquals(ExportWarWizardLogic.PropertiesLicenseStep.NONE,
					ExportWarWizardLogic.propertiesLicenseStep(new Object[] { Boolean.FALSE, "C" })));
		}

		@Test
		void falseResultIsInvalid()
		{
			assertEquals(ExportWarWizardLogic.PropertiesLicenseStep.INVALID,
				ExportWarWizardLogic.propertiesLicenseStep(new Object[] { Boolean.FALSE, "C", null }));
		}

		@Test
		void trueResultIsAutoUpgraded()
		{
			assertEquals(ExportWarWizardLogic.PropertiesLicenseStep.AUTO_UPGRADED,
				ExportWarWizardLogic.propertiesLicenseStep(new Object[] { Boolean.TRUE, "C", "D" }));
		}

		@Test
		void invalidMessageAppendsTheReasonWhenGiven()
		{
			assertAll(
				() -> assertEquals("License code 'C' defined in the selected properties file is invalid. Expired.",
					ExportWarWizardLogic.invalidPropertiesLicenseMessage(new Object[] { Boolean.FALSE, "C", " Expired." })),
				() -> assertEquals("License code 'C' defined in the selected properties file is invalid.",
					ExportWarWizardLogic.invalidPropertiesLicenseMessage(new Object[] { Boolean.FALSE, "C", null })));
		}

		@Test
		void autoUpgradedMessageNamesBothCodesAndTheFile()
		{
			assertEquals(
				"License code 'C' was auto upgraded to 'D'. The export contains the new license code, but the changes could not be written to the selected properties file. Please adjust the 'my.properties' file manually.",
				ExportWarWizardLogic.autoUpgradedPropertiesLicenseMessage(new Object[] { Boolean.TRUE, "C", "D" }, "my.properties"));
		}

		@Test
		void notUpgradableMessageNamesTheCode()
		{
			assertEquals("License C is not valid and cannot be auto upgraded.", ExportWarWizardLogic.notUpgradableLicenseMessage("C"));
		}
	}

	@Nested
	class Plugins
	{
		@Test
		void missingConverterOrValidatorIsDetected()
		{
			assertAll(
				() -> assertTrue(ExportWarWizardLogic.missingConvertersOrValidators(List.of("converters.jar"))),
				() -> assertTrue(ExportWarWizardLogic.missingConvertersOrValidators(List.of("default_validators.jar"))),
				() -> assertFalse(ExportWarWizardLogic.missingConvertersOrValidators(List.of("converters.jar", "default_validators.jar"))));
		}

		@Test
		void convertersAndValidatorsAreAddedOnce()
		{
			List<String> plugins = new ArrayList<>(List.of("default_validators.jar"));
			ExportWarWizardLogic.addConvertersAndValidators(plugins);
			assertEquals(List.of("default_validators.jar", "converters.jar"), plugins);
		}

		@Test
		void presentConverterIsNotAddedAgain()
		{
			List<String> plugins = new ArrayList<>(List.of("converters.jar"));
			ExportWarWizardLogic.addConvertersAndValidators(plugins);
			assertEquals(List.of("converters.jar", "default_validators.jar"), plugins);
		}

		@Test
		void bothMissingAreAddedInOrder()
		{
			List<String> plugins = new ArrayList<>();
			ExportWarWizardLogic.addConvertersAndValidators(plugins);
			assertEquals(List.of("converters.jar", "default_validators.jar"), plugins);
		}

		@Test
		void jasperReportsAddsItsMissingRequiredPlugins()
		{
			List<String> plugins = new ArrayList<>(List.of("servoy_jasperreports.jar", "pdf_output.jar"));
			ExportWarWizardLogic.addJasperReportsRequiredPlugins(plugins);
			assertEquals(List.of("servoy_jasperreports.jar", "pdf_output.jar", "images.jar", "jakarta-poi.jar"), plugins);
		}

		@Test
		void withoutJasperReportsNothingIsAdded()
		{
			List<String> plugins = new ArrayList<>(List.of("images.jar"));
			ExportWarWizardLogic.addJasperReportsRequiredPlugins(plugins);
			assertEquals(List.of("images.jar"), plugins);
		}
	}

	@Nested
	class CheckAndAutoUpgradeLicenses
	{
		private final IApplicationServerSingleton server = mock(IApplicationServerSingleton.class);
		private final ExportWarModel model = mock(ExportWarModel.class);
		private final License license = new License("Comp", "CODE-1", "5");
		private final List<String> errors = new ArrayList<>();

		private String check()
		{
			return ExportWarWizardLogic.checkAndAutoUpgradeLicenses(List.of(license), server, model, errors::add);
		}

		@Test
		void validLicenseIsNotUpgraded()
		{
			when(server.checkClientLicense("Comp", "CODE-1", "5")).thenReturn(true);
			assertNull(check());
			verify(server, never()).upgradeLicense(anyString(), anyString(), anyString());
		}

		@Test
		void noUpgradeAnswerGivesTheCodeWithoutError()
		{
			assertAll(
				() -> assertEquals("CODE-1", check()),
				() -> assertEquals(List.of(), errors));
		}

		@Test
		void refusedUpgradeReportsTheReason()
		{
			when(server.upgradeLicense("Comp", "CODE-1", "5")).thenReturn(new Pair<>(Boolean.FALSE, "expired"));
			assertAll(
				() -> assertEquals("CODE-1", check()),
				() -> assertEquals(List.of("License CODE-1 error: expired"), errors));
		}

		@Test
		void upgradeToANewCodeReplacesIt()
		{
			when(server.upgradeLicense("Comp", "CODE-1", "5")).thenReturn(new Pair<>(Boolean.TRUE, "CODE-2"));
			assertNull(check());
			verify(model).replaceLicenseCode(license, "CODE-2");
		}

		@Test
		void upgradeToTheSameCodeReplacesNothing()
		{
			when(server.upgradeLicense("Comp", "CODE-1", "5")).thenReturn(new Pair<>(Boolean.TRUE, "CODE-1"));
			assertNull(check());
			verify(model, never()).replaceLicenseCode(any(), anyString());
		}
	}

	@Nested
	class CommandLinePropertiesFile
	{
		@Test
		void existingPreviousLocationIsTheFilterPath()
		{
			assertEquals(tmp.toFile().getAbsolutePath(), ExportWarWizardLogic.propertiesSaveDialogFilterPath(tmp.toString()));
		}

		@Test
		void missingOrUnknownPreviousLocationGivesNoFilterPath()
		{
			assertAll(
				() -> assertNull(ExportWarWizardLogic.propertiesSaveDialogFilterPath(null)),
				() -> assertNull(ExportWarWizardLogic.propertiesSaveDialogFilterPath(tmp.resolve("gone").toString())));
		}

		@Test
		void chosenPathIsUsed() throws IOException
		{
			Path chosen = Files.writeString(tmp.resolve("servoy.properties"), "");
			assertEquals(chosen.toString(), ExportWarWizardLogic.commandLinePropertiesFile(chosen.toString()));
		}

		@Test
		void cancelledDialogFallsBackToTheDefaultName()
		{
			assertEquals("servoy.properties", ExportWarWizardLogic.commandLinePropertiesFile(null));
		}
	}
}
