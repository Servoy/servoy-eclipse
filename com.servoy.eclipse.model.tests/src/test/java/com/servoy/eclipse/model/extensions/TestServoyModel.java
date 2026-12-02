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

package com.servoy.eclipse.model.extensions;

import org.eclipse.core.resources.IResourceChangeListener;

import com.servoy.eclipse.model.IFormComponentListener;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.nature.ServoyResourcesProject;
import com.servoy.eclipse.model.ngpackages.BaseNGPackageManager;
import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.j2db.FlattenedSolution;

/**
 * Concrete {@link AbstractServoyModel} for plain unit tests, in the package of the model so that its protected members can be reached without widening
 * them: the active projects and the data model manager are set by the test, and the flattened solution and the package manager are the given ones.
 */
public class TestServoyModel extends AbstractServoyModel
{
	public FlattenedSolution flattened;
	public BaseNGPackageManager packageManager;
	public int updateRequests;

	public void setActive(ServoyProject project)
	{
		activeProject = project;
	}

	public void setActiveResources(ServoyResourcesProject project)
	{
		activeResourcesProject = project;
	}

	public void setDataModelManager(DataModelManager manager)
	{
		dataModelManager = manager;
	}

	public void initPackages()
	{
		initNGPackageManager();
	}

	public void update(boolean force)
	{
		updateFlattenedSolution(force);
	}

	@Override
	protected FlattenedSolution createFlattenedSolution()
	{
		return flattened;
	}

	@Override
	protected BaseNGPackageManager createNGPackageManager()
	{
		return packageManager;
	}

	@Override
	protected void setActiveProjectReferenceInternal(ServoyProject project)
	{
		updateRequests++;
		super.setActiveProjectReferenceInternal(project);
	}

	@Override
	public void fireFormComponentChanged()
	{
	}

	@Override
	public void addFormComponentListener(IFormComponentListener listener)
	{
	}

	@Override
	public void removeFormComponentListener(IFormComponentListener listener)
	{
	}

	@Override
	public void addResourceChangeListener(IResourceChangeListener resourceChangeListener)
	{
	}

	@Override
	public void addResourceChangeListener(IResourceChangeListener resourceChangeListener, int eventMask)
	{
	}

	@Override
	public void removeResourceChangeListener(IResourceChangeListener resourceChangeListener)
	{
	}
}
