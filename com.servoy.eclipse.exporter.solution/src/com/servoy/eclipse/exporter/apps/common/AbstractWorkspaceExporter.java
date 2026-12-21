/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2011 Servoy BV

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

package com.servoy.eclipse.exporter.apps.common;

import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.io.FileUtils;
import org.apache.commons.io.filefilter.DirectoryFileFilter;
import org.apache.commons.io.filefilter.FalseFileFilter;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceDescription;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IExtension;
import org.eclipse.core.runtime.IExtensionPoint;
import org.eclipse.core.runtime.IExtensionRegistry;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.equinox.app.IApplication;
import org.eclipse.equinox.app.IApplicationContext;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;
import org.osgi.service.prefs.BackingStoreException;

import com.servoy.eclipse.exporter.apps.Activator;
import com.servoy.eclipse.model.DBITableLoader;
import com.servoy.eclipse.model.IPluginBaseClassLoaderProvider;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.builder.ServoyBuilder;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.EclipseMessages;
import com.servoy.eclipse.model.repository.EclipseRepositoryFactory;
import com.servoy.eclipse.model.repository.WorkspaceUserManager;
import com.servoy.eclipse.model.util.ModelUtils;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.j2db.J2DBGlobals;
import com.servoy.j2db.Messages;
import com.servoy.j2db.dataprocessing.IDataServer;
import com.servoy.j2db.persistence.ITableLoader;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.server.shared.IUserManager;
import com.servoy.j2db.server.shared.IUserManagerFactory;
import com.servoy.j2db.server.starter.IServerStarter;
import com.servoy.j2db.util.Settings;

/**
 * Common implementation for workspace based exporter applications.
 *
 * @author acostescu
 */
public abstract class AbstractWorkspaceExporter<T extends IArgumentChest> implements IApplication, IBundleStopListener
{

	public final static Integer EXIT_STOPPED = Integer.valueOf(1);
	public final static Integer EXIT_EXPORT_FAILED = Integer.valueOf(2);
	public final static Integer EXIT_INVALID_ARGS = Integer.valueOf(3);

	protected boolean verbose;
	protected boolean mustStop;
	protected Integer exitCode;

	private final Object stopLock = new Object();
	private boolean finished;

	private boolean initialAutoBuild = false;

