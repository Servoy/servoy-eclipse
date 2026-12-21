package com.servoy.eclipse.exporter.apps.war;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.servoy.eclipse.model.war.exporter.AbstractWarExportModel.License;
import com.servoy.j2db.util.xmlxport.IXMLImportUserChannel;

class WarArgumentChestTest
{
	private final ByteArrayOutputStream out = new ByteArrayOutputStream();
	private PrintStream originalOut;

	@BeforeEach
	void captureOut()
	{
		originalOut = System.out;
		System.setOut(new PrintStream(out, true));
	}

	@AfterEach
	void restoreOut()
	{
		System.setOut(originalOut);
	}

	private static WarArgumentChest chest(String... extra)
	{
		List<String> args = new ArrayList<>(Arrays.asList("-s", "sol", "-o", "outdir", "-defaultAdminUser", "admin", "-defaultAdminPassword", "pw"));
		args.addAll(Arrays.asList(extra));
		return new WarArgumentChest(args.toArray(new String[0]));
	}

	@Test
	void defaults()
	{
		WarArgumentChest c = chest();
		assertFalse(c.isInvalid());
		assertTrue(c.isExportActiveSolutionOnly());
		assertEquals("true", c.exportNG2Mode());
		assertEquals("../plugins", c.getPluginLocations());
		assertNull(c.getPlugins());
		assertNull(c.getDrivers());
		assertNull(c.getExcludedPlugins());
		assertNull(c.getExcludedDrivers());
		assertNull(c.getSelectedComponents());
		assertNull(c.getSelectedServices());
		assertNull(c.getExcludedComponentPackages());
		assertNull(c.getExcludedServicePackages());
		assertNull(c.getWarFileName());
		assertNull(c.getWarSettingsFileName());
		assertFalse(c.shouldExportMetadata());
		assertFalse(c.checkMetadataTables());
		assertFalse(c.isExportSampleData());
		assertFalse(c.isExportI18NData());
		assertFalse(c.exportUsers());
		assertFalse(c.isExportAllTablesFromReferencedServers());
		assertEquals(5000, c.getNumberOfSampleDataExported());
		assertEquals("admin", c.getDefaultAdminUser());
		assertEquals("pw", c.getDefaultAdminPassword());
		assertEquals(IXMLImportUserChannel.IMPORT_USER_POLICY_CREATE_U_UPDATE_G, c.getImportUserPolicy());
		assertTrue(c.isOverwriteDeployedDBServerProperties());
		assertFalse(c.isOverwriteDeployedServoyProperties());
		assertNull(c.getAllowDataModelChanges());
		assertTrue(c.getLicenses().isEmpty());
		assertNull(c.getUserHome());
		assertNull(c.getNoneActiveSolutions());
	}

	@Test
	void missingAdminCredentialsAreInvalid()
	{
		WarArgumentChest c = new WarArgumentChest(new String[] { "-s", "sol", "-o", "out" });
		assertTrue(c.isInvalid());
		assertTrue(out.toString().contains("'-defaultAdminUser' and '-defaultAdminPassword' are required"));
	}

	@Test
	void passwordIsMaskedInPrintedArguments()
	{
		chest();
		String printed = out.toString();
		assertTrue(printed.contains("defaultAdminPassword=*********"), printed);
		assertFalse(printed.contains("defaultAdminPassword=pw"), printed);
		assertTrue(printed.contains("defaultAdminUser=admin"), printed);
	}

	@Test
	void valueOptionsAreRead()
	{
		WarArgumentChest c = chest("-pfw", "props.file", "-pi", "p1.jar p2.jar", "-excludePlugins", "p3.jar", "-d", "d1.jar", "-excludeDrivers", "d2.jar",
			"-pluginLocations", "/abs/plugins", "-warFileName", "my.war", "-nas", "sa sb", "-userHomeDirectory", "/home/x", "-contextFileName", "ctx.xml",
			"-webXmlFileName", "web.xml", "-log4jConfigurationFile", "log4j.xml");
		assertFalse(c.isInvalid());
		assertEquals("props.file", c.getWarSettingsFileName());
		assertEquals("p1.jar p2.jar", c.getPlugins());
		assertEquals("p3.jar", c.getExcludedPlugins());
		assertEquals("d1.jar", c.getDrivers());
		assertEquals("d2.jar", c.getExcludedDrivers());
		assertEquals("/abs/plugins", c.getPluginLocations());
		assertEquals("my.war", c.getWarFileName());
		assertEquals("sa sb", c.getNoneActiveSolutions());
		assertEquals("/home/x", c.getUserHome());
		assertEquals("ctx.xml", c.getTomcatContextXMLFileName());
		assertEquals("web.xml", c.getWebXMLFileName());
		assertEquals("log4j.xml", c.getLog4jConfigurationFile());
	}

