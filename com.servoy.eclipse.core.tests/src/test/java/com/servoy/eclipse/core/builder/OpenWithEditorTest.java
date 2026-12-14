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
package com.servoy.eclipse.core.builder;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;

import org.eclipse.core.resources.IMarker;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.content.IContentType;
import org.eclipse.core.runtime.content.IContentTypeManager;
import org.eclipse.ui.IEditorDescriptor;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.resource.PersistEditorInput;
import com.servoy.eclipse.core.resource.ServerEditorInput;
import com.servoy.eclipse.core.tests.utils.CoreTestSolution;
import com.servoy.eclipse.model.builder.ServoyBuilder;
import com.servoy.j2db.persistence.DummyValidator;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.Media;
import com.servoy.j2db.persistence.Relation;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.ValueList;

/**
 * A builder marker on a persist opens the editor of that persist when the user double-clicks it: the marker gets the id of the editor
 * for the content type of the persist (form, relation, value list, media or server) and the identifier of the persist. The persists are
 * real; the workbench editor registry and the content types are mocks that give each content type its own editor.
 */
class OpenWithEditorTest
{
	private MockedStatic<PlatformUI> platformUI;
	private MockedStatic<Platform> platform;
	private Solution solution;
	private Form form;

	@BeforeEach
	void setUp() throws Exception
	{
		solution = CoreTestSolution.newSolution("crm");
		form = solution.createNewForm(DummyValidator.INSTANCE, null, "orders", null, false, new Dimension(300, 200));
		// one content type and one editor per content type id, made up front: a mock cannot be created inside the answer of another one
		IContentTypeManager contentTypes = mock(IContentTypeManager.class);
		IWorkbench workbench = mock(IWorkbench.class, RETURNS_DEEP_STUBS);
		for (String id : new String[] { PersistEditorInput.FORM_RESOURCE_ID, PersistEditorInput.RELATION_RESOURCE_ID, PersistEditorInput.VALUELIST_RESOURCE_ID, PersistEditorInput.MEDIA_RESOURCE_ID, ServerEditorInput.SERVER_RESOURCE_ID })
		{
			IContentType type = mock(IContentType.class);
			IEditorDescriptor editor = mock(IEditorDescriptor.class);
			when(editor.getId()).thenReturn("editor for " + id);
			when(contentTypes.getContentType(id)).thenReturn(type);
			when(workbench.getEditorRegistry().getDefaultEditor(null, type)).thenReturn(editor);
		}
		platformUI = mockStatic(PlatformUI.class);
		platformUI.when(PlatformUI::getWorkbench).thenReturn(workbench);
		platform = mockStatic(Platform.class);
		platform.when(Platform::getContentTypeManager).thenReturn(contentTypes);
	}

	@AfterEach
	void tearDown()
	{
		platform.close();
		platformUI.close();
	}

	private static IMarker marker(String type) throws CoreException
	{
		IMarker marker = mock(IMarker.class);
		when(marker.getType()).thenReturn(type);
		return marker;
	}

	private static void verifyOpensWith(IMarker marker, String contentType, IPersist persist) throws CoreException
	{
		verify(marker).setAttribute(IDE.EDITOR_ID_ATTR, "editor for " + contentType);
		verify(marker).setAttribute(eq("persistIdentifier"), anyString());
	}

	@Test
	void anElementOfAFormOpensTheFormEditor() throws Exception
	{
		GraphicalComponent label = form.createNewGraphicalComponent(new java.awt.Point(0, 0));
		IMarker marker = marker("com.servoy.eclipse.core.someProblem");

		new OpenWithEditor().contributeToMarker(marker, label);

		verifyOpensWith(marker, PersistEditorInput.FORM_RESOURCE_ID, label);
	}

	@Test
	void aRelationAValueListAndAMediaOpenTheirOwnEditor() throws Exception
	{
		Relation relation = solution.createNewRelation(DummyValidator.INSTANCE, "orders_to_lines", "db:/crm/orders", "db:/crm/lines", 0);
		ValueList valueList = solution.createNewValueList(DummyValidator.INSTANCE, "countries");
		Media media = solution.createNewMedia(DummyValidator.INSTANCE, "logo.png");
		IMarker onRelation = marker("p");
		IMarker onValueList = marker("p");
		IMarker onMedia = marker("p");

		new OpenWithEditor().contributeToMarker(onRelation, relation);
		new OpenWithEditor().contributeToMarker(onValueList, valueList);
		new OpenWithEditor().contributeToMarker(onMedia, media);

		verifyOpensWith(onRelation, PersistEditorInput.RELATION_RESOURCE_ID, relation);
		verifyOpensWith(onValueList, PersistEditorInput.VALUELIST_RESOURCE_ID, valueList);
		verifyOpensWith(onMedia, PersistEditorInput.MEDIA_RESOURCE_ID, media);
	}

	@Test
	void aMissingDriverOpensTheServerEditor() throws Exception
	{
		IMarker marker = marker(ServoyBuilder.MISSING_DRIVER);

		new OpenWithEditor().contributeToMarker(marker, null);

		verify(marker).setAttribute(IDE.EDITOR_ID_ATTR, "editor for " + ServerEditorInput.SERVER_RESOURCE_ID);
		verify(marker, never()).setAttribute(eq("persistIdentifier"), anyString());
	}

	@Test
	void aMethodOfAFormOrAGlobalMethodGetsNoEditor() throws Exception
	{
		ScriptMethod formMethod = form.createNewScriptMethod(DummyValidator.INSTANCE, "onShow");
		ScriptMethod globalMethod = solution.createNewGlobalScriptMethod(DummyValidator.INSTANCE, "globals", "refresh");
		IMarker onFormMethod = marker("p");
		IMarker onGlobalMethod = marker("p");

		new OpenWithEditor().contributeToMarker(onFormMethod, formMethod);
		new OpenWithEditor().contributeToMarker(onGlobalMethod, globalMethod);

		verify(onFormMethod, never()).setAttribute(eq(IDE.EDITOR_ID_ATTR), anyString());
		verify(onGlobalMethod, never()).setAttribute(eq(IDE.EDITOR_ID_ATTR), anyString());
	}

	@Test
	void aMarkerThatCannotBeReadGetsNoEditor() throws Exception
	{
		IMarker gone = mock(IMarker.class);
		when(gone.getType()).thenThrow(new CoreException(Status.error("gone")));

		new OpenWithEditor().contributeToMarker(gone, form);

		verify(gone, never()).setAttribute(eq(IDE.EDITOR_ID_ATTR), anyString());
	}
}
