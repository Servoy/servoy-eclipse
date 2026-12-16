package com.servoy.eclipse.profiler.views;

import java.util.ArrayList;
import java.util.List;

import com.servoy.j2db.debug.DataCallProfileData;
import com.servoy.j2db.debug.ProfileData;

final class ProfilerTestData
{
	private ProfilerTestData()
	{
	}

	static ProfileData profile(String method, String source, long time, ProfileData... children)
	{
		return profile(method, source, time, null, children);
	}

	static ProfileData profile(String method, String source, long time, List<DataCallProfileData> sql, ProfileData... children)
	{
		ProfileData pd = new ProfileData(method, time, null, source, null, false, null, sql == null ? new ArrayList<DataCallProfileData>() : sql);
		for (ProfileData child : children)
		{
			pd.addChild(child);
		}
		return pd;
	}

	static ProfileData innerProfile(String method, String source, long time, int line)
	{
		return new ProfileData(method, time, null, source, null, true, new int[] { line }, new ArrayList<DataCallProfileData>());
	}

	static DataCallProfileData sql(String query, long time, int count)
	{
		return new DataCallProfileData("n", "db/ds", "tx", 0, time, query, "args", count);
	}
}
