package com.servoy.eclipse.exporter.setuppipeline;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.Flow;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.servoy.eclipse.model.war.exporter.AbstractWarExportModel.License;

class SetupPipelineWizardLogicTest
{
	private static final String GENERIC_ERROR = "Failed to set up pipeline. Please check your details and try again. If this problem persists, please create a support ticket.";

	@TempDir
	Path tmp;

	@Test
	void appUrlCombinesJobNameAndNamespace()
	{
		assertEquals("https://app-dev.ns.servoy-cloud.eu", SetupPipelineWizardLogic.appUrl("app", "ns"));
	}

	@Test
	void requestIsAJsonPostWithBearerToken()
	{
		JSONObject json = new JSONObject().put("a", "b");
		HttpRequest request = SetupPipelineWizardLogic.buildRequest("https://host/setupPipeline", "tok", json);
		assertAll(
			() -> assertEquals(URI.create("https://host/setupPipeline"), request.uri()),
			() -> assertEquals("POST", request.method()),
			() -> assertEquals(List.of("application/json"), request.headers().allValues("Content-Type")),
			() -> assertEquals(List.of("Bearer tok"), request.headers().allValues("Authorization")),
			() -> assertEquals(json.toString(), body(request)));
	}

	@ParameterizedTest
	@ValueSource(ints = { 200, 201, 302, 399 })
	void statusBelow400IsSuccess(int status)
	{
		assertOutcome(SetupPipelineWizardLogic.outcome(status), true, "Pipeline Created", "Servoy Cloud pipeline has been successfully set up.");
	}

	@Test
	void unauthorizedHasItsOwnMessage()
	{
		assertOutcome(SetupPipelineWizardLogic.outcome(401), false, "Pipeline Error",
			"Failed to set up pipeline: Unauthorized (401). Please check your login token.");
	}

	@Test
	void conflictHasItsOwnMessage()
	{
		assertOutcome(SetupPipelineWizardLogic.outcome(409), false, "Pipeline Error",
			"Failed to set up pipeline: Conflict (409). A pipeline with the same name may already exist.");
	}

	@ParameterizedTest
	@ValueSource(ints = { 400, 403, 404, 500 })
	void otherErrorsGetTheGenericMessage(int status)
	{
		assertOutcome(SetupPipelineWizardLogic.outcome(status), false, "Pipeline Error", GENERIC_ERROR);
	}

	@Test
	void failureMessageContainsTheExceptionMessage()
	{
		assertEquals("Failed to set up pipeline: boom", SetupPipelineWizardLogic.failureMessage(new IOException("boom")));
	}

	@Test
	void existingPropertiesFileCanFinishWithoutAskingThePages() throws IOException
	{
		Path props = Files.writeString(tmp.resolve("servoy.properties"), "a=b");
		assertTrue(SetupPipelineWizardLogic.canFinish(" " + props + " ", () -> {
			throw new AssertionError("pages must not be asked");
		}));
	}

	@Test
	void missingPropertiesFileCannotFinish()
	{
		assertFalse(SetupPipelineWizardLogic.canFinish(tmp.resolve("missing").toString(), () -> true));
	}

	@Test
	void withoutPropertiesFileThePagesDecide()
	{
		assertAll(
			() -> assertTrue(SetupPipelineWizardLogic.canFinish("  ", () -> true)),
			() -> assertFalse(SetupPipelineWizardLogic.canFinish("", () -> false)));
	}

	@Test
	void isSetNeedsANonEmptyValue()
	{
		assertAll(
			() -> assertFalse(SetupPipelineWizardLogic.isSet(null)),
			() -> assertFalse(SetupPipelineWizardLogic.isSet("")),
			() -> assertTrue(SetupPipelineWizardLogic.isSet(" ")));
	}

	@Test
	void nonDefaultKeepsOrderAndDropsDefaults()
	{
		assertEquals(List.of("c.jar", "a.jar"), SetupPipelineWizardLogic.nonDefault(List.of("c.jar", "d.jar", "a.jar"), List.of("d.jar")));
	}

