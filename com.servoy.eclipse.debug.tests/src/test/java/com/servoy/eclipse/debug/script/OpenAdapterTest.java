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
package com.servoy.eclipse.debug.script;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.Path;
import org.eclipse.dltk.core.DLTKCore;
import org.eclipse.dltk.core.IField;
import org.eclipse.dltk.core.IMethod;
import org.eclipse.dltk.core.IModelElement;
import org.eclipse.dltk.core.ISourceModule;
import org.eclipse.dltk.core.ModelException;
import org.eclipse.dltk.internal.ui.editor.EditorUtility;
import org.eclipse.dltk.javascript.typeinfo.IRElement;
import org.eclipse.dltk.javascript.typeinfo.model.Element;
import org.eclipse.dltk.javascript.typeinfo.model.Method;
import org.eclipse.dltk.javascript.typeinfo.model.Property;
import org.eclipse.dltk.javascript.typeinfo.model.TypeInfoModelFactory;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.debug.tests.utils.DltkTypeInfoFixture;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.eclipse.ui.util.EditorUtil;
import com.servoy.j2db.persistence.IDataProvider;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.ITable;

class OpenAdapterTest
{
	private final OpenAdapter adapter = new OpenAdapter();
	private MockedStatic<EditorUtil> editorUtil;
	private MockedStatic<ServoyLog> log;

	@BeforeAll
	static void loadTypeInfo()
	{
		DltkTypeInfoFixture.ensureLoaded();
	}

	@BeforeEach
	void setUp()
	{
		editorUtil = mockStatic(EditorUtil.class);
		log = mockStatic(ServoyLog.class);
	}

	@AfterEach
	void tearDown()
	{
		try
		{
			log.close();
		}
		finally
		{
			editorUtil.close();
		}
	}

	private static Property element(String attribute, Object resource)
	{
		Property property = TypeInfoModelFactory.eINSTANCE.createProperty();
		property.setName("counter");
		if (attribute != null) property.setAttribute(attribute, resource);
		return property;
	}

	private static IRElement rElement(Object source)
	{
		IRElement element = mock(IRElement.class);
		doReturn(source).when(element).getSource();
		doReturn("rcounter").when(element).getName();
		return element;
	}

	@Nested
	class Supports
	{
		@Test
		@DisplayName("elements and resolved elements with a resource or a lazy value collection are supported")
		void supported()
		{
			Property withResource = element(TypeCreator.RESOURCE, "x");
			Property lazy = element(TypeCreator.LAZY_VALUECOLLECTION, "x");
			Property without = element(null, null);
			assertAll(() -> assertTrue(adapter.supports(withResource)), () -> assertTrue(adapter.supports(lazy)), () -> assertFalse(adapter.supports(without)),
				() -> assertTrue(adapter.supports(rElement(withResource))), () -> assertTrue(adapter.supports(rElement(lazy))),
				() -> assertFalse(adapter.supports(rElement(without))), () -> assertFalse(adapter.supports(rElement("not an element"))),
				() -> assertFalse(adapter.supports("other")));
		}

		@Test
		@DisplayName("the name is the name of the element or of the resolved element")
		void name()
		{
			assertAll(() -> assertEquals("counter", adapter.getName(element(null, null))), () -> assertEquals("rcounter", adapter.getName(rElement(null))),
				() -> assertNull(adapter.getName("other")));
		}
	}

	@Nested
	class OpenInEditor
	{
		@Test
		@DisplayName("a persist, a data provider, a table and a table config open their editors")
		void editorsOfServoyObjects() throws Exception
		{
			IPersist persist = mock(IPersist.class);
			IDataProvider dataProvider = mock(IDataProvider.class);
			ITable table = mock(ITable.class);
			ITable configured = mock(ITable.class);
			IServer server = mock(IServer.class);
			doReturn(configured).when(server).getTable("orders");

			adapter.openInEditor(element(TypeCreator.RESOURCE, persist), true);
			adapter.openInEditor(rElement(element(TypeCreator.LAZY_VALUECOLLECTION, dataProvider)), true);
			adapter.openInEditor(element(TypeCreator.RESOURCE, table), true);
			adapter.openInEditor(element(TypeCreator.RESOURCE, new TableConfig("orders", server)), true);

			editorUtil.verify(() -> EditorUtil.openPersistEditor(persist));
			editorUtil.verify(() -> EditorUtil.openDataProviderEditor(dataProvider));
			editorUtil.verify(() -> EditorUtil.openTableEditor(table));
			editorUtil.verify(() -> EditorUtil.openTableEditor(configured));
		}

