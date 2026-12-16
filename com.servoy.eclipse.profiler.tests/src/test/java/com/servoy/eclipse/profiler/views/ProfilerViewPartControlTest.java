package com.servoy.eclipse.profiler.views;

import static com.servoy.eclipse.profiler.views.ProfilerTestData.profile;
import static com.servoy.eclipse.profiler.views.ProfilerTestData.sql;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.ControlContribution;
import org.eclipse.jface.action.IAction;
import org.eclipse.jface.action.IContributionItem;
import org.eclipse.jface.action.IMenuListener;
import org.eclipse.jface.action.IMenuManager;
import org.eclipse.jface.action.IToolBarManager;
import org.eclipse.jface.action.MenuManager;
import org.eclipse.jface.dialogs.IInputValidator;
import org.eclipse.jface.dialogs.InputDialog;
import org.eclipse.jface.viewers.ColumnLabelProvider;
import org.eclipse.jface.viewers.ColumnViewerToolTipSupport;
import org.eclipse.jface.viewers.IDoubleClickListener;
import org.eclipse.jface.viewers.ISelectionChangedListener;
import org.eclipse.jface.viewers.SelectionChangedEvent;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.viewers.TableViewer;
import org.eclipse.jface.viewers.TableViewerColumn;
import org.eclipse.jface.viewers.TreeViewer;
import org.eclipse.jface.viewers.ViewerFilter;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.events.DisposeListener;
import org.eclipse.swt.events.FocusListener;
import org.eclipse.swt.events.ModifyListener;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.events.MouseListener;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeColumn;
import org.eclipse.swt.widgets.TreeItem;
import org.eclipse.ui.IMemento;
import org.eclipse.ui.IPageService;
import org.eclipse.ui.IViewSite;
import org.eclipse.ui.part.DrillDownAdapter;
import org.eclipse.ui.progress.WorkbenchJob;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import com.servoy.eclipse.profiler.Activator;
import com.servoy.eclipse.profiler.views.ProfilerView.AggregateData;
import com.servoy.eclipse.profiler.views.ProfilerView.DataCallProfileDataAggregate;
import com.servoy.eclipse.ui.editors.table.ColumnsSorter;
import com.servoy.j2db.debug.DataCallProfileData;
import com.servoy.j2db.debug.ProfileData;

/**
 * Builds the view with {@link ProfilerView#createPartControl(Composite)} on mocked SWT/JFace widgets (no display needed) and drives the listeners it wires.
 */
class ProfilerViewPartControlTest
{
	private final List<AutoCloseable> mocks = new ArrayList<>();
	private final Tree tree = mock(Tree.class);
	private final Table table = mock(Table.class);
	private final Control treeControl = mock(Control.class);
	private final Control tableControl = mock(Control.class);
	private final IMemento memento = mock(IMemento.class);
	private final IViewSite site = mock(IViewSite.class, RETURNS_DEEP_STUBS);
	private final Display display = mock(Display.class);

	private MockedConstruction<TreeColumn> treeColumns;
	private MockedConstruction<TableColumn> tableColumns;
	private MockedConstruction<TableViewerColumn> viewerColumns;
	private MockedConstruction<ColumnsSorter> sorters;
	private MockedConstruction<MenuManager> menus;
	private MockedConstruction<Clipboard> clipboards;
	private MockedConstruction<SashForm> sashes;
	private ProfilerView view;
	private Comparator<Object>[] sorterComparators;

