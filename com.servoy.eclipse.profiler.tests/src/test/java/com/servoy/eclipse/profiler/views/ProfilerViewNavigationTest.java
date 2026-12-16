package com.servoy.eclipse.profiler.views;

import static com.servoy.eclipse.profiler.views.ProfilerTestData.innerProfile;
import static com.servoy.eclipse.profiler.views.ProfilerTestData.profile;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.Path;
import org.eclipse.dltk.core.IMethod;
import org.eclipse.dltk.core.ISourceModule;
import org.eclipse.dltk.internal.ui.editor.EditorUtility;
import org.eclipse.dltk.ui.DLTKUIPlugin;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.viewers.TreeViewer;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.part.FileEditorInput;
import org.eclipse.ui.texteditor.IDocumentProvider;
import org.eclipse.ui.texteditor.ITextEditor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.ServoyModel;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.eclipse.profiler.Activator;
import com.servoy.eclipse.profiler.views.ProfilerView.AggregateData;
import com.servoy.eclipse.ui.resource.FileEditorInputFactory;
import com.servoy.j2db.debug.DataCallProfileData;
import com.servoy.j2db.debug.ProfileData;

class ProfilerViewNavigationTest
{
	private static final String SOURCE = "/ws/sol/forms/orders.js";

	private MockedStatic<Activator> activator;
	private MockedStatic<ResourcesPlugin> resources;
	private MockedStatic<FileEditorInputFactory> inputs;
	private MockedStatic<DLTKUIPlugin> dltk;
	private MockedStatic<ServoyModel> servoyModel;
	private MockedStatic<EditorUtility> editors;
	private MockedStatic<ServoyLog> log;

	private final IWorkspace workspace = mock(IWorkspace.class, RETURNS_DEEP_STUBS);
	private final IFile file = mock(IFile.class);
	private final FileEditorInput fileInput = mock(FileEditorInput.class);
	private final ISourceModule sourceModule = mock(ISourceModule.class);
	private final IMethod method = mock(IMethod.class);
	private final ITextEditor editor = mock(ITextEditor.class);
	private final IDocumentProvider provider = mock(IDocumentProvider.class);
	private final IEditorInput editorInput = mock(IEditorInput.class);
	private final IDocument document = mock(IDocument.class);
	private ProfilerView view;

	@BeforeEach
	void setUp()
	{
		activator = mockStatic(Activator.class);
		resources = mockStatic(ResourcesPlugin.class);
		resources.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);
		inputs = mockStatic(FileEditorInputFactory.class);
		dltk = mockStatic(DLTKUIPlugin.class);
		servoyModel = mockStatic(ServoyModel.class);
		servoyModel.when(ServoyModel::getWorkspace).thenReturn(workspace);
		editors = mockStatic(EditorUtility.class);
		log = mockStatic(ServoyLog.class);

		when(workspace.getRoot().getFileForLocation(new Path(SOURCE))).thenReturn(file);
		inputs.when(() -> FileEditorInputFactory.createFileEditorInput(file)).thenReturn(fileInput);
		dltk.when(() -> DLTKUIPlugin.getEditorInputModelElement(fileInput)).thenReturn(sourceModule);
		when(sourceModule.getMethod("onShow")).thenReturn(method);
		when(editor.getDocumentProvider()).thenReturn(provider);
		when(editor.getEditorInput()).thenReturn(editorInput);
		when(provider.getDocument(editorInput)).thenReturn(document);

		view = new ProfilerView();
		view.methodCallViewer = mock(TreeViewer.class);
		view.makeActions();
	}

	@AfterEach
	void tearDown()
	{
		log.close();
		editors.close();
		servoyModel.close();
		dltk.close();
		inputs.close();
		resources.close();
		activator.close();
	}

	private void select(Object element)
	{
		when(view.methodCallViewer.getSelection()).thenReturn(new StructuredSelection(element));
	}

	@Test
	void doubleClickOnInnerFunctionOpensTheMethodAndRevealsItsLine() throws Exception
	{
		dltk.when(() -> DLTKUIPlugin.openInEditor(method)).thenReturn(editor);
		when(document.getLineOffset(12)).thenReturn(340);
		select(innerProfile("onShow", SOURCE, 1, 12));

		view.doubleClickAction.run();

		verify(editor).selectAndReveal(340, 0);
	}

	@Test
	void doubleClickOnAnAggregateOpensTheMethodWithoutMovingTheCaret() throws Exception
	{
		dltk.when(() -> DLTKUIPlugin.openInEditor(method)).thenReturn(editor);
		select(new AggregateData(profile("onShow", SOURCE, 1)));

		view.doubleClickAction.run();

		dltk.verify(() -> DLTKUIPlugin.openInEditor(method));
		verify(editor, never()).selectAndReveal(anyInt(), anyInt());
	}

	@Test
	void doubleClickOutsideTheWorkspaceOpensNothing()
	{
		when(workspace.getRoot().getFileForLocation(new Path("/elsewhere/x.js"))).thenReturn(null);
		select(profile("onShow", "/elsewhere/x.js", 1));

		view.doubleClickAction.run();

		dltk.verify(() -> DLTKUIPlugin.getEditorInputModelElement(any()), never());
	}

	@Test
	void doubleClickLogsWhenTheEditorCannotBeOpened() throws Exception
	{
		Exception failure = new RuntimeException("no editor");
		dltk.when(() -> DLTKUIPlugin.openInEditor(method)).thenThrow(failure);
		select(profile("onShow", SOURCE, 1));

		view.doubleClickAction.run();

		log.verify(() -> ServoyLog.logError(failure));
	}

	private ProfileData calledFrom(String parentSourceCall)
	{
		return new ProfileData("onShow", 1, null, SOURCE, parentSourceCall, false, null, new ArrayList<DataCallProfileData>());
	}

	@Test
	void openCallPositionSelectsTheCallingLine() throws Exception
	{
		editors.when(() -> EditorUtility.openInEditor(file, true)).thenReturn(editor);
		IRegion line = mock(IRegion.class);
		when(line.getOffset()).thenReturn(30);
		when(line.getLength()).thenReturn(10);
		when(document.getLineInformation(2)).thenReturn(line);
		select(calledFrom(SOURCE + "#3"));

		view.openCallPostion.run();

		verify(provider).connect(editorInput);
		verify(editor).selectAndReveal(30, 10);
		verify(provider).disconnect(editorInput);
	}

	@Test
	void openCallPositionDisconnectsWhenTheLineDoesNotExist() throws Exception
	{
		editors.when(() -> EditorUtility.openInEditor(file, true)).thenReturn(editor);
		when(document.getLineInformation(98)).thenThrow(new BadLocationException());
		select(calledFrom(SOURCE + "#99"));

		view.openCallPostion.run();

		verify(editor, never()).selectAndReveal(anyInt(), anyInt());
		verify(provider).disconnect(editorInput);
	}

	@Test
	void openCallPositionLogsWhenTheEditorCannotBeOpened()
	{
		Exception failure = new RuntimeException("no editor");
		editors.when(() -> EditorUtility.openInEditor(file, true)).thenThrow(failure);
		select(calledFrom(SOURCE + "#3"));

		view.openCallPostion.run();

		log.verify(() -> ServoyLog.logError(failure));
	}

	@Test
	void openCallPositionWithoutALineNumberOpensNothing()
	{
		select(calledFrom(SOURCE));

		view.openCallPostion.run();

		editors.verify(() -> EditorUtility.openInEditor(any(), anyBoolean()), never());
	}
}
