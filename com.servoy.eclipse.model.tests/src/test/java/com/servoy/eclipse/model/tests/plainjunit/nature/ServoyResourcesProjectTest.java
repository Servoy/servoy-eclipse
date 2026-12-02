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

package com.servoy.eclipse.model.tests.plainjunit.nature;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.runtime.IAdaptable;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Path;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.nature.ServoyResourcesProject;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.eclipse.model.tests.plainjunit.utils.MemoryFileAccess;
import com.servoy.eclipse.model.tests.plainjunit.utils.WorkspaceMarkers;
import com.servoy.eclipse.model.util.IWorkingSetChangedListener;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link ServoyResourcesProject}: the working sets (named groups of form files of the solutions that are kept in the resources project), and the place
 * dataprovider preferences file. The workspace is a mock that keeps the content of the files it is asked to write.
 */
class ServoyResourcesProjectTest
{
	private WorkspaceMarkers workspace;
	private IServoyModel model;
	private IProject project;
	private IWorkspaceRoot root;
	private ServoyResourcesProject resources;

	@BeforeEach
	void setUp()
	{
		model = ModelTestAccess.installMockServoyModel();
		workspace = new WorkspaceMarkers();
		project = workspace.project("res");
		IWorkspace projectWorkspace = mock(IWorkspace.class);
		root = mock(IWorkspaceRoot.class);
		when(projectWorkspace.getRoot()).thenReturn(root);
		when(project.getWorkspace()).thenReturn(projectWorkspace);
		resources = new ServoyResourcesProject(project);
	}

	@AfterEach
	void tearDown()
	{
		workspace.close();
		ModelTestAccess.reset();
	}

	/** a file of the given solution, known to the workspace root under its full path */
	private IFile solutionFile(String solution, String projectRelativePath)
	{
		IProject owner = mock(IProject.class);
		when(owner.getName()).thenReturn(solution);
		IFile file = mock(IFile.class);
		when(file.getProject()).thenReturn(owner);
		when(file.exists()).thenReturn(Boolean.TRUE);
		when(file.getProjectRelativePath()).thenReturn(new Path(projectRelativePath));
		when(file.getFullPath()).thenReturn(new Path("/" + solution + "/" + projectRelativePath));
		when(root.findMember(new Path("/" + solution + "/" + projectRelativePath))).thenReturn(file);
		return file;
	}

	private Map<String, List<String>> workingSets()
	{
		solutionFile("sol", "forms/f1.frm");
		solutionFile("sol", "forms/f2.js");
		solutionFile("sol", "scripts/globals.js");
		solutionFile("other", "forms/f3.frm");
		Map<String, List<String>> sets = new HashMap<>();
		sets.put("alpha", new ArrayList<>(List.of("/sol/forms/f1.frm", "/sol/forms/f2.js", "/sol/scripts/globals.js", "/sol/forms/missing.frm")));
		sets.put("beta", new ArrayList<>(List.of("/other/forms/f3.frm")));
		return sets;
	}

	@Test
	@DisplayName("the resources project is shown by the name of its project")
	void names()
	{
		assertEquals("res", resources.toString());
		assertNull(new ServoyResourcesProject().toString());
		assertEquals(project, resources.getProject());
		new ServoyResourcesProject().setProject(project);
	}

	@Test
	@DisplayName("the working sets of solutions are those that contain an existing file of one of the solutions, sorted by name")
	void servoyWorkingSets()
	{
		resources.refreshServoyWorkingSets(workingSets());

		assertEquals(List.of("alpha"), resources.getServoyWorkingSets(new String[] { "sol" }));
		assertEquals(List.of("alpha", "beta"), resources.getServoyWorkingSets(new String[] { "sol", "other" }));
		assertEquals(List.of(), resources.getServoyWorkingSets(new String[] { "none" }));
		assertTrue(resources.hasServoyWorkingSets(new String[] { "other" }));
		assertFalse(resources.hasServoyWorkingSets(new String[] { "none" }));
	}

	@Test
	@DisplayName("without working sets nothing is found")
	void withoutWorkingSets()
	{
		assertNull(resources.getServoyWorkingSets(new String[] { "sol" }));
		assertFalse(resources.hasServoyWorkingSets(new String[] { "sol" }));
		assertFalse(resources.hasPersistsInServoyWorkingSets("alpha", new String[] { "sol" }, false));
		assertFalse(resources.isContainedInWorkingSets("f1", new String[] { "sol" }));
		assertNull(resources.getWorkingSetOfPersist("f1", new String[] { "sol" }));
		assertNull(resources.getContainingWorkingSet("f1", new String[] { "sol" }));
		assertEquals(List.of(), resources.getWorkingSetPersists("alpha", new String[] { "sol" }));
	}