	@SuppressWarnings("unchecked")
	@BeforeEach
	void setUp() throws Exception
	{
		mocks.add(mockStatic(Activator.class, RETURNS_DEEP_STUBS));
		mocks.add(mockStatic(ColumnViewerToolTipSupport.class));
		MockedStatic<Display> displays = mockStatic(Display.class);
		displays.when(Display::getDefault).thenReturn(display);
		displays.when(Display::getCurrent).thenReturn(display);
		mocks.add(displays);
		sashes = mockConstruction(SashForm.class);
		mocks.add(sashes);
		mocks.add(mockConstruction(TreeViewer.class, (m, c) -> {
			when(m.getTree()).thenReturn(tree);
			when(m.getControl()).thenReturn(treeControl);
		}));
		mocks.add(mockConstruction(TableViewer.class, (m, c) -> {
			when(m.getTable()).thenReturn(table);
			when(m.getControl()).thenReturn(tableControl);
		}));
		mocks.add(mockConstruction(DrillDownAdapter.class));
		treeColumns = mockConstruction(TreeColumn.class);
		mocks.add(treeColumns);
		tableColumns = mockConstruction(TableColumn.class);
		mocks.add(tableColumns);
		viewerColumns = mockConstruction(TableViewerColumn.class, (m, c) -> {
			TableColumn column = mock(TableColumn.class);
			when(m.getColumn()).thenReturn(column);
		});
		mocks.add(viewerColumns);
		sorters = mockConstruction(ColumnsSorter.class, (m, c) -> sorterComparators = (Comparator<Object>[])c.arguments().get(2));
		mocks.add(sorters);
		menus = mockConstruction(MenuManager.class);
		mocks.add(menus);
		clipboards = mockConstruction(Clipboard.class);
		mocks.add(clipboards);

		when(site.getService(IPageService.class)).thenReturn(mock(IPageService.class));
		when(site.getShell().getDisplay()).thenReturn(display);
		when(memento.getInteger(anyString())).thenReturn(null);
		when(memento.getInteger(ProfilerView.METHOD_NAME_COLUMN_WIDTH_SETTING)).thenReturn(Integer.valueOf(222));
		when(memento.getInteger(ProfilerView.MAX_NUMBER_OF_ROOTS_SETTING)).thenReturn(Integer.valueOf(9));
		when(memento.getInteger(ProfilerView.TREE_WIDTH_SETTING)).thenReturn(Integer.valueOf(35));

		view = new ProfilerView();
		view.init(site, memento);
		view.createPartControl(mock(Composite.class));
	}

	@AfterEach
	void tearDown() throws Exception
	{
		for (int i = mocks.size() - 1; i >= 0; i--)
		{
			mocks.get(i).close();
		}
	}

	private static void joinExportJobs() throws InterruptedException
	{
		for (Job job : Job.getJobManager().find(null))
		{
			if ("generating export".equals(job.getName()))
			{
				job.join();
			}
		}
	}

	private static void runAll(Display display)
	{
		ArgumentCaptor<Runnable> runnables = ArgumentCaptor.forClass(Runnable.class);
		verify(display, atLeastOnce()).asyncExec(runnables.capture());
		runnables.getAllValues().forEach(Runnable::run);
	}

	@Test
	void columnsGetTheirTitlesAndTheSavedOrDefaultWidths()
	{
		List<TreeColumn> columns = treeColumns.constructed();
		assertEquals(7, columns.size());
		String[] titles = { "Method Name", "Own Time (ms)", "Total Time (ms)", "Arguments", "SQL Own Time", "SQL Total Time", "Source File" };
		for (int i = 0; i < titles.length; i++)
		{
			verify(columns.get(i)).setText(titles[i]);
		}
		verify(columns.get(0)).setWidth(222);
		verify(columns.get(1)).setWidth(ProfilerView.OWN_TIME_COLUMN_WIDTH_DEFAULT);
		verify(columns.get(6)).setWidth(ProfilerView.FILE_COLUMN_WIDTH_DEFAULT);
		verify(tree).setHeaderVisible(true);

		List<TableColumn> tableCols = tableColumns.constructed();
		assertEquals(4, tableCols.size());
		verify(tableCols.get(0)).setText("Action");
		verify(tableCols.get(3)).setText("TransactionId");
		verify(viewerColumns.constructed().get(0).getColumn()).setText("Query/Action");
		verify(viewerColumns.constructed().get(1).getColumn()).setText("Arguments");
		verify(viewerColumns.constructed().get(0).getColumn()).setWidth(ProfilerView.QUERY_TABLE_COLUMN_WIDTH_DEFAULT);

		verify(sashes.constructed().get(0)).setWeights(new int[] { 35, ProfilerView.TABLE_WIDTH_DEFAULT });
		assertEquals(9, view.maxNrOfRoots);
		verify(view.methodCallViewer).setInput(site);
		verify(view.sqlDataViewer).setInput(site);
	}

