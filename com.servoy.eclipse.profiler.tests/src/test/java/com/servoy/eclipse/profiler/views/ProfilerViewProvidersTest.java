package com.servoy.eclipse.profiler.views;

import static com.servoy.eclipse.profiler.views.ProfilerTestData.profile;
import static com.servoy.eclipse.profiler.views.ProfilerTestData.sql;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.profiler.views.ProfilerView.AggregateData;
import com.servoy.eclipse.profiler.views.ProfilerView.DataCallProfileDataAggregate;
import com.servoy.j2db.debug.DataCallProfileData;
import com.servoy.j2db.debug.ProfileData;

class ProfilerViewProvidersTest
{
	private ProfilerView view;

	@BeforeEach
	void setUp()
	{
		view = new ProfilerView();
	}

	@Test
	void dataCallLabelProviderShowsPlainSqlRow()
	{
		ProfilerView.DataCallLabelProvider lp = view.new DataCallLabelProvider();
		DataCallProfileData d = new DataCallProfileData("nm", "db/ds", "tx", 10, 25, "select 1", "a=1", 3);
		assertEquals("nm", lp.getColumnText(d, 0));
		assertEquals("15", lp.getColumnText(d, 1));
		assertEquals("select 1", lp.getColumnText(d, 2));
		assertEquals("a=1", lp.getColumnText(d, 3));
		assertEquals("db/ds", lp.getColumnText(d, 4));
		assertEquals("tx", lp.getColumnText(d, 5));
		assertNull(lp.getColumnText(d, 6));
		assertNull(lp.getColumnImage(d, 0));
		assertFalse(lp.isLabelProperty(d, "x"));
	}

	@Test
	void dataCallLabelProviderShowsCountForAggregateRow()
	{
		ProfilerView.DataCallLabelProvider lp = view.new DataCallLabelProvider();
		DataCallProfileData d = new DataCallProfileDataAggregate("nm", "db/ds", "tx", 0, 15, "select 1", "a=1", 3);
		assertEquals("3", lp.getColumnText(d, 3));
		assertEquals("15", lp.getColumnText(d, 1));
		assertEquals("tx", lp.getColumnText(d, 5));
		assertNull(lp.getColumnText(d, 9));
	}

	@Test
	void dataCallLabelProviderIgnoresOtherElements()
	{
		assertNull(view.new DataCallLabelProvider().getColumnText("x", 0));
	}

	@Test
	void dataCallContentProviderListsSqlOfProfileData()
	{
		ProfilerView.DataCallContentProvider cp = view.new DataCallContentProvider();
		DataCallProfileData d1 = sql("q1", 1, 1);
		DataCallProfileData d2 = sql("q2", 2, 1);
		ProfileData pd = profile("m", "a.js", 5, new ArrayList<>(List.of(d1, d2)));
		assertArrayEquals(new Object[] { d1, d2 }, cp.getElements(pd));
	}

	@Test
	void dataCallContentProviderReturnsNothingForAggregateWhenNotAggregating()
	{
		ProfilerView.DataCallContentProvider cp = view.new DataCallContentProvider();
		AggregateData ad = new AggregateData(profile("m", "a.js", 5, new ArrayList<>(List.of(sql("q", 3, 2)))));
		assertEquals(0, cp.getElements(ad).length);
		assertEquals(0, cp.getElements("other").length);
	}

	@Test
	void methodCallContentProviderNavigatesProfileAndAggregateTrees()
	{
		ProfilerView.MethodCallContentProvider cp = view.new MethodCallContentProvider();
		ProfileData child = profile("c", "a.js", 1);
		ProfileData parent = profile("m", "a.js", 5, child);
		assertSame(parent, cp.getParent(child));
		assertNull(cp.getParent("x"));
		assertArrayEquals(new Object[] { child }, cp.getChildren(parent));
		assertTrue(cp.hasChildren(parent));
		assertFalse(cp.hasChildren(child));
		AggregateData ad = new AggregateData(parent);
		assertEquals(1, cp.getChildren(ad).length);
		assertTrue(cp.hasChildren(ad));
		assertFalse(cp.hasChildren("x"));
		assertEquals(0, cp.getChildren("x").length);
		assertEquals(0, cp.getElements("x").length);
	}
}
