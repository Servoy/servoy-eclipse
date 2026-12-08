/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2021 Servoy BV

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
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.stream.Collectors;

import org.apache.commons.io.FileUtils;
import org.apache.commons.io.filefilter.TrueFileFilter;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.FileLocator;
import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.IJobChangeEvent;
import org.eclipse.core.runtime.jobs.IJobChangeListener;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.core.runtime.jobs.JobChangeAdapter;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.PlatformUI;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.sablo.specification.CssLib;
import org.sablo.specification.CssLibSet;
import org.sablo.specification.NG2Config;
import org.sablo.specification.Package.DirPackageReader;
import org.sablo.specification.Package.IPackageReader;
import org.sablo.specification.Package.ZipPackageReader;
import org.sablo.specification.PackageSpecification;
import org.sablo.specification.PropertyDescription;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebLayoutSpecification;
import org.sablo.specification.WebObjectSpecification;
import org.sablo.specification.WebServiceSpecProvider;
import org.sablo.websocket.impl.ClientService;

import com.servoy.eclipse.model.ING2WarExportModel;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.ngpackages.ILoadedNGPackagesListener;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.eclipse.model.util.IEditorRefresh;
import com.servoy.eclipse.model.util.ModelUtils;
import com.servoy.eclipse.model.util.SerialRule;
import com.servoy.eclipse.model.war.exporter.ITiNGExportModel;
import com.servoy.eclipse.model.war.exporter.IWarPrecompressModel;
import com.servoy.eclipse.ngclient.ui.utils.DeterministicTarball;
import com.servoy.eclipse.ngclient.ui.utils.ZipUtils;
import com.servoy.j2db.util.DeletePathVisitor;
import com.servoy.j2db.util.Pair;
import com.servoy.j2db.util.SortedList;
import com.servoy.j2db.util.Utils;

/**
 * @author jcompager
 * @since 2021.06
 */
public class WebPackagesListener implements ILoadedNGPackagesListener
{
	// list of packages that are in node/projects folder
	private static final String[] defaultPackages = new String[] { "@servoy/servoydefault", "@servoy/dialogs", "@servoy/ngclientutils", "@servoy/window" };
	// SVY-21502: @servoy/public is the one internal package consumed as a real COMPILED library (no tsconfig
	// paths alias - it resolves from node_modules). It is pre-built at the ngclient.ui Maven build into the
	// plugin's node/tarballs/ folder and shipped; at solution-build time it is COPIED into the solution's
	// .tarballs/ and installed from there instead of running 'ng build @servoy/public' per solution. The four
	// default component packages above are SOURCE packages (resolved via a tsconfig paths alias to their live
	// projects/<name>/src/public-api); for them a dependency-only tarball (just a package.json) is shipped in the same
	// folder and installed, because pnpm only installs the third party dependencies of a tarball package.
	private static final String PUBLIC_PACKAGE = "@servoy/public";
	private static final Map<String, String> NG1MAPPING = new HashMap<>();
	static
	{
		Arrays.sort(defaultPackages);
		NG1MAPPING.put("@servoy/ngclientutils", "servoy_ng_only_services");
		NG1MAPPING.put("@servoy/dialogs", "servoydefaultservices");
		NG1MAPPING.put("@servoy/servoydefault", "servoydefault");
	}

	/**
	 * SVY-21502: pure string rule behind {@code PackageCheckerJob.resolveCssLibUrl} (extracted to the outer class so
	 * it can be unit tested without an OSGi/Activator context). Rewrites a {@link CssLib} <code>~</code>-prefixed URL
	 * to the path used as an <code>angular.json</code> global style entry: for an INTERNAL default component in pnpm
	 * mode, <code>~@servoy/&lt;name&gt;/&lt;rest&gt;</code> becomes <code>./projects/&lt;name&gt;/&lt;rest&gt;</code>
	 * (the live, file-watched source, since these are not installed into <code>node_modules</code>); every other URL
	 * keeps the <code>./node_modules/</code> mapping.
	 *
	 * @param url the CssLib url (may be <code>null</code>)
	 * @param pnpmMode whether pnpm mode is active (npm mode always maps to node_modules)
	 * @param internalDefaultPackages the SORTED set of internal default component npm names (binary-searched)
	 * @return the rewritten url, or <code>null</code> if <code>url</code> was <code>null</code>
	 */
	public static String rewriteCssLibUrl(String url, boolean pnpmMode, String[] internalDefaultPackages)
	{
		if (url == null) return null;
		if (pnpmMode && url.startsWith("~@servoy/"))
		{
			String afterTilde = url.substring(1); // drop '~' -> @servoy/<name>/<rest>
			int firstSlash = afterTilde.indexOf('/');
			int secondSlash = afterTilde.indexOf('/', firstSlash + 1);
			if (secondSlash > 0)
			{
				String npmName = afterTilde.substring(0, secondSlash); // @servoy/<name>
				String rest = afterTilde.substring(secondSlash + 1); // <rest>
				if (internalDefaultPackages != null && Arrays.binarySearch(internalDefaultPackages, npmName) >= 0)
				{
					// internal source package: CSS lives in the live projects/<name>/ source, not node_modules
					return "./projects/" + npmName.substring(npmName.indexOf('/') + 1) + "/" + rest;
				}
			}
		}
		return url.replace("~", "./node_modules/");
	}

	/**
	 * SVY-21502: pure name rule for the shipped <code>@servoy/public</code> tarball (extracted to the outer class for
	 * unit testing). Named by version - <code>servoy-public-&lt;version&gt;.tgz</code> - the same name the Maven
	 * <code>pack_public</code> script produces; falls back to the unversioned <code>servoy-public.tgz</code> when the
	 * version is <code>null</code> (should not happen for a shipped plugin).
	 */
	public static String publicTarballName(String version)
	{
		return version != null ? "servoy-public-" + version + ".tgz" : "servoy-public.tgz";
	}

	/**
	 * SVY-21734: an explicitly configured <code>servoy.pnpmPath</code> always wins over the bundled pnpm.
	 *
	 * @param configuredPath the already normalized <code>servoy.pnpmPath</code> value (may be <code>null</code>)
	 * @param bundledPnpm the extracted bundled pnpm (may be <code>null</code>)
	 */
	public static File preferConfiguredPnpm(String configuredPath, File bundledPnpm)
	{
		return configuredPath != null ? new File(configuredPath) : bundledPnpm;
	}

	/**
	 * SVY-21734: without a usable node and pnpm, <code>Activator.createNPMCommand</code> hands out no-op commands that
	 * "succeed" without doing anything.
	 *
	 * @return an error message when node or pnpm is missing (<code>null</code> or not an existing file), otherwise <code>null</code>
	 */
	public static String missingPnpmRuntimeMessage(File node, File pnpm)
	{
		if (node != null && node.isFile() && pnpm != null && pnpm.isFile()) return null;
		return "servoy.jsRuntime=pnpm is set but node (" + node + ") or pnpm (" + pnpm +
			") is not available; check servoy.pnpmPath / servoy.nodePath / servoy.npmPath. Titanium NG build aborted.";
	}

	/**
	 * SVY-21502: whether a web package version is a nightly build (a <code>-pre</code> prerelease, e.g.
	 * <code>2026.9.1-pre</code> or <code>2026.9.1-pre.3</code>) whose content may change without a version change.
	 * Release candidates (<code>-rc</code>) and releases are not nightlies.
	 */
	public static boolean isNightlyVersion(String version)
	{
		if (version == null) return false;
		int dash = version.indexOf('-');
		if (dash < 0) return false;
		// strip build metadata (+...) and look at the first prerelease identifier
		String prerelease = version.substring(dash + 1).split("\\+")[0];
		String first = prerelease.split("\\.")[0];
		return first.matches("pre\\d*");
	}

	/**
	 * SVY-21734: installing without the web-package tarballs gives a broken Angular build.
	 *
	 * @return an error message listing the packages that could not be packed, or <code>null</code> when there are none
	 */
	public static String packFailuresMessage(Collection<String> failedPackages)
	{
		if (failedPackages == null || failedPackages.isEmpty()) return null;
		return "pnpm mode: could not create the tarball(s) for " + failedPackages +
			"; installing without them would give a broken Angular build. Titanium NG build aborted (see the messages above).";
	}

	public static String generateAllComponentsModuleContent(Collection<PackageSpecification< ? >> packages)
	{
		StringBuilder allComponentsModule = new StringBuilder(256);
		allComponentsModule.append("import { NgModule } from '@angular/core';\n");
		packages.forEach(spec -> {
			if (spec.hasStandaloneComponents())
			{
				allComponentsModule.append("import { ");
				allComponentsModule.append(spec.getNg2Components());
				allComponentsModule.append(" } from '");
				allComponentsModule.append(spec.getNpmPackageName());
				allComponentsModule.append("';\n");
			}
			else if (spec.getNg2Module() != null)
			{
				allComponentsModule.append("import { ");
				allComponentsModule.append(spec.getNg2Module());
				allComponentsModule.append(" } from '");
				allComponentsModule.append(spec.getNpmPackageName());
				allComponentsModule.append("';\n");
			}
		});

		allComponentsModule.append("@NgModule({\n imports: [\n");
		packages.forEach(spec -> {
			if (spec.hasStandaloneComponents())
			{
				for (String component : spec.getNg2Components().split(","))
				{
					allComponentsModule.append(component.trim());
					allComponentsModule.append(",\n");
				}
			}
			else if (spec.getNg2Module() != null)
			{
				allComponentsModule.append(spec.getNg2Module());
				allComponentsModule.append(",\n");
			}
		});

		allComponentsModule.append(" ],\n exports: [\n");
		packages.forEach(spec -> {
			if (spec.hasStandaloneComponents())
			{
				for (String component : spec.getNg2Components().split(","))
				{
					allComponentsModule.append(component.trim());
					allComponentsModule.append(",\n");
				}
			}
			else if (spec.getNg2Module() != null)
			{
				allComponentsModule.append(spec.getNg2Module());
				allComponentsModule.append(",\n");
			}
		});
		allComponentsModule.append(" ]\n})\nexport class AllComponentsModule { }\n");
		return allComponentsModule.toString();
	}

	/**
	 * @author jcompanger
	 * @since 2021.06
	 */
	public static final class PackageCheckerJob extends Job
	{
		private final Environment env;
		private final ITiNGExportModel warExportModel;
		private final File projectFolder;
		private final String whatToRun;
		// SVY-21502: the solution whose committed ng_web_packages/pnpm-build-approvals.json governs the pnpm build
		// scripts. For a Developer build this is null and the active solution project is used; for a WAR export it
		// is the exported solution name so the headless path can read the committed lists with no UI.
		private final String approvalsSolutionName;
		// pnpm mode: packages that could not be packed/copied into a tarball. Installing without them would silently
		// produce a broken Angular build, so the job fails loud when this is not empty.
		private final List<String> packFailures = new ArrayList<>();
		// SVY-21502: nightly (-pre) web packages whose packed content differs from the committed lockfile on a WAR/CI
		// export; when not empty the install is done non-frozen (see removeNonExportedComponents)
		private final List<String> changedNightlies = new ArrayList<>();

		/**
		 * @param name
		 */
		private PackageCheckerJob(String name, File projectFolder, ITiNGExportModel warExportModel)
		{
			this(name, projectFolder, warExportModel, null);
		}

		private PackageCheckerJob(String name, File projectFolder, ITiNGExportModel warExportModel, String approvalsSolutionName)
		{
			this(name, projectFolder, warExportModel, approvalsSolutionName, new Environment()
			{
			});
		}

		public PackageCheckerJob(String name, File projectFolder, ITiNGExportModel warExportModel, String approvalsSolutionName, Environment env)
		{
			super(name);
			this.env = env;
			this.warExportModel = warExportModel;
			this.projectFolder = projectFolder;
			this.approvalsSolutionName = approvalsSolutionName;
			String toRun = "build_debug_nowatch";
			if (warExportModel != null)
			{
				// skip the null values and the true value then it should just be "build"
				if (!Arrays.asList(null, "", "true").contains(warExportModel.exportNG2Mode()))
				{
					if ("sourcemaps".equals(warExportModel.exportNG2Mode()))
						toRun = "build_sourcemap";
					else if ("dev".equals(warExportModel.exportNG2Mode()))
						toRun = "build_debug_nowatch";
					else toRun = warExportModel.exportNG2Mode();
				}
				else
				{
					toRun = "build";
				}
			}
			else
			{
				if (Utils.isInTestingMode(null))
				{
					toRun = "build_sourcemap";
				}
			}
			whatToRun = toRun;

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

			StringOutputStream console = env.console();
			try
			{
				scheduled.incrementAndGet();
				long time = System.currentTimeMillis();
				writeConsole(console,
					"---- Starting Titanium NGClient solution/dependencies source check (" + DateTimeFormatter.ISO_LOCAL_TIME.format(LocalTime.now()) + ")");
				packFailures.clear();
				IStatus runtimeStatus = checkRuntimeAvailable(console);
				if (runtimeStatus != null) return runtimeStatus;

				SpecInfo info = collectSpecInfo(monitor);
				if (info == null) return Status.CANCEL_STATUS;

				PackageCheckResult check = prepareTarballsAndCheckPackages(info, console);
				boolean sourceChanged = check.sourceChanged;
				String packFailed = packFailuresMessage(packFailures);
				if (packFailed != null)
				{
					writeConsole(console, "\r\nERROR: " + packFailed + "\r\n");
					return new Status(IStatus.WARNING, getClass(), packFailed);
				}

				sourceChanged |= writeAllServices(info, console);
				if (!collectCssAndAssets(info, monitor)) return Status.CANCEL_STATUS;
				sourceChanged |= writeComponentTemplates(info, console);
				sourceChanged |= writeAllComponentsModule(info, console);
				sourceChanged |= updateAngularJsonStyles(info, console);
				sourceChanged |= updateAngularJsonAssets(info, console);
				sourceChanged |= ensureZoneJsPolyfill(console);
				if (needsInstallOrBuild(check.packageToInstall, sourceChanged))
				{
					if (warExportModel == null)
					{
						env.refreshOpenEditors();
					}
					IStatus installStatus = runInstallBlock(monitor, console, check.packageToInstall, sourceChanged, check.copiedPublicTarball);
					if (installStatus != null) return installStatus;
					IStatus buildStatus = runAngularBuild(monitor, console);
					if (buildStatus != null) return buildStatus;
				}
				else writeConsole(console, "Skipping install / build as no changes were found.");
				writeConsole(console, "Total time to check/install Titanium NG solution/dependencies into target folder: " + projectFolder + " is " +
					Math.round((System.currentTimeMillis() - time) / 1000) + " s.\n");
				return Status.OK_STATUS;
			}
			finally
			{
				finishAndReschedule(console);
			}
		}

		/**
		 * Everything the job needs from the running Developer (console, runtime, command creation, spec providers, UI and approvals).
		 * The default methods delegate to the existing static calls; tests override what they need.
		 */
		public interface Environment
		{
			default StringOutputStream console()
			{
				return Activator.getInstance().getConsole().outputStream();
			}

			default boolean isPnpmMode()
			{
				return Activator.isPnpmMode();
			}

			default void waitForNodeExtraction()
			{
				Activator.getInstance().waitForNodeExtraction();
			}

			default File nodePath()
			{
				return Activator.getInstance().getNodePath();
			}

			default File pnpmPath()
			{
				return Activator.getInstance().getPnpmPath();
			}

			default IRunNPMCommand createCommand(File folder, List<String> args)
			{
				return Activator.getInstance().createNPMCommand(folder, args);
			}

			default ILog log()
			{
				return Activator.getInstance().getLog();
			}

			default SpecProviderState specProviderState()
			{
				return WebComponentSpecProvider.getSpecProviderState();
			}

			default SpecProviderState serviceSpecProviderState()
			{
				return WebServiceSpecProvider.getSpecProviderState();
			}

