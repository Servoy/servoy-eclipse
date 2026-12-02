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

package com.servoy.eclipse.model.tests.plainjunit.utils;

import java.rmi.RemoteException;

import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Solution;

/**
 * A real {@link FlattenedSolution} that holds an already created solution (no modules): {@code setSolutionAndModules} is protected in
 * servoy_shared, so a subclass is the way to fill it without an active solution handler and a repository round trip.
 */
public final class TestFlattenedSolution extends FlattenedSolution
{
	public TestFlattenedSolution(Solution solution) throws RemoteException
	{
		super();
		setSolutionAndModules(solution.getName(), new Solution[] { solution });
	}
}