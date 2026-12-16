package com.servoy.eclipse.profiler.views;

import static com.servoy.eclipse.profiler.views.ProfilerTestData.innerProfile;
import static com.servoy.eclipse.profiler.views.ProfilerTestData.profile;
import static com.servoy.eclipse.profiler.views.ProfilerTestData.sql;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.jface.action.IMenuManager;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.viewers.TableViewer;
import org.eclipse.jface.viewers.TableViewerColumn;
import org.eclipse.jface.viewers.TreeViewer;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TreeColumn;
import org.eclipse.ui.IMemento;
import org.eclipse.ui.IPageService;
import org.eclipse.ui.IViewSite;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.part.DrillDownAdapter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import com.servoy.eclipse.profiler.Activator;
import com.servoy.eclipse.profiler.views.ProfilerView.AggregateData;
import com.servoy.eclipse.profiler.views.ProfilerView.DataCallProfileDataAggregate;
import com.servoy.j2db.debug.DataCallProfileData;
import com.servoy.j2db.debug.ProfileData;
import com.servoy.j2db.debug.RemoteDebugScriptEngine;

class ProfilerViewActionsTest
{
	private MockedStatic<Activator> activator;
	private MockedStatic<Display> displays;
	private MockedStatic<RemoteDebugScriptEngine> engine;
	private final Display display = mock(Display.class);
	private final IViewSite site = mock(IViewSite.class);
	private final IPageService pageService = mock(IPageService.class);
	private final IMemento memento = mock(IMemento.class);
	private ProfilerView view;

	@BeforeEach
	void setUp() throws PartInitException
	{
		when(site.getService(IPageService.class)).thenReturn(pageService);
		activator = mockStatic(Activator.class);
		displays = mockStatic(Display.class);
		displays.when(Display::getDefault).thenReturn(display);
		engine = mockStatic(RemoteDebugScriptEngine.class);

		view = new ProfilerView();
		view.init(site, memento);
		view.methodCallViewer = mock(TreeViewer.class);
		view.sqlDataViewer = mock(TableViewer.class);
		view.drillDownAdapter = mock(DrillDownAdapter.class);
		view.methodCallContentProvider = view.new MethodCallContentProvider();
		view.dataCallContentProvider = view.new DataCallContentProvider();
		view.argsColumn = mock(TreeColumn.class);
		view.ownTimeColumn = mock(TreeColumn.class);
		view.timeColumn = mock(TreeColumn.class);
		view.timeQueryColumn = mock(TreeColumn.class);
		view.totalTimeQueryColumn = mock(TreeColumn.class);
		view.arguments = mock(TableViewerColumn.class);
		when(view.arguments.getColumn()).thenReturn(mock(TableColumn.class));
		view.makeActions();
	}

	@AfterEach
	void tearDown()
	{
		engine.close();
		displays.close();
		activator.close();
	}

	private void runAsyncs()
	{
		ArgumentCaptor<Runnable> runnables = ArgumentCaptor.forClass(Runnable.class);
		verify(display, atLeastOnce()).asyncExec(runnables.capture());
		runnables.getAllValues().forEach(Runnable::run);
	}

	@Test
	void initWithAMementoKeepsItAndListensToPerspectiveChanges()
	{
		assertSame(memento, view.memento);
		assertSame(site, view.getViewSite());
		verify(pageService).addPerspectiveListener(any());
	}

	@Test
	void savedStateComesFromTheMementoOrTheDefault()
	{
		when(memento.getInteger(ProfilerView.MAX_NUMBER_OF_ROOTS_SETTING)).thenReturn(Integer.valueOf(25));
		when(memento.getInteger(ProfilerView.TREE_WIDTH_SETTING)).thenReturn(null);
		assertEquals(25, view.getSavedState(ProfilerView.MAX_NUMBER_OF_ROOTS_SETTING, ProfilerView.MAX_NUMBER_OF_ROOTS_DEFAULT));
		assertEquals(ProfilerView.TREE_WIDTH_DEFAULT, view.getSavedState(ProfilerView.TREE_WIDTH_SETTING, ProfilerView.TREE_WIDTH_DEFAULT));
		view.memento = null;
		assertEquals(ProfilerView.MAX_NUMBER_OF_ROOTS_DEFAULT,
			view.getSavedState(ProfilerView.MAX_NUMBER_OF_ROOTS_SETTING, ProfilerView.MAX_NUMBER_OF_ROOTS_DEFAULT));
	}

	@Test
	void makeActionsCreatesTheActionsWithTheirLabels()
	{
		assertAll(
			() -> assertEquals("Clear data", view.clearData.getText()),
			() -> assertEquals("Export data", view.exportData.getText()),
			() -> assertEquals("Export data to clipboard", view.exportData.getToolTipText()),
			() -> assertEquals("Aggregate View", view.toggleAggregateView.getText()),
			() -> assertEquals("Show Average Times", view.toggleAverageAggregateView.getText()),
			() -> assertFalse(view.toggleAverageAggregateView.isEnabled(), "average view starts disabled"),
			() -> assertEquals("Start profiling", view.toggleProfile.getText()),
			() -> assertEquals("Open call position", view.openCallPostion.getText()),
			() -> assertEquals("Configure Contents...", view.configureContents.getText()));
		activator.verify(() -> Activator.getImageDescriptor("icons/clear.png"));
		activator.verify(() -> Activator.getImageDescriptor("icons/resume.png"));
	}

