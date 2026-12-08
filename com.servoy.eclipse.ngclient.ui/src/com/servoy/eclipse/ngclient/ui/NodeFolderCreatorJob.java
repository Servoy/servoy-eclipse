/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2018 Servoy BV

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

package com.servoy.eclipse.ngclient.ui;

import java.io.File;
import java.io.FileFilter;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import org.apache.commons.io.FileUtils;
import org.apache.commons.io.filefilter.TrueFileFilter;
import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.json.JSONObject;

import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.util.DeletePathVisitor;
import com.servoy.j2db.util.Utils;

/**
 * @author jcompagner
 * @since 2020.03
 */
public class NodeFolderCreatorJob extends Job
{

	private final File nodeFolder;
	private final boolean createWatcher;
	private final boolean force;
	private final Environment env;

	public NodeFolderCreatorJob(File nodeFolder, boolean createWatcher, boolean force)
	{
		this(nodeFolder, createWatcher, force, new Environment()
		{
		});
	}

	public NodeFolderCreatorJob(File nodeFolder, boolean createWatcher, boolean force, Environment env)
	{
		super("Copy node folder to plugin location");
		this.nodeFolder = nodeFolder;
		this.createWatcher = createWatcher;
		this.force = force;
		this.env = env;
	}

	/**
	 * Everything the job needs from the running Developer (console, log, bundle entries, command creation, the server directory and
	 * the watch service). The default methods delegate to the existing Activator calls; tests override what they need.
	 */
	public interface Environment
	{
		default void openConsole()
		{
			new ConsoleFactory().openConsole();
		}

		default StringOutputStream console()
		{
			return Activator.getInstance().getConsole().outputStream();
		}

		default ILog log()
		{
			return Activator.getInstance().getLog();
		}

		default boolean isPnpmMode()
		{
			return Activator.isPnpmMode();
		}

		default URL bundleEntry(String path)
		{
			return Activator.getInstance().getBundle().getEntry(path);
		}

		default Enumeration<URL> findEntries(String path, String filePattern, boolean recurse)
		{
			return Activator.getInstance().getBundle().findEntries(path, filePattern, recurse);
		}

		default String bundleLocation()
		{
			return Activator.getInstance().getBundle().getLocation();
		}

		default IRunNPMCommand createCommand(File folder, List<String> args)
		{
			return Activator.getInstance().createNPMCommand(folder, args);
		}

		default String serverDirectory()
		{
			return ApplicationServerRegistry.get().getServoyApplicationServerDirectory();
		}

		default WatchService newWatchService() throws IOException
		{
			return FileSystems.getDefault().newWatchService();
		}

		default void deleteTree(Path dir) throws IOException
		{
			Files.walkFileTree(dir, DeletePathVisitor.INSTANCE);
		}
	}

	@Override
	public boolean belongsTo(Object family)
	{
		return CopySourceFolderAction.JOB_FAMILY.equals(family);
	}