			default java.net.URL bundleEntry(String path)
			{
				return Activator.getInstance().getBundle().getEntry(path);
			}

			default void refreshOpenEditors()
			{
				Display.getDefault().asyncExec(() -> {
					if (PlatformUI.getWorkbench().getActiveWorkbenchWindow() != null &&
						PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage() != null)
					{
						IEditorReference[] editorRefs = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage().getEditorReferences();
						for (IEditorReference editorRef : editorRefs)
						{
							IEditorPart editor = editorRef.getEditor(false);
							if (editor instanceof IEditorRefresh)
							{
								((IEditorRefresh)editor).refresh();
							}
						}
					}
				});
			}

			default boolean isDefaultPackageEnabled(String packageName)
			{
				return WebPackagesListener.isDefaultPackageEnabled(packageName);
			}

			default IContainer[] findContainersForLocation(java.net.URI uri)
			{
				return ResourcesPlugin.getWorkspace().getRoot().findContainersForLocationURI(uri);
			}

			default ConcurrentMap<File, DirectorySync> watchCreated()
			{
				return WebPackagesListener.watchCreated;
			}

			default DirectorySync createDirectorySync(File srcDir, File targetDir)
			{
				return new DirectorySync(srcDir, targetDir, null);
			}

			default void checkPackages(boolean ci)
			{
				WebPackagesListener.checkPackages(ci);
			}

			default void applyKnownPnpmBuildApprovals(File projectFolder, ITiNGExportModel warExportModel, String approvalsSolutionName,
				StringOutputStream console)
			{
				WebPackagesListener.applyKnownPnpmBuildApprovals(projectFolder, warExportModel, approvalsSolutionName, console);
			}

			default IStatus resolvePnpmBuildScriptApprovals(File projectFolder, ITiNGExportModel warExportModel, String approvalsSolutionName,
				IProgressMonitor monitor, StringOutputStream console)
			{
				return WebPackagesListener.resolvePnpmBuildScriptApprovals(projectFolder, warExportModel, approvalsSolutionName, monitor, console);
			}
		}

		/** The component/service/layout information collected from the spec providers. */
		public static final class SpecInfo
		{
			/** the css libraries of all (exported) services and components */
			public final CssLibSet cssLibs = new CssLibSet();
			/** true if the fontawesomepro package is used (then the free fontawesome css is not added) */
			public boolean hasFontAwesomePro = false;
			/** the angular.json assets of all (exported) services and components */
			public final Set<String> assetsToAdd = new HashSet<>();
			/** the layout tags (by template name) that need a structure template, with their spec and tag name */
			public final Map<String, Pair<WebLayoutSpecification, String>> structureTagNames = new HashMap<>();
			/** the services to generate imports for (sorted by name), with the reader of their package */
			public final Map<WebObjectSpecification, IPackageReader> ng2Services = new TreeMap<>(
				(spec1, spec2) -> spec1.getName().compareTo(spec2.getName()));
			/** the component and layout packages that have an angular module/standalone components (sorted by package name), with their reader */
			public final TreeMap<PackageSpecification< ? extends WebObjectSpecification>, IPackageReader> componentPackageSpecToReader = new TreeMap<>(
				(spec1, spec2) -> spec1.getPackageName().compareTo(spec2.getPackageName()));
		}

		/** The outcome of {@link PackageCheckerJob#prepareTarballsAndCheckPackages(SpecInfo, StringOutputStream)}. */
		public static final class PackageCheckResult
		{
			/** true if the build has to be triggered because no previously built output was found */
			public boolean sourceChanged = false;
			/** the install specifiers of the packages that are new or changed */
			public final Set<String> packageToInstall = new HashSet<>();
			/** pnpm mode only: the shipped @servoy/public tarball copied into .tarballs/, or null if it was not copied */
			public File copiedPublicTarball = null;
		}

		/**
		 * @return an error status when pnpm mode is on and node or pnpm are missing, otherwise null
		 */
		public IStatus checkRuntimeAvailable(StringOutputStream console)
		{
			if (env.isPnpmMode())
			{
				// without node + pnpm, createNPMCommand hands out no-op commands that "succeed" without doing anything
				env.waitForNodeExtraction();
				File node = env.nodePath();
				File pnpm = env.pnpmPath();
				String missingRuntime = missingPnpmRuntimeMessage(node, pnpm);
				if (missingRuntime != null)
				{
					writeConsole(console, "\r\nERROR: " + missingRuntime + "\r\n");
					env.log().error(missingRuntime);
					return new Status(IStatus.WARNING, getClass(), missingRuntime);
				}
			}
			return null;
		}

		/**
		 * Collects services, component packages, layouts, css libraries and assets (taking the export model into account).
		 *
		 * @return the info, or null if the monitor was cancelled
		 */
		public SpecInfo collectSpecInfo(IProgressMonitor monitor)
		{
			SpecInfo info = new SpecInfo();
			SpecProviderState serviceProviderState = env.serviceSpecProviderState();
			WebObjectSpecification[] allServices = serviceProviderState.getAllWebObjectSpecifications();
			for (WebObjectSpecification webObjectSpecification : allServices)
			{
				if (monitor.isCanceled()) return null;
				if (this.warExportModel != null && !this.warExportModel.getExportedPackagesExceptSablo().contains(webObjectSpecification.getPackageName()))
				{
					continue;
				}
				Set<CssLib> libs = webObjectSpecification.getNG2Config().getDependencies().getCssLibrary();
				if (libs != null)
				{
					info.cssLibs.addAll(libs);
					if ("@servoy/fontawesomepro".equals(webObjectSpecification.getNG2Config().getPackageName()))
					{
						info.hasFontAwesomePro = true;
					}
				}
				List<String> assets = webObjectSpecification.getNG2Config().getAssets().getAssetsList();
				if (assets != null)
				{
					info.assetsToAdd.addAll(assets);
				}
				if (webObjectSpecification.getNG2Config().getPackageName() != null)
				{
					if (env.isDefaultPackageEnabled(webObjectSpecification.getNG2Config().getPackageName()))
					{
						IPackageReader packageReader = serviceProviderState.getPackageReader(webObjectSpecification.getPackageName());
						info.ng2Services.put(webObjectSpecification, packageReader);
					}
				}
			}

			SpecProviderState specProviderState = env.specProviderState();
			for (PackageSpecification<WebObjectSpecification> entry : specProviderState.getWebObjectSpecifications().values())
			{
				if (monitor.isCanceled()) return null;
				if (this.warExportModel != null && !this.warExportModel.getExportedPackagesExceptSablo().contains(entry.getPackageName()))
				{
					continue;
				}

				String module = entry.getNg2Module();
				String packageName = entry.getNpmPackageName();
				if ((!Utils.stringIsEmpty(module) || entry.hasStandaloneComponents()) && !Utils.stringIsEmpty(packageName))
				{
					IPackageReader packageReader = specProviderState.getPackageReader(entry.getPackageName());
					info.componentPackageSpecToReader.put(entry, packageReader);
				}

				Set<CssLib> libs = entry.getNg2CssLibrary();
				if (libs != null)
				{
					info.cssLibs.addAll(libs);
				}
			}
			for (PackageSpecification<WebLayoutSpecification> entry : specProviderState.getLayoutSpecifications().values())
			{
				if (monitor.isCanceled()) return null;
				if (this.warExportModel != null && !this.warExportModel.getExportedPackagesExceptSablo().contains(entry.getPackageName()))
				{
					continue;
				}

				String module = entry.getNg2Module();
				String packageName = entry.getNpmPackageName();
				if ((!Utils.stringIsEmpty(module) || entry.hasStandaloneComponents()) && !Utils.stringIsEmpty(packageName))
				{
					IPackageReader packageReader = specProviderState.getPackageReader(entry.getPackageName());
					info.componentPackageSpecToReader.put(entry, packageReader);
				}

				Set<CssLib> libs = entry.getNg2CssLibrary();
				if (libs != null)
				{
					info.cssLibs.addAll(libs);
				}

				Map<String, WebLayoutSpecification> specifications = entry.getSpecifications();
				specifications.values().forEach(spec -> {
					String tagName = null;
					PropertyDescription tagType = spec.getProperty("tagType");
					if (tagType != null && tagType.getDefaultValue() != null && !"div".equals(tagType.getDefaultValue()))
					{
						tagName = (String)tagType.getDefaultValue();
						info.structureTagNames.put(tagName, new Pair<WebLayoutSpecification, String>(spec, tagName));
					}
					List<String> directives = spec.getDirectives();
					if (directives.size() > 0)
					{
						if (tagName == null) tagName = "div";
						else info.structureTagNames.remove(tagName);
						info.structureTagNames.put(spec.getName(), new Pair<WebLayoutSpecification, String>(spec, tagName));
					}
				});
			}
			return info;
		}

		/**
		 * SVY-21734/SVY-21502: in pnpm mode the shipped @servoy/public tarball is copied into .tarballs/ BEFORE the install block and
		 * before checkPackage; a missing tarball is recorded in packFailures (the caller aborts the job). Then checks which packages need
		 * to be installed.
		 */
		public PackageCheckResult prepareTarballsAndCheckPackages(SpecInfo info, StringOutputStream console)
		{
			PackageCheckResult result = new PackageCheckResult();
			if (env.isPnpmMode())
			{
				result.copiedPublicTarball = copyShippedPublicTarball(console);
				if (result.copiedPublicTarball == null) packFailures.add("@servoy/public");
			}
			if (info.ng2Services.size() > 0 || info.componentPackageSpecToReader.size() > 0)
			{
				File distIndexFile = new File(projectFolder, "dist/app/browser/index.html");
				result.sourceChanged = !distIndexFile.exists();
				if (result.sourceChanged)
				{
					writeConsole(console, "- build will be triggered; no previously build-generated files detected...");
				}
				try
				{
					File packageJson = new File(projectFolder, "package.json");
					String json = FileUtils.readFileToString(packageJson, "UTF-8");
					JSONObject jsonObject = new JSONObject(json);
					JSONObject dependencies = jsonObject.optJSONObject("dependencies");
					info.ng2Services.entrySet().forEach(entry -> {
						WebObjectSpecification spec = entry.getKey();
						NG2Config ng2Config = spec.getNG2Config();
						String packageName = ng2Config.getPackageName();
						IPackageReader packageReader = entry.getValue();
						String entryPoint = ng2Config.getEntryPoint();
						String pck = checkPackage(dependencies, packageName, packageReader, entryPoint, console);
						if (pck != null)
						{
							writeConsole(console, "- need to install package " + pck);
							result.packageToInstall.add(pck);
						}
					});

					info.componentPackageSpecToReader.entrySet().forEach(entry -> {
						PackageSpecification< ? extends WebObjectSpecification> spec = entry.getKey();
						String packageName = spec.getNpmPackageName();
						IPackageReader packageReader = entry.getValue();
						String entryPoint = spec.getEntryPoint();
						String pck = checkPackage(dependencies, packageName, packageReader, entryPoint, console);
						if (pck != null)
						{
							result.packageToInstall.add(pck);
						}
					});
				}
				catch (IOException e)
				{
					writeErrorToConsoleAndLog(console, e, "Exception while checking what packages should be installed: ");
					// TODO should we return a WARNING status here as we do for other failures?
				}
			}
			return result;
		}

		/**
		 * Rewrites the generated part of allservices.service.ts.
		 *
		 * @return true if the file changed
		 */
		public boolean writeAllServices(SpecInfo info, StringOutputStream console)
		{
			boolean changed = false;
			try
			{
				StringBuilder imports = new StringBuilder("// generated imports start\n");
				StringBuilder services = new StringBuilder("// generated services start\n");
				StringBuilder providers = new StringBuilder("// generated providers start\n");
				StringBuilder modules = new StringBuilder("// generated modules start\n");
				info.ng2Services.keySet().forEach(service -> {
					if (service.getNG2Config().getServiceName() != null)
					{
						if (this.warExportModel != null && !this.warExportModel.getAllExportedServicesWithoutSabloServices().contains(service.getName()))
						{
							return;
						}

						String moduleName = service.getNG2Config().getModuleName();
						// import the service
						imports.append("import { ");
						String serviceName = service.getNG2Config().getServiceName();
						imports.append(serviceName);
						// add it to the modules
						if (moduleName != null && modules.indexOf(moduleName + ',') == -1)
						{
							imports.append(',');
							imports.append(moduleName);
							modules.append(moduleName);
							modules.append(",\n");
						}
						imports.append(" } from '");
						imports.append(service.getNG2Config().getPackageName());
						imports.append("';\n");
						// add it to the service declarations as inject() field initializers
						services.append("private readonly ");
						services.append(ClientService.convertToJSName(service.getName()));
						services.append(" = inject(");
						services.append(serviceName);
						services.append(");\n");
						// add it to the providers (if it is not a module)
						if (!"aggridservice".equals(service.getPackageName()) && moduleName == null)
						{
							providers.append(serviceName);
							providers.append(",\n");
						}
					}
				});

				imports.append("// generated imports end");
				services.append("// generated services end");
				providers.append("// generated providers end");
				modules.append("// generated modules end");

				String content = FileUtils.readFileToString(new File(projectFolder, "src/ngclient/allservices.service.ts"), "UTF-8");
				String old = content;
				content = replace(content, "// generated imports start", "// generated imports end", imports);
				content = replace(content, "// generated services start", "// generated services end", services);
				content = replace(content, "// generated providers start", "// generated providers end", providers);
				content = replace(content, "// generated modules start", "// generated modules end", modules);
				if (!old.equals(content))
				{
					changed = true;
					writeConsole(console, "- services ts file changed");
					FileUtils.writeStringToFile(new File(projectFolder, "src/ngclient/allservices.service.ts"), content, "UTF-8");
				}
			}
			catch (IOException e)
			{
				writeErrorToConsoleAndLog(console, e, "Exception while generating allservices.service.ts: ");
				// TODO should we return a WARNING status here as we do for other failures?
			}
			return changed;
		}

		/**
		 * Adds the css libraries and assets of all (exported) components to the info.
		 *
		 * @return false if the monitor was cancelled
		 */
		public boolean collectCssAndAssets(SpecInfo info, IProgressMonitor monitor)
		{
			for (WebObjectSpecification spec : env.specProviderState().getAllWebObjectSpecifications())
			{
				if (monitor.isCanceled()) return false;
				if (warExportModel == null || warExportModel.getAllExportedComponents().contains(spec.getName()))
				{
					Set<CssLib> libs = spec.getNG2Config().getDependencies().getCssLibrary();
					if (libs != null)
					{
						info.cssLibs.addAll(libs);
					}
					List<String> assets = spec.getNG2Config().getAssets().getAssetsList();
					if (assets != null)
					{
						info.assetsToAdd.addAll(assets);
					}
				}
			}
			return true;
		}