		@Test
		@DisplayName("a file is opened in the active page, a failure is logged, and without a window nothing happens")
		void file() throws Exception
		{
			IFile file = mock(IFile.class);
			IWorkbenchPage page = mock(IWorkbenchPage.class);
			IWorkbenchWindow window = mock(IWorkbenchWindow.class);
			doReturn(page).when(window).getActivePage();
			IWorkbench workbench = mock(IWorkbench.class);
			doReturn(window).when(workbench).getActiveWorkbenchWindow();
			PartInitException failure = new PartInitException("no editor");

			try (MockedStatic<PlatformUI> platformUI = mockStatic(PlatformUI.class); MockedStatic<IDE> ide = mockStatic(IDE.class))
			{
				platformUI.when(PlatformUI::getWorkbench).thenReturn(workbench);
				adapter.openInEditor(element(TypeCreator.RESOURCE, file), true);
				ide.when(() -> IDE.openEditor(page, file, true)).thenThrow(failure);
				adapter.openInEditor(element(TypeCreator.RESOURCE, file), true);
				doReturn(null).when(window).getActivePage();
				adapter.openInEditor(element(TypeCreator.RESOURCE, file), true);
				doReturn(null).when(workbench).getActiveWorkbenchWindow();
				adapter.openInEditor(element(TypeCreator.RESOURCE, file), true);

				ide.verify(() -> IDE.openEditor(page, file, true), org.mockito.Mockito.times(2));
				log.verify(() -> ServoyLog.logError(failure));
			}
		}

		@Nested
		class ScriptFile
		{
			private IWorkspaceRoot root;
			private ISourceModule module;
			private MockedStatic<ResourcesPlugin> resources;
			private MockedStatic<DLTKCore> dltk;
			private MockedStatic<EditorUtility> editors;

			@BeforeEach
			void setUp()
			{
				root = mock(IWorkspaceRoot.class);
				IWorkspace workspace = mock(IWorkspace.class);
				doReturn(root).when(workspace).getRoot();
				module = mock(ISourceModule.class);
				resources = mockStatic(ResourcesPlugin.class);
				resources.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);
				dltk = mockStatic(DLTKCore.class);
				dltk.when(() -> DLTKCore.createSourceModuleFrom(any())).thenReturn(module);
				editors = mockStatic(EditorUtility.class);
			}

			@AfterEach
			void tearDown()
			{
				try
				{
					editors.close();
					dltk.close();
				}
				finally
				{
					resources.close();
				}
			}

			private <T extends IModelElement> T child(Class<T> kind, String name, int type)
			{
				T child = mock(kind);
				doReturn(name).when(child).getElementName();
				doReturn(Integer.valueOf(type)).when(child).getElementType();
				return child;
			}

			@Test
			@DisplayName("a method element opens the function of that name, a property the variable of that name")
			void opensMatchingMember() throws Exception
			{
				IFile file = mock(IFile.class);
				doReturn(file).when(root).getFile(Path.fromPortableString("sol/globals.js"));
				IField variable = child(IField.class, "counter", IModelElement.FIELD);
				IMethod function = child(IMethod.class, "counter", IModelElement.METHOD);
				IModelElement other = child(IModelElement.class, "counter", IModelElement.FIELD);
				doReturn(new IModelElement[] { other, function, variable }).when(module).getChildren();
				IEditorPart functionEditor = mock(IEditorPart.class);
				IEditorPart variableEditor = mock(IEditorPart.class);
				editors.when(() -> EditorUtility.openInEditor(function, true)).thenReturn(functionEditor);
				editors.when(() -> EditorUtility.openInEditor(variable, false)).thenReturn(variableEditor);
				Method method = TypeInfoModelFactory.eINSTANCE.createMethod();
				method.setName("counter");
				method.setAttribute(TypeCreator.RESOURCE, "sol\\globals.js");

				IEditorPart openedFunction = adapter.openInEditor(method, true);
				IEditorPart openedVariable = adapter.openInEditor(element(TypeCreator.RESOURCE, "sol/globals.js"), false);

				assertAll(() -> assertSame(functionEditor, openedFunction), () -> assertSame(variableEditor, openedVariable));
				editors.verify(() -> EditorUtility.revealInEditor(functionEditor, function));
				editors.verify(() -> EditorUtility.revealInEditor(variableEditor, variable));
			}

			@Test
			@DisplayName("an absolute path is looked up by location; no matching member and a model failure open nothing")
			void noMatch() throws Exception
			{
				IFile file = mock(IFile.class);
				doReturn(file).when(root).getFileForLocation(Path.fromPortableString("/ws/sol/globals.js"));
				doReturn(new IModelElement[] { child(IField.class, "other", IModelElement.FIELD) }).when(module).getChildren();
				Element element = element(TypeCreator.RESOURCE, "/ws/sol/globals.js");

				IEditorPart noMatch = adapter.openInEditor(element, true);
				ModelException failure = new ModelException(new org.eclipse.core.runtime.CoreException(org.eclipse.core.runtime.Status.error("x")));
				doThrow(failure).when(module).getChildren();
				IEditorPart failed = adapter.openInEditor(element, true);

				assertAll(() -> assertNull(noMatch), () -> assertNull(failed));
				dltk.verify(() -> DLTKCore.createSourceModuleFrom(file), org.mockito.Mockito.times(2));
				log.verify(() -> ServoyLog.logError(failure));
			}
		}
	}
}