	@Override
	protected IStatus run(IProgressMonitor monitor)
	{
		if (Activator.isNodeExtractionAndTitaniumBuildDisabled()) return Status.CANCEL_STATUS;
		IStatus jobStatus = Status.OK_STATUS;

		boolean executeNpmInstall = false;
		File fullyGenerated = new File(nodeFolder.getParent(), ".fullygenerated");
		env.openConsole();
		StringOutputStream console = env.console();
		try
		{
			if (new File(nodeFolder.getParent(), "src").exists())
			{
				try
				{
					env.deleteTree(nodeFolder.getParentFile().toPath());
				}
				catch (IOException e)
				{
					writeErrorToConsoleAndLog(console, e, "Exception while deleting node folder for replacement: ");
				}
			}
			long startTime = System.currentTimeMillis();
			long time = startTime;
			writeConsole(console, "---- Started to check for changes in the Titanium NG sources; will copy new sources if necessary...");
			if (!nodeFolder.exists())
			{
				createFolder(nodeFolder);
			}
			boolean codeChanged = true;
			File packageJsonFile = new File(nodeFolder.getParent(), "package.json");
			File packageCopyJsonFile = new File(nodeFolder.getParent(), "package_copy.json");
			URL packageJsonUrl = env.bundleEntry("/node/package.json");
			String bundleContent = Utils.getURLContent(packageJsonUrl);
			boolean mainPackageJsonChanged = false;
			if (!force)
			{
				// if not already in force mode (then a clean is already done)
				// then if the package_copy is not there or the last time (fullgenerated) is not there, then also force a rebuild.
				mainPackageJsonChanged = !packageCopyJsonFile.exists() || !fullyGenerated.exists();
				if (!mainPackageJsonChanged && packageCopyJsonFile.exists())
				{
					// if it is not a forced rebuild, then check if the package_copy is still the same as the bundle content, if not then rebuild
					try
					{
						String fileContent = FileUtils.readFileToString(packageCopyJsonFile, "UTF-8");
						codeChanged = !fileContent.equals(bundleContent);
						mainPackageJsonChanged = codeChanged;
					}
					catch (IOException e)
					{
						env.log().error("Error reading " + packageCopyJsonFile, e);
					}
				}
			}
			File projectsFolder = new File(nodeFolder, "projects");
			File srcFolder = new File(nodeFolder, "src");
			if (!codeChanged)
			{
				if (srcFolder.exists())
				{
					Optional<File> srcMax = FileUtils.listFiles(srcFolder, TrueFileFilter.TRUE, TrueFileFilter.TRUE).stream()
						.max((file1, file2) -> {
							long tm = file1.lastModified() - file2.lastModified();
							return tm < 0 ? -1 : tm > 0 ? 1 : 0;
						});
					Optional<File> projectsMax = FileUtils.listFiles(projectsFolder, TrueFileFilter.TRUE, TrueFileFilter.TRUE).stream()
						.max((file1, file2) -> {
							long tm = file1.lastModified() - file2.lastModified();
							return tm < 0 ? -1 : tm > 0 ? 1 : 0;
						});

					long timestamp = Math.max(srcMax.isPresent() ? srcMax.get().lastModified() : 0,
						projectsMax.isPresent() ? projectsMax.get().lastModified() : 0);

					codeChanged = checkForHigherTimestamp("/node", false, timestamp, console);
				}
				else
				{
					// this is a new solution dir; just make sure we copy it
					codeChanged = true;
				}
			}
			if (codeChanged)
			{
				fullyGenerated.delete();
				if (mainPackageJsonChanged)
				{
					// delete the full parent dir because the main package json is changed
					try
					{
						env.deleteTree(nodeFolder.getParentFile().toPath());
					}
					catch (IOException e)
					{
						writeErrorToConsoleAndLog(console, e, "Exception while deleting full node parent targe dir: " + nodeFolder.getParentFile().toPath() +
							" due to main packageJson change: ");
					}
					writeConsole(console, "- deleted main target folder, because the root package.json is changed (" +
						Math.round((System.currentTimeMillis() - time) / 1000) + " s)\r\n- copying the new sources...");
				}
				else
				{
					// delete only the source dirs, so we start clean
					try
					{
						if (srcFolder.exists()) env.deleteTree(srcFolder.toPath());
					}
					catch (IOException e)
					{
						writeErrorToConsoleAndLog(console, e, "Exception while deleting src dir " + srcFolder + " due to changes: ");
					}
					try
					{
						if (projectsFolder.exists()) env.deleteTree(projectsFolder.toPath());
					}
					catch (IOException e)
					{
						writeErrorToConsoleAndLog(console, e, "Exception while deleting projects dir " + srcFolder + " due to changes: ");
					}
					writeConsole(console, "- the solution's sources were changed\r\n- deleted old sources (" +
						Math.round((System.currentTimeMillis() - time) / 1000) + " s)\r\n- copying the new sources...");
				}

				time = System.currentTimeMillis();

				// copy over the latest resources
				// first level do findEntries(.. false) to avoid a long running operation in case a node_modules or dist is present in sources (when running from sources)
				// then after first level contents were ignored, look deep in remaining subdirs with findEntries(.. true)
				copyAllEntries("/node", false);

				try
				{
					FileUtils.copyFile(new File(nodeFolder, "package.json"), packageJsonFile);
					FileUtils.copyFile(new File(nodeFolder, "package.json"), packageCopyJsonFile);
					// npm mode: the solution folder uses the empty package_solution.json and resolves the shared core
					// dependencies + toolchain from the root install via npm's parent node_modules lookup.
					// pnpm mode (SVY-21456): pnpm does NOT resolve a parent's node_modules, so the solution folder must
					// carry the FULL core package.json itself (the web-package tarballs are added into it later by
					// WebPackagesListener); the shared root is not an install target in pnpm mode. So keep the full
					// package.json as the solution's package.json and skip the package_solution.json swap. However the
					// "@servoy/public": "file:dist-public" dependency must be removed for the initial install, because
					// dist-public does not exist yet (it is produced by 'build_lib_debug_nowatch' after the toolchain is
					// installed); WebPackagesListener re-adds @servoy/public afterwards as a real tarball.
					if (!env.isPnpmMode())
					{
						FileUtils.copyFile(new File(nodeFolder, "package_solution.json"), new File(nodeFolder, "package.json"));
					}
					else
					{
						removePublicFileDependency(new File(nodeFolder, "package.json"), console, env::log);
					}


					File favicon = new File(env.serverDirectory(), "server/webapps/ROOT/favicon.ico");
					if (favicon.exists())
					{
						FileUtils.copyFile(favicon, new File(nodeFolder, "src/favicon.ico"));
					}

					executeNpmInstall = true;
				}
				catch (IOException e)
				{
					writeErrorToConsoleAndLog(console, e, "Exception when creating node/ng folder and moving the package json files: ");
				}

				writeConsole(console, "- the new sources were copied (" + Math.round((System.currentTimeMillis() - time) / 1000) + " s)");
			}
			if (createWatcher) createFileWatcher(nodeFolder, null, env);
			writeConsole(console, "Total time (check/copy operation): " + Math.round((System.currentTimeMillis() - startTime) / 1000) + " s.\r\n");
		}
		catch (RuntimeException e)
		{
			writeErrorToConsoleAndLog(console, e, "Exception when creating node/ng folder: ");
		}
		finally
		{
			// npm mode seeds the shared root install here (parent folder) so all solutions can share it via npm's
			// parent node_modules lookup. In pnpm mode the shared root is NOT an install target: each solution folder
			// is a standalone pnpm project that installs its full core package.json + web-package tarballs itself
			// (WebPackagesListener), and pnpm's global store deduplicates the bytes. So skip the root install in pnpm
			// mode; just mark generation complete. (SVY-21456)
			if (executeNpmInstall && env.isPnpmMode()) try
			{
				fullyGenerated.createNewFile();
			}
			catch (IOException e1)
			{
				writeErrorToConsoleAndLog(console, e1, "Exception when marking node folder generation complete: ");
			}
			else if (executeNpmInstall) try
			{
				// now do an npm install on the main, parent folder
				IRunNPMCommand npmUninstallPublicRunner = env.createCommand(nodeFolder.getParentFile(),
					Arrays.asList("uninstall", "@servoy/public"));
				npmUninstallPublicRunner.runCommand(monitor);

				if (npmUninstallPublicRunner.getExitCode() == 0)
				{
					IRunNPMCommand npmInstallRunner = env.createCommand(nodeFolder.getParentFile(),
						Arrays.asList("install"));
					npmInstallRunner.runCommand(monitor);
					if (npmInstallRunner.getExitCode() == 0) fullyGenerated.createNewFile();
					else
					{
						writeConsole(console,
							"\r\n" + "Unexpected EXIT_CODE calling install on the parent root folder: " + npmInstallRunner.getExitCode() + "\r\n");
						jobStatus = new Status(IStatus.WARNING, getClass(),
							"Unexpected EXIT_CODE calling install on the parent root folder: " + npmInstallRunner.getExitCode());
					}
				}
				else
				{
					writeConsole(console,
						"\r\n" + "Unexpected EXIT_CODE calling uninstall on @servoy/public: " + npmUninstallPublicRunner.getExitCode() + "\r\n");
					jobStatus = new Status(IStatus.WARNING, getClass(),
						"Unexpected EXIT_CODE calling uninstall on @servoy/public: " + npmUninstallPublicRunner.getExitCode());
				}
			}
			catch (IOException | InterruptedException e1)
			{
				writeErrorToConsoleAndLog(console, e1, "Exception when calling install on the parent root folder: ");
				jobStatus = new Status(IStatus.WARNING, getClass(),
					"Exception when calling install on the parent root folder: " + e1.getMessage());
			}

			try
			{
				console.close();
			}
			catch (IOException e)
			{
			}
		}
		return jobStatus;
	}

