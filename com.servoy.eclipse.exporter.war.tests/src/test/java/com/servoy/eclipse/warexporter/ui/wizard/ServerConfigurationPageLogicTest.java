package com.servoy.eclipse.warexporter.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.SortedSet;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.servoy.j2db.persistence.ServerConfig;

class ServerConfigurationPageLogicTest
{
	private final SortedSet<String> selected = new TreeSet<>(java.util.List.of("crm", "example", "repository_server"));

	@Test
	void nextServerIsTheFollowingSelectedOne()
	{
		assertEquals("example", ServerConfigurationPageLogic.nextServerName(selected, "crm"));
	}

	@Test
	void lastServerHasNoNext()
	{
		assertNull(ServerConfigurationPageLogic.nextServerName(selected, "repository_server"));
	}

	@Test
	void unselectedServerHasNoNext()
	{
		assertNull(ServerConfigurationPageLogic.nextServerName(selected, "other"));
	}

	@ParameterizedTest
	@CsvSource({ ServerConfig.CONNECTION_EXCEPTION_VALIDATION + ",false", ServerConfig.CONNECTION_METADATA_VALIDATION +
		",false", ServerConfig.CONNECTION_QUERY_VALIDATION + ",true", ServerConfig.CONNECTION_DRIVER_VALIDATION + ",false" })
	void knownValidationTypeSetsTypeAndQueryField(int type, boolean queryEnabled)
	{
		assertEquals(new ServerConfigurationPageLogic.ValidationTypeChoice(type, Boolean.valueOf(queryEnabled)),
			ServerConfigurationPageLogic.validationTypeFor(ServerConfig.getConnectionValidationTypeAsString(type)));
	}

	@Test
	void unknownValidationTypeGivesTheDefaultAndLeavesTheQueryField()
	{
		assertEquals(new ServerConfigurationPageLogic.ValidationTypeChoice(ServerConfig.VALIDATION_TYPE_DEFAULT, null),
			ServerConfigurationPageLogic.validationTypeFor("no such type"));
	}

	@Test
	void defaultUrlPointsToALocalPostgresDatabaseOfTheServerName()
	{
		assertEquals("jdbc:postgresql://localhost:5432/crm", ServerConfigurationPageLogic.defaultUrl("crm"));
	}
}
