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

package com.servoy.eclipse.ngclient.ui.tests.plainjunit.packagechecker;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.ILog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.osgi.framework.Bundle;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebServiceSpecProvider;

import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.ngpackages.BaseNGPackageManager;
import com.servoy.eclipse.model.util.IEditorRefresh;
import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.DirectorySync;
import com.servoy.eclipse.ngclient.ui.IConsole;
import com.servoy.eclipse.ngclient.ui.IRunNPMCommand;
import com.servoy.eclipse.ngclient.ui.StringOutputStream;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob.Environment;
import com.servoy.eclipse.ngclient.ui.tests.utils.SpecMocks;

/**
 * SVY-21834 - the default methods of PackageCheckerJob.Environment delegate to
 * the Developer singletons (Activator, spec providers, workspace, model); they
 * are driven with static mocks of those singletons.
 */
class WebPackagesListenerEnvironmentDefaultsTest {
	@TempDir
	File tmp;

	private final Environment env = new Environment() {
	};
	private MockedStatic<Activator> activatorStatic;
	private Activator activator;

	@BeforeEach
	void mockActivator() {
		activator = mock(Activator.class);
		activatorStatic = mockStatic(Activator.class);
		activatorStatic.when(Activator::getInstance).thenReturn(activator);
	}

	@AfterEach
	void closeMocks() {
		activatorStatic.close();
	}

	@Test
	void theConsoleIsTheOutputStreamOfTheActivatorConsole() {
		IConsole console = mock(IConsole.class);
		StringOutputStream out = mock(StringOutputStream.class);
		when(console.outputStream()).thenReturn(out);
		when(activator.getConsole()).thenReturn(console);

		assertSame(out, env.console());
	}

	@Test
	void pnpmModeIsTheStaticActivatorSetting() {
		activatorStatic.when(Activator::isPnpmMode).thenReturn(Boolean.TRUE);
		assertTrue(env.isPnpmMode());
		activatorStatic.when(Activator::isPnpmMode).thenReturn(Boolean.FALSE);
		assertFalse(env.isPnpmMode());
	}

	@Test
	void waitingForTheNodeExtractionWaitsOnTheActivator() {
		env.waitForNodeExtraction();

		assertTrue(mockingDetails(activator).getInvocations().stream().anyMatch(
				i -> "waitForNodeExtraction".equals(i.getMethod().getName()) && i.getArguments().length == 0));
	}

	@Test
	void nodeAndPnpmPathComeFromTheActivator() throws IOException {
		File node = Files.createFile(new File(tmp, "node").toPath()).toFile();
		File pnpm = Files.createFile(new File(tmp, "pnpm").toPath()).toFile();
		when(activator.getNodePath()).thenReturn(node);
		when(activator.getPnpmPath()).thenReturn(pnpm);

		assertSame(node, env.nodePath());
		assertSame(pnpm, env.pnpmPath());
	}

	@Test
	void aCommandIsCreatedByTheActivatorForTheFolderAndArguments() {
		IRunNPMCommand command = mock(IRunNPMCommand.class);
		List<String> args = List.of("install", "x");
		when(activator.createNPMCommand(tmp, args)).thenReturn(command);

		assertSame(command, env.createCommand(tmp, args));
	}

	@Test
	void theLogIsTheActivatorLog() {
		ILog log = mock(ILog.class);
		when(activator.getLog()).thenReturn(log);

		assertSame(log, env.log());
	}

	@Test
	void theSpecProviderStatesComeFromTheComponentAndServiceProviders() {
		SpecProviderState components = SpecMocks.emptyState();
		SpecProviderState services = SpecMocks.emptyState();
		try (MockedStatic<WebComponentSpecProvider> component = mockStatic(WebComponentSpecProvider.class);
				MockedStatic<WebServiceSpecProvider> service = mockStatic(WebServiceSpecProvider.class)) {
			component.when(WebComponentSpecProvider::getSpecProviderState).thenReturn(components);
			service.when(WebServiceSpecProvider::getSpecProviderState).thenReturn(services);

			assertSame(components, env.specProviderState());
			assertSame(services, env.serviceSpecProviderState());
		}
	}

	@Test
	void aBundleEntryIsLookedUpInTheBundleOfTheActivator() throws IOException {
		Bundle bundle = mock(Bundle.class);
		URL url = tmp.toURI().toURL();
		when(activator.getBundle()).thenReturn(bundle);
		when(bundle.getEntry("/node/tarballs/x.tgz")).thenReturn(url);

		assertSame(url, env.bundleEntry("/node/tarballs/x.tgz"));
	}