	@Test
	void encryptionIsNeededForUnencryptedSecretsOnly()
	{
		assertAll(
			() -> assertTrue(SetupPipelineWizardLogic.needsEncryption("db.Password", "x")),
			() -> assertFalse(SetupPipelineWizardLogic.needsEncryption("db.password", "encrypted:x")),
			() -> assertFalse(SetupPipelineWizardLogic.needsEncryption("user", "x")));
	}

	@Test
	void userHomeMustBeNonBlank()
	{
		assertAll(
			() -> assertFalse(SetupPipelineWizardLogic.hasUserHome(null)),
			() -> assertFalse(SetupPipelineWizardLogic.hasUserHome("  ")),
			() -> assertTrue(SetupPipelineWizardLogic.hasUserHome("/home")));
	}

	@Test
	void licensesAreMergedOnlyWithUpgradedLicensesAndSomethingToMerge()
	{
		License license = new License("C", "CODE", "1");
		assertAll(
			() -> assertFalse(SetupPipelineWizardLogic.shouldMergeLicenses(null, List.of(license))),
			() -> assertFalse(SetupPipelineWizardLogic.shouldMergeLicenses(Map.of(), List.of())),
			() -> assertTrue(SetupPipelineWizardLogic.shouldMergeLicenses(Map.of(), List.of(license))),
			() -> assertTrue(SetupPipelineWizardLogic.shouldMergeLicenses(Map.of("A", "B"), List.of())));
	}

	@Test
	void mergeKeepsFileLicensesAddsValidNewOnesAndUpgradesCodes()
	{
		Properties properties = new Properties();
		properties.setProperty("licenseManager.numberOfLicenses", "2");
		properties.setProperty("license.0.company_name", "File");
		properties.setProperty("license.0.code", "FILE-0001");
		properties.setProperty("license.0.licenses", "10");
		properties.setProperty("license.1.company_name", "Enc");
		properties.setProperty("license.1.code", "encrypted:XYZ");
		properties.setProperty("license.1.licenses", "4");
		List<License> export = new ArrayList<>(List.of(new License("New", "NEW-0001", "3"), new License("Dup", "FILE-0001", "1"),
			new License("Bad", "BAD-0001", "2")));

		List<License> merged = SetupPipelineWizardLogic.mergeLicenses(properties, export, Map.of("FILE-0001", "FILE-0002"),
			code -> "DEC-" + code.substring("encrypted:".length()), (company, code, number) -> !"Bad".equals(company));

		assertEquals(List.of("File|FILE-0002|10", "Enc|DEC-XYZ|4", "New|NEW-0001|3"),
			merged.stream().map(l -> l.getCompanyKey() + "|" + l.getCode() + "|" + l.getNumberOfLicenses()).toList());
	}

	@Test
	void mergeWithoutLicensesInTheFileUsesTheExportLicenses()
	{
		List<License> merged = SetupPipelineWizardLogic.mergeLicenses(new Properties(), List.of(new License("New", "NEW-0001", "3")), Map.of(),
			code -> code, (company, code, number) -> true);
		assertEquals(List.of("NEW-0001"), merged.stream().map(License::getCode).toList());
	}

	private static void assertOutcome(SetupPipelineWizardLogic.Outcome outcome, boolean success, String title, String message)
	{
		assertEquals(new SetupPipelineWizardLogic.Outcome(success, title, message), outcome);
	}

	private static String body(HttpRequest request)
	{
		StringBuilder sb = new StringBuilder();
		request.bodyPublisher().orElseThrow().subscribe(new Flow.Subscriber<ByteBuffer>()
		{
			@Override
			public void onSubscribe(Flow.Subscription subscription)
			{
				subscription.request(Long.MAX_VALUE);
			}

			@Override
			public void onNext(ByteBuffer item)
			{
				sb.append(StandardCharsets.UTF_8.decode(item));
			}

			@Override
			public void onError(Throwable throwable)
			{
				throw new AssertionError(throwable);
			}

			@Override
			public void onComplete()
			{
			}
		});
		return sb.toString();
	}
}
