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

package com.servoy.eclipse.core.quickfix;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspaceRunnable;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.ui.views.markers.WorkbenchMarkerResolution;

import com.servoy.eclipse.model.builder.ServoyBuilder;
import com.servoy.eclipse.model.util.ServoyLog;

/**
 * Quick fix that deletes the obsolete `&lt;partition&gt;.dbi` file of a PostgreSQL partition (the .dbi file of the partitioned table is used for all its partitions).
 * It can be applied to all similar markers at once.
 */
public class DeleteObsoletePartitionDbiQuickFix extends WorkbenchMarkerResolution
{
	@Override
	public String getLabel()
	{
		return "Delete the obsolete partition database information file";
	}

	@Override
	public String getDescription()
	{
		return "Deletes the obsolete database information file of this partition. The database information file of the partitioned table is used for all its partitions.";
	}

	@Override
	public org.eclipse.swt.graphics.Image getImage()
	{
		return null;
	}

	@Override
	public void run(IMarker marker)
	{
		deleteFileOf(marker);
	}

	@Override
	public void run(IMarker[] markers, IProgressMonitor monitor)
	{
		try
		{
			ResourcesPlugin.getWorkspace().run((IWorkspaceRunnable)m -> {
				for (IMarker marker : markers)
				{
					deleteFileOf(marker);
				}
			}, monitor);
		}
		catch (CoreException e)
		{
			ServoyLog.logError(e);
		}
	}

	@Override
	public IMarker[] findOtherMarkers(IMarker[] markers)
	{
		List<IMarker> others = new ArrayList<IMarker>();
		for (IMarker other : markers)
		{
			try
			{
				if (other.exists() && ServoyBuilder.OBSOLETE_PARTITION_DBI_TYPE.equals(other.getType()))
				{
					others.add(other);
				}
			}
			catch (CoreException e)
			{
				ServoyLog.logError(e);
			}
		}
		return others.toArray(new IMarker[0]);
	}

	private static void deleteFileOf(IMarker marker)
	{
		IResource resource = marker.getResource();
		if (resource != null && resource.exists())
		{
			try
			{
				// deleting the file also deletes its markers
				resource.delete(true, new NullProgressMonitor());
			}
			catch (CoreException e)
			{
				ServoyLog.logError(e);
			}
		}
	}
}
