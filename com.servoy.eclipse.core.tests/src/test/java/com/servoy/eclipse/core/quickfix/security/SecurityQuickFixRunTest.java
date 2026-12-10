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
package com.servoy.eclipse.core.quickfix.security;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.json.JSONException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.nature.ServoyResourcesProject;
import com.servoy.eclipse.model.repository.WorkspaceUserManager;

/**
 * The flow of {@link SecurityQuickFix#run(IMarker)}: reading the marker, the check that the file belongs to the active
 * solution, reading the file, and writing back (or deleting) what the fix returns. The model, the marker and the file are
 * mocks; the fix is a small subclass that records what it received.
 */
class SecurityQuickFixRunTest
{
	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
	private final IProject resources = mock(IProject.class);
	private final IProject module = mock(IProject.class);
	private final List<String> reported = new ArrayList<>();

	/** what the fix should return from parseAndAlterSecurityFile, or the exception it should throw */
	private String fixResult;
	private JSONException fixFailure;
	private String receivedContent;

	private final SecurityQuickFix fix = new SecurityQuickFix()
	{
		@Override
		protected boolean canHandleType(int type)
		{
			return type == WorkspaceUserManager.SecurityReadException.MISSING_ELEMENT;
		}

		@Override
		protected String parseAndAlterSecurityFile(String fileContent) throws JSONException
		{
			receivedContent = fileContent;
			if (fixFailure != null) throw fixFailure;
			return fixResult;
		}

		@Override
		public void reportProblem(String message)
		{
			reported.add(message);
		}

		public String getLabel()
		{
			return "test fix";
		}
	};