	public Object start(IApplicationContext context)
	{
		Activator.getDefault().addBundleStopListener(this);

		synchronized (stopLock)
		{
			finished = false;
		}

		try
		{
			mustStop = false;
			exitCode = EXIT_OK;
			ModelUtils.setUIDisabled(true);

			T configuration = createArgumentChest(context);
			if (configuration.isInvalid())
			{
				outputError(configuration.getHelpMessage());
				exitCode = EXIT_INVALID_ARGS;
			}
			else if (configuration.mustShowHelp())
			{
				output(configuration.getHelpMessage());
			}
			else
			{
				verbose = configuration.isVerbose();

				// load settings from given file if specified as command line argument
				if (configuration.getSettingsFileName() != null)
				{
					File f = new File(configuration.getSettingsFileName());
					if (f.exists())
					{
						try
						{
							outputExtra("Loading settings from: " + f.getAbsolutePath());
							Settings s = Settings.getInstance();
							s.loadFromFile(f);

							Activator.getDefault().getBundle().getBundleContext().registerService(Settings.class, s, null);
						}
						catch (IOException e)
						{
							ServoyLog.logError(e);
							outputError("Failed to load settings: " + e.getMessage() + ". Check workspace log.");
						}
					}
				}

				if (configuration.getAppServerDir() != null)
				{
					File f = new File(configuration.getAppServerDir());
					if (f.exists() && f.isDirectory())
					{
						// set correct application server dir
						Settings.getInstance().put(J2DBGlobals.SERVOY_APPLICATION_SERVER_DIRECTORY_KEY, f.getAbsolutePath());
					}
					else
					{
						outputError("Incorrect value for application server location. '" + configuration.getAppServerDir() +
							(!f.exists() ? "' does not exist." : " is not a directory"));
					}
				}

				// initialize app server
				initializeApplicationServer(configuration);

				if (getApplicationServer() != null)
				{
					initialAutoBuild = getWorkspace().isAutoBuilding();

					try
					{
						if (initialAutoBuild)
						{
							outputExtra("Temporarily disabling auto-build.");
							IWorkspaceDescription description = getWorkspace().getDescription();
							description.setAutoBuilding(false); // this doesn't actually apply
							try
							{
								getWorkspace().setDescription(description); // apply
							}
							catch (CoreException e)
							{
								ServoyLog.logError(e);
								// continuing would only lead to potential deadlock, if auto-build cannot be turned off
								outputError("EXPORT FAILED. Cannot export solution(s) '" + configuration.getSolutionNamesAsString() +
									"'; unable to turn off auto-build. Check workspace log.");
								exitCode = EXIT_EXPORT_FAILED;
							}
						}

						if (exitCode == EXIT_OK)
						{
							// set up eclipse messages
							Messages.customMessageLoader = new EclipseMessages();

							if (!mustStop)
							{
								// export
								checkAndExportSolutions(configuration);
							}
						}
					}
					finally
					{
						getApplicationServer().doNativeShutdown();
						try
						{
							getWorkspace().save(true, null);
						}
						catch (CoreException e)
						{
							ServoyLog.logError(e);
						}
						catch (RuntimeException e)
						{
							// known Eclipse Platform bug: SaveManager.forEachProjectInParallel can throw an
							// ArrayIndexOutOfBoundsException (instead of the CoreException it means to report)
							// when exactly one project's save callback fails; log and continue shutdown rather
							// than letting this abort the runner (see eclipse-platform/eclipse.platform#2869)
							ServoyLog.logError(e);
						}
					}
				}
			}
		}
		finally
		{
			synchronized (stopLock)
			{
				finished = true;
				stopLock.notify();
			}
		}
		if (exitCode.equals(EXIT_OK)) output("Export DONE.");
		return exitCode;
	}


	protected abstract T createArgumentChest(IApplicationContext context);

	public void bundleStopping(BundleContext context)
	{
		restoreAutoBuildIfNeeded();
	}

	private void restoreAutoBuildIfNeeded()
	{
		// the problem here is that when we try to restore, an auto-build will most likely be scheduled and we get an error in the log
		// that some jobs were still started when the workbench closed; so we try to execute this as late as possible (when bundle is stopped)
		if (initialAutoBuild)
		{
			outputExtra("Re-enabling auto-build.");
			try
			{
				// try to restore the auto-build flag without triggering a build that will load TypeCreate/TypeProvider & hang on instantiating ServoyModel
				IEclipsePreferences node = InstanceScope.INSTANCE.getNode(ResourcesPlugin.PI_RESOURCES);
				node.putBoolean(ResourcesPlugin.PREF_AUTO_BUILDING, true);
				node.flush();
			}
			catch (BackingStoreException e)
			{
				ServoyLog.logError(e);
				outputError("Cannot restore auto-build flag. Check workspace log.");
			}
		}
	}

	protected IWorkspace getWorkspace()
	{
		return ResourcesPlugin.getWorkspace();
	}

	protected IApplicationServerSingleton getApplicationServer()
	{
		return ApplicationServerRegistry.get();
	}

	protected ExportServoyModel getExportServoyModel()
	{
		return ServoyModelProvider.getModel();
	}

