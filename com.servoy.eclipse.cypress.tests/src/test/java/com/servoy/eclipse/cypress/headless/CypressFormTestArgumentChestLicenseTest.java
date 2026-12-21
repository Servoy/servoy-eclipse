package com.servoy.eclipse.cypress.headless;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.war.exporter.AbstractWarExportModel.License;

/** The client license arguments of {@link CypressFormTestArgumentChest}, which use the WAR exporter's syntax. */
class CypressFormTestArgumentChestLicenseTest
{
	private static CypressFormTestArgumentChest parse(String... licenseArgs)
	{
		String[] all = new String[licenseArgs.length + 4];
		all[0] = "-s";
		all[1] = "sol";
		all[2] = "-o";
		all[3] = "out";
		System.arraycopy(licenseArgs, 0, all, 4, licenseArgs.length);
		return new CypressFormTestArgumentChest(all);
	}

	private static List<String> describe(List<License> licenses)
	{
		return licenses.stream().map(l -> l.getCompanyKey() + "|" + l.getCode() + "|" + l.getNumberOfLicenses()).toList();
	}

	@Test
	void withoutLicenseArguments_thereAreNoLicenses()
	{
		CypressFormTestArgumentChest chest = parse();
		assertTrue(chest.getLicenses().isEmpty());
		assertFalse(chest.isInvalid());
	}

	@Test
	void singleLicense_isParsed()
	{
		CypressFormTestArgumentChest chest = parse("-license.company_name", "ACME", "-license.code", "AAAA-BBBB-CCCC-DDDD", "-license.licenses", "SERVER");
		assertEquals(List.of("ACME|AAAA-BBBB-CCCC-DDDD|SERVER"), describe(chest.getLicenses()));
		assertFalse(chest.isInvalid());
	}

	@Test
	void numberedLicenses_areParsedInOrderUntilTheFirstGap()
	{
		CypressFormTestArgumentChest chest = parse("-license.1.company_name", "One", "-license.1.code", "C1", "-license.1.licenses", "5",
			"-license.2.company_name", "Two", "-license.2.code", "C2", "-license.2.licenses", "10", "-license.4.company_name", "Four",
			"-license.4.code", "C4", "-license.4.licenses", "1");
		assertEquals(List.of("One|C1|5", "Two|C2|10"), describe(chest.getLicenses()));
	}

	@Test
	void licenseWithAMissingPart_isSkippedAndMakesTheArgumentsInvalid()
	{
		CypressFormTestArgumentChest chest = parse("-license.company_name", "ACME", "-license.licenses", "5");
		assertTrue(chest.getLicenses().isEmpty());
		assertTrue(chest.isInvalid());
	}

	@Test
	void numberedLicenseWithAMissingPart_isSkippedButTheOthersStay()
	{
		CypressFormTestArgumentChest chest = parse("-license.1.company_name", "One", "-license.1.code", "C1", "-license.2.company_name", "Two",
			"-license.2.code", "C2", "-license.2.licenses", "3");
		assertEquals(List.of("Two|C2|3"), describe(chest.getLicenses()));
		assertTrue(chest.isInvalid());
	}

	@Test
	void helpMessage_documentsTheLicenseArguments()
	{
		String help = parse().getHelpMessage();
		assertTrue(help.contains("-license.company_name <name> -license.code <code> -license.licenses <count|SERVER>"), help);
		assertTrue(help.contains("use -license.<i>.* for multiple licenses"), help);
	}
}
