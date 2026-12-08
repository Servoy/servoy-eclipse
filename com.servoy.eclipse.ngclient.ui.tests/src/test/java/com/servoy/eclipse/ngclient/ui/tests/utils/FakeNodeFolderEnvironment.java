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

package com.servoy.eclipse.ngclient.ui.tests.utils;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.WatchService;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.IntConsumer;

import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;

import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.IRunNPMCommand;
import com.servoy.eclipse.ngclient.ui.NodeFolderCreatorJob;
import com.servoy.eclipse.ngclient.ui.StringOutputStream;

/**
 * A recording {@link NodeFolderCreatorJob.Environment}: the bundle is a
 * {@link FakeBundleTree}, commands are recorded (and answered with scripted
 * exit codes / failures), the console goes into a string.
 */
public class FakeNodeFolderEnvironment implements NodeFolderCreatorJob.Environment {
	public final FakeBundleTree bundle = FakeBundleTree.standard();
	public final StringBuilder consoleText = new StringBuilder();
	public final List<String> commands = new CopyOnWriteArrayList<>();
	public final List<File> commandFolders = new CopyOnWriteArrayList<>();
	public final List<WatchService> watchServices = new CopyOnWriteArrayList<>();
	public final ILog log = mock(ILog.class);

	public boolean pnpmMode;
	/** number of times the job asked whether pnpm mode is on */
	public int pnpmModeQueries;
	/** called with the 1-based query count on every {@link #isPnpmMode()}: lets a test change the disk between the queries */
	public IntConsumer pnpmModeQueryHook = count -> {
	};
	public String serverDirectory;
	public String bundleLocation = "reference:not-a-file";
	public int consolesOpened;
	public boolean consoleClosed;
	public IOException writeFailure;
	public IOException closeFailure;
	public RuntimeException findEntriesFailure;
	/** when set, {@link #newWatchService()} hands out this (scripted) service instead of a real one */
	public final List<Path> deletedTrees = new CopyOnWriteArrayList<>();
	public Function<Path, IOException> deleteFailure = path -> null;
	public Function<List<String>, Integer> exitCode = args -> Integer.valueOf(0);
	public Function<List<String>, IOException> failure = args -> null;

	public String consoleText() {
		synchronized (consoleText) {
			return consoleText.toString();
		}
	}

	/** runs the job synchronously on the job manager and returns its status */
	public IStatus runJob(File nodeFolder, boolean createWatcher, boolean force) throws InterruptedException {
		// the body of run() is skipped (CANCEL) while the node extraction / titanium
		// build guard is on: fail loudly instead of passing silently
		assertFalse(Activator.isNodeExtractionAndTitaniumBuildDisabled(),
				"NodeFolderCreatorJob.run() is switched off by the node extraction / titanium build guard");
		NodeFolderCreatorJob job = new NodeFolderCreatorJob(nodeFolder, createWatcher, force, this);
		job.schedule();
		job.join();
		IStatus result = job.getResult();
		if (result == null)
			throw new AssertionError("the job did not finish");
		if (result.getException() != null)
			throw new AssertionError("the job crashed: " + result.getMessage(), result.getException());
		return result;
	}

	public void closeWatchServices() throws IOException {
		for (WatchService service : watchServices)
			service.close();
	}

	@Override
	public void openConsole() {
		consolesOpened++;
	}

	@Override
	public StringOutputStream console() {
		return new StringOutputStream() {
			@Override
			public void write(CharSequence chars) throws IOException {
				if (writeFailure != null)
					throw writeFailure;
				synchronized (consoleText) {
					consoleText.append(chars);
				}
			}

			@Override
			public void close() throws IOException {
				consoleClosed = true;
				if (closeFailure != null)
					throw closeFailure;
			}
		};
	}

	@Override
	public ILog log() {
		return log;
	}

	@Override
	public boolean isPnpmMode() {
		pnpmModeQueryHook.accept(++pnpmModeQueries);
		return pnpmMode;
	}

	@Override
	public URL bundleEntry(String path) {
		return bundle.entry(path);
	}

	@Override
	public Enumeration<URL> findEntries(String path, String filePattern, boolean recurse) {
		if (findEntriesFailure != null)
			throw findEntriesFailure;
		return bundle.find(path, recurse);
	}

	@Override
	public String bundleLocation() {
		return bundleLocation;
	}

	@Override
	public String serverDirectory() {
		return serverDirectory;
	}

	@Override
	public WatchService newWatchService() throws IOException {
		WatchService service = FileSystems.getDefault().newWatchService();
		watchServices.add(service);
		return service;
	}

	@Override
	public void deleteTree(Path dir) throws IOException {
		deletedTrees.add(dir);
		IOException failed = deleteFailure.apply(dir);
		if (failed != null)
			throw failed;
		NodeFolderCreatorJob.Environment.super.deleteTree(dir);
	}

	@Override
	public IRunNPMCommand createCommand(File folder, List<String> args) {
		List<String> copy = List.copyOf(args);
		return new IRunNPMCommand() {
			private int exit = -1;

			@Override
			public void runCommand(IProgressMonitor monitor) throws IOException, InterruptedException {
				commands.add(String.join(" ", copy));
				commandFolders.add(folder);
				IOException failed = failure.apply(copy);
				if (failed != null)
					throw failed;
				exit = exitCode.apply(copy).intValue();
			}

			@Override
			public int getExitCode() {
				return exit;
			}

			@Override
			public void setUser(boolean b) {
			}

			@Override
			public void schedule() {
			}

			@Override
			public void join() throws InterruptedException {
			}

			@Override
			public void setExtraEnvironment(Map<String, String> unmodifiableMap) {
			}

			@Override
			public Process getProcess() {
				return null;
			}

			@Override
			public boolean cancel() {
				return false;
			}

			@Override
			public void setOutputStream(StringOutputStream outputStream) {
			}
		};
	}
}
