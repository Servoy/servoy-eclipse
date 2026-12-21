package com.servoy.eclipse.cypress.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.servoy.eclipse.cypress.actions.CypressTestResult.TestStatus;

/** The fallbacks of {@link CypressOutputParser#extractErrorSummary} when no line looks like an error or assertion. */
class CypressOutputParserSummaryFallbackTest
{
	@Test
	void errorWithoutAnErrorLine_usesTheFirstNonBlankLine()
	{
		assertEquals("Cypress could not start", CypressOutputParser.extractErrorSummary("\n  \nCypress could not start\nsecond", TestStatus.ERROR));
	}

	@Test
	void errorWithoutAnErrorLine_cutsALongFirstLineAt200Characters()
	{
		String first = "x".repeat(250);
		assertEquals("x".repeat(200) + "...", CypressOutputParser.extractErrorSummary(first + "\nmore", TestStatus.ERROR));
	}

	@Test
	void errorLinesStartingWithWarningsNumbersOrLearnMore_areSkipped()
	{
		String output = "Warning: Error in config\n1. Error one\nLearn more: Error docs\n> real Error here";
		assertEquals("> real Error here", CypressOutputParser.extractErrorSummary(output, TestStatus.ERROR));
	}

	@Test
	void failureWithANonAssertionLineAfterTheMarker_mentioningAFailure_usesThatLine()
	{
		String output = "Some tests failed:\n----\n2 failing in orders";
		assertEquals("2 failing in orders", CypressOutputParser.extractErrorSummary(output, TestStatus.FAILED));
	}

	@Test
	void failureWithALongFailingLineAfterTheMarker_isCut()
	{
		String line = "failing " + "y".repeat(250);
		String summary = CypressOutputParser.extractErrorSummary("Some tests failed:\n" + line, TestStatus.FAILED);
		assertEquals(line.substring(0, 200) + "...", summary);
	}

	@Test
	void failureWithOnlyUnrelatedLinesAfterTheMarker_pointsToTheDetails()
	{
		assertEquals("Test failed (see details pane)",
			CypressOutputParser.extractErrorSummary("Some tests failed:\n===\nrun summary below", TestStatus.FAILED));
	}

	@Test
	void failureWithTheMarkerOnTheLastLine_isAnAssertionFailure()
	{
		assertEquals("Assertion failure", CypressOutputParser.extractErrorSummary("output\nSome tests failed", TestStatus.FAILED));
	}

	@Test
	void failureWithALongAssertionLine_isCut()
	{
		String line = "AssertionError: " + "z".repeat(250);
		String summary = CypressOutputParser.extractErrorSummary("Some tests failed:\n" + line, TestStatus.FAILED);
		assertTrue(summary.endsWith("..."), summary);
		assertEquals(203, summary.length());
	}
}