	private static int sign(int value)
	{
		return Integer.signum(value);
	}

	@Test
	void theColumnSorterComparesEachColumnForCalls()
	{
		ArgumentCaptor<ColumnsSorter> sorter = ArgumentCaptor.forClass(ColumnsSorter.class);
		verify(view.methodCallViewer).setSorter(sorter.capture());
		assertSame(sorters.constructed().get(0), sorter.getValue());
		assertEquals(7, sorterComparators.length);

		ProfileData small = new ProfileData("alpha", 10, new Object[] { "a" }, "a.js", null, false, null,
			new ArrayList<DataCallProfileData>(List.of(sql("q", 1, 1))));
		small.addChild(profile("c", "a.js", 2, new ArrayList<>(List.of(sql("q", 1, 1)))));
		ProfileData big = new ProfileData("beta", 50, new Object[] { "b" }, "b.js", null, false, null,
			new ArrayList<DataCallProfileData>(List.of(sql("q", 9, 1))));

		for (int column = 0; column < 7; column++)
		{
			assertEquals(-1, sign(sorterComparators[column].compare(small, big)), "column " + column);
			assertEquals(1, sign(sorterComparators[column].compare(big, small)), "column " + column);
		}
		assertEquals(0, sorterComparators[1].compare(small, small));
	}

	@Test
	void theColumnSorterComparesEachColumnForAggregates()
	{
		AggregateData small = new AggregateData(profile("alpha", "a.js", 10, new ArrayList<>(List.of(sql("q", 1, 1)))));
		AggregateData big = new AggregateData(profile("beta", "b.js", 50, new ArrayList<>(List.of(sql("q", 9, 1)))));
		big.add(profile("beta", "b.js", 50, new ArrayList<>(List.of(sql("q", 9, 1)))));

		for (int column = 0; column < 7; column++)
		{
			assertEquals(-1, sign(sorterComparators[column].compare(small, big)), "column " + column);
			assertEquals(1, sign(sorterComparators[column].compare(big, small)), "column " + column);
		}
	}

	@Test
	void queryColumnShowsTheQueryAndBreaksItsTooltipOnFromWhereOrderBy()
	{
		ArgumentCaptor<ColumnLabelProvider> captor = ArgumentCaptor.forClass(ColumnLabelProvider.class);
		verify(viewerColumns.constructed().get(0)).setLabelProvider(captor.capture());
		ColumnLabelProvider labels = captor.getValue();
		DataCallProfileData plain = new DataCallProfileData("n", "ds", null, 0, 1, "select a from t where b = 1 order by a", "x", 1);
		assertEquals("select a from t where b = 1 order by a", labels.getText(plain));
		assertEquals("select a\nfrom t\nwhere b = 1\norder by a", labels.getToolTipText(plain));
		DataCallProfileData aggregate = new DataCallProfileDataAggregate("n", "ds", null, 0, 1, "update t set a = 1", "x", 2);
		assertEquals("update t set a = 1", labels.getToolTipText(aggregate));
		DataCallProfileData multiLine = new DataCallProfileData("n", "ds", null, 0, 1, "select a\n from t", "x", 1);
		assertEquals("select a\n from t", labels.getToolTipText(multiLine), "a query with line breaks is left as is");
		assertNull(labels.getText("other"));
	}