	private void writeErrorToConsoleAndLog(StringOutputStream console, Exception e, String s)
	{
		writeErrorToConsoleAndLog(env::log, console, e, s);
	}

	private static void writeErrorToConsoleAndLog(Supplier<ILog> log, StringOutputStream console, Exception e, String s)
	{
		log.get().error(s, e);
		writeConsole(console, "\r\n" + s + e.getMessage() + "\r\n");
	}

	/**
	 * Removes the "@servoy/public": "file:dist-public" dependency from the solution package.json (pnpm mode only).
	 * <p>
	 * In pnpm mode the solution folder keeps the full core package.json, which declares
	 * <code>"@servoy/public": "file:dist-public"</code>. But <code>dist-public</code> does not exist at the first
	 * install (it is produced later by <code>build_lib_debug_nowatch</code>), and pnpm fails the whole install if a
	 * <code>file:</code> directory dependency does not exist. {@link WebPackagesListener} re-adds
	 * <code>@servoy/public</code> afterwards as a real tarball, so it is safe to drop it here.
	 */
	public static void removePublicFileDependency(File packageJson, StringOutputStream console)
	{
		removePublicFileDependency(packageJson, console, () -> Activator.getInstance().getLog());
	}

	private static void removePublicFileDependency(File packageJson, StringOutputStream console, Supplier<ILog> log)
	{
		try
		{
			if (!packageJson.exists()) return;
			String content = FileUtils.readFileToString(packageJson, "UTF-8");
			JSONObject json = new JSONObject(content);
			JSONObject dependencies = json.optJSONObject("dependencies");
			if (dependencies != null && dependencies.has("@servoy/public"))
			{
				dependencies.remove("@servoy/public");
				FileUtils.writeStringToFile(packageJson, json.toString(1), "UTF-8");
				writeConsole(console, "- pnpm mode: removed '@servoy/public: file:dist-public' from the solution package.json (added later as a tarball)");
			}
		}
		catch (IOException | RuntimeException e)
		{
			writeErrorToConsoleAndLog(log, console, e, "Exception while removing @servoy/public file dependency from solution package.json: ");
		}
	}