	@Test
	@DisplayName("the forms of a working set are the form files of the given solutions, each once and sorted; other files and missing files are skipped")
	void workingSetPersists()
	{
		resources.refreshServoyWorkingSets(workingSets());

		assertEquals(List.of("f1", "f2"), resources.getWorkingSetPersists("alpha", new String[] { "sol" }));
		assertEquals(List.of(), resources.getWorkingSetPersists("alpha", new String[] { "other" }));
		assertEquals(List.of(), resources.getWorkingSetPersists("unknown", new String[] { "sol" }));
		assertEquals(List.of(), resources.getWorkingSetPersists("alpha", null));
	}

	@Test
	@DisplayName("a form is found in the working set that contains it")
	void containingWorkingSet()
	{
		resources.refreshServoyWorkingSets(workingSets());

		assertTrue(resources.isContainedInWorkingSets("f1", new String[] { "sol" }));
		assertFalse(resources.isContainedInWorkingSets("f3", new String[] { "sol" }));
		assertEquals("alpha", resources.getWorkingSetOfPersist("f2", new String[] { "sol" }));
		assertEquals("beta", resources.getContainingWorkingSet("f3", new String[] { "other" }));
		assertNull(resources.getContainingWorkingSet("f3", new String[] { "sol" }));
		assertNull(resources.getWorkingSetOfPersist("f9", new String[] { "sol" }));
	}

	@Test
	@DisplayName("a working set has forms or form components depending on what is asked for")
	void hasPersistsInWorkingSets()
	{
		resources.refreshServoyWorkingSets(workingSets());
		ServoyProject servoyProject = mock(ServoyProject.class);
		Solution solution = mock(Solution.class);
		Form f1 = mock(Form.class);
		when(f1.isFormComponent()).thenReturn(Boolean.FALSE);
		Form f2 = mock(Form.class);
		when(f2.isFormComponent()).thenReturn(Boolean.TRUE);
		when(solution.getForm("f1")).thenReturn(f1);
		when(solution.getForm("f2")).thenReturn(f2);
		when(servoyProject.getSolution()).thenReturn(solution);
		when(model.getServoyProject("sol")).thenReturn(servoyProject);

		assertTrue(resources.hasPersistsInServoyWorkingSets("alpha", new String[] { "sol" }, false));
		assertTrue(resources.hasPersistsInServoyWorkingSets("alpha", new String[] { "sol" }, true));

		when(solution.getForm("f2")).thenReturn(f1);
		assertFalse(resources.hasPersistsInServoyWorkingSets("alpha", new String[] { "sol" }, true));
	}

	@Test
	@DisplayName("adding, renaming and removing a working set updates the set, stores it in the resources project and tells the listeners the solutions it touches")
	void changeWorkingSets()
	{
		resources.refreshServoyWorkingSets(new HashMap<>());
		solutionFile("sol", "forms/f1.frm");
		MemoryFileAccess files = new MemoryFileAccess();
		IWorkingSetChangedListener listener = mock(IWorkingSetChangedListener.class);
		resources.setListeners(new ArrayList<>(List.of(listener)));

		resources.addWorkingSet(files, "fresh", new ArrayList<>(List.of("/sol/forms/f1.frm")));

		assertEquals(Set.of("fresh"), resources.getWorkingSetNames());
		String stored = files.contents().get(SolutionSerializer.getWorkingSetPath("res"));
		assertNotNull(stored);
		assertTrue(stored.contains("fresh") && stored.contains("/sol/forms/f1.frm"), stored);
		verify(listener).workingSetChanged(new String[] { "sol" });

		resources.renameWorkingSet(files, "fresh", "renamed");
		assertEquals(Set.of("renamed"), resources.getWorkingSetNames());
		assertTrue(files.contents().get(SolutionSerializer.getWorkingSetPath("res")).contains("renamed"));

		resources.removeWorkingSet(files, "renamed");
		assertEquals(Set.of(), resources.getWorkingSetNames());
		assertFalse(files.contents().get(SolutionSerializer.getWorkingSetPath("res")).contains("renamed"));
		verify(listener, org.mockito.Mockito.times(3)).workingSetChanged(any());
	}