	@Test
	void componentAndServiceSelections()
	{
		WarArgumentChest c = chest("-crefs", "c1 c2", "-srefs", "all", "-excludeComponentPkgs", "pkgA", "-excludeServicePkgs", "pkgB");
		assertEquals("c1 c2", c.getSelectedComponents());
		assertEquals("all", c.getSelectedServices());
		assertEquals("pkgA", c.getExcludedComponentPackages());
		assertEquals("pkgB", c.getExcludedServicePackages());
	}

	@Test
	void valueOptionsWithoutValueAreInvalid()
	{
		assertTrue(chest("-pfw").isInvalid());
		assertTrue(chest("-pi").isInvalid());
		assertTrue(chest("-d").isInvalid());
	}

	@ParameterizedTest
	@CsvSource({ "false,false", "true,true", "no,false" })
	void activeFlag(String value, boolean expected)
	{
		assertEquals(expected, chest("-active", value).isExportActiveSolutionOnly());
	}

	@Test
	void ng2ModeIsRead()
	{
		assertEquals("sourcemaps", chest("-ng2", "sourcemaps").exportNG2Mode());
	}

	@Test
	void exportFlags()
	{
		WarArgumentChest c = chest("-md", "-checkmd", "-sd", "-sdcount", "12", "-i18n", "-users", "-tables");
		assertTrue(c.shouldExportMetadata());
		assertTrue(c.checkMetadataTables());
		assertTrue(c.isExportSampleData());
		assertEquals(12, c.getNumberOfSampleDataExported());
		assertTrue(c.isExportI18NData());
		assertTrue(c.exportUsers());
		assertTrue(c.isExportAllTablesFromReferencedServers());
	}

	@Test
	void importAndPropertyFlags()
	{
		WarArgumentChest c = chest("-overrideSequenceTypes", "-overwriteGroups", "-allowSQLKeywords", "-stopOnDataModelChanges", "-insertNewI18NKeysOnly",
			"-overrideDefaultValues", "-addUsersToAdminGroup", "-updateSequences", "-upgradeRepository", "-createTomcatContextXML", "-precompressBrotli",
			"-precompressGzip", "-injectTomcatPrecompressed", "-clearReferencesStatic", "-clearReferencesStopThreads", "-clearReferencesStopTimerThreads",
			"-antiResourceLocking", "-useAsRealAdminUser", "-doNotOverwriteDBServerProperties", "-overwriteAllProperties", "-skipDatabaseViewsUpdate",
			"-importUserPolicy", "2");
		assertTrue(c.isOverrideSequenceTypes());
		assertTrue(c.isOverwriteGroups());
		assertTrue(c.isAllowSQLKeywords());
		assertTrue(c.isStopOnAllowDataModelChanges());
		assertTrue(c.isInsertNewI18NKeysOnly());
		assertTrue(c.isOverrideDefaultValues());
		assertTrue(c.isAddUsersToAdminGroup());
		assertTrue(c.isUpdateSequences());
		assertTrue(c.automaticallyUpdateRepository());
		assertTrue(c.isCreateTomcatContextXML());
		assertTrue(c.isPrecompressBrotli());
		assertTrue(c.isPrecompressGzip());
		assertTrue(c.isInjectTomcatPrecompressed());
		assertTrue(c.isClearReferencesStatic());
		assertTrue(c.isClearReferencesStopThreads());
		assertTrue(c.isClearReferencesStopTimerThreads());
		assertTrue(c.isAntiResourceLocking());
		assertTrue(c.isUseAsRealAdminUser());
		assertFalse(c.isOverwriteDeployedDBServerProperties());
		assertTrue(c.isOverwriteDeployedServoyProperties());
		assertTrue(c.skipDatabaseViewsUpdate());
		assertEquals(2, c.getImportUserPolicy());
	}

