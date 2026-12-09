package com.servoy.eclipse.cypress.actions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;


import org.eclipse.ui.console.IConsole;
import org.eclipse.ui.console.MessageConsole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

@DisplayName("CypressConsoleUtil")
public class CypressConsoleUtilTest {

	@Nested
	@DisplayName("class structure")
	class ClassStructure {	}

	@Nested
	@DisplayName("getConsoleName")
	class GetConsoleName {
		@Test
		@DisplayName("returns non-null value")
		void returnsNonNull() {
			assertNotNull(CypressConsoleUtil.getConsoleName());
		}

		@Test
		@DisplayName("returns 'Cypress Form Tests'")
		void returnsExpectedName() {
			assertEquals("Cypress Form Tests", CypressConsoleUtil.getConsoleName());
		}

		@Test
		@DisplayName("CONSOLE_NAME constant matches getConsoleName()")
		void constantMatchesGetter() {
			assertEquals(CypressConsoleUtil.CONSOLE_NAME, CypressConsoleUtil.getConsoleName());
		}

		@Test
		@DisplayName("console name is not empty")
		void isNotEmpty() {
			assertFalse(CypressConsoleUtil.getConsoleName().isEmpty());
		}
	}

	// isMatchingConsole is tested in CypressConsoleUtilIntegrationTest
	// because MessageConsole cannot be instantiated without a running ConsolePlugin.
}