	@Test
	@DisplayName("a removed listener is not told, and a destroyed project has no listeners")
	void listeners()
	{
		resources.refreshServoyWorkingSets(new HashMap<>());
		solutionFile("sol", "forms/f1.frm");
		MemoryFileAccess files = new MemoryFileAccess();
		IWorkingSetChangedListener removed = mock(IWorkingSetChangedListener.class);
		IWorkingSetChangedListener kept = mock(IWorkingSetChangedListener.class);
		resources.setListeners(new ArrayList<>(List.of(removed, kept)));
		resources.removeListener(removed);

		resources.addWorkingSet(files, "one", new ArrayList<>(List.of("/sol/forms/f1.frm")));
		resources.destroy();
		resources.addWorkingSet(files, "two", new ArrayList<>(List.of("/sol/forms/f1.frm")));
		resources.removeListener(kept);

		verify(removed, never()).workingSetChanged(any());
		verify(kept, org.mockito.Mockito.times(1)).workingSetChanged(any());
	}

	@Test
	@DisplayName("saving the selection as a working set stores the paths of the existing resources, and nothing without a solution")
	void saveWorkingSet()
	{
		resources.refreshServoyWorkingSets(new HashMap<>());
		IFile existing = solutionFile("sol", "forms/f1.frm");
		IFile missing = mock(IFile.class);
		when(missing.exists()).thenReturn(Boolean.FALSE);
		IAdaptable notAResource = mock(IAdaptable.class);

		resources.saveWorkingSet(List.of(existing, missing, notAResource), null, "ignored");
		assertEquals(Set.of(), resources.getWorkingSetNames());

		resources.saveWorkingSet(List.of(existing, missing, notAResource), "sol", "saved");

		assertEquals(Set.of("saved"), resources.getWorkingSetNames());
		String stored = workspace.content(SolutionSerializer.getWorkingSetPath("res"));
		assertNotNull(stored);
		assertTrue(stored.contains("/sol/forms/f1.frm") && !stored.contains("missing"), stored);
	}

	@Test
	@DisplayName("the place dataprovider preferences are read from the file of the project, and empty when there is none")
	void placeDataproviderPreferences() throws Exception
	{
		JSONObject empty = resources.getPlaceDataproviderPreferences();
		assertEquals(0, empty.length());

		workspace.withFile("/res/placedataprovider.preferences", "{ \"default\": { \"x\": 1 } }");

		JSONObject read = resources.getPlaceDataproviderPreferences();

		assertEquals(1, read.getJSONObject("default").getInt("x"));
	}

	@Test
	@DisplayName("corrupt place dataprovider preferences are reported with the json exception")
	void corruptPlaceDataproviderPreferences()
	{
		workspace.withFile("/res/placedataprovider.preferences", "{ not json");

		assertThrows(JSONException.class, () -> resources.getPlaceDataproviderPreferences());
	}

	@Test
	@DisplayName("saved place dataprovider preferences are written to the file of the project")
	void savePlaceDataproviderPreferences() throws Exception
	{
		resources.savePlaceDataproviderPreferences(new JSONObject("{\"key\":2}"));

		String stored = workspace.content("/res/placedataprovider.preferences");
		assertNotNull(stored);
		assertEquals(2, new JSONObject(stored).getInt("key"));
	}

	@Test
	@DisplayName("a corrupt preferences file is moved to a backup, nothing happens when there is none")
	void backupCorruptedPreferences() throws Exception
	{
		IProject own = mock(IProject.class);
		IFile file = mock(IFile.class);
		IContainer parent = mock(IContainer.class);
		when(parent.contains(parent)).thenReturn(Boolean.TRUE);
		when(parent.isConflicting(parent)).thenReturn(Boolean.TRUE);
		when(file.getParent()).thenReturn(parent);
		when(file.getFullPath()).thenReturn(new Path("/res/placedataprovider.preferences"));
		when(own.getFile("placedataprovider.preferences")).thenReturn(file);
		ServoyResourcesProject withFile = new ServoyResourcesProject(own);

		when(file.exists()).thenReturn(Boolean.FALSE);
		withFile.backupCorruptedPlaceDataproivderPreferences();
		workspace.waitForJobs();
		verify(file, never()).move(any(org.eclipse.core.runtime.IPath.class), org.mockito.ArgumentMatchers.anyBoolean(), any(IProgressMonitor.class));

		when(file.exists()).thenReturn(Boolean.TRUE);
		withFile.backupCorruptedPlaceDataproivderPreferences();
		workspace.waitForJobs();

		verify(file).move(eq(new Path("/res/placedataprovider.preferences.backup")), eq(true), any(IProgressMonitor.class));
	}

	@Test
	@DisplayName("configuring and deconfiguring the nature does nothing")
	void configure() throws Exception
	{
		resources.configure();
		resources.deconfigure();
	}
}