	protected void checkAndExportSolutions(T configuration)
	{
		List<IProject> importedProjects = new ArrayList<IProject>();
		List<IProject> existingClosedProjects = new ArrayList<IProject>();
		try
		{
			outputExtra("Importing existing projects into workspace and opening closed ones if needed. " +
				(configuration.shouldAggregateWorkspace() ? "(checking child folders for projects as well)" : ""));
			IWorkspace workspace = getWorkspace();
			File wr = workspace.getRoot().getLocation().toFile();

			// SVY-21579: opening projects triggers WST's ServerPreferenceModifyListener, which (on a fresh
			// workspace with an empty "runtimes" preference) hands an empty string to a handler-less XML
			// parser and prints a spurious "[Fatal Error] :1:1: Premature end of file." line to System.err.
			// The export is unaffected; filter out only that noise line while importing/opening projects.
			PrintStream originalErr = System.err;
			PrematureEndOfFileFilterStream errFilter = new PrematureEndOfFileFilterStream(originalErr);
			System.setErr(errFilter);
			try
			{
				importExistingAndOpenClosedProjects(wr, workspace, importedProjects, existingClosedProjects);

				if (configuration.shouldAggregateWorkspace())
				{
					// also import existing projects in subfolders
					for (File f : FileUtils.listFilesAndDirs(wr, FalseFileFilter.INSTANCE, DirectoryFileFilter.DIRECTORY))
					{
						if (f.getAbsolutePath().contains(".metadata")) continue;
						importExistingAndOpenClosedProjects(f, workspace, importedProjects, existingClosedProjects);
					}
				}

				outputExtra("Refreshing projects.");
				IProject[] prjs = workspace.getRoot().getProjects();
				try
				{
					for (IProject p : prjs)
					{
						if (p.isOpen() && p.exists())
						{
							p.refreshLocal(IResource.DEPTH_INFINITE, null);
						}
					}
				}
				catch (CoreException e)
				{
					ServoyLog.logError(e);
					outputError("Refresh project roots encountered a problem. Check workspace log.");
				}
			}
			finally
			{
				// hand over a last line that has no line terminator yet, then restore the real stream
				errFilter.flush();
				System.setErr(originalErr);
			}

			ExportServoyModel sm = getExportServoyModel();

			String[] solutionNames = configuration.getSolutionNames();
			for (int i = 0; i < solutionNames.length && exitCode == EXIT_OK; i++)
			{
				String solutionName = solutionNames[i];

				outputExtra("Refreshing and loading projects used by solution " + solutionName + ".");
				sm.initialize(solutionName); // the actual refresh of solution projects happens in the modified EclipseRepository load; this just loads all modules (because it reloads all form security info)

				if (!mustStop)
				{
					if (sm.getActiveProject() != null && sm.getActiveResourcesProject() != null)
					{
						ServoyProject[] modules = sm.getModulesOfActiveProject();

						if (!mustStop)
						{
							// let subclasses react to the freshly-activated solution/resources project
							// before the build/marker check runs (e.g. auto-creating in-memory test
							// tables so forms bound to those tables don't fail the build with
							// "table is not accessible")
							afterSolutionActivated(configuration, solutionName);

							// check project markers
							// for solution and/or (some) modules
							List<IMarker> errors = new ArrayList<IMarker>();
							List<IMarker> warnings = new ArrayList<IMarker>();
							if (configuration.skipBuild())
							{
								outputExtra("Servoy build is skipped due to given configuration; make sure your solution is correct when using this option.");
							}
							else
							{
								outputExtra("Checking for problem markers");
								sm.buildActiveProjects(null, true);

								checkProjectMarkers(modules, errors, warnings, configuration);

								// for resources project
								splitMarkers(sm.getActiveResourcesProject().getProject(), errors, warnings);
							}
							boolean returnDueToErrors = false;
							if (errors.size() > 0)
							{
								output("Found error markers in solution " + solutionName);

								if (configuration.shouldIgnoreBuildErrors())
								{
									for (IMarker marker : errors)
									{
										outputMarker(marker, true);
									}
									output("Ignoring error markers. ('-ie' was used)");
									if (!verbose) output("(use -verbose for more information)");
								}
								else
								{
									for (IMarker marker : errors)
									{
										outputMarker(marker, false);
									}
									outputError("EXPORT FAILED. Solution '" + solutionName + "' will NOT be exported. It has error markers.");
									exitCode = EXIT_EXPORT_FAILED;
									returnDueToErrors = true;
								}
							}

							if (!mustStop)
							{

								if (warnings.size() > 0)
								{
									output("Found warning markers in projects for solution " + solutionName);
									if (verbose || returnDueToErrors)
									{
										for (IMarker marker : warnings)
										{
											outputMarker(marker, false);
										}
									}
								}
								if (returnDueToErrors) return;
								// now we really export
								exportActiveSolution(configuration);
							}
						}
					}
					else
					{
						outputError("EXPORT FAILED. Solution '" + solutionName + "' will NOT be exported. It cannot be activated.");
						exitCode = EXIT_EXPORT_FAILED;
					}
				}
			}
		}
		finally
		{
			outputExtra("Restoring closed projects if needed.");
			for (IProject p : existingClosedProjects)
			{
				try
				{
					p.close(null);
				}
				catch (CoreException e)
				{
					ServoyLog.logError(e);
					outputError("Cannot restore project '" + p.getName() + "' to it's closed state after export. Check workspace log.");
				}
			}
			outputExtra("Removing imported projects from workspace (without removing content) if needed.");
			for (IProject p : importedProjects)
			{
				try
				{
					p.delete(false, true, null);
				}
				catch (CoreException e)
				{
					ServoyLog.logError(e);
					outputError("Cannot remove project (not content) '" + p.getName() + "' from workspace after export. Check workspace log.");
				}
			}
		}
	}


