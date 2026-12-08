package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Status;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.eclipse.ngclient.ui.EditPnpmBuildApprovalsAction;
import com.servoy.eclipse.ngclient.ui.PnpmBuildApprovals;
import com.servoy.eclipse.ngclient.ui.PnpmBuildApprovalsDialog;

class EditPnpmBuildApprovalsActionTest {
	@TempDir
	File temp;

	private MockedStatic<Display> display;
	private MockedStatic<ServoyModelFinder> finder;
	private MockedStatic<MessageDialog> messageDialog;
	private MockedStatic<ServoyLog> log;
	private IServoyModel model;
	private ServoyProject project;
	private IFolder folder;
	private Shell shell;
	private File ngPackages;

	@BeforeEach
	void setUp() {
		shell = mock(Shell.class);
		Display current = mock(Display.class);
		when(current.getActiveShell()).thenReturn(shell);
		display = mockStatic(Display.class);
		display.when(Display::getCurrent).thenReturn(current);
		model = mock(IServoyModel.class);
		finder = mockStatic(ServoyModelFinder.class);
		finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		messageDialog = mockStatic(MessageDialog.class);
		log = mockStatic(ServoyLog.class);

		ngPackages = new File(temp, "ng_web_packages");
		IPath location = mock(IPath.class);
		when(location.toFile()).thenReturn(ngPackages);
		folder = mock(IFolder.class);
		when(folder.getLocation()).thenReturn(location);
		IProject eclipseProject = mock(IProject.class);
		when(eclipseProject.getFolder(SolutionSerializer.NG_PACKAGES_DIR_NAME)).thenReturn(folder);
		project = mock(ServoyProject.class);
		when(project.getProject()).thenReturn(eclipseProject);
		when(model.getServoyProject("sol")).thenReturn(project);
	}

	@AfterEach
	void tearDown() {
		log.close();
		messageDialog.close();
		finder.close();
		display.close();
	}

	private File approvalsFile() {
		return new File(ngPackages, PnpmBuildApprovals.APPROVALS_FILE_NAME);
	}

	@Test
	void constructorSetsTextAndToolTip() {
		EditPnpmBuildApprovalsAction action = new EditPnpmBuildApprovalsAction("sol");
		assertEquals("Edit pnpm build-script approvals", action.getText());
		assertEquals("Review and edit which dependency build scripts pnpm is allowed to run for this solution",
				action.getToolTipText());
	}

	@Test
	void nullSolutionNameDoesNothing() {
		new EditPnpmBuildApprovalsAction(null).run();

		verify(model, never()).getServoyProject(any());
	}

	@Test
	void unknownSolutionReportsAnErrorNamingTheSolution() {
		new EditPnpmBuildApprovalsAction("missing").run();

		messageDialog.verify(() -> MessageDialog.openError(shell, "pnpm build-script approvals",
				"Could not resolve the solution project 'missing'."));
	}

	@Test
	void okSavesTheEditedApprovalsAndRefreshesTheFolder() throws Exception {
		try (MockedConstruction<PnpmBuildApprovalsDialog> dialogs = mockConstruction(PnpmBuildApprovalsDialog.class,
				(mockDialog, ctx) -> {
					PnpmBuildApprovals edited = (PnpmBuildApprovals) ctx.arguments().get(1);
					when(mockDialog.open()).thenAnswer(inv -> {
						edited.allow("esbuild@0.28.1");
						return IDialogConstants.OK_ID;
					});
				})) {
			new EditPnpmBuildApprovalsAction("sol").run();

			assertEquals(1, dialogs.constructed().size());
			assertTrue(approvalsFile().exists(), "approvals file must be written");
			PnpmBuildApprovals saved = PnpmBuildApprovals.fromFile(approvalsFile());
			assertEquals(Set.of("esbuild@0.28.1"), saved.getAllowed());
			verify(folder).refreshLocal(eq(IResource.DEPTH_ONE), any(IProgressMonitor.class));
		}
	}

	@Test
	void cancelDoesNotWriteAnything() throws Exception {
		try (MockedConstruction<PnpmBuildApprovalsDialog> dialogs = mockConstruction(PnpmBuildApprovalsDialog.class,
				(mockDialog, ctx) -> when(mockDialog.open()).thenReturn(IDialogConstants.CANCEL_ID))) {
			new EditPnpmBuildApprovalsAction("sol").run();

			assertEquals(1, dialogs.constructed().size());
			assertEquals(false, approvalsFile().exists());
			verify(folder, never()).refreshLocal(eq(IResource.DEPTH_ONE), any(IProgressMonitor.class));
		}
	}

	@Test
	void existingApprovalsAreHandedToTheDialog() throws Exception {
		ngPackages.mkdirs();
		Files.writeString(approvalsFile().toPath(), "{\"version\":1,\"allowed\":[\"a@1\"],\"denied\":[\"b@2\"]}",
				StandardCharsets.UTF_8);
		List<PnpmBuildApprovals> handed = new ArrayList<>();
		List<Object> shells = new ArrayList<>();
		try (MockedConstruction<PnpmBuildApprovalsDialog> dialogs = mockConstruction(PnpmBuildApprovalsDialog.class,
				(mockDialog, ctx) -> {
					shells.add(ctx.arguments().get(0));
					handed.add((PnpmBuildApprovals) ctx.arguments().get(1));
					when(mockDialog.open()).thenReturn(IDialogConstants.CANCEL_ID);
				})) {
			new EditPnpmBuildApprovalsAction("sol").run();

			assertEquals(1, handed.size());
			assertEquals(Set.of("a@1"), handed.get(0).getAllowed());
			assertEquals(Set.of("b@2"), handed.get(0).getDenied());
			assertEquals(List.of(shell), shells);
		}
	}

	@Test
	void unwritableApprovalsFileIsLoggedAndReportedToTheUser() throws Exception {
		Files.writeString(ngPackages.toPath(), "not a folder", StandardCharsets.UTF_8);
		try (MockedConstruction<PnpmBuildApprovalsDialog> dialogs = mockConstruction(PnpmBuildApprovalsDialog.class,
				(mockDialog, ctx) -> when(mockDialog.open()).thenReturn(IDialogConstants.OK_ID))) {
			new EditPnpmBuildApprovalsAction("sol").run();

			log.verify(() -> ServoyLog.logError(eq("Error saving pnpm build approvals for solution sol"),
					any(IOException.class)));
			messageDialog
					.verify(() -> MessageDialog.openError(eq(shell), eq("pnpm build-script approvals"), anyString()));
			verify(folder, never()).refreshLocal(eq(IResource.DEPTH_ONE), any(IProgressMonitor.class));
		}
	}

	@Test
	void refreshFailureIsLoggedButNotShownToTheUser() throws Exception {
		CoreException failure = new CoreException(Status.error("refresh failed"));
		doThrow(failure).when(folder).refreshLocal(eq(IResource.DEPTH_ONE), any(IProgressMonitor.class));
		try (MockedConstruction<PnpmBuildApprovalsDialog> dialogs = mockConstruction(PnpmBuildApprovalsDialog.class,
				(mockDialog, ctx) -> when(mockDialog.open()).thenReturn(IDialogConstants.OK_ID))) {
			new EditPnpmBuildApprovalsAction("sol").run();

			log.verify(() -> ServoyLog.logError(
					"Error refreshing ng_web_packages after saving pnpm build approvals for solution sol", failure));
			messageDialog.verify(() -> MessageDialog.openError(any(), anyString(), anyString()), never());
		}
	}
}