	@Test
	void argumentsColumnShowsTheArgumentString()
	{
		ArgumentCaptor<ColumnLabelProvider> captor = ArgumentCaptor.forClass(ColumnLabelProvider.class);
		verify(viewerColumns.constructed().get(1)).setLabelProvider(captor.capture());
		ColumnLabelProvider labels = captor.getValue();
		assertEquals("[1, 2]", labels.getText(new DataCallProfileData("n", "ds", null, 0, 1, "q", "[1, 2]", 1)));
		assertEquals("[3]", labels.getToolTipText(new DataCallProfileDataAggregate("n", "ds", null, 0, 1, "q", "[3]", 1)));
		assertNull(labels.getText("other"));
	}

	@Test
	void selectingACallShowsItsQueriesAndAnEmptySelectionShowsNothing()
	{
		ArgumentCaptor<ISelectionChangedListener> captor = ArgumentCaptor.forClass(ISelectionChangedListener.class);
		verify(view.methodCallViewer).addSelectionChangedListener(captor.capture());
		ProfileData call = profile("m", "x.js", 1);
		captor.getValue().selectionChanged(new SelectionChangedEvent(view.methodCallViewer, new StructuredSelection(call)));
		verify(view.sqlDataViewer).setInput(call);
		captor.getValue().selectionChanged(new SelectionChangedEvent(view.methodCallViewer, StructuredSelection.EMPTY));
		verify(view.sqlDataViewer, times(2)).setInput(site);
	}

	private MouseEvent mouseAt(int x, int y)
	{
		Event event = new Event();
		event.widget = tree;
		event.x = x;
		event.y = y;
		return new MouseEvent(event);
	}

	@Test
	void clickingARowSelectsItAndShowsItsQueriesSearchingFromTheLeftEdge()
	{
		ArgumentCaptor<MouseListener> captor = ArgumentCaptor.forClass(MouseListener.class);
		verify(tree).addMouseListener(captor.capture());
		TreeItem item = mock(TreeItem.class);
		ProfileData call = profile("m", "x.js", 1);
		when(item.getData()).thenReturn(call);
		when(tree.getItem(new Point(2, 5))).thenReturn(item);

		captor.getValue().mouseDown(mouseAt(40, 5));

		verify(tree).deselectAll();
		verify(tree).select(item);
		verify(view.sqlDataViewer).setInput(call);
	}

	@Test
	void clickingBesideTheRowsSelectsNothing()
	{
		ArgumentCaptor<MouseListener> captor = ArgumentCaptor.forClass(MouseListener.class);
		verify(tree).addMouseListener(captor.capture());

		captor.getValue().mouseUp(mouseAt(3, 99));

		verify(tree, never()).select(any(TreeItem.class));
	}

	@Test
	void doubleClickingARowSelectsItAndRunsTheOpenAction()
	{
		ArgumentCaptor<MouseListener> captor = ArgumentCaptor.forClass(MouseListener.class);
		verify(tree).addMouseListener(captor.capture());
		Action open = mock(Action.class);
		view.doubleClickAction = open;
		TreeItem item = mock(TreeItem.class);
		when(tree.getItem(new Point(0, 1))).thenReturn(item);

		captor.getValue().mouseDoubleClick(mouseAt(0, 1));

		verify(tree).select(item);
		verify(open).run();

		ArgumentCaptor<IDoubleClickListener> viewerListener = ArgumentCaptor.forClass(IDoubleClickListener.class);
		verify(view.methodCallViewer).addDoubleClickListener(viewerListener.capture());
		viewerListener.getValue().doubleClick(null);
		verify(open, times(2)).run();
	}

	@Test
	void theFilterKeepsOnlyMethodsWhoseNameContainsTheFilterText()
	{
		ArgumentCaptor<ViewerFilter> captor = ArgumentCaptor.forClass(ViewerFilter.class);
		verify(view.methodCallViewer).addFilter(captor.capture());
		ViewerFilter filter = captor.getValue();
		ProfileData load = profile("loadOrders", "x.js", 1);
		AggregateData save = new AggregateData(profile("saveOrders", "x.js", 1));

		assertTrue(filter.select(null, null, load), "no filter keeps everything");
		view.filter = "";
		assertTrue(filter.select(null, null, save), "an empty filter keeps everything");
		view.filter = "load";
		assertTrue(filter.select(null, null, load));
		assertFalse(filter.select(null, null, save));
		assertFalse(filter.select(null, null, "other"));
		view.filter = "save";
		assertTrue(filter.select(null, null, save));
	}