	protected void importExistingAndOpenClosedProjects(File sourceFolder, IWorkspace workspace, List<IProject> importedProjects,
		List<IProject> existingClosedProjects)
	{
		IWorkspaceRoot workspaceRoot = workspace.getRoot();
		boolean useLinks = !workspaceRoot.getLocation().toFile().equals(sourceFolder);
		File[] files = sourceFolder.listFiles();
		if (files == null) return;
		for (File f : files)
		{
			// this assumes that the name defined in ".project" matches the name of the parent folder;
			// if needed in the future, Workspace.loadProjectDescription(<.project>) can be used before we create the Project instance
			if (f.isDirectory() && new File(f, ".project").exists())
			{
				try
				{
					IProjectDescription pd = workspace.loadProjectDescription(IPath.fromFile(new File(f, ".project")));
					IProject p = workspaceRoot.getProject(pd.getName());
					if (!p.exists() || !p.isOpen())
					{
						outputExtra("Trying to import project '" + p.getName() + "' from location '" + f.getAbsolutePath() + "' into workspace.");
						boolean existed = p.exists();
						if (!existed)
						{
							if (useLinks || !p.getName().equals(f.getName())) // so if real project dir is not in the workspace root, or if it's .project says it should have a different name then it's dir name, then it's a "link"
							{
								// create a new project in this workspace linking to the real project location
								IProjectDescription projectDescription = workspaceRoot.getWorkspace().newProjectDescription(p.getName());
								projectDescription.setLocationURI(f.toURI());
								p.create(projectDescription, null);
								outputExtra("Project '" + p + "' created/imported as a link into workspace");

							}
							else
							{
								// real project location is default - directly inside workspace folder
								p.create(pd, new NullProgressMonitor());
								outputExtra("Project '" + p + "' created/imported into workspace");
							}
							importedProjects.add(p);
						}
						if (!p.isOpen())
						{
							p.open(null);

							if (existed)
							{
								if (!p.getLocation().toFile().equals(f))
								{
									outputError("Cannot use project in alternate location '" + f.getAbsolutePath() +
										"'. Another project with that name is already present in workspace from location '" +
										p.getLocation().toFile().getAbsolutePath() + "'.");
								}

								// if a previous export operation managed to create the project but failed to open it, subsequent exports
								// should try to temporarily open it again (useful for automatic build systems where it would be hard to know why the projects are not used anymore otherwise)
								existingClosedProjects.add(p);
							}

						}
					}
					else if (useLinks && !p.getLocation().toFile().equals(f))
					{
						outputError("Cannot use project in alternate location '" + f.getAbsolutePath() +
							"'. Another project with that name is already present in workspace from location '" + p.getLocation().toFile().getAbsolutePath() +
							"'.");
					}
				}
				catch (CoreException e)
				{
					ServoyLog.logError(e);
					outputError("Cannot import and open project '" + f.getName() + "' into workspace. Check workspace log.");
				}
			}
		}
	}