	@Test
	void unsetFlagsAreFalse()
	{
		WarArgumentChest c = chest();
		assertFalse(c.isOverrideSequenceTypes());
		assertFalse(c.isOverwriteGroups());
		assertFalse(c.isAllowSQLKeywords());
		assertFalse(c.isStopOnAllowDataModelChanges());
		assertFalse(c.isInsertNewI18NKeysOnly());
		assertFalse(c.isOverrideDefaultValues());
		assertFalse(c.isAddUsersToAdminGroup());
		assertFalse(c.isUpdateSequences());
		assertFalse(c.automaticallyUpdateRepository());
		assertFalse(c.isCreateTomcatContextXML());
		assertFalse(c.isPrecompressBrotli());
		assertFalse(c.isPrecompressGzip());
		assertFalse(c.isInjectTomcatPrecompressed());
		assertFalse(c.isClearReferencesStatic());
		assertFalse(c.isClearReferencesStopThreads());
		assertFalse(c.isClearReferencesStopTimerThreads());
		assertFalse(c.isAntiResourceLocking());
		assertFalse(c.isUseAsRealAdminUser());
		assertFalse(c.skipDatabaseViewsUpdate());
	}

	@Test
	void allowDataModelChangesVariants()
	{
		assertEquals("srvA,srvB", chest("-allowDataModelChanges", "srvA srvB").getAllowDataModelChanges());
	}

	@Test
	void singleLicense()
	{
		WarArgumentChest c = chest("-license.company_name", "Acme", "-license.code", "CODE1", "-license.licenses", "5");
		assertEquals(1, c.getLicenses().size());
		License l = c.getLicenses().get("CODE1");
		assertEquals("Acme", l.getCompanyKey());
		assertEquals("CODE1", l.getCode());
		assertEquals("5", l.getNumberOfLicenses());
	}

	@Test
	void singleLicenseMissingPartIsSkipped()
	{
		WarArgumentChest c = chest("-license.company_name", "Acme", "-license.code", "CODE1");
		assertTrue(c.getLicenses().isEmpty());
	}

	@Test
	void numberedLicenses()
	{
		WarArgumentChest c = chest("-license.1.company_name", "A", "-license.1.code", "C1", "-license.1.licenses", "1", "-license.2.company_name", "B",
			"-license.2.code", "C2", "-license.2.licenses", "SERVER");
		assertEquals(2, c.getLicenses().size());
		assertEquals("B", c.getLicenses().get("C2").getCompanyKey());
		assertEquals("SERVER", c.getLicenses().get("C2").getNumberOfLicenses());
	}

	@Test
	void numberedLicensesStopAtFirstIncomplete()
	{
		WarArgumentChest c = chest("-license.1.company_name", "A", "-license.1.code", "C1", "-license.1.licenses", "1", "-license.2.company_name", "B");
		assertEquals(1, c.getLicenses().size());
		assertTrue(c.getLicenses().containsKey("C1"));
	}

	@Test
	void licensesListSimpleAndQuoted()
	{
		WarArgumentChest c = chest("-licenses", "Acme 5 CODE1, \"Big Co\" 7 CODE2");
		assertEquals(2, c.getLicenses().size());
		assertEquals("Acme", c.getLicenses().get("CODE1").getCompanyKey());
		assertEquals("5", c.getLicenses().get("CODE1").getNumberOfLicenses());
		assertEquals("Big Co", c.getLicenses().get("CODE2").getCompanyKey());
		assertEquals("7", c.getLicenses().get("CODE2").getNumberOfLicenses());
	}

	@Test
	void licensesListWithBadEntryIsSkipped()
	{
		WarArgumentChest c = chest("-licenses", "bad entry, Acme 5 CODE1");
		assertEquals(1, c.getLicenses().size());
		assertTrue(c.getLicenses().containsKey("CODE1"));
	}

	@Test
	void helpMessageListsOptions()
	{
		String help = chest().getHelpMessage();
		for (String option : new String[] { "-active", "-pfw", "-excludeDrivers", "-excludePlugins", "-nas", "-pluginLocations", "-crefs", "-srefs", "-warFileName", "-overwriteGroups", "-importUserPolicy", "-precompressBrotli", "-ng2", "-defaultAdminUser", "-defaultAdminPassword", "-license.company_name", "EXIT codes" })
		{
			assertTrue(help.contains(option), option);
		}
	}
}