	@Test
	void theRefreshJobRefreshesTheTreeUnlessItIsDisposed()
	{
		assertTrue(view.refreshJob.isSystem());
		assertSame(Status.OK_STATUS, view.refreshJob.runInUIThread(null));
		verify(view.methodCallViewer).refresh(true);
		when(treeControl.isDisposed()).thenReturn(true);
		assertSame(Status.CANCEL_STATUS, view.refreshJob.runInUIThread(null));
	}

	@Test
	void disposingTheTreeCancelsTheRefreshJob()
	{
		ArgumentCaptor<DisposeListener> captor = ArgumentCaptor.forClass(DisposeListener.class);
		verify(tree).addDisposeListener(captor.capture());
		WorkbenchJob job = mock(WorkbenchJob.class);
		view.refreshJob = job;
		captor.getValue().widgetDisposed(null);
		verify(job).cancel();
	}

	@Test
	void typingInTheFilterFieldStoresTheTextAndReschedulesTheRefresh()
	{
		ArgumentCaptor<IContributionItem> items = ArgumentCaptor.forClass(IContributionItem.class);
		IToolBarManager toolbar = site.getActionBars().getToolBarManager();
		verify(toolbar, atLeastOnce()).add(items.capture());
		ControlContribution contribution = (ControlContribution)items.getAllValues().stream().filter(ControlContribution.class::isInstance).findFirst()
			.get();
		verify(toolbar).add(view.toggleProfile);
		verify(toolbar).add(view.exportData);

		try (MockedConstruction<Text> texts = mockConstruction(Text.class, (m, c) -> when(m.getText()).thenReturn("ord")))
		{
			contribution.fill(mock(Composite.class));
			Text field = texts.constructed().get(0);
			verify(field).setMessage("filter");
			WorkbenchJob job = mock(WorkbenchJob.class);
			view.refreshJob = job;

			ArgumentCaptor<ModifyListener> modify = ArgumentCaptor.forClass(ModifyListener.class);
			verify(field).addModifyListener(modify.capture());
			modify.getValue().modifyText(null);
			assertEquals("ord", view.filter);
			verify(job).cancel();
			verify(job).schedule(400);

			ArgumentCaptor<FocusListener> focus = ArgumentCaptor.forClass(FocusListener.class);
			verify(field).addFocusListener(focus.capture());
			focus.getValue().focusGained(null);
			focus.getValue().focusLost(null);
			runAll(display);
			verify(field).selectAll();
		}
	}

	@Test
	void createPartControlFillsThePullDownMenuOfTheViewSite()
	{
		verify(site.getActionBars().getMenuManager()).add(view.toggleProfile);
	}

	@Test
	void theQueryTableContextMenuOffersCopySqlForAQueryAndCopiesIt()
	{
		MenuManager tableMenu = menus.constructed().get(1);
		ArgumentCaptor<IMenuListener> captor = ArgumentCaptor.forClass(IMenuListener.class);
		verify(tableMenu).addMenuListener(captor.capture());
		verify(tableMenu).setRemoveAllWhenShown(true);
		verify(tableControl).setMenu(any());

		IMenuManager empty = mock(IMenuManager.class);
		when(view.sqlDataViewer.getSelection()).thenReturn(StructuredSelection.EMPTY);
		captor.getValue().menuAboutToShow(empty);
		verify(empty, never()).add(any(IAction.class));

		IMenuManager manager = mock(IMenuManager.class);
		when(view.sqlDataViewer.getSelection()).thenReturn(new StructuredSelection(sql("select 1", 1, 1)));
		captor.getValue().menuAboutToShow(manager);
		ArgumentCaptor<IAction> copy = ArgumentCaptor.forClass(IAction.class);
		verify(manager).add(copy.capture());
		assertEquals("Copy SQL", copy.getValue().getText());
		copy.getValue().run();
		Clipboard clipboard = clipboards.constructed().get(0);
		verify(clipboard).setContents(eq(new Object[] { "select 1" }), any());
		verify(clipboard).dispose();
	}