	private static void writeConsole(StringOutputStream console, String message)
	{
		try
		{
			console.write(message + "\n");
		}
		catch (IOException e2)
		{
		}
	}

	private boolean checkForHigherTimestamp(String entryPath, boolean deepFindEntries, long timestamp, StringOutputStream console)
	{
		boolean higherFound = false;
		Enumeration<URL> entries = env.findEntries(entryPath, "*", deepFindEntries);
		while (entries.hasMoreElements() && !higherFound)
		{
			URL entry = entries.nextElement();
			String filename = entry.getFile();
			if (filename.startsWith("/node/")) filename = filename.substring("/node".length());
			else filename = filename.substring("node".length());
			if (!ignoredResource(filename) && !filename.endsWith("package-lock.json"))
			{
				try
				{
					if (filename.endsWith("/"))
					{
						// if it was not a deep findEntries then sub-entries must be deep-checked
						if (!deepFindEntries) higherFound = checkForHigherTimestamp(entry.getFile(), true, timestamp, console);
					}
					else
					{
						long lm = entry.openConnection().getLastModified();
						if (lm > timestamp)
						{
							writeConsole(console, "- core source changed: " + entry.getFile() + "; build will be triggered.");
							higherFound = true;
						}
					}
				}
				catch (Exception e)
				{
					env.log().error("Error checking timestamp for  file " + filename + "for node folder " + nodeFolder, e);
				}
			}
		}
		return higherFound;
	}

	private void copyAllEntries(String entryPath, boolean deepFindEntries)
	{
		Enumeration<URL> entries = env.findEntries(entryPath, "*", deepFindEntries);
		while (entries.hasMoreElements())
		{
			URL entry = entries.nextElement();
			String filename = entry.getFile();
			if (filename.startsWith("/node/")) filename = filename.substring("/node".length());
			else filename = filename.substring("node".length());
			if (!ignoredResource(filename))
			{
				try
				{
					if (filename.endsWith("/"))
					{
						File folder = new File(nodeFolder, filename);
						createFolder(folder);

						// if it was not a deep findEntries then sub-entries must be deep-copied
						if (!deepFindEntries) copyAllEntries(entry.getFile(), true);
					}
					else
					{
						try (InputStream is = entry.openStream())
						{
							copyOrCreateFile(filename, nodeFolder, is);
						}
					}
				}
				catch (Exception e)
				{
					env.log().error("Error copy file " + filename + "to node folder " + nodeFolder, e);
				}
			}
		}
	}

	public static boolean ignoredResource(String filename)
	{
		return filename.startsWith("/scripts") || filename.startsWith("/.vscode") || filename.startsWith("/e2e/") || filename.indexOf("/node_modules/") != -1 ||
			filename.startsWith("/node/") || filename.startsWith("/dist/") || filename.startsWith("/dist-public/") || filename.endsWith(".spec.ts") ||
			filename.startsWith("/.gitignore") || filename.startsWith("/.angular/") || filename.startsWith("/tarballs/");
	}


