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
package com.servoy.eclipse.core.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.io.File;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Path;
import org.eclipse.dltk.core.ISourceModule;
import org.eclipse.jface.text.Document;
import org.eclipse.text.edits.InsertEdit;
import org.eclipse.text.edits.MultiTextEdit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.core.ServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.core.tests.utils.CoreTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.EclipseRepository;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.j2db.persistence.DummyValidator;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * What happens after a script file is saved in the editor: the model reads the saved script, the file is ignored once for the coming
 * resource change, and the JSDoc of the changed functions and variables is updated in each script file once. The model and the
 * repository are mocks, the solution, the persists and the edited documents are real; the file buffers of the editor are not used.
 */
class JavaScriptFilePostSaveListenerTest
{
	private final ServoyModel model = mock(ServoyModel.class);
	private final EclipseRepository repository = mock(EclipseRepository.class);
	/** the document of each script file the listener edits */
	private final java.util.Map<IFile, Document> documents = new java.util.LinkedHashMap<>();
	private final IContainer workspace = mock(IContainer.class);
	private final IProject project = mock(IProject.class);
	private final File savedFile = new File("crm/forms/orders.js");
	private org.mockito.MockedStatic<ServoyModelFinder> finder;

	private final JavaScriptFilePostSaveListener listener = new JavaScriptFilePostSaveListener()
	{
		@Override
		void applyToScriptFile(IFile scriptFile, MultiTextEdit textEdit, IProgressMonitor monitor) throws Exception
		{
			textEdit.apply(documents.get(scriptFile));
		}
	};

	@BeforeEach
	void setUp()
	{
		finder = org.mockito.Mockito.mockStatic(ServoyModelFinder.class);
		finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		ServoyModelManager.setModelForTests(model);
		IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
		when(appServer.getDeveloperRepository()).thenReturn(repository);
		ApplicationServerRegistry.destroy();
		ApplicationServerRegistry.setApplicationServerSingleton(appServer);
		when(project.getName()).thenReturn("crm");
		when(project.getParent()).thenReturn(workspace);
	}

	@AfterEach
	void tearDown()
	{
		ApplicationServerRegistry.destroy();
		ServoyModelManager.setModelForTests(null);
		finder.close();
	}

	private ISourceModule savedModule() throws Exception
	{
		ISourceModule module = mock(ISourceModule.class, RETURNS_DEEP_STUBS);
		when(module.getResource().getLocation().toFile()).thenReturn(savedFile);
		when(module.getScriptProject().getProject()).thenReturn(project);
		when(module.getSource()).thenReturn("function onShow() {}");
		return module;
	}

	private IFile scriptFile(String path)
	{
		IFile file = mock(IFile.class);
		IPath fullPath = new Path("/" + path);
		when(file.getFullPath()).thenReturn(fullPath);
		when(workspace.getFile(new Path(path))).thenReturn(file);
		return file;
	}

	private static MultiTextEdit inserting(String text)
	{
		MultiTextEdit edit = new MultiTextEdit();
		edit.addChild(new InsertEdit(0, text));
		return edit;
	}

	@Test
	void theJSDocOfTheChangedFunctionsIsUpdatedOncePerScriptFile() throws Exception
	{
		Solution solution = CoreTestSolution.newSolution("crm");
		Form orders = solution.createNewForm(DummyValidator.INSTANCE, null, "orders", null, false, new Dimension(300, 200));
		ScriptMethod onShow = orders.createNewScriptMethod(DummyValidator.INSTANCE, "onShow");
		ScriptMethod onHide = orders.createNewScriptMethod(DummyValidator.INSTANCE, "onHide");
		ScriptMethod global = solution.createNewGlobalScriptMethod(DummyValidator.INSTANCE, "globals", "init");
		org.mockito.Mockito.doReturn(solution).when(repository).getActiveRootObject("crm", IRepository.SOLUTIONS);
		ServoyProject servoyProject = mock(ServoyProject.class);
		when(model.getServoyProject("crm")).thenReturn(servoyProject);
		Set<IPersist> changed = new LinkedHashSet<>(List.of(onShow, onHide, global));
		when(model.handleChangedFiles(eq(project), eq(solution), eq(List.of(savedFile)), eq(servoyProject), any(), eq(true))).thenReturn(changed);
		IFile formScript = scriptFile(SolutionSerializer.getScriptPath(onShow, false));
		IFile globalsScript = scriptFile(SolutionSerializer.getScriptPath(global, false));
		when(model.getScriptFileChanges(onShow, formScript)).thenReturn(inserting("/** @properties={typeid:24} */\n"));
		when(model.getScriptFileChanges(global, globalsScript)).thenReturn(new MultiTextEdit());
		Document formDocument = new Document("function onShow() {}");
		documents.put(formScript, formDocument);
		Document globalsDocument = new Document("function init() {}");
		documents.put(globalsScript, globalsDocument);

		listener.saved(savedModule(), null, mock(IProgressMonitor.class));

		assertEquals("/** @properties={typeid:24} */\nfunction onShow() {}", formDocument.get());
		verify(model).addIgnoreFile(savedFile);
		verify(model, never()).getScriptFileChanges(eq(onHide), any());
		assertEquals("function init() {}", globalsDocument.get(), "no changes for the globals script");
	}

	@Test
	void anEditThatDoesNotFitTheScriptStopsTheUpdateButNotTheSave() throws Exception
	{
		Solution solution = CoreTestSolution.newSolution("crm");
		Form orders = solution.createNewForm(DummyValidator.INSTANCE, null, "orders", null, false, new Dimension(300, 200));
		ScriptMethod onShow = orders.createNewScriptMethod(DummyValidator.INSTANCE, "onShow");
		org.mockito.Mockito.doReturn(solution).when(repository).getActiveRootObject("crm", IRepository.SOLUTIONS);
		when(model.handleChangedFiles(any(), any(), anyList(), any(), any(), anyBoolean())).thenReturn(Set.of(onShow));
		IFile formScript = scriptFile(SolutionSerializer.getScriptPath(onShow, false));
		MultiTextEdit pastTheEnd = new MultiTextEdit();
		pastTheEnd.addChild(new InsertEdit(1000, "/** doc */"));
		when(model.getScriptFileChanges(onShow, formScript)).thenReturn(pastTheEnd);
		Document formDocument = new Document("function onShow() {}");
		documents.put(formScript, formDocument);

		listener.saved(savedModule(), null, mock(IProgressMonitor.class));

		assertEquals("function onShow() {}", formDocument.get());
		verify(model).addIgnoreFile(savedFile);
	}

	@Test
	void aFileOfAProjectThatIsNoSolutionIsLeftAlone() throws Exception
	{
		org.mockito.Mockito.doReturn(null).when(repository).getActiveRootObject("crm", IRepository.SOLUTIONS);

		listener.saved(savedModule(), null, mock(IProgressMonitor.class));

		verify(model, never()).handleChangedFiles(any(), any(), anyList(), any(), any(), anyBoolean());
		verify(model, never()).addIgnoreFile(any());
	}
}
