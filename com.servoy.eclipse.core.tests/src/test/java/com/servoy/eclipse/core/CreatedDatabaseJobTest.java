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
package com.servoy.eclipse.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.runtime.IProgressMonitor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.ServerConfig;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.Settings;
import com.servoy.j2db.util.Utils;

/**
 * Creating the bundled PostgreSQL database: the install and start scripts that are run, the native startup settings and the server
 * configurations that are saved. The scripts are not really run.
 */
class CreatedDatabaseJobTest
{
	@TempDir
	Path dir;

	private final IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
	private final IServerManagerInternal serverManager = mock(IServerManagerInternal.class);
	private final Settings settings = mock(Settings.class);

	/** the job, recording the scripts it would run and whether it reported the install as checked */
	private final class RecordingJob extends CreatedDatabaseJob
	{
		final List<String> ran = new ArrayList<>();
		boolean checked;

		RecordingJob(File batchFile, String... serverNames)
		{
			super(batchFile, serverNames, appServer);
		}

		@Override
		void runScript(File script, String quote) throws Exception
		{
			ran.add(dir.relativize(script.toPath()).toString().replace('\\', '/') + " quoted=" + !quote.isEmpty());
			if (script.getName().startsWith("fail")) throw new java.io.IOException("cannot run " + script);
		}

		@Override
		void postgresChecked()
		{
			checked = true;
		}
	}

	private File installScript(String name) throws Exception
	{
		Path postgres = Files.createDirectories(dir.resolve("postgres_db"));
		return Files.writeString(postgres.resolve(name), "echo install").toFile();
	}

	@Test
	void theDatabaseIsInstalledStartedAndItsServersAreConfigured() throws Exception
	{
		when(appServer.getService(Settings.class)).thenReturn(settings);
		when(appServer.getServerManager()).thenReturn(serverManager);
		boolean windows = Utils.getPlatform() == Utils.PLATFORM_WINDOWS;
		RecordingJob job = new RecordingJob(installScript("install_postgres.bat"), "repository_server", "example_data", "crm");
		IProgressMonitor monitor = mock(IProgressMonitor.class);

		job.run(monitor);

		assertEquals(List.of("postgres_db/install_postgres.bat quoted=" + windows, (windows ? "startpostgres.bat" : "startpostgres.sh") + " quoted=" + windows),
			job.ran);
		verify(settings).setProperty("nativeStartupLauncher",
			windows ? "%%user.dir%%/startpostgres.bat" : "%%user.dir%%/postgres_db/bin/pg_ctl|start|-D|database|-l|postgres_db/postgres_log.txt");
		verify(settings).setProperty("waitForNativeStartup", "false");
		verify(settings).setProperty("nativeShutdownLauncher", "%%user.dir%%/postgres_db/bin/pg_ctl|stop|-D|database|-l|postgres_db/postgres_log.txt");
		verify(settings).save();

		ArgumentCaptor<ServerConfig> configs = ArgumentCaptor.forClass(ServerConfig.class);
		verify(serverManager, times(3)).saveServerConfig(isNull(), configs.capture());
		List<String> saved = configs.getAllValues().stream()
			.map(c -> c.getServerName() + " " + c.getServerUrl() + " enabled=" + c.isEnabled() + " procedures=" + c.getQueryProcedures()).toList();
		assertEquals(List.of(//
			"repository_server jdbc:postgresql://localhost:5432/servoy_repository enabled=true procedures=false", //
			"example_data jdbc:postgresql://localhost:5432/example enabled=true procedures=false", //
			"crm jdbc:postgresql://localhost:5432/crm enabled=true procedures=false"), saved);
		assertTrue(job.checked);
		verify(monitor, times(3)).worked(1);
	}

	@Test
	void aScriptOrAServerThatFailsDoesNotStopTheRest() throws Exception
	{
		when(appServer.getService(Settings.class)).thenReturn(settings);
		when(appServer.getServerManager()).thenReturn(serverManager);
		doThrow(new com.servoy.j2db.persistence.RepositoryException("exists")).when(serverManager).saveServerConfig(isNull(),
			org.mockito.ArgumentMatchers.argThat(c -> c != null && "a".equals(c.getServerName())));
		doThrow(new IllegalStateException("read only")).when(settings).save();
		RecordingJob job = new RecordingJob(installScript("fail_install.bat"), "a", "b");

		job.run(mock(IProgressMonitor.class));

		assertEquals(2, job.ran.size(), "postgres is started even when the install script failed");
		verify(serverManager).saveServerConfig(isNull(), org.mockito.ArgumentMatchers.argThat(c -> c != null && "b".equals(c.getServerName())));
		assertTrue(job.checked, "a failing save of the settings does not stop the job");
	}
}
