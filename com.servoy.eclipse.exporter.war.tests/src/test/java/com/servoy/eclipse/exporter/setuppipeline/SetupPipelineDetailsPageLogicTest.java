package com.servoy.eclipse.exporter.setuppipeline;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SetupPipelineDetailsPageLogicTest
{
	private static final String GIT_INCOMPLETE = "Git information is incomplete. Please provide username, password/token, and repository URL.";

	@TempDir
	Path tmp;

	@Test
	void noLoginMessageDependsOnCloudReachability()
	{
		assertAll(
			() -> assertEquals("Login is required to set up a pipeline.", SetupPipelineDetailsPageLogic.noLoginMessage(true)),
			() -> assertEquals(
				"Servoy Cloud is currently unreachable. Pipeline setup requires a cloud connection and is temporarily unavailable.",
				SetupPipelineDetailsPageLogic.noLoginMessage(false)));
	}

	@Test
	void applicationsUrlAppendsTheToken()
	{
		assertEquals("https://host/getApplications?loginToken=abc",
			SetupPipelineDetailsPageLogic.applicationsUrl("https://host/getApplications?loginToken=", "abc"));
	}

	@Test
	void parseApplicationsReadsNamespaceAndNames()
	{
		SetupPipelineDetailsPageLogic.Applications apps = SetupPipelineDetailsPageLogic
			.parseApplications("{\"namespace\":\"ns\",\"applications\":[{\"name\":\"a\"},{\"name\":\"b\"}]}");
		assertAll(
			() -> assertEquals("ns", apps.namespace()),
			() -> assertEquals(List.of("a", "b"), apps.names()),
			() -> assertTrue(apps.hasValidNamespace()));
	}

	@Test
	void applicationsThatAreNotAnArrayGiveNoNames()
	{
		SetupPipelineDetailsPageLogic.Applications apps = SetupPipelineDetailsPageLogic
			.parseApplications("{\"namespace\":\"ns\",\"applications\":\"none\"}");
		assertEquals(List.of(), apps.names());
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "   " })
	void blankNamespaceIsInvalid(String namespace)
	{
		assertFalse(new SetupPipelineDetailsPageLogic.Applications(namespace, List.of()).hasValidNamespace());
	}

	@Test
	void nullNamespaceIsInvalid()
	{
		assertFalse(new SetupPipelineDetailsPageLogic.Applications(null, List.of()).hasValidNamespace());
	}

	@Test
	void orEmptyReplacesNullOnly()
	{
		assertAll(
			() -> assertEquals("", SetupPipelineDetailsPageLogic.orEmpty(null)),
			() -> assertEquals("x", SetupPipelineDetailsPageLogic.orEmpty("x")));
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "  " })
	void blankApplicationNameIsRequired(String name)
	{
		assertInvalid(SetupPipelineDetailsPageLogic.validate(name, List.of(), "u", "p", "url"), "Application job name is required.");
	}

	@Test
	void missingApplicationNameFieldIsRequired()
	{
		assertInvalid(SetupPipelineDetailsPageLogic.validate(null, List.of(), "u", "p", "url"), "Application job name is required.");
	}

	@Test
	void applicationNameCheckComesBeforeGitInfo()
	{
		assertInvalid(SetupPipelineDetailsPageLogic.validate("", List.of(), null, null, null), "Application job name is required.");
	}

	@Test
	void existingApplicationNameIsRejectedIgnoringCaseAndTrimmed()
	{
		assertInvalid(SetupPipelineDetailsPageLogic.validate("  MyApp ", List.of("other", "myapp"), "u", "p", "url"),
			"Application name already exists: MyApp");
	}

	@Test
	void duplicateNameCheckComesBeforeGitInfo()
	{
		assertInvalid(SetupPipelineDetailsPageLogic.validate("app", List.of("APP"), "", "", ""), "Application name already exists: app");
	}

	@Test
	void blankGitUsernameIsIncomplete()
	{
		assertInvalid(SetupPipelineDetailsPageLogic.validate("app", List.of(), " ", "p", "url"), GIT_INCOMPLETE);
	}

	@Test
	void blankGitUrlIsIncomplete()
	{
		assertInvalid(SetupPipelineDetailsPageLogic.validate("app", List.of(), "u", "p", " "), GIT_INCOMPLETE);
	}

	@Test
	void missingGitFieldsAreIncomplete()
	{
		assertAll(
			() -> assertInvalid(SetupPipelineDetailsPageLogic.validate("app", List.of(), null, "p", "url"), GIT_INCOMPLETE),
			() -> assertInvalid(SetupPipelineDetailsPageLogic.validate("app", List.of(), "u", null, "url"), GIT_INCOMPLETE),
			() -> assertInvalid(SetupPipelineDetailsPageLogic.validate("app", List.of(), "u", "p", null), GIT_INCOMPLETE));
	}

	@Test
	void emptyGitPasswordIsAccepted()
	{
		SetupPipelineDetailsPageLogic.Result result = SetupPipelineDetailsPageLogic.validate("app", List.of("other"), "u", "", "url");
		assertAll(() -> assertTrue(result.complete()), () -> assertNull(result.errorMessage()));
	}

	@Test
	void repoNameIsTheLastPathSegmentWithoutGit()
	{
		assertEquals("repo", SetupPipelineDetailsPageLogic.extractRepoName("/org/repo.git"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "/org/repo", "" })
	void pathWithoutGitSuffixHasNoRepoName(String path)
	{
		assertNull(SetupPipelineDetailsPageLogic.extractRepoName(path));
	}

	@Test
	void nullPathHasNoRepoName()
	{
		assertNull(SetupPipelineDetailsPageLogic.extractRepoName(null));
	}

	@Test
	void remoteInfoIsReadFromTheFirstRemote() throws IOException
	{
		String branch;
		try (Repository repository = createRepository())
		{
			StoredConfig config = repository.getConfig();
			config.setString("remote", "origin", "url", "https://bob:tok@github.com/org/repo.git");
			config.save();
			branch = repository.getBranch();
		}

		SetupPipelineDetailsPageLogic.RemoteInfo info = SetupPipelineDetailsPageLogic.readRemoteInfo(tmp.toFile());

		assertEquals(new SetupPipelineDetailsPageLogic.RemoteInfo("https://bob@github.com/org/repo.git", "tok", "repo", "bob", "github.com",
			branch), info);
	}

	@Test
	void repositoryWithoutRemotesGivesEmptyInfo() throws IOException
	{
		createRepository().close();
		assertEquals(new SetupPipelineDetailsPageLogic.RemoteInfo("", "", "", "", "", ""), SetupPipelineDetailsPageLogic.readRemoteInfo(tmp.toFile()));
	}

	@Test
	void remoteWithoutUrlGivesEmptyInfo() throws IOException
	{
		try (Repository repository = createRepository())
		{
			StoredConfig config = repository.getConfig();
			config.setString("remote", "origin", "fetch", "+refs/heads/*:refs/remotes/origin/*");
			config.save();
		}
		assertEquals(new SetupPipelineDetailsPageLogic.RemoteInfo("", "", "", "", "", ""), SetupPipelineDetailsPageLogic.readRemoteInfo(tmp.toFile()));
	}

	@Test
	void unreadableRepositoryGivesEmptyInfo() throws IOException
	{
		createRepository().close();
		Files.writeString(tmp.resolve(".git").resolve("config"), "[core");
		assertEquals(new SetupPipelineDetailsPageLogic.RemoteInfo("", "", "", "", "", ""), SetupPipelineDetailsPageLogic.readRemoteInfo(tmp.toFile()));
	}

	private Repository createRepository() throws IOException
	{
		Repository repository = new FileRepositoryBuilder().setGitDir(new File(tmp.toFile(), ".git")).build();
		repository.create();
		return repository;
	}

	private static void assertInvalid(SetupPipelineDetailsPageLogic.Result result, String expectedMessage)
	{
		assertAll(() -> assertFalse(result.complete()), () -> assertEquals(expectedMessage, result.errorMessage()));
	}
}
