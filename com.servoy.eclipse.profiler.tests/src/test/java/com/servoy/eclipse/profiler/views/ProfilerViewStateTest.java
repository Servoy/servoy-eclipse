package com.servoy.eclipse.profiler.views;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.StringWriter;

import org.eclipse.jface.dialogs.IDialogSettings;
import org.eclipse.jface.viewers.TableViewerColumn;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TreeColumn;
import org.eclipse.ui.IMemento;
import org.eclipse.ui.IPageService;
import org.eclipse.ui.IViewSite;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchPartReference;
import org.eclipse.ui.PerspectiveAdapter;
import org.eclipse.ui.XMLMemento;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import com.servoy.eclipse.profiler.Activator;

class ProfilerViewStateTest
{
	private static final String SETTINGS_KEY = "ProfilerViewSettings";

	private MockedStatic<Activator> activatorStatic;
	private final Activator activator = mock(Activator.class);
	private final IDialogSettings settings = mock(IDialogSettings.class);

	@BeforeEach
	void setUp()
	{
		activatorStatic = mockStatic(Activator.class);
		activatorStatic.when(Activator::getDefault).thenReturn(activator);
		when(activator.getDialogSettings()).thenReturn(settings);
	}

	@AfterEach
	void tearDown()
	{
		activatorStatic.close();
	}

	private static IViewSite site(IPageService pageService)
	{
		IViewSite site = mock(IViewSite.class);
		when(site.getService(IPageService.class)).thenReturn(pageService);
		return site;
	}

	private static TreeColumn treeColumn(int width)
	{
		TreeColumn column = mock(TreeColumn.class);
		when(column.getWidth()).thenReturn(width);
		return column;
	}

	private static TableColumn tableColumn(int width)
	{
		TableColumn column = mock(TableColumn.class);
		when(column.getWidth()).thenReturn(width);
		return column;
	}

	private static TableViewerColumn viewerColumn(int width)
	{
		TableViewerColumn column = mock(TableViewerColumn.class);
		TableColumn tableColumn = tableColumn(width);
		when(column.getColumn()).thenReturn(tableColumn);
		return column;
	}

	private static void giveWidgets(ProfilerView view)
	{
		view.methodNameColumn = treeColumn(201);
		view.ownTimeColumn = treeColumn(102);
		view.timeColumn = treeColumn(83);
		view.fileColumn = treeColumn(304);
		view.argsColumn = treeColumn(125);
		view.name = tableColumn(106);
		view.time = tableColumn(77);
		view.query = viewerColumn(358);
		view.arguments = viewerColumn(109);
		view.datasource = tableColumn(110);
		view.transaction = tableColumn(111);
		view.sashForm = mock(SashForm.class);
		when(view.sashForm.getWeights()).thenReturn(new int[] { 30, 70 });
		view.maxNrOfRoots = 25;
	}

	@Test
	void saveStateWritesEveryWidthTheWeightsAndTheMaxRoots()
	{
		ProfilerView view = new ProfilerView();
		giveWidgets(view);
		IMemento memento = mock(IMemento.class);

		view.saveState(memento);

		verify(memento).putInteger(ProfilerView.METHOD_NAME_COLUMN_WIDTH_SETTING, 201);
		verify(memento).putInteger(ProfilerView.OWN_TIME_COLUMN_WIDTH_SETTING, 102);
		verify(memento).putInteger(ProfilerView.TIME_COLUMN_WIDTH_SETTING, 83);
		verify(memento).putInteger(ProfilerView.FILE_COLUMN_WIDTH_SETTING, 304);
		verify(memento).putInteger(ProfilerView.ARGS_COLUMN_WIDTH_SETTING, 125);
		verify(memento).putInteger(ProfilerView.NAME_TABLE_COLUMN_WIDTH_SETTING, 106);
		verify(memento).putInteger(ProfilerView.TIME_TABLE_COLUMN_WIDTH_SETTING, 77);
		verify(memento).putInteger(ProfilerView.QUERY_TABLE_COLUMN_WIDTH_SETTING, 358);
		verify(memento).putInteger(ProfilerView.ARGUMENTS_TABLE_COLUMN_WIDTH_SETTING, 109);
		verify(memento).putInteger(ProfilerView.DATASOURCE_TABLE_COLUMN_WIDTH_SETTING, 110);
		verify(memento).putInteger(ProfilerView.TRANSACTION_TABLE_COLUMN_WIDTH_SETTING, 111);
		verify(memento).putInteger(ProfilerView.TREE_WIDTH_SETTING, 30);
		verify(memento).putInteger(ProfilerView.TABLE_WIDTH_SETTING, 70);
		verify(memento).putInteger(ProfilerView.MAX_NUMBER_OF_ROOTS_SETTING, 25);
	}