		/**
		 * Rewrites the generated component/structure/viewchild regions of the form, designer, list form component and form template files.
		 *
		 * @return true if any file changed
		 */
		public boolean writeComponentTemplates(SpecInfo info, StringOutputStream console)
		{
			boolean sourceChanged = false;
			Map<String, Pair<WebLayoutSpecification, String>> structureTagNames = info.structureTagNames;
			ComponentTemplateGenerator generator = new ComponentTemplateGenerator();
			Pair<StringBuilder, StringBuilder> componentTemplates = generator.generateHTMLTemplate(warExportModel);
			// SVY-21460: the stateless formtemplate copy also stamps data-svy-name/data-svy-id on the
			// component element itself; runtime and designer copies keep using componentTemplates.
			Pair<StringBuilder, StringBuilder> formTemplateComponentTemplates = generator.generateHTMLTemplate(warExportModel, true);
			try
			{
				// adjust component templates
				String content = FileUtils.readFileToString(new File(projectFolder, "src/ngclient/form/form_component.component.ts"), "UTF-8");
				String editorContent = FileUtils.readFileToString(new File(projectFolder, "src/designer/designform_component.component.ts"), "UTF-8");
				String old = content;
				String oldEditor = editorContent;
				content = replace(content, "<!-- component template generate start -->", "<!-- component template generate end -->",
					componentTemplates.getLeft());
				content = replace(content, "// component viewchild template generate start", "// component viewchild template generate end",
					componentTemplates.getRight());
				editorContent = replace(editorContent, "<!-- component template generate start -->", "<!-- component template generate end -->",
					componentTemplates.getLeft());
				editorContent = replace(editorContent, "// component viewchild template generate start", "// component viewchild template generate end",
					componentTemplates.getRight());
				// add structure templates
				if (structureTagNames.size() > 0)
				{
					LayoutTemplates generateStructureTemplate = generateStructureTemplate(structureTagNames);
					content = replace(content, "<!-- structure template generate start -->", "<!-- structure template generate end -->",
						generateStructureTemplate.getFormComponentTemplate());
					content = replace(content, "// structure viewchild template generate start", "// structure viewchild template generate end",
						generateStructureTemplate.getViewChilds());

					editorContent = replace(editorContent, "<!-- structure template generate start -->", "<!-- structure template generate end -->",
						generateStructureTemplate.getFormComponentTemplate());
					editorContent = replace(editorContent, "// structure viewchild template generate start", "// structure viewchild template generate end",
						generateStructureTemplate.getViewChilds());

					String lfc = FileUtils.readFileToString(new File(projectFolder, "src/servoycore/listformcomponent/listformcomponent.ts"), "UTF-8");
					String oldLFC = lfc;
					lfc = replace(lfc, "<!-- structure template generate start -->", "<!-- structure template generate end -->",
						generateStructureTemplate.getLFFormComponentTemplate());
					lfc = replace(lfc, "// structure viewchild template generate start", "// structure viewchild template generate end",
						generateStructureTemplate.getViewChilds());
					if (!oldLFC.equals(lfc))
					{
						sourceChanged = true;
						writeConsole(console, "- LFC components ts file changed");
						FileUtils.writeStringToFile(new File(projectFolder, "src/servoycore/listformcomponent/listformcomponent.ts"), lfc, "UTF-8");
					}

				}
				if (!old.equals(content))
				{
					sourceChanged = true;
					writeConsole(console, "- components ts file changed");
					FileUtils.writeStringToFile(new File(projectFolder, "src/ngclient/form/form_component.component.ts"), content, "UTF-8");
				}

				if (!oldEditor.equals(editorContent))
				{
					sourceChanged = true;
					writeConsole(console, "- editor ts file changed");
					FileUtils.writeStringToFile(new File(projectFolder, "src/designer/designform_component.component.ts"), editorContent, "UTF-8");
				}

				// SVY-21460: keep the stateless form-template copy's component/structure/viewchild
				// marker regions filled the same way as the runtime and designer form components
				File formTemplateFile = new File(projectFolder, "src/formtemplate/formtemplate_component.component.ts");
				if (formTemplateFile.exists())
				{
					String formTemplateContent = FileUtils.readFileToString(formTemplateFile, "UTF-8");
					String oldFormTemplate = formTemplateContent;
					formTemplateContent = replace(formTemplateContent, "<!-- component template generate start -->",
						"<!-- component template generate end -->", formTemplateComponentTemplates.getLeft());
					formTemplateContent = replace(formTemplateContent, "// component viewchild template generate start",
						"// component viewchild template generate end", formTemplateComponentTemplates.getRight());
					if (structureTagNames.size() > 0)
					{
						LayoutTemplates generateStructureTemplate = generateStructureTemplate(structureTagNames);
						formTemplateContent = replace(formTemplateContent, "<!-- structure template generate start -->",
							"<!-- structure template generate end -->", generateStructureTemplate.getFormComponentTemplate());
						formTemplateContent = replace(formTemplateContent, "// structure viewchild template generate start",
							"// structure viewchild template generate end", generateStructureTemplate.getViewChilds());
					}
					if (!oldFormTemplate.equals(formTemplateContent))
					{
						sourceChanged = true;
						writeConsole(console, "- form template ts file changed");
						FileUtils.writeStringToFile(formTemplateFile, formTemplateContent, "UTF-8");
					}
				}

			}
			catch (IOException e1)
			{
				writeErrorToConsoleAndLog(console, e1, "Exception while adjusting component templates: ");
				// TODO should we return a WARNING status here as we do for other failures?
			}
			return sourceChanged;
		}

		/**
		 * Regenerates allcomponents.module.ts.
		 *
		 * @return true if the file changed
		 */
		public boolean writeAllComponentsModule(SpecInfo info, StringOutputStream console)
		{
			boolean changed = false;
			try
			{
				// generate the all components.module.ts
				String current = generateAllComponentsModuleContent(info.componentPackageSpecToReader.keySet());
				String content = FileUtils.readFileToString(new File(projectFolder, "src/ngclient/allcomponents.module.ts"), "UTF-8");

				if (!current.equals(content))
				{
					changed = true;
					writeConsole(console, "- component modules ts file changed");
					FileUtils.writeStringToFile(new File(projectFolder, "src/ngclient/allcomponents.module.ts"), current, "UTF-8");
				}
			}
			catch (IOException e1)
			{
				writeErrorToConsoleAndLog(console, e1, "Exception while generating allcomponents.module.ts: ");
				// TODO should we return a WARNING status here as we do for other failures?
			}
			return changed;
		}

		/**
		 * Updates the styles of angular.json.
		 *
		 * @return true if angular.json changed
		 */
		public boolean updateAngularJsonStyles(SpecInfo info, StringOutputStream console)
		{
			boolean changed = false;
			CssLibSet cssLibs = info.cssLibs;
			try
			{
				/* component/services imports */
				if (cssLibs.size() > -0)
				{
					File angularJSON = new File(projectFolder, "angular.json");
					String angularJSONContents = FileUtils.readFileToString(angularJSON, "UTF8");
					JSONObject json = new JSONObject(angularJSONContents);
					JSONArray styles = json.getJSONObject("projects").getJSONObject("ngclient2").getJSONObject("architect").getJSONObject("build")
						.getJSONObject("options").getJSONArray("styles");
					boolean[] stylesChanged = new boolean[] { false };
					if (!info.hasFontAwesomePro && cssLibs.size() + 2 != styles.length())
					{
						stylesChanged[0] = true;
					}
					else
					{
						for (CssLib style : cssLibs)
						{
							boolean[] styleFound = new boolean[] { false };
							String styleUrl = resolveCssLibUrl(style);
							styles.forEach(existingStyle -> {
								if (existingStyle.toString().equals(styleUrl))
								{
									styleFound[0] = true;
								}
							});
							if (!styleFound[0])
							{
								stylesChanged[0] = true;
								break;
							}
						}
					}
					if (stylesChanged[0])
					{
						// just write everything back to be sure the priority is respected
						writeConsole(console, "- styles source changed");
						changed = true;
						while (styles.length() > 0)
						{
							styles.remove(0);
						}
						if (!info.hasFontAwesomePro) styles.put("@fortawesome/fontawesome-free/css/all.css");
						for (CssLib style : cssLibs)
						{
							styles.put(resolveCssLibUrl(style));
						}
						styles.put("src/styles.css");
						FileUtils.write(angularJSON, json.toString(1), "UTF8", false);
					}
				}
			}
			catch (IOException e)
			{
				writeErrorToConsoleAndLog(console, e, "Exception while adjusting angular.json styles: ");
				// TODO should we return a WARNING status here as we do for other failures?
			}
			return changed;
		}

		/**
		 * Updates the assets of angular.json.
		 *
		 * @return true if angular.json changed
		 */
		public boolean updateAngularJsonAssets(SpecInfo info, StringOutputStream console)
		{
			boolean changed = false;
			try
			{
				if (info.assetsToAdd.size() > 0)
				{
					File angularJSON = new File(projectFolder, "angular.json");
					String angularJSONContents = FileUtils.readFileToString(angularJSON, "UTF8");
					JSONObject json = new JSONObject(angularJSONContents);
					JSONArray assets = json.getJSONObject("projects").getJSONObject("ngclient2").getJSONObject("architect").getJSONObject("build")
						.getJSONObject("options").getJSONArray("assets");
					boolean[] assetsChanged = new boolean[] { false };
					info.assetsToAdd.forEach((asset) -> {
						boolean[] assetFound = new boolean[] { false };
						assets.forEach(existingAsset -> {
							if (existingAsset.toString().equals(asset))
							{
								assetFound[0] = true;
							}
						});
						if (!assetFound[0])
						{
							assetsChanged[0] = true;
							if (asset.startsWith("{") && asset.endsWith("}"))
							{
								try
								{
									JSONObject assetJSONObject = new JSONObject(asset);
									assets.put(assetJSONObject);
								}
								catch (JSONException ex)
								{
									writeErrorToConsoleAndLog(console, ex, "Can't add asset object to angular.json: " + asset + ": ");
									// TODO should we return a WARNING status here as we do for other failures?
								}
							}
							else
							{
								assets.put(asset);
							}
						}
					});
					if (assetsChanged[0])
					{
						writeConsole(console, "- assets source changed");
						changed = true;
						FileUtils.write(angularJSON, json.toString(1), "UTF8", false);
					}
				}
			}
			catch (IOException e)
			{
				writeErrorToConsoleAndLog(console, e, "Exception while checking assets: ");
				// TODO should we return a WARNING status here as we do for other failures?
			}
			return changed;
		}

		/**
		 * Only ever consider bundling zone.js on the developer-run build; a WAR export (warExportModel != null,
		 * both from Developer and from the cloud) always stays zoneless regardless of the system property.
		 * On the developer run: if -Dti.ng.includezonejs is set we honour it (including "false"); if it is not
		 * set at all it defaults to true, so a developer run restores async patching by default and NG0100
		 * ExpressionChangedAfterItHasBeenCheckedError warnings keep surfacing (debugging aid).
		 *
		 * @return true if src/polyfills.ts changed
		 */
		public boolean ensureZoneJsPolyfill(StringOutputStream console)
		{
			boolean changed = false;
			if (warExportModel == null && "true".equals(System.getProperty("ti.ng.includezonejs", "true")))
			{
				// The app runs zoneless, so a fresh source copy has an empty src/polyfills.ts (no zone.js).
				// We add the zone.js import so async patching is restored.
				try
				{
					File polyfills = new File(projectFolder, "src/polyfills.ts");
					String polyfillsContents = polyfills.exists() ? FileUtils.readFileToString(polyfills, "UTF8") : "";
					if (!polyfillsContents.contains("import 'zone.js'"))
					{
						writeConsole(console, "- adding zone.js import to src/polyfills.ts (developer run, ti.ng.includezonejs not false)");
						changed = true;
						FileUtils.write(polyfills, "import 'zone.js';\r\n" + polyfillsContents, "UTF8", false);
					}
				}
				catch (IOException e)
				{
					writeErrorToConsoleAndLog(console, e, "Exception while adding zone.js to src/polyfills.ts: ");
					// TODO should we return a WARNING status here as we do for other failures?
				}
			}
			return changed;
		}

		/**
		 * @return true if an install and build must run: there are packages to install, a source file changed, there is no dist folder yet
		 *         or a clean install was requested
		 */
		public boolean needsInstallOrBuild(Set<String> packageToInstall, boolean sourceChanged)
		{
			return packageToInstall.size() > 0 || sourceChanged || !new File(projectFolder, "dist").exists() || cleanInstall.get();
		}

		/**
		 * The install block: npm builds dist-public, pnpm/npm add, frozen ci for a pnpm WAR export, update and npm dedup, surrounded by the pnpm
		 * build-script discovery demotion window (always closed in finally; approvals only run after a successful install).
		 *
		 * @return null if the block succeeded, otherwise the status the job must return
		 */
		public IStatus runInstallBlock(IProgressMonitor monitor, StringOutputStream console, Set<String> packageToInstall, boolean sourceChanged,
			File copiedPublicTarball)
		{
			// SVY-21502: in pnpm mode, before the first package-mutating pnpm command, generate the
			// solution-local pnpm-workspace.yaml from the KNOWN committed allow/deny lists so already-decided
			// build scripts run. The install block runs inside a strictDepBuilds-demotion window and
			// resolvePnpmBuildScriptApprovals (discover + prompt + rebuild) runs right after it.
			boolean pnpmMode = env.isPnpmMode();
			boolean installBlockSucceeded = false;
			// SVY-21502 §3.10/§6: a headless WAR export that reaches an undecided name@version build script
			// must FAIL LOUD; the approvals status is captured here (it runs in the finally below) and returned after the block.
			IStatus approvalsStatus = Status.OK_STATUS;
			if (pnpmMode)
			{
				env.applyKnownPnpmBuildApprovals(this.projectFolder, this.warExportModel, this.approvalsSolutionName, console);
				RunPNPMCommand.beginBuildScriptDiscoveryDemotion();
			}
			// SVY-21502 §4.1/§4.3: in pnpm mode the internal @servoy/* tarballs were already copied from the
			// shipped node/tarballs/ into .tarballs/ (before the checkPackage loop), so only npm mode still builds+packs dist-public.
			boolean internalTarballsFromShipped = env.isPnpmMode();
			try
			{
				// npm mode only: build the servoy/public dist. In pnpm mode the shipped public tarball is used.
				if (!internalTarballsFromShipped && (!new File(this.projectFolder, "dist-public").exists() || sourceChanged))
				{
					IStatus status = buildPublicDist(monitor, console);
					if (status != null) return status;
				}

				// SVY-21502 §3.11: a WAR export / headless CI build installs FROZEN against the committed pair;
				// it must NOT run an unfrozen 'pnpm add'. The Developer path stays NON-frozen.
				boolean frozenWarInstall = env.isPnpmMode() && this.warExportModel != null;
				if (!frozenWarInstall)
				{
					IStatus status = addPackages(monitor, console, packageToInstall, copiedPublicTarball);
					if (status != null) return status;
				}
				else
				{
					// WAR/CI path: pack dist-public (npm mode only), trim the components this war does not export via 'pnpm remove',
					// then the frozen 'ci' below installs everything.
					if (!env.isPnpmMode())
					{
						packPackage(new File(this.projectFolder, "dist-public"), "@servoy/public", console);
					}
					Status removeStatus = removeNonExportedComponents(monitor, console);
					if (removeStatus != null) return removeStatus;
				}
				// A "clean install" (the menu action) only means "wipe the target and regenerate from scratch";
				// it must NOT run a frozen 'pnpm install --frozen-lockfile'. (SVY-21502)
				cleanInstall.set(false);
				IStatus status = frozenWarInstall ? frozenInstall(monitor, console) : updatePackages(monitor, console);
				if (status != null) return status;
				// pnpm's global store + symlinked node_modules already deduplicate, so in pnpm mode neither the
				// 'dedup' verb nor the hand-written folder-deletion pass runs.
				if (!env.isPnpmMode())
				{
					status = npmDedup(monitor, console);
					if (status != null) return status;
				}
				installBlockSucceeded = true;
			}
			finally
			{
				// SVY-21502: close the install-only strictDepBuilds demotion window. When the installs
				// succeeded, discover the pending build scripts, prompt for the undecided ones (Developer UI only),
				// persist, and 'pnpm rebuild' - all BEFORE the Angular build. If an install failed (early return), only the window is closed.
				if (pnpmMode)
				{
					RunPNPMCommand.endBuildScriptDiscoveryDemotion();
					if (installBlockSucceeded)
					{
						approvalsStatus = env.resolvePnpmBuildScriptApprovals(this.projectFolder, this.warExportModel, this.approvalsSolutionName, monitor,
							console);
					}
				}
			}

			// SVY-21502 §6: in a headless WAR export a non-OK approvals status is a hard build failure.
			if (pnpmMode && approvalsStatus != null && approvalsStatus.getSeverity() == IStatus.ERROR)
			{
				return approvalsStatus;
			}
			return null;
		}

