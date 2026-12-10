/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2026 Servoy BV

 This program is free software; you can redistribute it and/or modify it under
 the terms of the GNU Affero General Public License as published by the Free
 Software Foundation; either version 3 of the License, or (at your option) any
 later version.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License for more details.

 You should have received a copy of the GNU Affero General Public License along
 with this program; if not, see http://www.gnu.org/licenses or write to the Free
 Software Foundation,Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301
 */
package com.servoy.eclipse.cloud;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.nio.file.Files;

import org.eclipse.core.resources.IResourceChangeEvent;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Path;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Publish command of the Servoy Cloud is only enabled for a workspace that is a git repository with changes; it follows
 * the changes of the workspace. Tested on a real git repository in a temporary folder.
 */
class PublishHandlerTest
{
	@TempDir
	File dir;

	private IWorkspace workspace()
	{
		IWorkspace workspace = mock(IWorkspace.class);
		IWorkspaceRoot root = mock(IWorkspaceRoot.class);
		when(workspace.getRoot()).thenReturn(root);
		when(root.getLocation()).thenReturn(Path.fromOSString(dir.getAbsolutePath()));
		return workspace;
	}

	private static IResourceChangeEvent event(int type)
	{
		IResourceChangeEvent event = mock(IResourceChangeEvent.class);
		when(Integer.valueOf(event.getType())).thenReturn(Integer.valueOf(type));
		return event;
	}

	@Test
	void aWorkspaceThatIsNoGitRepositoryCannotBePublished() throws Exception
	{
		IWorkspace workspace = workspace();
		PublishHandler handler = new PublishHandler(workspace);

		assertFalse(handler.isEnabled());
		verify(workspace).addResourceChangeListener(handler);
		handler.resourceChanged(event(IResourceChangeEvent.POST_CHANGE));
		assertFalse(handler.isEnabled());
		assertNull(handler.execute(null));
	}

	@Test
	void aGitWorkspaceCanBePublishedOnlyWhenItHasChanges() throws Exception
	{
		try (Git git = Git.init().setDirectory(dir).call())
		{
			File solution = new File(dir, "crm.txt");
			Files.writeString(solution.toPath(), "v1");
			git.add().addFilepattern(".").call();
			git.commit().setMessage("first").setSign(Boolean.FALSE).call();
		}

		PublishHandler handler = new PublishHandler(workspace());
		assertFalse(handler.isEnabled(), "a clean repository has nothing to publish");

		Files.writeString(new File(dir, "crm.txt").toPath(), "v2");
		handler.resourceChanged(event(IResourceChangeEvent.PRE_BUILD));
		assertFalse(handler.isEnabled(), "only a change after a save (post change) is looked at");

		handler.resourceChanged(event(IResourceChangeEvent.POST_CHANGE));
		assertTrue(handler.isEnabled());
		handler.repository.close();
	}

	@Test
	void publishingCommitsAllChangesAndPushesThemToTheRemote(@TempDir File remoteDir) throws Exception
	{
		try (Git remote = Git.init().setDirectory(remoteDir).setInitialBranch("main").call())
		{
			Files.writeString(new File(remoteDir, "crm.txt").toPath(), "v1");
			remote.add().addFilepattern(".").call();
			remote.commit().setMessage("first").setSign(Boolean.FALSE).call();
		}
		try (Git clone = Git.cloneRepository().setURI(remoteDir.toURI().toString()).setDirectory(dir).setBranch("main").call())
		{
			// the remote checked out main itself, so push to another branch that the clone tracks
			clone.branchCreate().setName("work").call();
			clone.checkout().setName("work").call();
			clone.push().add("work").call();
			org.eclipse.jgit.lib.StoredConfig config = clone.getRepository().getConfig();
			config.setString("branch", "work", "remote", "origin");
			config.setString("branch", "work", "merge", "refs/heads/work");
			config.setBoolean("commit", null, "gpgsign", false);
			config.save();
		}
		Files.writeString(new File(dir, "crm.txt").toPath(), "v2");
		PublishHandler handler = new PublishHandler(workspace());
		assertTrue(handler.isEnabled());
		IProgressMonitor monitor = mock(IProgressMonitor.class);

		handler.publish("my changes", monitor);

		assertFalse(handler.isEnabled(), "everything is committed and pushed");
		try (Git remote = Git.open(remoteDir))
		{
			org.eclipse.jgit.revwalk.RevCommit last = remote.log().add(remote.getRepository().resolve("refs/heads/work")).setMaxCount(1).call()
				.iterator().next();
			assertEquals("my changes", last.getFullMessage());
		}
		verify(monitor).subTask("my changes");
		verify(monitor).done();
		// the handler keeps its repository open for the life of the developer; close it so the temporary folder can be deleted
		handler.repository.close();
	}

	@Test
	void publishingWithoutACommitMessageDoesNothing() throws Exception
	{
		try (Git git = Git.init().setDirectory(dir).call())
		{
			Files.writeString(new File(dir, "crm.txt").toPath(), "v1");
		}
		PublishHandler handler = new PublishHandler(workspace())
		{
			@Override
			protected String askForCommitMessage()
			{
				return null;
			}
		};

		assertNull(handler.execute(null));
		assertTrue(handler.isEnabled(), "the changes are still there");
		handler.repository.close();
	}
}