	@Test
	void hidingTheViewStoresItsStateAndANewViewReadsItBack() throws Exception
	{
		IPageService pageService = mock(IPageService.class);
		ProfilerView view = new ProfilerView();
		view.init(site(pageService), mock(IMemento.class));
		giveWidgets(view);
		ArgumentCaptor<PerspectiveAdapter> listener = ArgumentCaptor.forClass(PerspectiveAdapter.class);
		verify(pageService).addPerspectiveListener(listener.capture());
		IWorkbenchPartReference partRef = mock(IWorkbenchPartReference.class);
		when(partRef.getPart(false)).thenReturn(view);

		listener.getValue().perspectiveChanged(mock(IWorkbenchPage.class), null, partRef, IWorkbenchPage.CHANGE_VIEW_HIDE);

		ArgumentCaptor<String> stored = ArgumentCaptor.forClass(String.class);
		verify(settings).put(eq(SETTINGS_KEY), stored.capture());

		when(settings.get(SETTINGS_KEY)).thenReturn(stored.getValue());
		ProfilerView restored = new ProfilerView();
		restored.init(site(mock(IPageService.class)), null);
		assertNotNull(restored.memento);
		assertEquals(358, restored.getSavedState(ProfilerView.QUERY_TABLE_COLUMN_WIDTH_SETTING, ProfilerView.QUERY_TABLE_COLUMN_WIDTH_DEFAULT));
		assertEquals(25, restored.getSavedState(ProfilerView.MAX_NUMBER_OF_ROOTS_SETTING, ProfilerView.MAX_NUMBER_OF_ROOTS_DEFAULT));
		assertEquals(70, restored.getSavedState(ProfilerView.TABLE_WIDTH_SETTING, ProfilerView.TABLE_WIDTH_DEFAULT));
	}

	@Test
	void otherPerspectiveChangesOrOtherPartsStoreNothing() throws Exception
	{
		IPageService pageService = mock(IPageService.class);
		ProfilerView view = new ProfilerView();
		view.init(site(pageService), mock(IMemento.class));
		ArgumentCaptor<PerspectiveAdapter> listener = ArgumentCaptor.forClass(PerspectiveAdapter.class);
		verify(pageService).addPerspectiveListener(listener.capture());
		IWorkbenchPartReference self = mock(IWorkbenchPartReference.class);
		when(self.getPart(false)).thenReturn(view);
		IWorkbenchPartReference other = mock(IWorkbenchPartReference.class);
		when(other.getPart(false)).thenReturn(new ProfilerView());

		listener.getValue().perspectiveChanged(mock(IWorkbenchPage.class), null, self, IWorkbenchPage.CHANGE_VIEW_SHOW);
		listener.getValue().perspectiveChanged(mock(IWorkbenchPage.class), null, other, IWorkbenchPage.CHANGE_VIEW_HIDE);

		verify(settings, never()).put(anyString(), anyString());
	}

	@Test
	void initWithoutStoredSettingsHasNoMementoSoDefaultsApply() throws Exception
	{
		ProfilerView view = new ProfilerView();
		view.init(site(mock(IPageService.class)), null);
		assertNull(view.memento);
		assertEquals(ProfilerView.TREE_WIDTH_DEFAULT, view.getSavedState(ProfilerView.TREE_WIDTH_SETTING, ProfilerView.TREE_WIDTH_DEFAULT));
	}

	@Test
	void initIgnoresStoredSettingsThatAreNotXml() throws Exception
	{
		when(settings.get(SETTINGS_KEY)).thenReturn("not xml");
		ProfilerView view = new ProfilerView();
		view.init(site(mock(IPageService.class)), null);
		assertNull(view.memento);
	}

	@Test
	void initReadsTheStoredXmlMemento() throws Exception
	{
		XMLMemento saved = XMLMemento.createWriteRoot(SETTINGS_KEY);
		saved.putInteger(ProfilerView.TREE_WIDTH_SETTING, 40);
		StringWriter writer = new StringWriter();
		saved.save(writer);
		when(settings.get(SETTINGS_KEY)).thenReturn(writer.toString());
		ProfilerView view = new ProfilerView();
		view.init(site(mock(IPageService.class)), null);
		assertEquals(40, view.getSavedState(ProfilerView.TREE_WIDTH_SETTING, ProfilerView.TREE_WIDTH_DEFAULT));
	}
}