		/** npm mode: builds the dist-public library. */
		public IStatus buildPublicDist(IProgressMonitor monitor, StringOutputStream console)
		{
			IRunNPMCommand npmCommand = env.createCommand(this.projectFolder, Arrays.asList("run", "build_lib_debug_nowatch"));
			return runCommandStep(npmCommand, monitor, console, "build_lib_debug_nowatch", "npm run build_lib_debug_nowatch",
				"npm run build_lib_debug_nowatch");
		}

		/** Developer (and npm-mode) path: add the changed/new packages (unfrozen). */
		public IStatus addPackages(IProgressMonitor monitor, StringOutputStream console, Set<String> packageToInstall, File copiedPublicTarball)
		{
			List<String> command = new ArrayList<>();
			command.add("install");
			packageToInstall.forEach(packageName -> command.add(packageName));
			// also add the public api: in pnpm mode a directory dep does not bring its transitive deps, so
			// install a @servoy/public tarball; in npm mode keep installing the directory as before.
			if (env.isPnpmMode())
			{
				// SVY-21502: pass the tarball RELATIVE to the project folder (./.tarballs/<name>.tgz), not an absolute path,
				// so the committed lockfile stays portable across machines/OSes.
				command.add(relativeTarballSpecifier(copiedPublicTarball));
			}
			else
			{
				command.add("./dist-public/");
				// npm resolves peer dependencies (like @angular/core) of the solution packages to the newest matching version, not to the
				// version pinned in the root package.json; force the root versions so there is only one copy
				applyRootOverrides(this.projectFolder, console);
			}
			IRunNPMCommand npmCommand = env.createCommand(this.projectFolder, command);
			return runCommandStep(npmCommand, monitor, console, "npm install [many packages that are needed]", "npm install [many packages that are needed]",
				"npm install many, packages, that, we, need");
		}

		/** WAR/CI path in pnpm mode: install frozen against the committed package.json + lockfile pair. */
		public IStatus frozenInstall(IProgressMonitor monitor, StringOutputStream console)
		{
			// SVY-21502: frozen, unless a nightly (-pre) web package changed; then only that one is re-resolved
			IRunNPMCommand npmCommand = env.createCommand(this.projectFolder, Arrays.asList(changedNightlies.isEmpty() ? "ci" : "ci-unfrozen"));
			return runCommandStep(npmCommand, monitor, console, "npm ci", "npm ci", "npm ci");
		}

		/** Runs 'update' (npm or pnpm) in the project folder. */
		public IStatus updatePackages(IProgressMonitor monitor, StringOutputStream console)
		{
			IRunNPMCommand npmCommand = env.createCommand(this.projectFolder, Arrays.asList("update"));
			return runCommandStep(npmCommand, monitor, console, "npm update", "npm update", "npm update");
		}

		/** npm mode only: 'npm dedup' followed by our own dedup against the root node_modules. */
		public IStatus npmDedup(IProgressMonitor monitor, StringOutputStream console)
		{
			IRunNPMCommand npmCommand = env.createCommand(this.projectFolder, Arrays.asList("dedup"));
			IStatus status = runCommandStep(npmCommand, monitor, console, "npm dedup", "npm dedup", "npm dedup");
			if (status != null) return status;
			long dedupTime = System.currentTimeMillis();
			dedupAgainstRootNodeModules(this.projectFolder, console);
			writeConsole(console,
				"Node NPM dedup time (root node_modules/solution node_modules): " +
					Math.round((System.currentTimeMillis() - dedupTime) / 1000) +
					" s.");
			return null;
		}

		/**
		 * After npm dedup: deletes the packages in the solution node_modules that also exist in the root node_modules (the parent folder of
		 * the project folder).
		 */
		public static void dedupAgainstRootNodeModules(File projectFolder, StringOutputStream console)
		{
			File projectNodeModules = new File(projectFolder, "node_modules");
			File rootNodeModules = new File(projectFolder.getParentFile(), "node_modules");

			File[] projectListing = projectNodeModules.listFiles();
			File[] rootListing = rootNodeModules.listFiles();

			BiFunction<File[], File[], SortedList<File>> filterFunction = (list1, list2) -> {
				Comparator<File> comparator = (file1, file2) -> file1.getName().compareToIgnoreCase(file2.getName());
				SortedList<File> result = new SortedList<File>(comparator, Arrays.asList(list1));
				result.retainAll(Arrays.asList(list2));
				return result;
			};

			// the direct dependencies of the root package.json may only exist once (a second copy of for example @angular/core has its own
			// injection context, resulting in NG0203); for these the root version always wins, also if the solution has a different version
			Set<String> rootDependencies = readRootDependencies(projectFolder.getParentFile());

			if (projectListing != null && rootListing != null)
			{
				SortedList<File> mainDirs = filterFunction.apply(projectListing, rootListing);

				mainDirs.forEach(file -> {
					if (file.isDirectory())
					{
						if (new File(file, "package.json").exists())
						{
							// this is already the package (root of node modules, like rxjs)
							// only delete it if the root has the exact same version; a different (major) version in the root
							// (for example css-select 7 pulled in by the angular build while cheerio-select needs css-select 5)
							// would otherwise be resolved instead of the version that npm installed for the solution
							if (!shouldRemove(file.getName(), file, new File(rootNodeModules, file.getName()), rootDependencies, console)) return;
							try
							{
								Files.walkFileTree(file.toPath(), DeletePathVisitor.INSTANCE);
							}
							catch (IOException e)
							{
								WebPackagesListener.writeErrorToConsoleAndLog(console, e, "Exception while deleting node_modules: ");
							}
						}
						else
						{
							// sub dirs are the package, this is a group dir like angular/aggrid
							SortedList<File> nestedResult = filterFunction.apply(file.listFiles(), new File(rootNodeModules, file.getName()).listFiles());
							nestedResult.forEach(nested -> {
								if (nested.isDirectory() && new File(nested, "package.json").exists() &&
									shouldRemove(file.getName() + "/" + nested.getName(), nested, new File(new File(rootNodeModules, file.getName()), nested.getName()),
										rootDependencies, console))
								{
									try
									{
										Files.walkFileTree(nested.toPath(), DeletePathVisitor.INSTANCE);
									}
									catch (IOException e)
									{
										WebPackagesListener.writeErrorToConsoleAndLog(console, e, "Exception while deleting node_modules: ");
									}
								}
							});
						}

					}
				});
			}
		}

		/**
		 * npm mode: adds an "overrides" section to the solution package.json with the exact versions of the direct (non file:) dependencies
		 * of the root package.json (the parent folder), so npm can not install a different (newer) version of for example @angular/core as a
		 * peer dependency of a solution package. Dependencies that the solution package.json declares itself are not overridden.
		 */
		public static void applyRootOverrides(File projectFolder, StringOutputStream console)
		{
			File rootPackageJson = new File(projectFolder.getParentFile(), "package.json");
			File packageJson = new File(projectFolder, "package.json");
			if (!rootPackageJson.isFile() || !packageJson.isFile()) return;
			try
			{
				JSONObject rootDependencies = new JSONObject(Files.readString(rootPackageJson.toPath(), java.nio.charset.StandardCharsets.UTF_8))
					.optJSONObject("dependencies");
				if (rootDependencies == null) return;
				JSONObject json = new JSONObject(Files.readString(packageJson.toPath(), java.nio.charset.StandardCharsets.UTF_8));
				JSONObject ownDependencies = json.optJSONObject("dependencies");
				JSONObject overrides = json.optJSONObject("overrides");
				if (overrides == null) overrides = new JSONObject();
				boolean changed = false;
				for (String name : rootDependencies.keySet())
				{
					String version = rootDependencies.optString(name, "");
					if (version.isEmpty() || version.startsWith("file:")) continue;
					if (ownDependencies != null && ownDependencies.has(name)) continue;
					if (!version.equals(overrides.optString(name, null)))
					{
						overrides.put(name, version);
						changed = true;
					}
				}
				if (changed)
				{
					json.put("overrides", overrides);
					Files.writeString(packageJson.toPath(), json.toString(2), java.nio.charset.StandardCharsets.UTF_8);
					WebPackagesListener.writeConsole(console, "- npm mode: added the root package.json dependency versions as overrides to the solution package.json");
				}
			}
			catch (IOException | JSONException e)
			{
				WebPackagesListener.writeErrorToConsoleAndLog(console, e, "Exception while adding the root overrides to the solution package.json: ");
			}
		}

		/**
		 * @return the names of the direct "dependencies" of the package.json in the given root folder (empty if there is none).
		 */
		private static Set<String> readRootDependencies(File rootFolder)
		{
			File packageJson = new File(rootFolder, "package.json");
			if (!packageJson.isFile()) return Collections.emptySet();
			try
			{
				JSONObject dependencies = new JSONObject(Files.readString(packageJson.toPath(), java.nio.charset.StandardCharsets.UTF_8)).optJSONObject("dependencies");
				return dependencies != null ? new HashSet<>(dependencies.keySet()) : Collections.emptySet();
			}
			catch (IOException | JSONException e)
			{
				return Collections.emptySet();
			}
		}

		/**
		 * @return true if the solution copy of the package must be deleted: it is a direct dependency of the root package.json (the root
		 *         version always wins) or the root has exactly the same version.
		 */
		private static boolean shouldRemove(String packageName, File projectPackage, File rootPackage, Set<String> rootDependencies, StringOutputStream console)
		{
			if (isSamePackageVersion(projectPackage, rootPackage)) return true;
			if (!rootDependencies.contains(packageName)) return false;
			WebPackagesListener.writeConsole(console, "Removing " + packageName + " " + readPackageVersion(projectPackage) + " from the solution node_modules, the root version " +
				readPackageVersion(rootPackage) + " is used (a direct dependency of the root package.json may only exist once)");
			return true;
		}

		/**
		 * @return true if both package folders have a package.json with the same, non empty "version".
		 */
		private static boolean isSamePackageVersion(File projectPackage, File rootPackage)
		{
			String projectVersion = readPackageVersion(projectPackage);
			return projectVersion != null && projectVersion.equals(readPackageVersion(rootPackage));
		}

		private static String readPackageVersion(File packageFolder)
		{
			File packageJson = new File(packageFolder, "package.json");
			if (!packageJson.isFile()) return null;
			try
			{
				String version = new JSONObject(Files.readString(packageJson.toPath(), java.nio.charset.StandardCharsets.UTF_8)).optString("version", "");
				return version.isEmpty() ? null : version;
			}
			catch (IOException | JSONException e)
			{
				return null;
			}
		}

		/**
		 * Copies the Angular locales and runs 'npm run <whatToRun>' (unless SOURCE_DEBUG).
		 *
		 * @return null if OK, otherwise the status the job must return
		 */
		public IStatus runAngularBuild(IProgressMonitor monitor, StringOutputStream console)
		{
			if (copyAngularLocales(this.projectFolder))
			{
				writeConsole(console, "- copying Angular locale files to locales/angular");
			}
			else
			{
				writeConsole(console, "- WARNING: Angular locale files not found or copy failed, skipping");
			}

			if (SOURCE_DEBUG)
			{
				writeConsole(console,
					"SOURCE DEBUG enabled (ti.ng.source.debug=true); skipping npm run build_debug_nowatch; you need to run it manually YOURSELF. (npm install did happen)");
				return null;
			}
			IRunNPMCommand npmCommand = env.createCommand(this.projectFolder, Arrays.asList("run", whatToRun));
			return runCommandStep(npmCommand, monitor, console, "npm " + whatToRun, "npm run " + whatToRun, "npm run " + whatToRun);
		}

		private IStatus runCommandStep(IRunNPMCommand npmCommand, IProgressMonitor monitor, StringOutputStream console, String consoleExitName,
			String statusName, String exceptionName)
		{
			try
			{
				npmCommand.runCommand(monitor);
				if (npmCommand.getExitCode() != 0)
				{
					writeConsole(console, "\r\n" + "Unexpected EXIT_CODE calling " + consoleExitName + ": " + npmCommand.getExitCode() + "\r\n");
					return new Status(IStatus.WARNING, getClass(), statusName + " EXIT_CODE was: " + npmCommand.getExitCode());
				}
			}
			catch (Exception e)
			{
				writeErrorToConsoleAndLog(console, e, "Exception while running '" + exceptionName + "': ");
				return new Status(IStatus.WARNING, getClass(), exceptionName + " failed: " + e.getMessage());
			}
			return null;
		}

		/**
		 * Closes the console and reschedules when more than one request came in while running.
		 */
		public void finishAndReschedule(StringOutputStream console)
		{
			try
			{
				console.close();
			}
			catch (IOException e)
			{
			}
			// remove the schedules 1 and start + 1 from the scheduled.
			// if that is still higher then 0 we need to start another.
			if (scheduled.addAndGet(-2) <= 0)
			{
				// this can be a WAR export, then it was 1 not 2 when running.
				scheduled.set(0);
			}
			else
			{
				// first just set it now to 0 to start over.
				scheduled.set(0);
				env.checkPackages(false);
			}
		}

		/*
		 * map<templateName , Pair<spec, tagName>>
		 */
		private LayoutTemplates generateStructureTemplate(Map<String, Pair<WebLayoutSpecification, String>> tags)
		{
			StringBuilder template = new StringBuilder();
			StringBuilder viewChild = new StringBuilder();
			StringBuilder templateLFC = new StringBuilder();

			template.append("<!-- structure template generate start -->\n");
			templateLFC.append("<!-- structure template generate start -->\n");
			viewChild.append("// structure viewchild template generate start\n");

			tags.forEach((templateName, pair) -> {
				template.append("<ng-template  #svyResponsive");
				template.append(templateName);
				template.append("  let-state=\"state\" >\n<");
				template.append(pair.getRight());
				pair.getLeft().getDirectives().forEach(directive -> template.append(' ').append(directive));
				template.append(
					" [svyContainerStyle]=\"state\" [svyContainerClasses]=\"state.classes\" [svyContainerAttributes]=\"state.attributes\"  class=\"svy-layoutcontainer\">\n");
				template.append(
					"@for (item of state.items; track item) {<ng-template [ngTemplateOutlet]=\"getTemplate(item)\" [ngTemplateOutletContext]=\"{ state:item, callback:this}\"></ng-template>}\n</");
				template.append(pair.getRight());
				template.append(">\n</ng-template>\n");

				templateLFC.append("<ng-template  #svyResponsive");
				templateLFC.append(templateName);
				templateLFC.append("  let-state=\"state\" let-row=\"row\" let-i=\"i\">\n<");
				templateLFC.append(pair.getRight());
				pair.getLeft().getDirectives().forEach(directive -> templateLFC.append(' ').append(directive));
				templateLFC.append(
					" [svyContainerStyle]=\"state\" [svyContainerClasses]=\"state.classes\" [svyContainerAttributes]=\"state.attributes\"  class=\"svy-layoutcontainer\">\n");
				templateLFC.append(
					"@for (item of state.items; track item) {<ng-template [ngTemplateOutlet]=\"getRowItemTemplate(item)\" [ngTemplateOutletContext]=\"{ state:getRowItemState(item, row, i), callback:this, row:row, i:i}\"></ng-template>}\n</");
				templateLFC.append(pair.getRight());
				templateLFC.append(">\n</ng-template>\n");

				viewChild.append("readonly svyResponsive");
				viewChild.append(templateName);
				viewChild.append(" = viewChild<TemplateRef<any>>('svyResponsive");
				viewChild.append(templateName);
				viewChild.append("');\n");
			});
			template.append("<!-- structure template generate end -->");
			templateLFC.append("<!-- structure template generate end -->");
			viewChild.append("// structure viewchild template generate end");
			return new LayoutTemplates()
			{
				@Override
				public CharSequence getViewChilds()
				{
					return viewChild;
				}

				public CharSequence getLFFormComponentTemplate()
				{
					return templateLFC;
				}

				@Override
				public CharSequence getFormComponentTemplate()
				{
					return template;
				}
			};
		}