	@BeforeEach
	void installModel()
	{
		ServoyModelManager.setModelForTests(model);
		ServoyResourcesProject resourcesProject = mock(ServoyResourcesProject.class);
		when(resourcesProject.getProject()).thenReturn(resources);
		when(model.getActiveResourcesProject()).thenReturn(resourcesProject);
		ServoyProject moduleProject = mock(ServoyProject.class);
		when(moduleProject.getProject()).thenReturn(module);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { moduleProject });
	}

	@AfterEach
	void restoreModel()
	{
		ServoyModelManager.setModelForTests(null);
	}

	private static IFile file(IProject project, String content) throws CoreException
	{
		IFile file = mock(IFile.class);
		when(file.getProject()).thenReturn(project);
		when(Boolean.valueOf(file.exists())).thenReturn(Boolean.valueOf(content != null));
		if (content != null)
		{
			when(file.getContents(true)).thenReturn(new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
		}
		return file;
	}

	private static IMarker marker(Object resource, int type)
	{
		IMarker marker = mock(IMarker.class);
		when(Boolean.valueOf(marker.exists())).thenReturn(Boolean.TRUE);
		doReturn(resource).when(marker).getResource();
		when(Integer.valueOf(marker.getAttribute(WorkspaceUserManager.MARKER_ATTRIBUTE_TYPE, WorkspaceUserManager.SecurityReadException.UNKNOWN)))
			.thenReturn(Integer.valueOf(type));
		when(Integer.valueOf(marker.getAttribute(WorkspaceUserManager.MARKER_ATTRIBUTE_WRONG_VALUE_ARRAY_LENGTH, -1))).thenReturn(Integer.valueOf(-1));
		return marker;
	}

	private static String written(IFile file) throws Exception
	{
		ArgumentCaptor<InputStream> source = ArgumentCaptor.forClass(InputStream.class);
		verify(file).setContents(source.capture(), eq(true), eq(false), isNull());
		return new String(source.getValue().readAllBytes(), StandardCharsets.UTF_8);
	}

	@Test
	void canHandleMarkerUsesTheTypeStoredOnTheMarker()
	{
		assertTrue(fix.canHandleMarker(marker(null, WorkspaceUserManager.SecurityReadException.MISSING_ELEMENT)));
		assertFalse(fix.canHandleMarker(marker(null, WorkspaceUserManager.SecurityReadException.GROUP_NOT_DECLARED)));
	}

	@Test
	void aMarkerThatNoLongerExistsIsIgnored() throws CoreException
	{
		IFile file = file(resources, "{}");
		IMarker marker = marker(file, WorkspaceUserManager.SecurityReadException.MISSING_ELEMENT);
		when(Boolean.valueOf(marker.exists())).thenReturn(Boolean.FALSE);

		fix.run(marker);

		assertNull(receivedContent);
		assertTrue(reported.isEmpty());
	}

	@Test
	void aMarkerOnAFolderIsReported()
	{
		fix.run(marker(mock(IFolder.class), WorkspaceUserManager.SecurityReadException.MISSING_ELEMENT));

		assertEquals(List.of("Security marker on a non-file resource."), reported);
		assertNull(receivedContent);
	}

	@Test
	void theWrongValueOfTheMarkerReachesTheFixAndTheResultIsWrittenToTheFile() throws Exception
	{
		IFile file = file(resources, "{\"old\":1}");
		IMarker marker = marker(file, WorkspaceUserManager.SecurityReadException.MISSING_ELEMENT);
		when(marker.getAttribute(WorkspaceUserManager.MARKER_ATTRIBUTE_WRONG_VALUE, null)).thenReturn("element-uid");
		fixResult = "{\"new\":2}";

		fix.run(marker);

		assertEquals("element-uid", fix.wrongValue);
		assertEquals("{\"old\":1}", receivedContent);
		assertEquals("{\"new\":2}", written(file));
		assertTrue(reported.isEmpty());
	}

	@Test
	void anArrayWrongValueIsReadElementByElement() throws CoreException
	{
		IFile file = file(resources, "{}");
		IMarker marker = marker(file, WorkspaceUserManager.SecurityReadException.DUPLICATE_ELEMENT_PERMISSION);
		when(Integer.valueOf(marker.getAttribute(WorkspaceUserManager.MARKER_ATTRIBUTE_WRONG_VALUE_ARRAY_LENGTH, -1))).thenReturn(Integer.valueOf(2));
		when(marker.getAttribute(WorkspaceUserManager.MARKER_ATTRIBUTE_WRONG_VALUE_ARRAY + 0, null)).thenReturn("element");
		when(marker.getAttribute(WorkspaceUserManager.MARKER_ATTRIBUTE_WRONG_VALUE_ARRAY + 1, null)).thenReturn("group");

		fix.run(marker);

		assertArrayEquals(new String[] { "element", "group" }, (String[])fix.wrongValue);
	}

	@Test
	void withoutAnActiveSolutionNothingIsRead() throws CoreException
	{
		when(model.getActiveResourcesProject()).thenReturn(null);
		when(model.getActiveProject()).thenReturn(null);
		IFile file = file(resources, "{}");

		fix.run(WorkspaceUserManager.SecurityReadException.MISSING_ELEMENT, "x", file);

		assertEquals(List.of("No active solution or resources project found."), reported);
		assertNull(receivedContent);
	}

	@Test
	void aFileOutsideTheActiveProjectsIsNotChanged() throws CoreException
	{
		IFile file = file(mock(IProject.class), "{}");

		fix.run(WorkspaceUserManager.SecurityReadException.MISSING_ELEMENT, "x", file);

		assertEquals(List.of("Security marker on a file that is not part of any active solution/resources project."), reported);
		assertNull(receivedContent);
	}

	@Test
	void aFileOfAnActiveModuleIsFixed() throws Exception
	{
		IFile file = file(module, "{}");
		fixResult = "{\"fixed\":true}";

		fix.run(WorkspaceUserManager.SecurityReadException.MISSING_ELEMENT, "x", file);

		assertEquals("{\"fixed\":true}", written(file));
	}

	@Test
	void aFileThatDoesNotExistYetIsFixedFromEmptyContent() throws CoreException
	{
		IFile file = file(resources, null);
		fixResult = null;

		fix.run(WorkspaceUserManager.SecurityReadException.MISSING_ELEMENT, "x", file);

		assertEquals("", receivedContent);
		verify(file, never()).getContents(anyBoolean());
	}

	@Test
	void anEmptyResultDeletesTheFile() throws CoreException
	{
		IFile file = file(resources, "{}");
		fixResult = "";

		fix.run(WorkspaceUserManager.SecurityReadException.MISSING_ELEMENT, "x", file);

		verify(file).delete(true, null);
		verify(file, never()).setContents(any(InputStream.class), anyBoolean(), anyBoolean(), any(IProgressMonitor.class));
	}

	@Test
	void noResultLeavesTheFileAlone() throws CoreException
	{
		IFile file = file(resources, "{}");
		fixResult = null;

		fix.run(WorkspaceUserManager.SecurityReadException.MISSING_ELEMENT, "x", file);

		verify(file, never()).delete(anyBoolean(), any(IProgressMonitor.class));
		verify(file, never()).setContents(any(InputStream.class), anyBoolean(), anyBoolean(), any(IProgressMonitor.class));
	}

	@Test
	void contentThatIsNotJsonIsReported() throws CoreException
	{
		IFile file = file(resources, "not json");
		fixFailure = new JSONException("bad content");

		fix.run(WorkspaceUserManager.SecurityReadException.MISSING_ELEMENT, "x", file);

		assertEquals(List.of("File contents are not JSON compliant: bad content"), reported);
	}

	@Test
	void aFileThatCannotBeReadIsReported() throws CoreException
	{
		IFile file = file(resources, "{}");
		when(file.getContents(true)).thenThrow(new CoreException(new Status(IStatus.ERROR, "test", "locked")));

		fix.run(WorkspaceUserManager.SecurityReadException.MISSING_ELEMENT, "x", file);

		assertEquals(List.of("Cannot read file contents:locked"), reported);
		assertNull(receivedContent);
	}

	@Test
	void aFileThatCannotBeWrittenIsReported() throws CoreException
	{
		IFile file = file(resources, "{}");
		fixResult = "{\"a\":1}";
		doThrow(new CoreException(new Status(IStatus.ERROR, "test", "read-only"))).when(file).setContents(any(InputStream.class),
			anyBoolean(), anyBoolean(), isNull());

		fix.run(WorkspaceUserManager.SecurityReadException.MISSING_ELEMENT, "x", file);

		assertEquals(List.of("Cannot write sec file after quick fix: read-only"), reported);
	}

}