	@Test
	void openEditorsThatCanRefreshAreRefreshedOnTheUiThread() {
		IEditorPart refreshable = mock(IEditorPart.class, withSettings().extraInterfaces(IEditorRefresh.class));
		IEditorPart plain = mock(IEditorPart.class);
		IEditorReference refreshableRef = mock(IEditorReference.class);
		IEditorReference plainRef = mock(IEditorReference.class);
		when(refreshableRef.getEditor(false)).thenReturn(refreshable);
		when(plainRef.getEditor(false)).thenReturn(plain);
		IWorkbenchPage page = mock(IWorkbenchPage.class);
		when(page.getEditorReferences()).thenReturn(new IEditorReference[] { plainRef, refreshableRef });
		IWorkbenchWindow window = mock(IWorkbenchWindow.class);
		when(window.getActivePage()).thenReturn(page);
		IWorkbench workbench = mock(IWorkbench.class);
		when(workbench.getActiveWorkbenchWindow()).thenReturn(window);
		Display display = mock(Display.class);
		try (MockedStatic<Display> displayStatic = mockStatic(Display.class);
				MockedStatic<PlatformUI> ui = mockStatic(PlatformUI.class)) {
			displayStatic.when(Display::getDefault).thenReturn(display);
			ui.when(PlatformUI::getWorkbench).thenReturn(workbench);
			ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);

			env.refreshOpenEditors();
			verify(display).asyncExec(task.capture());
			verifyNoInteractions(page);
			task.getValue().run();

			verify((IEditorRefresh) refreshable).refresh();
			verifyNoInteractions(plain);
		}
	}

	@Test
	void withoutAnActiveWindowOrPageNoEditorIsTouched() {
		IWorkbenchWindow windowWithoutPage = mock(IWorkbenchWindow.class);
		IWorkbench workbench = mock(IWorkbench.class);
		Display display = mock(Display.class);
		try (MockedStatic<Display> displayStatic = mockStatic(Display.class);
				MockedStatic<PlatformUI> ui = mockStatic(PlatformUI.class)) {
			displayStatic.when(Display::getDefault).thenReturn(display);
			ui.when(PlatformUI::getWorkbench).thenReturn(workbench);
			ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
			env.refreshOpenEditors();
			verify(display).asyncExec(task.capture());

			assertDoesNotThrow(task.getValue()::run, "no active window");
			verify(windowWithoutPage, never()).getActivePage();
			when(workbench.getActiveWorkbenchWindow()).thenReturn(windowWithoutPage);
			assertDoesNotThrow(task.getValue()::run, "a window without an active page");

			verify(windowWithoutPage).getActivePage();
		}
	}

	@Test
	void onlyTheNg1MappedDefaultPackagesAskThePackageManager() {
		IServoyModel model = mock(IServoyModel.class);
		BaseNGPackageManager manager = mock(BaseNGPackageManager.class);
		when(model.getNGPackageManager()).thenReturn(manager);
		when(manager.isDefaultPackageEnabled("servoydefaultservices")).thenReturn(Boolean.FALSE);
		when(manager.isDefaultPackageEnabled("servoy_ng_only_services")).thenReturn(Boolean.TRUE);
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class)) {
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);

			assertFalse(env.isDefaultPackageEnabled("@servoy/dialogs"));
			assertTrue(env.isDefaultPackageEnabled("@servoy/ngclientutils"));
			assertTrue(env.isDefaultPackageEnabled("@other/package"));
			verify(manager, never()).isDefaultPackageEnabled("@other/package");
		}
	}

	@Test
	void containersAreFoundThroughTheWorkspaceRoot() {
		URI uri = tmp.toURI();
		IContainer[] found = { mock(IContainer.class) };
		IWorkspaceRoot root = mock(IWorkspaceRoot.class);
		when(root.findContainersForLocationURI(uri)).thenReturn(found);
		IWorkspace workspace = mock(IWorkspace.class);
		when(workspace.getRoot()).thenReturn(root);
		try (MockedStatic<ResourcesPlugin> plugin = mockStatic(ResourcesPlugin.class)) {
			plugin.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);

			assertSame(found, env.findContainersForLocation(uri));
		}
	}

	@Test
	void theWatchedFoldersAreSharedByAllEnvironments() {
		File key = new File(tmp, "watched");
		DirectorySync sync = mock(DirectorySync.class);
		env.watchCreated().put(key, sync);
		try {
			assertSame(sync, new Environment() {
			}.watchCreated().get(key));
		} finally {
			env.watchCreated().remove(key);
		}
		assertFalse(env.watchCreated().containsKey(key));
	}

	@Test
	void aDirectorySyncCopiesNewSourceFilesIntoTheTarget() throws IOException {
		File src = new File(tmp, "src");
		File target = new File(tmp, "target");
		assertTrue(src.mkdirs());
		assertTrue(target.mkdirs());

		DirectorySync sync = env.createDirectorySync(src, target);
		try {
			assertNotNull(sync);
			Files.writeString(new File(src, "a.txt").toPath(), "content");
			File copied = new File(target, "a.txt");
			long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
			while ((!copied.isFile() || copied.length() == 0) && System.nanoTime() < deadline) {
				LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(25));
			}
			assertTrue(copied.isFile(), "the new file is synced");
			assertEquals("content", Files.readString(copied.toPath()));
		} finally {
			sync.destroy();
		}
	}

	@Test
	void checkingThePackagesIsDelegatedToTheListener() {
		IServoyModel model = mock(IServoyModel.class);
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class)) {
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);

			env.checkPackages(false);

			verify(model).getActiveProject();
		}
	}
}