		/**
		 * SVY-21502: resolves a {@link CssLib}'s <code>~</code>-prefixed URL to the path the Angular build uses as an
		 * <code>angular.json</code> global style entry.
		 * <p>
		 * The <code>~</code> prefix means "a package root". For a package installed into <code>node_modules</code>
		 * (every external component package, and historically the internal ones) it maps to
		 * <code>./node_modules/</code>. But the four INTERNAL default component packages are now SOURCE packages in
		 * pnpm mode - they are NOT installed as a tarball (only aliased via tsconfig <code>paths</code> to their live
		 * <code>projects/&lt;name&gt;</code> source), so their CSS does not exist under <code>node_modules</code>.
		 * For those, <code>~@servoy/&lt;name&gt;/&lt;rest&gt;</code> is rewritten to <code>./projects/&lt;name&gt;/&lt;rest&gt;</code>
		 * (the file-watched source), so the global CSS resolves AND a change to that CSS file in source is picked up by
		 * an <code>ng build --watch</code> without a re-pack. Every other URL keeps the <code>./node_modules/</code>
		 * mapping (binary/tarball packages). This only applies in pnpm mode; npm mode keeps the node_modules mapping.
		 */
		private String resolveCssLibUrl(CssLib style)
		{
			return rewriteCssLibUrl(style.getUrl(), env.isPnpmMode(), defaultPackages);
		}

		private void writeConsole(StringOutputStream console, String message)
		{
			try
			{
				console.write(message + "\n");
			}
			catch (IOException e)
			{
			}
		}

		private void writeErrorToConsoleAndLog(StringOutputStream console, Exception e, String s)
		{
			env.log().error(s, e);
			writeConsole(console, "\r\n" + s + e.getMessage() + "\r\n");
		}

		/**
		 * Resolves what to install for a Servoy web package that lives on disk as a directory (a default source
		 * project, a workspace {@link DirPackageReader} source package, or an extracted {@link ZipPackageReader}
		 * package).
		 * <p>
		 * In npm mode this returns the directory's canonical path, matching the historical behaviour where
		 * <code>npm install &lt;dir&gt;</code> also installs the directory's transitive dependencies.
		 * <p>
		 * In pnpm mode (SVY-21456) a directory dependency is NOT enough: pnpm symlinks a <code>file:</code>/
		 * <code>link:</code> directory dependency but never installs its transitive <code>dependencies</code>, so
		 * component libraries such as <code>@servoy/servoydefault</code> would be missing
		 * <code>@ng-bootstrap/ng-bootstrap</code>, <code>@eonasdan/tempus-dominus</code>, <code>@angular/cdk</code>
		 * etc. and the Angular build fails. Therefore in pnpm mode the directory is packed into a real
		 * <code>.tgz</code> tarball (via the bundled <code>pnpm pack</code>) which pnpm treats as a real package
		 * install and for which it DOES resolve the transitive dependencies. The tarball path is returned so it is
		 * installed via <code>pnpm add &lt;tarball&gt;</code>.
		 *
		 * @return the specifier to install (a directory path in npm mode, a tarball path in pnpm mode), or
		 *         <code>null</code> if packing failed in pnpm mode (the caller then keeps the previous behaviour).
		 */
		private String resolveInstallSpecifier(File packageDir, String packageName, StringOutputStream console)
		{
			if (!env.isPnpmMode())
			{
				try
				{
					return packageDir.getCanonicalPath();
				}
				catch (IOException e)
				{
					writeErrorToConsoleAndLog(console, e, "Exception while resolving package dir '" + packageName + "': ");
					return packageDir.getAbsolutePath();
				}
			}
			File tarball = packPackage(packageDir, packageName, console);
			if (tarball != null)
			{
				// SVY-21502: return the tarball RELATIVE to the project folder (./.tarballs/<name>.tgz). pnpm writes
				// the 'add' argument verbatim as the lockfile 'specifier:', so a relative path keeps the committed
				// lockfile portable (no absolute C:\... path that would break a Linux WAR exporter) and identical
				// across the dev and dist target folders.
				return relativeTarballSpecifier(tarball);
			}
			return null;
		}

		/**
		 * SVY-21502 §3.11: on the WAR/CI frozen path, removes from the seeded (FULL-set) <code>package.json</code> and
		 * <code>pnpm-lock.yaml</code> the <code>@servoy/*</code> component dependencies this WAR does NOT export, so the
		 * two files agree on the exported subset before the frozen <code>pnpm install --frozen-lockfile</code> runs
		 * (otherwise it fails <code>ERR_PNPM_OUTDATED_LOCKFILE</code>). A component is considered shipped if its tarball
		 * was packed into <code>.tarballs/</code> by the earlier {@link #checkPackage}/{@link #packPackage} pass (which
		 * already filters on {@code warExportModel.getExportedPackagesExceptSablo()}); any committed
		 * <code>@servoy/*</code> dependency whose tarball is absent is removed. A single <code>pnpm remove</code> drops
		 * exactly those dependencies from both files and does NOT re-resolve or drift the remaining pinned versions
		 * (verified). No-op when nothing needs removing. Returns a non-OK {@link Status} only if the remove command
		 * failed; {@code null} otherwise (the normal case).
		 */
		private Status removeNonExportedComponents(IProgressMonitor monitor, StringOutputStream console)
		{
			changedNightlies.clear();
			if (!env.isPnpmMode() || this.warExportModel == null) return null;
			try
			{
				File packageJson = new File(this.projectFolder, PnpmBuildScriptConfig.PACKAGE_JSON);
				if (!packageJson.exists()) return null;
				JSONObject json = new JSONObject(FileUtils.readFileToString(packageJson, "UTF-8"));
				JSONObject dependencies = json.optJSONObject("dependencies");
				if (dependencies == null) return null;
				File tarballsDir = new File(this.projectFolder, ".tarballs");
				List<String> toRemove = new ArrayList<>();
				for (String name : new ArrayList<>(dependencies.keySet()))
				{
					// all file: tarball component deps (@servoy/* and third party source packages like mycomp) are managed
					// as a packed-or-not subset here
					String specifier = dependencies.optString(name, "");
					if (!specifier.startsWith("file:")) continue;
					// the committed specifier is file:.tarballs/<tarball>.tgz; the component is shipped only if that
					// tarball was packed into .tarballs for this export
					String tarballName = specifier.substring(specifier.lastIndexOf('/') + 1);
					if (!new File(tarballsDir, tarballName).exists())
					{
						String sanitized = name.replace("@", "").replace('/', '-');
						File[] packed = tarballsDir.listFiles((d, n) -> n.startsWith(sanitized + "-") && n.endsWith(".tgz"));
						if (packed != null && packed.length > 0)
						{
							// this package IS exported (it was packed) but its content differs from what the committed
							// lockfile pins
							String version = packedVersion(packed[0]);
							if (isNightlyVersion(version) || shippedComponentTarballName(name) != null)
							{
								// a nightly (-pre) package is expected to change with every push of its repo, and the dependency-only
								// tarball of an internal component package changes with a Servoy update: do not force the
								// developer to re-commit the lockfile for that, re-resolve just this package instead
								writeConsole(console, "- pnpm mode: web package '" + name + "@" + version +
									"' differs from the committed pnpm-lock.yaml (expected " + tarballName + ", packed " + packed[0].getName() +
									"); it will be re-resolved by a non-frozen install");
								dependencies.put(name, "file:.tarballs/" + packed[0].getName());
								changedNightlies.add(name);
								continue;
							}
							// a release version must match the committed lockfile: removing it would silently drop a
							// component, so fail with a clear message
							String msg = "web package '" + name + "@" + version + "' differs from the committed pnpm-lock.yaml: expected " +
								tarballName + " but packed " + packed[0].getName() +
								". Re-run the developer install and commit package.json + pnpm-lock.yaml.";
							writeConsole(console, "\r\nERROR: " + msg + "\r\n");
							return new Status(IStatus.WARNING, getClass(), msg);
						}
						toRemove.add(name);
					}
				}
				if (!changedNightlies.isEmpty())
				{
					// non-frozen path: one 'pnpm install --no-frozen-lockfile' later does everything. Do NOT run a
					// separate 'pnpm remove' first: pnpm reads every lockfile entry before removing, and the old tarball of
					// the changed nightly no longer exists (ERR_PNPM_TARBALL_READ_LOCAL_TARBALL). Edit package.json
					// directly instead; the install then drops the removed + old entries from the lockfile and keeps the
					// pins of everything that did not change.
					for (String name : toRemove)
					{
						dependencies.remove(name);
					}
					if (!toRemove.isEmpty())
					{
						writeConsole(console, "- pnpm mode: removing " + toRemove.size() + " component(s) not exported by this WAR from package.json: " +
							toRemove);
					}
					FileUtils.writeStringToFile(packageJson, json.toString(2), "UTF-8");
					return null;
				}
				if (toRemove.isEmpty()) return null;
				writeConsole(console, "- pnpm mode: removing " + toRemove.size() +
					" component(s) not exported by this WAR from package.json + lockfile: " + toRemove);
				List<String> command = new ArrayList<>();
				command.add("remove");
				command.addAll(toRemove);
				IRunNPMCommand removeCommand = env.createCommand(this.projectFolder, command);
				removeCommand.runCommand(monitor);
				if (removeCommand.getExitCode() != 0)
				{
					writeConsole(console, "\r\n" + "Unexpected EXIT_CODE calling pnpm remove: " + removeCommand.getExitCode() + "\r\n");
					return new Status(IStatus.WARNING, getClass(), "pnpm remove of non-exported components EXIT_CODE was: " +
						removeCommand.getExitCode());
				}
				return null;
			}
			catch (Exception e)
			{
				writeErrorToConsoleAndLog(console, e, "Exception while removing non-exported components on the WAR path: ");
				return new Status(IStatus.WARNING, getClass(), "removing non-exported components failed: " + e.getMessage());
			}
		}

		/** the version from the package.json inside a packed tarball, or <code>null</code> if it cannot be read */
		private String packedVersion(File tarball)
		{
			try
			{
				String content = DeterministicTarball.readPackageJson(tarball);
				return content == null ? null : new JSONObject(content).optString("version", null);
			}
			catch (IOException | JSONException e)
			{
				env.log().error("Could not read the version of packed web package " + tarball, e);
				return null;
			}
		}

		/**
		 * The file name of the shipped dependency-only tarball of an internal source component package (listed by
		 * <code>/node/tarballs/component-tarballs.json</code>, written by the Maven <code>pack_components</code> script), or
		 * <code>null</code> if this package has none (it has no dependencies, or it is not an internal component package).
		 */
		private String shippedComponentTarballName(String packageName)
		{
			java.net.URL url = env.bundleEntry("/node/tarballs/component-tarballs.json");
			if (url == null) return null;
			try
			{
				String content = Utils.getURLContent(url);
				if (content == null) return null;
				String prefix = packageName.replace("@", "").replace('/', '-') + "-";
				JSONArray names = new JSONArray(content);
				for (int i = 0; i < names.length(); i++)
				{
					String name = names.optString(i, "");
					// "<prefix><hash>.tgz": the remainder must be just the hash, so servoy-window does not match servoy-window2
					if (name.startsWith(prefix) && name.endsWith(".tgz") && name.indexOf('-', prefix.length()) == -1) return name;
				}
			}
			catch (RuntimeException e)
			{
				env.log().error("Error reading the shipped component tarballs list " + url, e);
			}
			return null;
		}

		/**
		 * SVY-21502: copies the shipped dependency-only tarball of an internal source component package into
		 * <code>.tarballs/</code> (replacing older ones of that package, so a Servoy update, a "Copy &amp; Build" and a
		 * "Copy &amp; Clean build" always use the shipped one) and returns the specifier to install it, or <code>null</code>
		 * if there is nothing to install: no shipped tarball, or it is already the installed one.
		 */
		private String installShippedComponentTarball(String packageName, JSONObject dependencies, StringOutputStream console)
		{
			String tarballName = shippedComponentTarballName(packageName);
			if (tarballName == null) return null;
			File tarballsDir = new File(projectFolder, ".tarballs");
			File target = new File(tarballsDir, tarballName);
			java.net.URL entry = env.bundleEntry("/node/tarballs/" + tarballName);
			if (entry == null)
			{
				writeConsole(console, "- WARNING: shipped tarball /node/tarballs/" + tarballName + " was not found in the plugin");
				packFailures.add(packageName);
				return null;
			}
			try (java.io.InputStream is = entry.openStream())
			{
				tarballsDir.mkdirs();
				deleteStaleTarballs(tarballsDir, packageName.replace("@", "").replace('/', '-'), tarballName);
				FileUtils.copyInputStreamToFile(is, target);
			}
			catch (IOException e)
			{
				writeErrorToConsoleAndLog(console, e, "Exception while copying shipped tarball " + tarballName + " into .tarballs/: ");
				packFailures.add(packageName);
				return null;
			}
			String installed = dependencies.optString(packageName, "");
			if (installed.endsWith(tarballName)) return null;
			writeConsole(console, "- pnpm mode: installing the dependencies of " + packageName + " from " + tarballName);
			return relativeTarballSpecifier(target);
		}

		/**
		 * SVY-21502 §4.2/§4.3: the shipped, version-named tarball file name for <code>@servoy/public</code>, e.g.
		 * <code>servoy-public-2026.12.0.tgz</code> - the same naming the Maven <code>pack_public</code> script
		 * produces. The version is read from the shipped <code>/node/projects/servoy-public/package.json</code>
		 * bundle entry; falls back to the unversioned <code>servoy-public.tgz</code> if it cannot be read.
		 */
		private String publicTarballName()
		{
			return WebPackagesListener.publicTarballName(publicPackageVersion());
		}

		/** Reads the <code>version</code> from the shipped <code>/node/projects/servoy-public/package.json</code>. */
		private String publicPackageVersion()
		{
			String entry = "/node/projects/servoy-public/package.json";
			try
			{
				java.net.URL url = env.bundleEntry(entry);
				if (url == null) return null;
				String content = Utils.getURLContent(url);
				if (content == null) return null;
				return new JSONObject(content).optString("version", null);
			}
			catch (RuntimeException e)
			{
				env.log().error("Error reading version for @servoy/public from " + entry, e);
				return null;
			}
		}

		/**
		 * SVY-21502 §4.2: copies the shipped, version-named <code>@servoy/public</code> tarball from the plugin's
		 * <code>node/tarballs/</code> bundle entry into the solution's <code>&lt;projectFolder&gt;/.tarballs/</code>,
		 * so the committed lockfile's <code>file:</code> specifier for <code>@servoy/public</code> resolves against a
		 * file that already exists on disk before any install runs (fixes the ERR_PNPM_TARBALL_READ_LOCAL_TARBALL
		 * ordering hazard). Running from source the bundle is the file:/ workspace, so this reads the Maven-built
		 * tarball straight from the checkout - no mode split. Returns the copied tarball, or <code>null</code> if it
		 * was not shipped (the caller then aborts the build, see {@link #packFailuresMessage(Collection)}).
		 */
		private File copyShippedPublicTarball(StringOutputStream console)
		{
			File tarballsDir = new File(projectFolder, ".tarballs");
			if (!tarballsDir.exists()) tarballsDir.mkdirs();
			String tarballName = publicTarballName();
			java.net.URL entry = env.bundleEntry("/node/tarballs/" + tarballName);
			if (entry == null)
			{
				writeConsole(console, "- WARNING: shipped tarball /node/tarballs/" + tarballName + " was not found in the plugin");
				return null;
			}
			File target = new File(tarballsDir, tarballName);
			try (java.io.InputStream is = entry.openStream())
			{
				FileUtils.copyInputStreamToFile(is, target);
				writeConsole(console, "- pnpm mode: copied shipped @servoy/public tarball " + tarballName + " into .tarballs/ (no ng build)");
				return target;
			}
			catch (IOException e)
			{
				writeErrorToConsoleAndLog(console, e, "Exception while copying shipped @servoy/public tarball " + tarballName + " into .tarballs/: ");
				return null;
			}
		}

