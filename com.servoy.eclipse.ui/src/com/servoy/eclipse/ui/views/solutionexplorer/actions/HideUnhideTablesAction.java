/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2011 Servoy BV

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

package com.servoy.eclipse.ui.views.solutionexplorer.actions;

import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.jface.action.Action;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.ISelectionChangedListener;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.SelectionChangedEvent;

import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.eclipse.model.util.TableWrapper;
import com.servoy.eclipse.ui.Messages;
import com.servoy.eclipse.ui.node.SimpleUserNode;
import com.servoy.eclipse.ui.node.UserNodeType;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.Table;
import com.servoy.j2db.persistence.TableChangeHandler;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.util.Pair;

/**
 * Action used for toggling the hiddenInDeveloper flag of tables, views and partitions. Changes text to match situation based on selection.
 * For a partition the choice is stored in the visiblePartitions of the .dbi file of its partitioned table, see DataModelManager#updateHiddenInDeveloperState.
 * @author acostescu
 */
public class HideUnhideTablesAction extends Action implements ISelectionChangedListener
{

	protected IStructuredSelection selection = null;

	public void selectionChanged(SelectionChangedEvent event)
	{
		selection = null;

		boolean areHidden = false;
		boolean areNormal = false;

		ISelection sel = event.getSelection();
		if (sel instanceof IStructuredSelection)
		{
			IStructuredSelection s = (IStructuredSelection)sel;

			boolean ok = s.size() > 0;
			Iterator<SimpleUserNode> it = s.iterator();
			while (it.hasNext() && ok)
			{
				SimpleUserNode tableNode = it.next();
				if (tableNode.getType() != UserNodeType.TABLE && tableNode.getType() != UserNodeType.VIEW && tableNode.getType() != UserNodeType.PARTITION)
				{
					ok = false;
				}
				else
				{
					boolean hidden = (tableNode.getAppearenceFlags() & SimpleUserNode.TEXT_GRAYED_OUT) != 0;
					if (hidden) areHidden = true;
					else areNormal = true;
				}
			}
			if (ok)
			{
				selection = s;
			}
		}

		if (selection != null)
		{
			setEnabled(true);
			String txt;
			if (areHidden && areNormal)
			{
				txt = Messages.HideUnhideTablesAction_toggle;
			}
			else
			{
				txt = areHidden ? Messages.HideUnhideTablesAction_unhide : Messages.HideUnhideTablesAction_hide;
			}

			setText(txt);
			setToolTipText(txt);
		}
		else
		{
			setEnabled(false);
			setText("");
			setToolTipText("");
		}
	}

	@Override
	public void run()
	{
		if (selection == null) return;
		IServerManagerInternal sm = ApplicationServerRegistry.get().getServerManager();
		DataModelManager dmm = ServoyModelFinder.getServoyModel().getDataModelManager();

		List<ITable> partitions = new ArrayList<ITable>();
		// the last changed partition of each server: used to fire one hidden-changed event (that refreshes the tree and list) per server, after everything was written
		Map<IServerInternal, ITable> lastChangedPartitionPerServer = new LinkedHashMap<IServerInternal, ITable>();
		// the same table/partition can be selected more than once (for example under its server and under its parent table), but it must be toggled only once
		Set<Pair<String, String>> handled = new HashSet<Pair<String, String>>();
		Iterator<SimpleUserNode> it = selection.iterator();
		while (it.hasNext())
		{
			SimpleUserNode tableNode = it.next();
			if ((tableNode.getType() == UserNodeType.TABLE || tableNode.getType() == UserNodeType.VIEW || tableNode.getType() == UserNodeType.PARTITION) &&
				(tableNode.getRealObject() instanceof TableWrapper))
			{
				TableWrapper tw = (TableWrapper)tableNode.getRealObject();
				IServer s = sm.getServer(tw.getServerName());
				if (!(s instanceof IServerInternal)) continue;
				if (!handled.add(new Pair<String, String>(tw.getServerName(), tw.getTableName()))) continue;
				try
				{
					// a node of type TABLE that is in fact a partition must never take the table branch (it would load all its columns and write a .dbi file for it)
					if (tableNode.getType() == UserNodeType.PARTITION || ((IServerInternal)s).isTableMarkedAsPartition(tw.getTableName()))
					{
						// do not initialize the partition (that would read its columns from the database, on the UI thread), and that is not needed:
						// the hidden state is saved in the .dbi of the partitioned table; only the hidden flag of the partition changes here
						// (no event per partition, a selection can contain hundreds of them; one event per server is fired below)
						ITable partition = ((IServerInternal)s).getTableUninitialized(tw.getTableName());
						if (partition == null) continue;
						((IServerInternal)s).setTableMarkedAsHiddenInDeveloper(partition, !partition.isMarkedAsHiddenInDeveloper(), false);
						partitions.add(partition);
						lastChangedPartitionPerServer.put((IServerInternal)s, partition);
					}
					else
					{
						Table t = (Table)s.getTable(tw.getTableName());
						((IServerInternal)s).setTableMarkedAsHiddenInDeveloper(t, !t.isMarkedAsHiddenInDeveloper());
						dmm.updateHiddenInDeveloperState(t);
					}
				}
				catch (RepositoryException e)
				{
					ServoyLog.logError("Error hiding/unhiding tables/views", e);
				}
				catch (RemoteException e)
				{
					ServoyLog.logError("Error hiding/unhiding tables/views", e);
				}
			}
		}
		if (!partitions.isEmpty())
		{
			try
			{
				// the visiblePartitions of a root partitioned table is written once for the whole selection
				dmm.updateHiddenInDeveloperStateForPartitions(partitions);
			}
			catch (RepositoryException e)
			{
				ServoyLog.logError("Error hiding/unhiding partitions", e);
			}
			catch (RuntimeException e)
			{
				ServoyLog.logError("Error hiding/unhiding partitions", e);
			}
			for (Map.Entry<IServerInternal, ITable> entry : lastChangedPartitionPerServer.entrySet())
			{
				TableChangeHandler.getInstance().fireHiddenChanged(entry.getKey(), entry.getValue());
			}
		}
	}

}
