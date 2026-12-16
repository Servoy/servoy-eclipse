package com.servoy.eclipse.profiler.views;

import static com.servoy.eclipse.profiler.views.ProfilerTestData.innerProfile;
import static com.servoy.eclipse.profiler.views.ProfilerTestData.profile;
import static com.servoy.eclipse.profiler.views.ProfilerTestData.sql;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.servoy.eclipse.profiler.views.ProfilerView.AggregateData;
import com.servoy.eclipse.profiler.views.ProfilerView.AggregateDataComparator;
import com.servoy.j2db.debug.DataCallProfileData;
import com.servoy.j2db.debug.ProfileData;

class ProfilerViewAggregateDataTest
{
	@Test
	void constructorTakesFirstSample()
	{
		AggregateData ad = new AggregateData(profile("m", "a.js", 10, profile("c", "a.js", 4)));
		assertEquals("m", ad.getMethodName());
		assertEquals("a.js", ad.getSourceName());
		assertEquals(1, ad.getCount());
		assertEquals(10, ad.getTime());
		assertEquals(6, ad.getOwnTime());
		assertEquals(-1, ad.getInnerFunctionLineStart());
		assertEquals(1, ad.getChildren().length);
	}

	@Test
	void addAccumulatesTimeCountAndMergesCallees()
	{
		ProfileData first = profile("m", "a.js", 10, profile("c", "a.js", 4));
		AggregateData ad = new AggregateData(first);
		ad.add(profile("m", "a.js", 20, profile("c", "a.js", 5), profile("d", "a.js", 1)));
		assertEquals(2, ad.getCount());
		assertEquals(30, ad.getTime());
		assertEquals(20, ad.getOwnTime(), "own time is 6 + 14");
		AggregateData[] callees = ad.getChildren();
		assertEquals(2, callees.length);
		assertEquals("c", callees[0].getMethodName());
		assertEquals(2, callees[0].getCount());
		assertEquals(9, callees[0].getTime());
		assertEquals("d", callees[1].getMethodName());
		assertEquals(1, callees[1].getCount());
	}

	@Test
	void addRejectsOtherMethod()
	{
		AggregateData ad = new AggregateData(profile("m", "a.js", 1));
		assertThrows(IllegalArgumentException.class, () -> ad.add(profile("other", "a.js", 1)));
	}

	@Test
	void addRejectsOtherSource()
	{
		AggregateData ad = new AggregateData(profile("m", "a.js", 1));
		assertThrows(IllegalArgumentException.class, () -> ad.add(profile("m", "b.js", 1)));
	}

	@Test
	void innerFunctionKeepsLineStartAndRejectsOtherLine()
	{
		AggregateData ad = new AggregateData(innerProfile("m", "a.js", 1, 7));
		assertEquals(7, ad.getInnerFunctionLineStart());
		ad.add(innerProfile("m", "a.js", 2, 7));
		assertEquals(2, ad.getCount());
		assertThrows(IllegalArgumentException.class, () -> ad.add(innerProfile("m", "a.js", 2, 8)));
	}

	@Test
	void equalsComparesMethodSourceAndInnerLine()
	{
		AggregateData ad = new AggregateData(profile("m", "a.js", 1));
		assertEquals(ad, new AggregateData(profile("m", "a.js", 99)));
		assertFalse(ad.equals(new AggregateData(profile("x", "a.js", 1))));
		assertFalse(ad.equals(new AggregateData(profile("m", "b.js", 1))));
		assertFalse(ad.equals(new AggregateData(innerProfile("m", "a.js", 1, 3))));
		assertFalse(ad.equals("m"));
	}

	@Test
	void dataCallMapIsNullWithoutSqlAndMergesSameQuery()
	{
		AggregateData none = new AggregateData(profile("m", "a.js", 1));
		assertNull(none.getDataCallProfileDataMap());
		assertEquals(0, none.getOwnDataQueriesAggregatedTime());

		List<DataCallProfileData> s1 = new ArrayList<>(List.of(sql("select 1", 5, 1)));
		AggregateData ad = new AggregateData(profile("m", "a.js", 10, s1));
		ad.add(profile("m", "a.js", 10, new ArrayList<>(List.of(sql("select 1", 7, 2), sql("select 2", 3, 1)))));
		assertEquals(2, ad.getDataCallProfileDataMap().size());
		assertEquals(15, ad.getOwnDataQueriesAggregatedTime());
		DataCallProfileData merged = ad.getDataCallProfileDataMap().stream().filter(d -> d.getQuery().equals("select 1")).findFirst().get();
		assertEquals(3, merged.getCount());
		assertEquals(12, merged.getTime());
	}

	@Test
	void totalQueryTimeIncludesCallees()
	{
		ProfileData child = profile("c", "a.js", 2, new ArrayList<>(List.of(sql("q", 4, 1))));
		AggregateData ad = new AggregateData(profile("m", "a.js", 10, new ArrayList<>(List.of(sql("p", 6, 1))), child));
		assertEquals(6, ad.getOwnDataQueriesAggregatedTime());
		assertEquals(10, ad.getTotalDataQueriesAggregatedTime());
	}

	@Test
	void toXmlWritesAttributesSqlAndCallees()
	{
		ProfileData child = profile("c", "a.js", 2);
		AggregateData ad = new AggregateData(profile("m", "a.js", 10, new ArrayList<>(List.of(sql("q", 4, 1))), child));
		StringBuilder sb = new StringBuilder();
		ad.toXML(sb);
		String xml = sb.toString();
		assertTrue(xml.startsWith("<aggregatedata methodname=\"m\" owntime=\"8\" totaltime=\"10\" count=\"1\" source=\"a.js\">"), xml);
		assertTrue(xml.contains("\n\t<sqlprofiledata name=\"n\" datasource=\"db/ds\" time=\"4\" query=\"q\""), xml);
		assertTrue(xml.contains("\n\t<aggregatedata methodname=\"c\""), xml);
		assertTrue(xml.endsWith("\n</aggregatedata>\n"), xml);
	}

	@Test
	void toXmlIndentsChildrenRelativeToCurrentLine()
	{
		AggregateData ad = new AggregateData(profile("m", "a.js", 10, profile("c", "a.js", 2)));
		StringBuilder sb = new StringBuilder("x\n\t\t");
		ad.toXML(sb);
		assertTrue(sb.toString().contains("\n\t\t\t<aggregatedata methodname=\"c\""), sb.toString());
	}

	@Test
	void comparatorSortsByOwnTimeDescending()
	{
		AggregateData slow = new AggregateData(profile("slow", "a.js", 50));
		AggregateData fast = new AggregateData(profile("fast", "a.js", 5));
		List<AggregateData> list = new ArrayList<>(Arrays.asList(fast, slow));
		list.sort(AggregateDataComparator.INSTANCE);
		assertEquals("slow", list.get(0).getMethodName());
		assertEquals("fast", list.get(1).getMethodName());
	}
}