		/**
		 * Packs the given package directory into a <code>.tgz</code> tarball under the project's
		 * <code>.tarballs/</code> folder using the bundled <code>pnpm pack</code>, and returns the resulting file.
		 * <p>
		 * The tarball name embeds a <em>content hash</em> of the package's files (SVY-21502):
		 * <code>&lt;sanitized-package-name&gt;-&lt;contentHash&gt;.tgz</code>. A content-unique name is REQUIRED: pnpm
		 * v11+ treats a <code>file:</code> tarball whose path is unchanged as "already up to date" and skips
		 * re-reading it on a plain <code>pnpm install</code>, so re-packing to a stable name would silently install
		 * stale package contents. A changing name changes the dependency specifier, which forces pnpm to re-resolve
		 * and install the new tarball. The hash is content-based (not mtime-based) so a fresh CI checkout of
		 * byte-identical content yields the SAME name - keeping a committed <code>pnpm-lock.yaml</code> valid across
		 * CI runs. Older tarballs of the same package are deleted so the folder does not grow.
		 * <p>
		 * Only the <em>caller</em> decides whether to re-pack at all (via the existing per-package change detection
		 * in {@link #checkPackage}); this method always produces a fresh tarball when invoked.
		 *
		 * @return the produced tarball file, or <code>null</code> on failure.
		 */
		private File packPackage(File packageDir, String packageName, StringOutputStream console)
		{
			try
			{
				File tarballsDir = new File(projectFolder, ".tarballs");
				if (!tarballsDir.exists()) tarballsDir.mkdirs();

				String sanitized = packageName.replace("@", "").replace('/', '-');
				String contentId = contentHash(packageDir);
				String tarballName = sanitized + "-" + contentId + ".tgz";
				File tarball = new File(tarballsDir, tarballName);

				// remove any previous tarballs of this package (stale timestamps) so the folder stays clean
				deleteStaleTarballs(tarballsDir, sanitized, tarballName);

				if (tarball.exists())
				{
					if (!isFrozenWarPnpm())
					{
						// developer path: already packed for this exact content hash; reuse it (pure speed-up)
						return tarball;
					}
					// WAR/CI export: never trust a leftover tarball (it may come from an older build/packer and then
					// not match the lockfile integrity); always re-pack so the bytes are what the current code produces
					Files.delete(tarball.toPath());
				}

				// 'pnpm pack --pack-destination <tarballsDir>' produces '<name>-<version>.tgz' in tarballsDir;
				// capture what appears and rename it to the content-unique tarballName.
				// NOTE: do NOT pass the shared job 'console' to the pack command via setOutputStream: the runner
				// closes the stream it is given in its finally block, which would close the shared console and swallow
				// all later output (including the final "Total time ..." line). Let the pack command use its own
				// console stream instead (as every other runner call in this job does).
				Set<String> before = listTgzNames(tarballsDir);
				IRunNPMCommand packCommand = env.createCommand(packageDir,
					Arrays.asList("pack", "--pack-destination", tarballsDir.getCanonicalPath()));
				packCommand.runCommand(new NullProgressMonitor());
				if (packCommand.getExitCode() != 0)
				{
					writeConsole(console, "- ERROR: 'pnpm pack' for " + packageName + " returned EXIT_CODE " + packCommand.getExitCode());
					packFailures.add(packageName);
					return null;
				}
				File produced = findNewTgz(tarballsDir, before);
				if (produced == null)
				{
					writeConsole(console, "- ERROR: 'pnpm pack' for " + packageName + " produced no .tgz file");
					packFailures.add(packageName);
					return null;
				}
				if (!produced.equals(tarball))
				{
					Files.move(produced.toPath(), tarball.toPath(), StandardCopyOption.REPLACE_EXISTING);
				}
				// make the tarball byte-for-byte reproducible (fixed mtimes/order/line endings, no .timestamp), so
				// its name AND the integrity recorded in the committed pnpm-lock.yaml are identical on every machine
				DeterministicTarball.normalize(tarball);
				return tarball;
			}
			catch (Exception e)
			{
				writeErrorToConsoleAndLog(console, e, "Exception while packing package '" + packageName + "' into a tarball: ");
				packFailures.add(packageName);
				return null;
			}
		}

		/**
		 * A content hash of the package directory used as the tarball name suffix (SVY-21502). The hash is derived
		 * from the package's file contents and their project-relative paths - NOT from file modification times. This
		 * is deliberate: a fresh CI/Jenkins checkout re-writes every file's mtime, so an mtime-based suffix would
		 * produce a different tarball name on every CI run even though the packed content is byte-identical, which
		 * would break a committed {@code pnpm-lock.yaml} (the {@code file:} specifier it pins would no longer match)
		 * and make a frozen WAR/CI install fail for no real change. A content hash is stable across checkouts: the
		 * tarball name only changes when the actual content changes (a Servoy update or a developer-made web-package
		 * change), which is exactly when a developer regenerates and commits the lockfile.
		 * <p>
		 * {@code node_modules} is excluded (it is not part of the packed tarball). A changed digest changes the
		 * dependency specifier and forces pnpm to re-resolve, keeping the "re-pack + re-install when content changed"
		 * behaviour the previous timestamp suffix provided.
		 */
		private String contentHash(File dir)
		{
			Path root = dir.toPath();
			try
			{
				List<File> files = FileUtils.listFiles(dir, TrueFileFilter.TRUE, TrueFileFilter.TRUE).stream()
					.filter(f -> !pathContainsNodeModules(root, f))
					// .timestamp is generated change-detection state (an mtime), it is not part of the packed tarball
					.filter(f -> !DeterministicTarball.TIMESTAMP_FILE.equals(f.getName()))
					.sorted(Comparator.comparing(f -> root.relativize(f.toPath()).toString().replace('\\', '/')))
					.collect(Collectors.toList());
				MessageDigest digest = MessageDigest.getInstance("SHA-256");
				for (File f : files)
				{
					String rel = root.relativize(f.toPath()).toString().replace('\\', '/');
					digest.update(rel.getBytes(StandardCharsets.UTF_8));
					digest.update((byte)0);
					// line endings are normalized: a customer's git checkout (autocrlf) must give the same hash
					digest.update(DeterministicTarball.normalizeContent(Files.readAllBytes(f.toPath())));
					digest.update((byte)0);
				}
				byte[] hash = digest.digest();
				StringBuilder sb = new StringBuilder();
				// a 12-hex-char prefix (48 bits) is plenty to distinguish package content revisions
				for (int i = 0; i < 6; i++)
					sb.append(String.format("%02x", Byte.valueOf(hash[i])));
				return sb.toString();
			}
			catch (Exception e)
			{
				writeErrorToConsoleAndLog(env.console(), e,
					"Exception computing content hash for " + dir + "; falling back to a time-based suffix: ");
				// fall back rather than fail the build; a time-based suffix still works within a single workspace,
				// it only loses CI-checkout stability.
				Optional<File> newest = FileUtils.listFiles(dir, TrueFileFilter.TRUE, TrueFileFilter.TRUE).stream()
					.filter(f -> !f.getName().equals("node_modules"))
					.max((f1, f2) -> Long.compare(f1.lastModified(), f2.lastModified()));
				return "t" + (newest.isPresent() ? newest.get().lastModified() : dir.lastModified());
			}
		}

		private static boolean pathContainsNodeModules(Path root, File f)
		{
			Path rel = root.relativize(f.toPath());
			for (Path seg : rel)
			{
				if ("node_modules".equals(seg.toString())) return true;
			}
			return false;
		}

		private void deleteStaleTarballs(File tarballsDir, String sanitizedName, String keepName)
		{
			File[] files = tarballsDir.listFiles((d, name) -> name.startsWith(sanitizedName + "-") && name.endsWith(".tgz") && !name.equals(keepName));
			if (files != null)
			{
				for (File f : files)
					f.delete();
			}
		}

		/**
		 * Returns the tarball as a dependency specifier RELATIVE to the solution's pnpm project folder, using forward
		 * slashes, e.g. <code>./.tarballs/servoy-public-&lt;hash&gt;.tgz</code> (SVY-21502). The tarball always lives
		 * under <code>&lt;projectFolder&gt;/.tarballs/</code> and <code>pnpm add</code> runs in
		 * <code>projectFolder</code>, so this path is valid in both the dev and dist target folders. It is passed to
		 * <code>pnpm add</code>, which records it verbatim as the lockfile <code>specifier:</code> - a relative,
		 * forward-slashed value keeps the committed <code>pnpm-lock.yaml</code> portable across machines and OSes
		 * (a WAR export may run on Linux), whereas an absolute <code>C:\...</code> path would not.
		 */
		private String relativeTarballSpecifier(File tarball)
		{
			String rel = projectFolder.toPath().relativize(tarball.toPath()).toString().replace('\\', '/');
			// pnpm wants an explicit relative marker for a local path specifier
			return rel.startsWith(".") ? rel : "./" + rel;
		}

		private Set<String> listTgzNames(File dir)
		{
			Set<String> names = new HashSet<>();
			File[] files = dir.listFiles((d, name) -> name.endsWith(".tgz"));
			if (files != null)
			{
				for (File f : files)
					names.add(f.getName());
			}
			return names;
		}

		private File findNewTgz(File dir, Set<String> before)
		{
			File[] files = dir.listFiles((d, name) -> name.endsWith(".tgz"));
			if (files == null) return null;
			for (File f : files)
			{
				if (!before.contains(f.getName())) return f;
			}
			return null;
		}

		/**
		 * Whether the package is already installed with the given specifier. In npm mode this keeps the historical
		 * suffix check against the directory path. In pnpm mode the tarball name embeds a content hash, so this
		 * checks that the recorded specifier points at the tarball for the current content hash; if the content
		 * changed the hash (and thus the name) differs and the package is treated as not-yet-installed, forcing
		 * a re-pack + re-install.
		 */
		/**
		 * True for a WAR export / headless CI build in pnpm mode: it installs frozen against the committed lockfile and
		 * the (non persistent) .tarballs folder, so every exported source package must be (re)packed into it even if
		 * package.json already references it.
		 */
		private boolean isFrozenWarPnpm()
		{
			return env.isPnpmMode() && this.warExportModel != null;
		}

		private boolean isAlreadyInstalled(String installedVersion, String dirSuffix, String packageName, File packageDir)
		{
			if (env.isPnpmMode())
			{
				if (installedVersion == null || packageDir == null) return false;
				String sanitized = packageName.replace("@", "").replace('/', '-');
				String currentTarballName = sanitized + "-" + contentHash(packageDir) + ".tgz";
				// the tarball must also still exist on disk: package.json can reference a tarball in the (non committed)
				// .tarballs folder that is gone, e.g. on a fresh CI workspace
				return installedVersion.endsWith(currentTarballName) && new File(new File(projectFolder, ".tarballs"), currentTarballName).exists();
			}
			return installedVersion != null && installedVersion.endsWith(dirSuffix);
		}