	/**
	 * Can be overridden to change the list of solutions that are checked - to check only some modules for example.
	 */
	protected void checkProjectMarkers(ServoyProject[] solutionProjects, List<IMarker> errors, List<IMarker> warnings, T config)
	{
		for (ServoyProject module : solutionProjects)
		{
			splitMarkers(module.getProject(), errors, warnings);
		}
	}

	protected abstract void exportActiveSolution(T configuration);

	/**
	 * Called right after the given solution has been activated (its resources
	 * project and {@code DataModelManager} are set) but before the build/problem-marker
	 * check runs. No-op by default; subclasses that need live database access during
	 * the build (unlike WAR/solution/mobile export, which only read the repository/model)
	 * can override this to prepare data sources - for example, auto-creating in-memory
	 * test tables from cached {@code .dbi} metadata so that forms bound to those tables
	 * don't fail the build with "table is not accessible".
	 */
	protected void afterSolutionActivated(T configuration, String solutionName)
	{
		// no-op by default
	}

	private void splitMarkers(IProject project, List<IMarker> errors, List<IMarker> warnings)
	{
		try
		{
			IMarker[] markers = project.findMarkers(ServoyBuilder.SERVOY_MARKER_TYPE, true, IResource.DEPTH_INFINITE);
			for (IMarker marker : markers)
			{
				if (marker.getAttribute(IMarker.SEVERITY, IMarker.SEVERITY_INFO) == IMarker.SEVERITY_ERROR)
				{
					errors.add(marker);
				}
				else
				{
					warnings.add(marker);
				}
			}
		}
		catch (CoreException e)
		{
			ServoyLog.logError(e);
			outputError("Marker check encountered a problem. Check workspace log.");
		}
	}

	public void stop()
	{
		mustStop = true;
		exitCode = EXIT_STOPPED;
		output("Stopping export...");
		synchronized (stopLock)
		{
			if (!finished)
			{
				try
				{
					stopLock.wait();
				}
				catch (InterruptedException e)
				{
					ServoyLog.logWarning("Interrupted while waiting for requested application stop.", e);
				}
			}
		}
	}

	private void initializeApplicationServer(IArgumentChest configuration)
	{
		BundleContext bc = Activator.getDefault().getBundle().getBundleContext();

		//register a table loader so the server will use this if present
		if (configuration.shouldExportUsingDbiFileInfoOnly())
		{
			ITableLoader tableLoader = new DBITableLoader();
			bc.registerService(ITableLoader.class, tableLoader, null);
		}

		ServiceReference<IServerStarter> ref = bc.getServiceReference(IServerStarter.class);
		IServerStarter ss = bc.getService(ref);
		if (ss != null)
		{
			try
			{
				IExtensionRegistry reg = Platform.getExtensionRegistry();
				IExtensionPoint ep = reg.getExtensionPoint(IPluginBaseClassLoaderProvider.EXTENSION_ID);
				IExtension[] extensions = ep.getExtensions();
				if (extensions != null && extensions.length > 0)
				{
					for (IExtension extension : extensions)
					{
						IPluginBaseClassLoaderProvider provider = (IPluginBaseClassLoaderProvider)extension.getConfigurationElements()[0]
							.createExecutableExtension(
								"class");
						ss.setBaseClassloader(provider.getClassLoader());
						break; //we support only one
					}
				}
				else
				{
					throw new IllegalStateException("Could not load plugin base classloader provider");
				}
				ss.init();
				ss.setRepositoryFactory(new EclipseRepositoryFactory());
				ss.setUserManagerFactory(new IUserManagerFactory()
				{
					public IUserManager createUserManager(IDataServer dataServer)
					{
						return new WorkspaceUserManager();
					}
				});
				ss.start(true);
			}
			catch (Exception e)
			{
				ServoyLog.logError(e);
				outputError("EXPORT FAILED. Cannot initialize app. server. Check workspace log.");
				exitCode = EXIT_EXPORT_FAILED;
			}

			ServoyModelFinder.initializeServoyModelProvider("exporter");
			ServoyModelFinder.getServoyModel(); // initialise servoy model as well
		}
		else
		{
			outputError("EXPORT FAILED. Cannot initialize exporter due to missing app. server starter extension.");
			exitCode = EXIT_EXPORT_FAILED;
		}
	}

