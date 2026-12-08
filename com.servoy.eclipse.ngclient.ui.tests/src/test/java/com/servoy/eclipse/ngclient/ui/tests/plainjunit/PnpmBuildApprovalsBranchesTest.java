package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.IPath;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.PnpmBuildApprovals;

class PnpmBuildApprovalsBranchesTest {
	@TempDir
	Path root;

	private IProject projectWithWebPackages(File webPackages) {
		IPath location = mock(IPath.class);
		when(location.toFile()).thenReturn(webPackages);
		IFolder folder = mock(IFolder.class);
		when(folder.getLocation()).thenReturn(location);
		IProject project = mock(IProject.class);
		when(project.getFolder(SolutionSerializer.NG_PACKAGES_DIR_NAME)).thenReturn(folder);
		return project;
	}

	@Test
	void approvalsAreLoadedFromTheWebPackagesFolderOfTheProject() throws Exception {
		File webPackages = Files.createDirectory(root.resolve("ng_web_packages")).toFile();
		Files.writeString(new File(webPackages, PnpmBuildApprovals.APPROVALS_FILE_NAME).toPath(),
				"{\"version\":1,\"allowed\":[\"esbuild@0.28.1\"],\"denied\":[\"lmdb@3.5.6\"]}");

		PnpmBuildApprovals approvals = PnpmBuildApprovals.fromWebPackagesFolder(projectWithWebPackages(webPackages));

		assertAll(() -> assertEquals(Set.of("esbuild@0.28.1"), approvals.getAllowed()),
				() -> assertEquals(Set.of("lmdb@3.5.6"), approvals.getDenied()));
	}

	@Test
	void withoutAProjectNothingIsLoadedOrSaved() throws Exception {
		PnpmBuildApprovals approvals = PnpmBuildApprovals.fromWebPackagesFolder(null);
		approvals.allow("a@1");
		approvals.saveToWebPackagesFolder(null);

		assertAll(() -> assertTrue(PnpmBuildApprovals.fromWebPackagesFolder(null).getAllowed().isEmpty()),
				() -> assertEquals(Set.of("a@1"), approvals.getAllowed()));
	}

	@Test
	void savingToTheProjectCreatesTheWebPackagesFolderAndRoundTrips() throws Exception {
		File webPackages = root.resolve("solution/ng_web_packages").toFile();
		IProject project = projectWithWebPackages(webPackages);
		PnpmBuildApprovals approvals = new PnpmBuildApprovals();
		approvals.allow("esbuild@0.28.1");
		approvals.deny("lmdb@3.5.6");

		approvals.saveToWebPackagesFolder(project);

		PnpmBuildApprovals loaded = PnpmBuildApprovals.fromWebPackagesFolder(project);
		assertAll(() -> assertTrue(webPackages.isDirectory()),
				() -> assertEquals(Set.of("esbuild@0.28.1"), loaded.getAllowed()),
				() -> assertEquals(Set.of("lmdb@3.5.6"), loaded.getDenied()));
	}

	@Test
	void saveCreatesMissingParentFoldersOfTheFile() throws Exception {
		File file = root.resolve("a/b/" + PnpmBuildApprovals.APPROVALS_FILE_NAME).toFile();
		PnpmBuildApprovals approvals = new PnpmBuildApprovals();
		approvals.allow("x@1");

		approvals.save(file);

		assertEquals(Set.of("x@1"), PnpmBuildApprovals.fromFile(file).getAllowed());
	}

	@Test
	void blankFileYieldsEmptyApprovals() throws Exception {
		File file = root.resolve("blank.json").toFile();
		Files.writeString(file.toPath(), "  \n ");

		PnpmBuildApprovals approvals = PnpmBuildApprovals.fromFile(file);

		assertAll(() -> assertTrue(approvals.getAllowed().isEmpty()),
				() -> assertTrue(approvals.getDenied().isEmpty()));
	}

	@Test
	void blankAndNullEntriesInTheFileAreIgnoredAndOthersTrimmed() throws Exception {
		File file = root.resolve("entries.json").toFile();
		Files.writeString(file.toPath(), "{\"allowed\":[\"  a@1  \",\"   \",null,\"b@2\"]}");

		assertEquals(new LinkedHashSet<>(List.of("a@1", "b@2")), PnpmBuildApprovals.fromFile(file).getAllowed());
	}

	@Test
	void unparsableFileYieldsEmptyApprovalsAndIsLogged() throws Exception {
		File file = root.resolve("broken.json").toFile();
		Files.writeString(file.toPath(), "this is not json");
		ILog log = mock(ILog.class);
		Activator activator = mock(Activator.class);
		when(activator.getLog()).thenReturn(log);

		try (MockedStatic<Activator> statics = mockStatic(Activator.class, CALLS_REAL_METHODS)) {
			statics.when(Activator::getInstance).thenReturn(activator);

			PnpmBuildApprovals approvals = PnpmBuildApprovals.fromFile(file);

			assertAll(() -> assertTrue(approvals.getAllowed().isEmpty()),
					() -> verify(log).error(eq("Error reading pnpm build approvals from " + file.getAbsolutePath()),
							any(Throwable.class)));
		}
	}

	@Test
	void pendingIgnoresNullAndBlankDiscoveredEntries() {
		PnpmBuildApprovals approvals = new PnpmBuildApprovals();
		approvals.allow("a@1");
		Set<String> discovered = new LinkedHashSet<>();
		discovered.add(null);
		discovered.add("  ");
		discovered.add("a@1");
		discovered.add(" b@2 ");

		assertEquals(Set.of("b@2"), approvals.pending(discovered));
	}

	@Test
	void nullOrBlankNamesAreNotAddedAndNullRemoveChangesNothing() {
		PnpmBuildApprovals approvals = new PnpmBuildApprovals();
		approvals.allow("a@1");
		approvals.deny("b@2");

		approvals.allow(null);
		approvals.deny(null);
		approvals.deny("  ");
		approvals.remove(null);

		assertAll(() -> assertEquals(Set.of("a@1"), approvals.getAllowed()),
				() -> assertEquals(Set.of("b@2"), approvals.getDenied()));
	}
}