	@Test
	void addProfileDataPutsNewestFirstAggregatesAndRefreshes()
	{
		ProfilerView.MethodCallContentProvider cp = view.methodCallContentProvider;
		ProfileData first = profile("a", "x.js", 5);
		ProfileData second = profile("b", "x.js", 50);
		ProfileData third = profile("a", "x.js", 70);
		cp.addProfileData(first);
		cp.addProfileData(second);
		cp.addProfileData(third);

		assertEquals(List.of(third, second, first), cp.invisibleRoot);
		assertEquals(2, cp.aggregateRoots.size());
		assertEquals("a", cp.aggregateRoots.get(0).getMethodName(), "roots are sorted by own time, highest first");
		assertEquals(2, cp.aggregateRoots.get(0).getCount());
		runAsyncs();
		verify(view.methodCallViewer, times(3)).refresh();
	}

	@Test
	void addProfileDataIgnoresAnEmptyInternalEval()
	{
		view.methodCallContentProvider.addProfileData(profile(null, "internal_anon", 5));
		assertTrue(view.methodCallContentProvider.invisibleRoot.isEmpty());
		verify(display, never()).asyncExec(any());
	}

	@Test
	void addProfileDataKeepsAtMostMaxNrOfRoots()
	{
		view.maxNrOfRoots = 2;
		ProfileData oldest = profile("a", "x.js", 1);
		view.methodCallContentProvider.addProfileData(oldest);
		view.methodCallContentProvider.addProfileData(profile("b", "x.js", 1));
		view.methodCallContentProvider.addProfileData(profile("c", "x.js", 1));
		assertEquals(2, view.methodCallContentProvider.invisibleRoot.size());
		assertFalse(view.methodCallContentProvider.invisibleRoot.contains(oldest));
		assertEquals(3, view.methodCallContentProvider.aggregateRoots.size(), "aggregates keep every method");
	}

	@Test
	void clearDataOutsideAggregateViewClearsOnlyTheCalls()
	{
		view.methodCallContentProvider.addProfileData(profile("a", "x.js", 1));
		view.dataCallContentProvider.addProfileData(profile("a", "x.js", 1));
		view.clearData.run();
		assertTrue(view.methodCallContentProvider.invisibleRoot.isEmpty());
		assertEquals(1, view.methodCallContentProvider.aggregateRoots.size());
		assertEquals(1, view.dataCallContentProvider.aggregateData.size());
		verify(view.methodCallViewer).refresh();
	}

	@Test
	void clearDataInAggregateViewClearsTheAggregatesToo()
	{
		view.methodCallContentProvider.addProfileData(profile("a", "x.js", 1));
		view.dataCallContentProvider.addProfileData(profile("a", "x.js", 1));
		view.methodCallContentProvider.aggregateView = true;
		view.clearData.run();
		assertTrue(view.methodCallContentProvider.invisibleRoot.isEmpty());
		assertTrue(view.methodCallContentProvider.aggregateRoots.isEmpty());
		assertTrue(view.methodCallContentProvider.aggregateData.isEmpty());
		assertTrue(view.dataCallContentProvider.aggregateData.isEmpty());
	}

	@Test
	void toggleAggregateViewSwitchesColumnsElementsAndAverageAction()
	{
		ProfileData pd = profile("a", "x.js", 4);
		view.methodCallContentProvider.addProfileData(pd);
		assertSame(pd, view.methodCallContentProvider.getElements(view.getViewSite())[0]);

		view.toggleAggregateView.run();

		assertTrue(view.methodCallContentProvider.aggregateView);
		assertTrue(view.dataCallContentProvider.aggregateView);
		assertTrue(view.toggleAverageAggregateView.isEnabled());
		verify(view.argsColumn).setText("Count");
		verify(view.arguments.getColumn()).setText("Count");
		assertInstanceOf(AggregateData.class, view.methodCallContentProvider.getElements(view.getViewSite())[0]);
		runAsyncs();
		verify(view.sqlDataViewer).refresh();

		view.toggleAggregateView.run();
		assertFalse(view.methodCallContentProvider.aggregateView);
		assertFalse(view.toggleAverageAggregateView.isEnabled());
		verify(view.argsColumn).setText("Arguments");
		verify(view.arguments.getColumn()).setText("Arguments");
	}

	@Test
	void toggleAverageViewRenamesTheTimeColumnsBackAndForth()
	{
		view.toggleAverageAggregateView.run();
		assertTrue(view.methodCallContentProvider.averageAggregateView);
		verify(view.ownTimeColumn).setText("Own Time Average (ms)");
		verify(view.timeColumn).setText("Total Time Average (ms)");
		verify(view.timeQueryColumn).setText("SQL Own Time Average");
		verify(view.totalTimeQueryColumn).setText("SQL Total Time Average");

		view.toggleAverageAggregateView.run();
		assertFalse(view.methodCallContentProvider.averageAggregateView);
		verify(view.ownTimeColumn).setText("Own Time (ms)");
		verify(view.timeColumn).setText("Total Time (ms)");
		verify(view.timeQueryColumn).setText("SQL Own Time");
		verify(view.totalTimeQueryColumn).setText("SQL Total Time");
	}