	@Test
	void theCallTreeContextMenuIsFilledByTheView()
	{
		MenuManager treeMenu = menus.constructed().get(0);
		ArgumentCaptor<IMenuListener> captor = ArgumentCaptor.forClass(IMenuListener.class);
		verify(treeMenu).addMenuListener(captor.capture());
		verify(treeControl).setMenu(any());
		when(view.methodCallViewer.getSelection()).thenReturn(StructuredSelection.EMPTY);
		IMenuManager manager = mock(IMenuManager.class);
		captor.getValue().menuAboutToShow(manager);
		verify(manager).add(view.clearData);
		verify(manager, never()).add(view.openCallPostion);
	}

	@Test
	void setFocusFocusesTheTree()
	{
		view.setFocus();
		verify(treeControl).setFocus();
	}

	@Test
	void configureContentsStoresTheEnteredNumberUnlessCancelled()
	{
		List<IInputValidator> validators = new ArrayList<>();
		try (MockedConstruction<InputDialog> dialogs = mockConstruction(InputDialog.class, (m, c) -> {
			validators.add((IInputValidator)c.arguments().get(4));
			assertEquals("9", c.arguments().get(3), "the dialog starts with the current maximum");
			when(m.getReturnCode()).thenReturn(Integer.valueOf(Window.OK));
			when(m.getValue()).thenReturn("17");
		}))
		{
			view.configureContents.run();
			assertEquals(17, view.maxNrOfRoots);
			verify(dialogs.constructed().get(0)).open();
			assertNull(validators.get(0).isValid("12"));
			assertEquals("Enter a number.", validators.get(0).isValid("twelve"));
		}
		try (MockedConstruction<InputDialog> dialogs = mockConstruction(InputDialog.class,
			(m, c) -> when(m.getReturnCode()).thenReturn(Integer.valueOf(Window.CANCEL))))
		{
			view.configureContents.run();
			assertEquals(17, view.maxNrOfRoots);
		}
	}

	@Test
	@Timeout(10)
	void exportCopiesTheCallsAsXmlToTheClipboard() throws Exception
	{
		view.methodCallContentProvider.invisibleRoot.add(profile("m", "x.js", 3));
		view.exportData.run();
		joinExportJobs();
		ArgumentCaptor<Runnable> runnables = ArgumentCaptor.forClass(Runnable.class);
		verify(display, atLeastOnce()).asyncExec(runnables.capture());
		runnables.getValue().run();
		ArgumentCaptor<Object[]> contents = ArgumentCaptor.forClass(Object[].class);
		verify(clipboards.constructed().get(0)).setContents(contents.capture(), any());
		assertTrue(((String)contents.getValue()[0]).startsWith("<profiledata methodname=\"m\""), (String)contents.getValue()[0]);
	}

	@Test
	@Timeout(10)
	void exportInAggregateViewCopiesTheAggregatesAndNothingWhenEmpty() throws Exception
	{
		view.methodCallContentProvider.aggregateView = true;
		view.exportData.run();
		joinExportJobs();
		verify(display, never()).asyncExec(any());

		view.methodCallContentProvider.aggregateRoots.add(new AggregateData(profile("m", "x.js", 3)));
		view.exportData.run();
		joinExportJobs();
		ArgumentCaptor<Runnable> runnables = ArgumentCaptor.forClass(Runnable.class);
		verify(display).asyncExec(runnables.capture());
		runnables.getValue().run();
		ArgumentCaptor<Object[]> contents = ArgumentCaptor.forClass(Object[].class);
		verify(clipboards.constructed().get(0)).setContents(contents.capture(), any());
		assertTrue(((String)contents.getValue()[0]).startsWith("<aggregatedata methodname=\"m\""), (String)contents.getValue()[0]);
	}
}