		private String checkPackage(JSONObject dependencies, String packageName, IPackageReader packageReader, String entryPoint, StringOutputStream console)
		{
			String packageVersion = packageReader.getVersion();
			if (entryPoint != null)
			{
				if (Arrays.binarySearch(defaultPackages, packageName) >= 0)
				{
					// test if this internal package should be ignored:
					if (env.isDefaultPackageEnabled(packageName))
					{
						File packageFolder = new File(projectFolder, entryPoint);
						File tsConfig = new File(projectFolder, "tsconfig.json");
						try
						{
							String tsConfigContents = FileUtils.readFileToString(tsConfig, "UTF8");
							JSONObject json = new JSONObject(tsConfigContents);
							JSONObject paths = json.getJSONObject("compilerOptions").getJSONObject("paths");
							if (!paths.has(packageName))
							{
								JSONArray array = new JSONArray();
								array.put(new File(packageFolder, "src/public-api").getCanonicalPath());
								paths.put(packageName, array);
								FileUtils.write(tsConfig, json.toString(1), "UTF8", false);
							}
							// SVY-21502: the four default component packages are SOURCE packages - the Angular compiler
							// reads their code through the tsconfig 'paths' alias written above (pointing at the live,
							// file-watched projects/<name>/src/public-api), so build_watch live editing keeps working.
							// pnpm however only installs the third party dependencies (tinymce, ng-bootstrap, ...) of a package
							// that is installed as a tarball, so in pnpm mode the shipped dependency-only tarball of this
							// package is installed (it has no sources; they are never read from node_modules).
							// In npm mode keep the historical directory install so the deps are pulled in.
							if (env.isPnpmMode())
							{
								return installShippedComponentTarball(packageName, dependencies, console);
							}
							String installedVersion = dependencies.optString(packageName);
							if (!isAlreadyInstalled(installedVersion, entryPoint, packageName, packageFolder))
							{
								return resolveInstallSpecifier(packageFolder, packageName, console);
							}
							return null;
						}
						catch (Exception e)
						{
							writeErrorToConsoleAndLog(console, e, "Exception while checking package '" + packageName + "': ");
							// TODO should we return a WARNING status here for the whole job as we do for other failures?
						}
					}
					else return null;
				}
				// its a file based service (something installed in the workspace as a source project)
				else if (packageReader instanceof DirPackageReader)
				{
					try
					{
						IContainer[] containers = env.findContainersForLocation(packageReader.getPackageURL().toURI());
						if (containers != null && containers.length > 0)
						{
							try
							{
								IProject project = null;
								if (containers.length == 1)
								{
									project = containers[0].getProject();
								}
								else
								{
									for (IContainer container : containers)
									{
										if (container instanceof IProject)
										{
											project = (IProject)container;
											break;
										}
									}
									if (project == null) project = containers[0].getProject();
								}
								IFile sourcePath = project.getFile(".sourcepath");
								if (sourcePath.exists())
								{
									File packagesFolder = new File(projectFolder, "packages");
									File packageFolder = new File(packagesFolder, packageName);

									// quickly check tsconfig.json to get rid of warnings
									File tsconfig = new File(packagesFolder, "tsconfig.json");
									if (!tsconfig.exists())
									{
										FileUtils.copyFile(new File(projectFolder, "tsconfig.json"), tsconfig);
									}

									JSONObject sourcePathJson = null;
									String sourcePathContents = FileUtils.readFileToString(sourcePath.getLocation().toFile(), "UTF8");
									sourcePathJson = new JSONObject(sourcePathContents);
									IFolder file = project.getFolder(sourcePathJson.getString("srcDir"));
									File apiFile = new File(packageFolder, sourcePathJson.getString("apiFile") + ".ts");

									String location = packageFolder.getCanonicalPath();
									File packageJson = new File(packageFolder, "package.json");
									boolean packageJsonChanged = !packageJson.exists();
									long timestamp = 0;
									if (!packageJsonChanged)
									{
										// this only works once at startup, after that the DirectorySync already pushed a new value before this check
										packageJsonChanged = file.getFile("package.json").getLocation().toFile().lastModified() -
											packageJson.lastModified() > 1000;

										if (!packageJsonChanged)
										{
											File timestampFile = new File(packageFolder, ".timestamp");
											if (timestampFile.exists())
											{
												try
												{
													timestamp = Long.parseLong(FileUtils.readFileToString(timestampFile, "UTF8"));
												}
												catch (Exception e)
												{
												}
											}
										}
										else
										{
											writeConsole(console, "- the source of the package.json in " + packageFolder + " was modified");
										}
									}
									else
									{
										writeConsole(console, "- package.json in " + packageFolder + " did not exist; installing this package...");
									}
									// check/copy the dist folder to the target packages location
									if (!env.watchCreated().containsKey(packageFolder) || !packageFolder.exists() ||
										(apiFile != null && !apiFile.exists()))
									{
										DirectorySync directorySync = env.watchCreated().get(packageFolder);
										if (directorySync != null) directorySync.destroy();
										if (packageFolder.exists())
										{
											try
											{
												Files.walkFileTree(packageFolder.toPath(), DeletePathVisitor.INSTANCE);
											}
											catch (IOException e)
											{
												writeErrorToConsoleAndLog(console, e,
													"Exception while deleting package folder " + packageFolder + " for replacement: ");
											}
										}

										File srcDir = file.getLocation().toFile();
										FileUtils.copyDirectory(srcDir, packageFolder, (File f) -> {
											// copy all except node_modules (in case an npm install was run in that package), we don't want to waste lots of space and time by copying it over at each developer restart or when this code hits...
											return !("node_modules".equals(f.getName()) && f.getParentFile() != null &&
												new File(f.getParentFile(), "package.json").exists());
										});
										writeConsole(console, "- updated target folder " + packageFolder + " from source package dir " + srcDir);
										env.watchCreated().put(packageFolder, env.createDirectorySync(srcDir, packageFolder));

										Optional<File> srcMax = FileUtils.listFiles(packageFolder, TrueFileFilter.TRUE, TrueFileFilter.TRUE).stream()
											.max((file1, file2) -> {
												long tm = file1.lastModified() - file2.lastModified();
												return tm < 0 ? -1 : tm > 0 ? 1 : 0;
											});

										long tm = srcMax.isPresent() ? srcMax.get().lastModified() : 0;

										if (tm != timestamp)
										{
											writeConsole(console, "- source Package Project changed (" + project.getName() + ") current timestamp: " +
												new Date(tm) + " compared to the stored timestamp " + new Date(timestamp));
											packageJsonChanged = true;
										}
										FileUtils.writeStringToFile(new File(packageFolder, ".timestamp"), Long.toString(tm), "UTF8");
									}
									// also add if this is a src thing to the ts config
									if (sourcePathJson != null)
									{
										File tsConfig = new File(projectFolder, "tsconfig.json");
										String tsConfigContents = FileUtils.readFileToString(tsConfig, "UTF8");
										JSONObject json = new JSONObject(tsConfigContents);
										JSONObject paths = json.getJSONObject("compilerOptions").getJSONObject("paths");
										if (!paths.has(packageName))
										{
											JSONArray array = new JSONArray();
											array.put(new File(packageFolder, sourcePathJson.getString("apiFile")).getCanonicalPath());
											paths.put(packageName, array);
											FileUtils.write(tsConfig, json.toString(1), "UTF8", false);
										}
									}

									String installedVersion = dependencies.optString(packageName);
									if (packageJsonChanged || isFrozenWarPnpm() ||
										!isAlreadyInstalled(installedVersion, "packages/" + packageName, packageName, new File(location)))
									{
										return resolveInstallSpecifier(new File(location), packageName, console);
									}
								}
								else
								{
									writeConsole(console, "\nSource Package " + packageName + " (project: " + project +
										") should have a .sourcepath json file in the project root having 2 properties: srcDir (pointing to the root souce dir) and apiFile (pointing to the public api file without extension in that source dir)!\n");
								}
								return null;
							}
							catch (IOException e)
							{
								writeErrorToConsoleAndLog(console, e, "Exception while checking package '" + packageName + "': ");
								// TODO should we return a WARNING status here for the whole job as we do for other failures?
							}
						}
					}
					catch (URISyntaxException e)
					{
						writeErrorToConsoleAndLog(console, e, "Exception while checking package '" + packageName + "': ");
						// TODO should we return a WARNING status here for the whole job as we do for other failures?
					}
				}
				else if (packageReader instanceof ZipPackageReader)
				{

					// this has an entry point in the zip, extract this package.
					File packagesFolder = new File(projectFolder, "packages");
					File packageFolder = new File(packagesFolder, packageName);

					// if we previously had a project reference and now we switched back to the zip we need to remove what was generated for it
					try
					{
						if (env.watchCreated().containsKey(packageFolder))
						{
							DirectorySync directorySync = env.watchCreated().remove(packageFolder);
							if (directorySync != null) directorySync.destroy();
							if (packageFolder.exists())
							{
								try
								{
									Files.walkFileTree(packageFolder.toPath(), DeletePathVisitor.INSTANCE);
								}
								catch (IOException e)
								{
									writeErrorToConsoleAndLog(console, e,
										"Exception while deleting package folder (of zip) " + packageFolder + " for replacement: ");
								}
							}

							File tsConfig = new File(projectFolder, "tsconfig.json");
							String tsConfigContents = FileUtils.readFileToString(tsConfig, "UTF8");
							JSONObject json = new JSONObject(tsConfigContents);
							JSONObject paths = json.getJSONObject("compilerOptions").getJSONObject("paths");
							if (paths.has(packageName))
							{
								if (paths.remove(packageName) != null)
								{
									FileUtils.write(tsConfig, json.toString(1), "UTF8", false);
								}
							}
						}
					}
					catch (IOException e)
					{
						writeErrorToConsoleAndLog(console, e, "Exception while checking package '" + packageName + "': ");
						// TODO should we return a WARNING status here for the whole job as we do for other failures?
					}

					boolean exists = packageFolder.exists();
					if (exists)
					{
						File entry = new File(packageFolder, ".timestamp");
						try
						{
							if (!entry.exists() || Long.parseLong(FileUtils.readFileToString(entry, "UTF8")) != packageReader.getResource().lastModified())
							{
								try
								{
									Files.walkFileTree(packageFolder.toPath(), DeletePathVisitor.INSTANCE);
								}
								catch (IOException e)
								{
									writeErrorToConsoleAndLog(console, e,
										"Exception while deleting package folder (zip - timestamp): " + packageFolder + " for replacement: ");
								}

								exists = false;
							}
						}
						catch (Exception e)
						{
							try
							{
								// this could happen if we deleted the war file but undeploy failed once
								Files.walkFileTree(packageFolder.toPath(), DeletePathVisitor.INSTANCE);
							}
							catch (IOException io)
							{
								writeErrorToConsoleAndLog(console, io,
									"Exception while deleting package folder (zip - timestamp - attempt2): " + packageFolder +
										" for replacement: ");
							}
							exists = false;
						}

					}

					try
					{
						if (!exists)
						{
							ZipUtils.extractZip(packageReader.getResource().toURI().toURL(), packageFolder);
							FileUtils.writeStringToFile(new File(packageFolder, ".timestamp"), Long.toString(packageReader.getResource().lastModified()),
								"UTF8");
						}
						File entry = new File(packageFolder, entryPoint);
						if (entry.exists())
						{
							String installedVersion = dependencies.optString(packageName);
							if (!exists || isFrozenWarPnpm() || !isAlreadyInstalled(installedVersion, entryPoint, packageName, entry))
							{
								return resolveInstallSpecifier(entry, packageName, console);
							}
							return null;
						}
					}
					catch (IOException e)
					{
						writeErrorToConsoleAndLog(console, e, "Exception while checking package '" + packageName + "': ");
						// TODO should we return a WARNING status here for the whole job as we do for other failures?
					}
				}

				// check for prerelease (npm uses x.y.z-rc1 manifest: x.y.z.rc1)
				if (packageVersion != null)
				{
					String[] split = packageVersion.split("\\.");
					if (split.length == 4)
					{
						packageVersion = split[0] + '.' + split[1] + '.' + split[2] + '-' + split[3];
					}
					String installedVersion = dependencies.optString(packageName);
					if (!isVersionInstalled(installedVersion, packageVersion))
					{
						return packageName + '@' + packageVersion;
					}
				}
			}

			return null;
		}

		/**
		 * Checks if the installed version (could have a prefix like ^ or ~) is the given version. A version with a qualifier (x.y.z-pre) is not the same
		 * as the version without it (x.y.z), so the match may not be followed by more version characters.
		 */
		private boolean isVersionInstalled(String installedVersion, String packageVersion)
		{
			int index = installedVersion.indexOf(packageVersion);
			while (index >= 0)
			{
				int end = index + packageVersion.length();
				if (end == installedVersion.length() || !(Character.isDigit(installedVersion.charAt(end)) || "-+".indexOf(installedVersion.charAt(end)) >= 0))
				{
					return true;
				}
				index = installedVersion.indexOf(packageVersion, index + 1);
			}
			return false;
		}

		private String replace(String content, String start, String end, CharSequence toInsert)
		{
			int startIndex = content.indexOf(start);
			int endIndex = content.indexOf(end) + end.length();
			return content.substring(0, startIndex) + toInsert + content.substring(endIndex);
		}
	}

	private static boolean SOURCE_DEBUG = "true".equals(System.getProperty("ti.ng.source.debug", "false"));

	private static final AtomicBoolean ignore = new AtomicBoolean(false);

	private static final AtomicInteger scheduled = new AtomicInteger(0); // 0 == no jobs, 1 == job scheduled, 2  or 3 == job running, 3 == run again.
	private static final AtomicBoolean cleanInstall = new AtomicBoolean(false);

	private static final ConcurrentMap<File, DirectorySync> watchCreated = new ConcurrentHashMap<>();
	private static final SerialRule serialRule = SerialRule.getNewSerialRule();

	public WebPackagesListener()
	{
		if (WebServiceSpecProvider.isLoaded() && ServoyModelFinder.getServoyModel().getActiveProject() != null)
			createNodeFolderAndCheckPackages();
	}

	@Override
	public void ngPackagesChanged(CHANGE_REASON changeReason, boolean loadedPackagesAreTheSameAlthoughReferencingModulesChanged)
	{
		if (changeReason == CHANGE_REASON.ACTIVE_PROJECT_CHANGED && ServoyModelFinder.getServoyModel().getActiveProject() != null)
		{
			createNodeFolderAndCheckPackages();
		}
		else checkPackages(false);
	}

	protected void createNodeFolderAndCheckPackages()
	{
		// In some automated test runs, the node folder src copy and ng build are not needed.
		// Gate here (at scheduling) rather than only in run(), so the job is never
		// created and never appears in the progress view.
		if (Activator.isNodeExtractionAndTitaniumBuildDisabled()) return;

		final String activeProjectName = ServoyModelFinder.getServoyModel().getActiveProject().getProject().getName();
		Activator.getInstance().setActiveSolution(null);
		NodeFolderCreatorJob job = new NodeFolderCreatorJob(new File(Activator.getInstance().getMainTargetFolder(), activeProjectName), true, false);
		job.addJobChangeListener(new JobChangeAdapter()
		{
			@Override
			public void done(IJobChangeEvent event)
			{
				if (Utils.equalObjects(activeProjectName, ServoyModelFinder.getServoyModel().getActiveProject().getProject().getName()))
				{
					Activator.getInstance().setActiveSolution(ServoyModelFinder.getServoyModel().getActiveProject().getProject().getName());
					if (event.getResult().getSeverity() == IStatus.OK) checkPackages(false);
					else
					{
						// else npm install gave an error...
						handleTitaniumNGClientBuildFailure();
					}
				}
			}
		});
		job.setRule(serialRule);
		job.setUser(false);
		job.schedule();
	}

	public static boolean isBuildRunning()
	{
		return scheduled.get() > 1 || Job.getJobManager().find(CopySourceFolderAction.JOB_FAMILY).length > 0;
	}

	/**
	 * returns true if the given package is enabled, will return false only when the given package is a ng1 default package mapping
	 * and the preference says it is disabled
	 * @param packageName
	 * @return
	 */
	private static boolean isDefaultPackageEnabled(String packageName)
	{
		String ng1Name = NG1MAPPING.get(packageName);
		return ng1Name != null ? ServoyModelFinder.getServoyModel().getNGPackageManager().isDefaultPackageEnabled(ng1Name) : true;
	}

	/**
	 * if true then checkpackage will be blocked until it is called with false again
	 * if false then all call to checkpackage will run a job, this will also trigger a checkPackage itself to make sure that all the blocked calls will now be triggerd once
	 * @param ignore
	 */
	public static void setIgnore(boolean ignore)
	{
		WebPackagesListener.ignore.set(ignore);
		if (!ignore) checkPackages(false);
	}

	public static void setIgnoreAndCheck(boolean ignore, boolean check)
	{
		WebPackagesListener.ignore.set(ignore);
		if (!ignore && check) checkPackages(false);
	}

	public static void checkPackages(boolean ci)
	{
		if (ServoyModelFinder.getServoyModel().getActiveProject() == null || ignore.get() || Activator.getInstance().getSolutionProjectFolder() == null)
		{
			return;
		}
		Job[] jobs = Job.getJobManager().find(CopySourceFolderAction.JOB_FAMILY);
		if (jobs.length > 0 && scheduled.get() == 0)
		{
			// continue
		}
		else if (jobs.length > 0 && scheduled.get() != 2)
		{
			return;
		}
		if (ci) cleanInstall.set(ci);
		// only schedule 1 and a bit later to relax first the system
		if (scheduled.compareAndSet(0, 1))
		{
			Job job = new PackageCheckerJob("Checking/Installing Titanium NG Components and Services", Activator.getInstance().getSolutionProjectFolder(),
				null);
			job.setUser(false);
			job.schedule(5000);
			job.addJobChangeListener(IJobChangeListener.onDone(event -> {
				if (event.getResult().getSeverity() != IStatus.OK) handleTitaniumNGClientBuildFailure();
			}));
		}
		else if (scheduled.get() == 2)
		{
			// there is only 1 job and that one is running (not scheduled) then increase by one to make it run again
			scheduled.incrementAndGet();
		}
	}

	private static void handleTitaniumNGClientBuildFailure()
	{
		if (ModelUtils.isTestRunning()) return; // don't show dialogs when running junit tests

		Display display = Display.getDefault();

		// a timer just in case another titanium build is quickly triggered by another change;
		// give the new build a chance to start then; in that case we will want to ignore this failure
		display.asyncExec(() -> display.timerExec(2000, () -> {
			if (!CopySourceFolderAction.isTitaniumNGBuildRunning())
			{
				int usersChoice = MessageDialog.open(MessageDialog.WARNING, display.getActiveShell(),
					"Titanium NG Client build failed",
					"Details are available in the 'Titanium NG Build Console'.\nIt could be due an incorrect version or error in some service/component package that the solution uses, but there are multiple other possible causes.\n\nYou can either check what went wrong in the 'Titanium NG Build Console' or start a full/clean client build.",
					SWT.NONE, "Show 'Titanium NG Build Console'", "Retry; start a full/clean build");
				if (usersChoice <= 0)
				{
					ConsoleFactory.openTiNGBuildConsole();
				}
				else
				{
					CopySourceFolderAction.startTitaniumNGBuild(CopySourceFolderAction.CLEAN_BUILD);
				}
			} // else a new build is running; allow it to finish and see if it fails again
		}));
	}

	/**
	 *  exports the state location dir to the location given that should be a WAR layout
	 *  The index.html page will be put in WEB-INF/angular-index.html the rest in the root.
	 * @throws IOException
	 */
	public static void exportNG2ToWar(ING2WarExportModel model)
	{
		Activator activator = Activator.getInstance();
		activator.waitForNodeExtraction();

		try
		{
			File distributionSource = new File(activator.getMainTargetFolder(), model.getSolutionName() + "_dist");
			new NodeFolderCreatorJob(distributionSource, false, false).run(model.getProgressMonitor());
			// create the production build
			IStatus buildStatus = new PackageCheckerJob("production_build", distributionSource, model.getModel(), model.getSolutionName())
				.run(model.getProgressMonitor());
			// SVY-21502 §6 / SVY-21734: any non-OK result of the production build means the Angular build did not complete
			// (a failed npm/pnpm command, a missing node/pnpm, a tarball that could not be created, an undecided pnpm
			// build script - the job only returns OK after the build ran) or it was cancelled. Do not fall through to the
			// dist check: a stale <solution>_dist from an earlier export would be packaged into the WAR without any error.
			// The exporter turns this RuntimeException into an ExportException (or returns quietly when cancelled).
			// CANCEL is only an abort when the user cancelled; the job also returns CANCEL_STATUS when the build is
			// disabled for junit runs (Activator.isNodeExtractionAndTitaniumBuildDisabled), which keeps the old behaviour.
			if (buildStatus != null && !buildStatus.isOK() &&
				(buildStatus.getSeverity() != IStatus.CANCEL || (model.getProgressMonitor() != null && model.getProgressMonitor().isCanceled())))
			{
				String message = buildStatus.getMessage();
				throw new RuntimeException(message == null || message.isBlank() ? "The Titanium NGClient production build did not complete (status: " +
					buildStatus.getSeverity() + "), see the Titanium NGClient build console" : message);
			}
			// copy the production build
			File distFolder = new File(distributionSource, "dist/app/browser");
			if (distFolder.exists())
			{
				FileUtils.copyDirectory(distFolder, model.getExportLocation(),
					(path) -> !(path.getName().equals("index.html") || path.getName().equals("favicon.ico")));

				FileUtils.copyFile(new File(distFolder, "index.html"), new File(model.getExportLocation(), "WEB-INF/angular-index.html"));
			}
			else
			{
				throw new RuntimeException("NGClient2 production resources not generated, see the log or the Titanium NGClient build console");
			}
		}
		catch (IOException e)
		{
			throw new RuntimeException("Error generating NGClient2 production resources", e);
		}
	}