	@Test
	void leavingAggregateViewAlsoLeavesAverageView()
	{
		view.toggleAggregateView.run();
		view.toggleAverageAggregateView.run();
		assertTrue(view.methodCallContentProvider.averageAggregateView);
		view.toggleAggregateView.run();
		assertFalse(view.methodCallContentProvider.averageAggregateView);
		verify(view.ownTimeColumn).setText("Own Time (ms)");
	}

	@Test
	void toggleProfileRegistersAndDeregistersBothListeners()
	{
		view.toggleProfile.setChecked(true);
		view.toggleProfile.run();
		assertEquals("Stop profiling", view.toggleProfile.getText());
		engine.verify(() -> RemoteDebugScriptEngine.registerProfileListener(view.methodCallContentProvider));
		engine.verify(() -> RemoteDebugScriptEngine.registerProfileListener(view.dataCallContentProvider));

		view.toggleProfile.setChecked(false);
		view.toggleProfile.run();
		assertEquals("Start profiling", view.toggleProfile.getToolTipText());
		engine.verify(() -> RemoteDebugScriptEngine.deregisterProfileListener(view.methodCallContentProvider));
		engine.verify(() -> RemoteDebugScriptEngine.deregisterProfileListener(view.dataCallContentProvider));
	}

	@Test
	void disposeDeregistersBothListeners()
	{
		view.dispose();
		engine.verify(() -> RemoteDebugScriptEngine.deregisterProfileListener(view.methodCallContentProvider));
		engine.verify(() -> RemoteDebugScriptEngine.deregisterProfileListener(view.dataCallContentProvider));
	}

	@Test
	void dataCallProviderInAggregateViewListsMergedQueriesWithCounts()
	{
		ProfilerView.DataCallContentProvider cp = view.dataCallContentProvider;
		cp.aggregateView = true;
		AggregateData ad = new AggregateData(profile("m", "x.js", 10, new ArrayList<>(List.of(sql("q", 3, 1)))));
		ad.add(profile("m", "x.js", 10, new ArrayList<>(List.of(sql("q", 5, 1)))));
		Object[] rows = cp.getElements(ad);
		assertEquals(1, rows.length);
		DataCallProfileDataAggregate row = assertInstanceOf(DataCallProfileDataAggregate.class, rows[0]);
		assertEquals("q", row.getQuery());
		assertEquals(8, row.getTime());
		assertEquals(2, row.getCount());
		assertEquals("db/ds", row.getDatasource());
		assertEquals(0, cp.getElements(new AggregateData(profile("m", "x.js", 1))).length, "no queries, no rows");
	}

	@Test
	void dataCallProviderAggregatesEveryNestedCall()
	{
		ProfilerView.DataCallContentProvider cp = view.dataCallContentProvider;
		cp.addProfileData(profile("m", "x.js", 10, profile("c", "x.js", 1)));
		cp.addProfileData(profile("m", "x.js", 10));
		cp.addProfileData(profile(null, "internal_anon", 1));
		assertEquals(2, cp.aggregateData.size());
		assertEquals("m", cp.aggregateData.get(0).getMethodName());
		assertEquals(2, cp.aggregateData.get(0).getCount());
		assertEquals("c", cp.aggregateData.get(1).getMethodName());
	}

	@Test
	void pullDownMenuHoldsTheActionsInOrder()
	{
		IMenuManager manager = mock(IMenuManager.class);
		view.fillLocalPullDown(manager);
		InOrder order = inOrder(manager);
		order.verify(manager).add(view.toggleProfile);
		order.verify(manager).add(view.toggleAggregateView);
		order.verify(manager).add(view.toggleAverageAggregateView);
		order.verify(manager).add(view.clearData);
		order.verify(manager).add(view.exportData);
		order.verify(manager).add(view.configureContents);
	}

	@Test
	void contextMenuOffersOpenCallPositionOnlyForACallWithACallPosition()
	{
		ProfileData withCall = new ProfileData("m", 1, null, "x.js", "/ws/x.js#3", false, null, new ArrayList<DataCallProfileData>());
		IMenuManager manager = mock(IMenuManager.class);
		when(view.methodCallViewer.getSelection()).thenReturn(new StructuredSelection(withCall));
		view.fillContextMenu(manager);
		verify(manager).add(view.openCallPostion);
		verify(manager).add(view.toggleProfile);
		verify(view.drillDownAdapter).addNavigationActions(manager);

		IMenuManager other = mock(IMenuManager.class);
		when(view.methodCallViewer.getSelection()).thenReturn(new StructuredSelection(innerProfile("m", "x.js", 1, 2)));
		view.fillContextMenu(other);
		verify(other, never()).add(view.openCallPostion);
		verify(other).add(view.exportData);
	}
}
