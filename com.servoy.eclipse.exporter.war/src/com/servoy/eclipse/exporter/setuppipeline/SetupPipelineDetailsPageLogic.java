package com.servoy.eclipse.exporter.setuppipeline;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.RemoteConfig;
import org.eclipse.jgit.transport.URIish;
import org.json.JSONArray;
import org.json.JSONObject;

final class SetupPipelineDetailsPageLogic
{
	static final String CLOUD_UNREACHABLE_MESSAGE = "Servoy Cloud is currently unreachable. Pipeline setup requires a cloud connection and is temporarily unavailable.";
	static final String LOGIN_REQUIRED_MESSAGE = "Login is required to set up a pipeline.";
	static final String INVALID_NAMESPACE_MESSAGE = "Namespace is missing or invalid. Please verify your Servoy Cloud configuration.";

	record Result(boolean complete, String errorMessage)
	{
	}

	record Applications(String namespace, List<String> names)
	{
		boolean hasValidNamespace()
		{
			return namespace != null && !namespace.trim().isEmpty();
		}
	}

	record RemoteInfo(String url, String token, String repoName, String userName, String host, String gitBranch)
	{
	}

	private SetupPipelineDetailsPageLogic()
	{
	}

	static String noLoginMessage(boolean cloudReachable)
	{
		return cloudReachable ? LOGIN_REQUIRED_MESSAGE : CLOUD_UNREACHABLE_MESSAGE;
	}

	static String applicationsUrl(String baseUrl, String loginToken)
	{
		return baseUrl + loginToken;
	}

	static Applications parseApplications(String body)
	{
		JSONObject jsonObject = new JSONObject(body);
		String namespace = (String)jsonObject.get("namespace");
		List<String> names = new ArrayList<>();
		Object applicationsObj = jsonObject.get("applications");
		if (applicationsObj instanceof JSONArray applicationsArray)
		{
			for (int i = 0; i < applicationsArray.length(); i++)
			{
				JSONObject appObj = applicationsArray.getJSONObject(i);
				names.add(appObj.getString("name"));
			}
		}
		return new Applications(namespace, names);
	}

	static String orEmpty(String value)
	{
		return value != null ? value : "";
	}

	static Result validate(String applicationJobName, Collection<String> existingNames, String gitUsername, String gitPassword, String gitUrl)
	{
		boolean hasAppName = applicationJobName != null && !applicationJobName.trim().isEmpty();

		boolean hasGitInfo = gitUsername != null && gitPassword != null && gitUrl != null &&
			!gitUsername.trim().isEmpty() &&
			!gitUrl.trim().isEmpty();

		if (!hasAppName)
		{
			return new Result(false, "Application job name is required.");
		}

		String enteredName = applicationJobName.trim();
		if (existingNames.stream().anyMatch(n -> n.equalsIgnoreCase(enteredName)))
		{
			return new Result(false, "Application name already exists: " + enteredName);
		}

		if (!hasGitInfo)
		{
			return new Result(false, "Git information is incomplete. Please provide username, password/token, and repository URL.");
		}

		return new Result(true, null);
	}

	static String extractRepoName(String path)
	{
		if (path != null && path.endsWith(".git"))
		{
			String[] parts = path.split("/");
			return parts[parts.length - 1].replace(".git", "");
		}
		return null;
	}

	static RemoteInfo readRemoteInfo(File repoRoot)
	{
		try
		{
			FileRepositoryBuilder builder = new FileRepositoryBuilder();
			Repository repository = builder.setGitDir(new File(repoRoot, ".git"))
				.readEnvironment()
				.findGitDir()
				.build();

			String gitBranch = repository.getBranch();

			Collection<RemoteConfig> remotes = RemoteConfig.getAllRemoteConfigs(repository.getConfig());
			for (RemoteConfig remote : remotes)
			{
				for (URIish uri : remote.getURIs())
				{
					return new RemoteInfo(uri.toString(), uri.getPass(), extractRepoName(uri.getPath()), uri.getUser(), uri.getHost(), gitBranch);
				}
			}
		}
		catch (Exception e)
		{
			e.printStackTrace();
		}
		return new RemoteInfo("", "", "", "", "", "");
	}
}