	/**
	 * Builds the argument list for the bundled precompress-war.mjs script (the script path itself is not part of it).
	 */
	public static List<String> buildPrecompressArgs(File warDir, boolean brotli, boolean gzip)
	{
		List<String> args = new ArrayList<>();
		try
		{
			args.add(warDir.getCanonicalPath());
		}
		catch (IOException e)
		{
			args.add(warDir.getAbsolutePath());
		}
		if (brotli) args.add("--brotli");
		if (gzip) args.add("--gzip");
		return args;
	}

	/**
	 * Precompresses (brotli/gzip) the static resources of an assembled WAR directory using the bundled Node and the bundled precompress-war.mjs script.
	 * Throws a RuntimeException on failure; returns quietly when cancelled.
	 */
	public static void precompressWar(IWarPrecompressModel model)
	{
		Activator activator = Activator.getInstance();
		activator.waitForNodeExtraction();
		File node = activator.getNodePath();
		if (node == null) throw new RuntimeException("Node.js is not available, cannot precompress the WAR resources");

		File tempScript = null;
		try
		{
			URL entry = activator.getBundle().getEntry("/resources/precompress-war.mjs");
			if (entry == null) throw new RuntimeException("The precompress-war.mjs script was not found in the bundle");
			File script = null;
			try
			{
				URL fileUrl = FileLocator.toFileURL(entry);
				if ("file".equals(fileUrl.getProtocol()))
				{
					File f = new File(fileUrl.toURI());
					if (f.isFile()) script = f;
				}
			}
			catch (IOException | URISyntaxException e)
			{
				// fall back to a temp copy below
			}
			if (script == null)
			{
				tempScript = Files.createTempFile("precompress-war", ".mjs").toFile();
				try (InputStream is = entry.openStream())
				{
					Files.copy(is, tempScript.toPath(), StandardCopyOption.REPLACE_EXISTING);
				}
				script = tempScript;
			}

			File warDir = model.getWarDirectory();
			RunNPMCommand cmd = new RunNPMCommand(node, script, warDir, buildPrecompressArgs(warDir, model.isBrotli(), model.isGzip()));
			cmd.runCommand(model.getProgressMonitor());
			int exitCode = cmd.getExitCode();
			if (exitCode == RunNPMCommand.EXIT_CODE_CANCELLED) return;
			if (exitCode != 0)
			{
				throw new RuntimeException("The precompression script failed with exit code " + exitCode + ", see the Titanium NG Build Console");
			}
		}
		catch (IOException e)
		{
			throw new RuntimeException("Error precompressing the WAR resources", e);
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			throw new RuntimeException("Interrupted while precompressing the WAR resources", e);
		}
		finally
		{
			if (tempScript != null) tempScript.delete();
		}
	}

	private static void writeConsole(StringOutputStream console, String message)
	{
		if (console == null) return;
		try
		{
			console.write(message + "\n");
		}
		catch (IOException e)
		{
			// ignore console write failures
		}
	}

	private static void writeErrorToConsoleAndLog(StringOutputStream console, Exception e, String s)
	{
		Activator.getInstance().getLog().error(s, e);
		writeConsole(console, "\r\n" + s + e.getMessage() + "\r\n");
	}

	/**
	 * SVY-21502: prepares the per-solution pnpm dependency build-script approvals before the first package-mutating
	 * pnpm command runs.
	 * <p>
	 * Ordered flow (Developer full build): apply the committed allowed/denied lists by generating the solution-local
	 * pnpm-workspace.yaml; run the bounded discovery query to find packages with (still) pending build scripts; if the
	 * pending set is non-empty AND a real UI is present (not headless/test, not WAR export), prompt the developer to
	 * allow or deny each pending package, persist the decisions into
	 * <code>ng_web_packages/pnpm-build-approvals.json</code> and regenerate the yaml.
	 * <p>
	 * In the headless WAR export (<code>warExportModel != null</code>) and in automated/test runs there is NO prompt:
	 * the committed lists are applied as-is and the build proceeds. Denied packages stay denied and the build proceeds
	 * regardless (SVY-21502 §3.6).
	 *
	 * @param projectFolder the solution's standalone pnpm project folder (<code>target/&lt;solution&gt;/</code>)
	 * @param warExportModel non-null for a WAR export (headless, never prompts), null for a Developer build
	 * @param approvalsSolutionName the solution name for a WAR export (else null -> active solution project)
	 * @param monitor progress monitor
	 * @param console the TiNG build console
	 */
	private static void applyKnownPnpmBuildApprovals(File projectFolder, ITiNGExportModel warExportModel, String approvalsSolutionName,
		StringOutputStream console)
	{
		IProject solutionProject = resolveApprovalsProject(warExportModel, approvalsSolutionName);
		// SVY-21502: a WAR export CONSUMES the committed pair - seed the generated
		// target/<solution>/pnpm-lock.yaml (+ package.json) from the committed ng_web_packages/ ones and install
		// frozen against them, so a WAR is built from exactly what the developer last committed. A Developer build
		// (any trigger: copy+build, clean+build, or the startup timestamp-check) GENERATES: it must regenerate the
		// pair from scratch and commit it back, so it must NOT seed - seeding would pre-load the committed file:
		// specifiers (stale or no longer matching what is packed), which a non-frozen regenerate does not fully evict
		// and which then break 'pnpm rebuild' with ERR_PNPM_TARBALL_READ_LOCAL_TARBALL. So seed ONLY for a WAR export.
		if (warExportModel != null)
		{
			PnpmBuildScriptConfig.seedLockfileFromCommitted(solutionProject, projectFolder, console);
		}
		PnpmBuildApprovals approvals = PnpmBuildApprovals.fromWebPackagesFolder(solutionProject);
		// apply the KNOWN allowed/denied lists so the upcoming installs run the already-approved build scripts
		// (as an allowBuilds map, strictDepBuilds: true). Packages pulled in by the web-package tarballs that are
		// not yet decided are handled afterwards by resolvePnpmBuildScriptApprovals - the installs run inside a
		// RunPNPMCommand.beginBuildScriptDiscoveryDemotion() window so a brand-new pending script does not hard-fail.
		PnpmBuildScriptConfig.writeWorkspaceYaml(projectFolder, approvals, console);
	}

	/**
	 * SVY-21502: after the package installs have materialized <code>node_modules</code> (inside a
	 * {@link RunPNPMCommand#beginBuildScriptDiscoveryDemotion()} window so they did not hard-fail), discover which
	 * <code>name@version</code> build scripts are still pending, prompt the developer to allow/deny the undecided ones
	 * (Developer UI only - never WAR/headless/test), persist the decisions, regenerate the <code>allowBuilds</code>
	 * yaml and run <code>pnpm rebuild</code> so the approved scripts actually run before the Angular build. On the
	 * Developer path a successful cycle also commits the resulting <code>pnpm-lock.yaml</code> back to the committed
	 * <code>ng_web_packages/pnpm-lock.yaml</code> (SVY-21502 §3.5d / §3.10).
	 * <p>
	 * Denied <code>name@version</code> entries stay denied and are not re-prompted; the build proceeds regardless
	 * (SVY-21502 §3.6). In a <b>headless WAR export</b> there is NO prompt: if any <code>name@version</code> is still
	 * pending after applying the committed lists this method returns an <b>ERROR</b> {@link IStatus} listing the exact
	 * pending entries (SVY-21502 §6 fail-loud - it never silently runs or silently skips). Automated/test runs with no
	 * UI simply log and proceed.
	 *
	 * @param projectFolder the solution's standalone pnpm project folder (node_modules already materialized)
	 * @param warExportModel non-null for a WAR export (headless, fails loud on drift), null for a Developer build
	 * @param approvalsSolutionName the solution name for a WAR export (else null -> active solution project)
	 * @param monitor progress monitor
	 * @param console the TiNG build console
	 * @return {@link Status#OK_STATUS} normally; an ERROR status (WAR/headless only) when an undecided
	 *         <code>name@version</code> build script was reached
	 */
	private static IStatus resolvePnpmBuildScriptApprovals(File projectFolder, ITiNGExportModel warExportModel, String approvalsSolutionName,
		IProgressMonitor monitor, StringOutputStream console)
	{
		IProject solutionProject = resolveApprovalsProject(warExportModel, approvalsSolutionName);
		PnpmBuildApprovals approvals = PnpmBuildApprovals.fromWebPackagesFolder(solutionProject);

		// discovery: which name@version entries still have pending (not-yet-decided) build scripts in the installed tree?
		Set<String> discovered = PnpmBuildScriptConfig.discoverPendingBuildScripts(projectFolder, monitor, console);
		Set<String> pending = approvals.pending(discovered);

		// gate on resolving the pending set - only when a real Developer UI is present (never WAR/headless/test)
		boolean uiPresent = warExportModel == null && !Activator.isNodeExtractionAndTitaniumBuildDisabled() && !ModelUtils.isTestRunning() &&
			PlatformUI.isWorkbenchRunning();
		boolean changed = false;
		if (warExportModel != null)
		{
			// SVY-21502 §6 + N1: a headless WAR/CI build must never silently ship unreviewed build scripts.
			// (a) If the install state could not be read (node_modules present but .modules.yaml missing), discovery
			// could not tell what was ignored - treat that as indeterminate and fail loud rather than trusting the
			// empty pending set.
			if (!PnpmBuildScriptConfig.isModulesStateReadable(projectFolder))
			{
				String msg = "pnpm build-script discovery could not read node_modules/.modules.yaml for the headless build, " +
					"so pending dependency build scripts cannot be determined. Refusing to produce a WAR that may silently skip " +
					"required native builds. Re-run a clean build in the Developer and commit ng_web_packages/pnpm-lock.yaml and " +
					"pnpm-build-approvals.json.";
				writeConsole(console, "- pnpm mode: ERROR - " + msg);
				return new Status(IStatus.ERROR, WebPackagesListener.class, msg);
			}
			// (b) A genuinely-undecided name@version was reached: fail loud with the exact list so the developer opens
			// the solution, approves/denies and commits. A denied version is NOT pending (it is in the denied list),
			// so this fires only for truly-undecided versions (e.g. the committed lockfile and approvals drifted).
			if (!pending.isEmpty())
			{
				String msg = "pnpm build-script approval drift: the headless build reached " + pending.size() +
					" dependency build script(s) that are not in the committed ng_web_packages/pnpm-build-approvals.json: " + pending +
					". Open the solution in the Developer, allow or deny each of these exact name@version entries, and commit " +
					"ng_web_packages/pnpm-build-approvals.json (and pnpm-lock.yaml). The headless export does not silently run or skip them.";
				writeConsole(console, "- pnpm mode: ERROR - " + msg);
				return new Status(IStatus.ERROR, WebPackagesListener.class, msg);
			}
		}
		if (!pending.isEmpty() && uiPresent && solutionProject != null)
		{
			boolean[] decided = new boolean[] { false };
			Display display = Display.getDefault();
			display.syncExec(() -> decided[0] = PnpmBuildApprovalPrompt.promptForPending(display.getActiveShell(), pending, approvals));
			if (decided[0])
			{
				try
				{
					approvals.saveToWebPackagesFolder(solutionProject);
					try
					{
						solutionProject.getFolder(SolutionSerializer.NG_PACKAGES_DIR_NAME).refreshLocal(IResource.DEPTH_ONE,
							new NullProgressMonitor());
					}
					catch (CoreException ce)
					{
						// refresh is best-effort; the file is already written to disk
						Activator.getInstance().getLog().error("Error refreshing ng_web_packages after writing pnpm build approvals", ce);
					}
				}
				catch (IOException e)
				{
					writeErrorToConsoleAndLog(console, e, "Exception while saving pnpm build approvals: ");
				}
				// regenerate the yaml from the now-updated committed lists
				PnpmBuildScriptConfig.writeWorkspaceYaml(projectFolder, approvals, console);
				changed = true;
			}
		}
		else if (!pending.isEmpty())
		{
			// automated/test run with no UI (and not a WAR export): leave pending entries undecided and proceed.
			writeConsole(console, "- pnpm mode: " + pending.size() +
				" package(s) have pending build scripts but no UI is available to decide; build proceeds without them: " + pending);
		}

		// run the (now up to date) allowBuilds via 'pnpm rebuild' so approved scripts actually run - pnpm does not
		// retroactively run a script that was ignored on a previous install. Do this whenever something is allowed
		// (freshly decided now, or already-committed allowed packages that the demoted installs did not build).
		if (changed || !approvals.getAllowed().isEmpty())
		{
			PnpmBuildScriptConfig.rebuildApprovedBuildScripts(projectFolder, monitor, console);
		}

		// SVY-21502 §3.5d/§3.10: on the Developer path, commit the resulting pnpm-lock.yaml back to the committed
		// ng_web_packages/pnpm-lock.yaml so the developer's deliberate install is what gets committed. CI/WAR
		// (warExportModel != null) must NOT mutate committed sources, so it is skipped there.
		if (warExportModel == null)
		{
			PnpmBuildScriptConfig.commitLockfileBack(solutionProject, projectFolder, console);
		}
		return Status.OK_STATUS;
	}

	/**
	 * Resolves the Eclipse project whose <code>ng_web_packages</code> folder holds the committed approvals file.
	 * For a WAR export the solution name is passed in; otherwise it is the active solution project.
	 *
	 * @return the solution project, or <code>null</code> if it cannot be resolved
	 */
	private static IProject resolveApprovalsProject(ITiNGExportModel warExportModel, String approvalsSolutionName)
	{
		try
		{
			if (warExportModel == null && approvalsSolutionName == null && ServoyModelFinder.getServoyModel().getActiveProject() != null)
			{
				return ServoyModelFinder.getServoyModel().getActiveProject().getProject();
			}
			if (approvalsSolutionName != null)
			{
				ServoyProject project = ServoyModelFinder.getServoyModel().getServoyProject(approvalsSolutionName);
				if (project != null) return project.getProject();
			}
		}
		catch (RuntimeException e)
		{
			Activator.getInstance().getLog().error("Error resolving solution project for pnpm build approvals", e);
		}
		return null;
	}

	public static boolean copyAngularLocales(File projectFolder)
	{
		File localesDest = new File(projectFolder, "locales/angular");
		File localesSource = new File(projectFolder.getParentFile(), "node_modules/@angular/common/locales");
		if (!localesSource.isDirectory())
		{
			localesSource = new File(projectFolder, "node_modules/@angular/common/locales");
		}
		if (localesSource.isDirectory())
		{
			localesDest.mkdirs();
			try
			{
				FileUtils.copyDirectory(localesSource, localesDest, (File f) -> f.isDirectory() || f.getName().endsWith(".js"));
			}
			catch (IOException e)
			{
				return false;
			}
			return true;
		}
		return false;
	}

	private interface LayoutTemplates
	{
		CharSequence getFormComponentTemplate();

		CharSequence getLFFormComponentTemplate();

		CharSequence getViewChilds();
	}
}