	/**
	 * This is is really only for using the developer in source mode. so that it will watch the node folder.
	 * @param nodeFolder
	 */
	public static void createFileWatcher(File nodeFolder, String filter, Environment env)
	{
		String location = env.bundleLocation();
		int index = location.indexOf("file:/");
		if (index != -1)
		{
			try
			{
				File file = new File(new File(new URI(location.substring(index))), "node");
				if (file.exists())
				{
					final WatchService watchService = env.newWatchService();
					final Path dir = file.toPath();
					addAllDirs(file, watchService, filter, env);
					new Thread(new Runnable()
					{
						@Override
						public void run()
						{
							while (true)
							{
								// wait for key to be signaled
								WatchKey key;
								try
								{
									key = watchService.take();
								}
								catch (InterruptedException x)
								{
									continue;
								}
								Path parent = (Path)key.watchable();
								File targetFolder = new File(nodeFolder, dir.relativize(parent).toString());
								for (WatchEvent< ? > event : key.pollEvents())
								{
									WatchEvent.Kind< ? > kind = event.kind();

									if (kind == StandardWatchEventKinds.OVERFLOW)
									{
										continue;
									}
									Path localPath = (Path)event.context();
									Path filename = parent.resolve(localPath);

									File target = new File(targetFolder, localPath.toString());
									if (kind == StandardWatchEventKinds.ENTRY_DELETE)
									{
										try
										{
											if (filename.toFile().exists())
											{
												env.deleteTree(target.toPath());
											}
										}
										catch (IOException e)
										{
											env.log().error("Error deleting dir " + target, e);
										}
									}
									else if (kind == StandardWatchEventKinds.ENTRY_CREATE || kind == StandardWatchEventKinds.ENTRY_MODIFY)
									{
										if (filename.toFile().isDirectory())
										{
											if (kind == StandardWatchEventKinds.ENTRY_CREATE)
											{
												System.out.println("recreating folder " + filename);
												// new dir, start watching it.
												addAllDirs(filename.toFile(), watchService, filter, env);
												createFolder(target);
												try
												{
													FileUtils.copyDirectory(filename.toFile(), target);
												}
												catch (IOException e)
												{
													env.log().error("Error copy dir " + filename + " to " + target, e);
												}
											}
										}
										else
										{
											if (filename.toFile().exists())
											{
												System.out.println("copy changed file " + filename);
												try (InputStream is = new FileInputStream(filename.toFile()))
												{
													copyOrCreateFile(localPath.toString(), targetFolder, is);
												}
												catch (IOException e)
												{
													env.log().error("Error copying file " + filename, e);
												}
											}
										}
									}

								}

								// Reset the key -- this step is critical if you want to receive further watch events.
								if (key.isValid())
								{
									key.reset();
								}
							}
						}
					}).start();
				}
			}
			catch (Exception e)
			{
				env.log().error("Error creating a file watcher for location " + location, e);
			}
		}
	}

	public static void createFolder(File folder)
	{
		if (!folder.exists())
		{
			folder.mkdirs();
		}
	}

	private static boolean addAllDirs(File dir, WatchService watchService, String filter, Environment env)
	{
		String filename = dir.toURI().getPath();
		int index = filename.indexOf("/node/");
		if (index == -1) return false;
		filename = filename.substring(index + 5);
		// skip node modules
		if (ignoredResource(filename)) return false;

		boolean registerWatch = filter == null || filename.startsWith(filter);
		try
		{
			if (registerWatch)
			{
				dir.toPath().register(watchService, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_DELETE,
					StandardWatchEventKinds.ENTRY_MODIFY);
			}
		}
		catch (IOException e1)
		{
			env.log().error("Error registering a watch on dir " + dir, e1);
		}

		File[] dirs = dir.listFiles(new FileFilter()
		{
			@Override
			public boolean accept(File pathname)
			{
				return pathname.isDirectory();
			}
		});
		if (dirs == null) return registerWatch;

		boolean childrenWatch = false;
		for (File subDir : dirs)
		{
			childrenWatch = addAllDirs(subDir, watchService, filter, env) || childrenWatch;
		}
		// if a child did register then the parent needs to also register it.
		if (childrenWatch && !registerWatch)
		{
			try
			{
				dir.toPath().register(watchService, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_DELETE,
					StandardWatchEventKinds.ENTRY_MODIFY);
				registerWatch = true;
			}
			catch (IOException e)
			{
				env.log().error("Error registering a watch on dir " + dir, e);
			}
		}
		return registerWatch;
	}

	public static void copyOrCreateFile(String filename, File nodeFolder, InputStream is) throws IOException
	{
		File file = new File(nodeFolder, filename);
		FileUtils.copyInputStreamToFile(is, file);
	}

}