	/**
	 * A {@link PrintStream} wrapper that drops the single spurious line
	 * <code>[Fatal Error] :1:1: Premature end of file.</code> (in any JVM locale) that WST's
	 * {@code ServerPreferenceModifyListener} causes a handler-less JAXP parser to write to
	 * {@code System.err} when projects are opened on a fresh workspace (SVY-21579). Every other
	 * byte/line is forwarded unchanged to the wrapped stream so genuine errors are never hidden.
	 * <p>
	 * The JAXP default error handler emits the line via {@code System.err.println(String)}, so
	 * filtering is done line-by-line: bytes are buffered until a line terminator and the completed
	 * line is forwarded only when it is not the known noise line. The noise line is recognised by its
	 * <code>[Fatal Error] :1:1:</code> prefix (empty system id), not by the localized message text, so the error of a
	 * really empty project file, which carries its file name, is still shown.
	 */
	static final class PrematureEndOfFileFilterStream extends PrintStream
	{
		// JAXP prints the WST noise as "[Fatal Error] :1:1: <localized message>": an EMPTY system id (the WST listener
		// parses a String, not a file) at line 1, column 1. Matching only this prefix keeps the filter independent of the
		// JVM locale (the message text is localized) and leaves the error of a really empty project file alone: that one
		// carries the file name, e.g. "[Fatal Error] .classpath:1:1: ...".
		private static final String NOISE_PREFIX = "[Fatal Error] :1:1:";

		// the real stream we forward to; written to directly (never via super.*) so the
		// StreamEncoder inside PrintStream cannot route bytes back into this.write (SVY-21579)
		private final PrintStream delegate;

		// raw bytes of the current (not yet terminated) line
		private final java.io.ByteArrayOutputStream lineBuffer = new java.io.ByteArrayOutputStream();

		PrematureEndOfFileFilterStream(PrintStream delegate)
		{
			// give PrintStream a throwaway sink; we never let it reach super's buffer/encoder
			super(java.io.OutputStream.nullOutputStream(), true);
			this.delegate = delegate;
		}

		@Override
		public void write(int b)
		{
			bufferByte(b);
		}

		@Override
		public void write(byte[] buf, int off, int len)
		{
			for (int i = 0; i < len; i++)
			{
				bufferByte(buf[off + i]);
			}
		}

		private synchronized void bufferByte(int b)
		{
			lineBuffer.write(b);
			if (b == '\n')
			{
				flushLine();
			}
		}

		private void flushLine()
		{
			byte[] bytes = lineBuffer.toByteArray();
			lineBuffer.reset();
			// drop only the WST noise line (empty system id); everything else is forwarded unchanged
			if (isWstNoise(bytes)) return;
			delegate.write(bytes, 0, bytes.length);
		}

		private static boolean isWstNoise(byte[] lineBytes)
		{
			return new String(lineBytes, java.nio.charset.StandardCharsets.UTF_8).startsWith(NOISE_PREFIX);
		}

		@Override
		public synchronized void flush()
		{
			// forward any buffered partial line that was not the noise line, then flush the delegate
			if (lineBuffer.size() > 0)
			{
				byte[] bytes = lineBuffer.toByteArray();
				lineBuffer.reset();
				if (!isWstNoise(bytes))
				{
					delegate.write(bytes, 0, bytes.length);
				}
			}
			delegate.flush();
		}
	}

	public void outputExtra(String msg)
	{
		if (verbose) System.out.println(msg);
	}

	public void output(String msg)
	{
		System.out.println(msg);
	}

	public void outputMarker(IMarker marker, boolean outputExtra)
	{
		if (outputExtra && !verbose) return;
		String message = "    -" + marker.getAttribute(IMarker.MESSAGE, "Unknown marker message.");
		Object location = marker.getAttribute(IMarker.LOCATION, null);
		String path = marker.getResource().getLocation().toOSString();
		if (path != null)
		{
			if (location != null)
			{
				path = path + " : " + location;
			}
			message += " (" + path + ")";
		}
		output(message);
	}

	public void outputError(String msg)
	{
		System.err.println(msg);
	}
}
