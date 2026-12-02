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

package com.servoy.eclipse.model.ngpackages;

import java.util.Map;
import java.util.Set;

import org.eclipse.core.resources.IResource;
import org.sablo.specification.Package.IPackageReader;

import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.j2db.util.Pair;

/**
 * Concrete {@link BaseNGPackageManager} for plain unit tests, in the package of the manager so that its protected members can be reached without
 * widening them: the default packages that are enabled are given by the test.
 */
public class TestNGPackageManager extends BaseNGPackageManager
{
	/** static, as the constructor of the manager asks for the enabled packages before the fields of this class are initialised */
	public static final Set<String> disabledDefaultPackages = new java.util.HashSet<>();

	public TestNGPackageManager(IServoyModel model)
	{
		super(model);
	}

	@Override
	public boolean isDefaultPackageEnabled(String packageName)
	{
		return !disabledDefaultPackages.contains(packageName);
	}

	/** readers that are given for a resource instead of reading the resource, so that the resource change listener can be tested without package files */
	public final Map<IResource, IPackageReader> readers = new java.util.HashMap<>();

	@Override
	protected IPackageReader readPackageResource(IResource resource)
	{
		if (readers.containsKey(resource)) return readers.get(resource);
		return super.readPackageResource(resource);
	}

	public IPackageReader read(IResource resource)
	{
		return readPackageResource(resource);
	}

	public void update(Map<String, Pair<Set<IPackageReader>, Set<IPackageReader>>> changes)
	{
		updateFromResourceChangeListener(changes);
	}

	public int referencedProjectsCount()
	{
		return getReferencedNGPackageProjectsInternal().length;
	}
}
