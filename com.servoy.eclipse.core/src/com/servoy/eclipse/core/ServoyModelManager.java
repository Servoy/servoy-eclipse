/*
\ This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2010 Servoy BV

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
package com.servoy.eclipse.core;

import java.util.concurrent.atomic.AtomicBoolean;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;

import com.servoy.j2db.server.shared.ApplicationServerRegistry;

/**
 * Is similar to JavaModelManager, single entry point for anything about servoy in eclipse
 *
 * @author jblok
 */
public class ServoyModelManager
{
	/**
	 * The singleton manager
	 */
	private final static ServoyModelManager MANAGER = new ServoyModelManager();
	private final AtomicBoolean initializedCalled = new AtomicBoolean(false);

	// created on first use and not when this class loads: building a ServoyModel needs the workspace, so a class that only
	// reaches the manager (for instance a plain unit test that replaces the model) must be able to load without one
	private ServoyModel servoyModel;
	private DelegatingServoyModel delegating;

	/**
	 * The model that {@link #getServoyModel()} returns instead of the real one; only set by plain unit tests, see {@link #setModelForTests}.
	 */
	private static volatile IDeveloperServoyModel modelForTests;

	/**
	 * Constructs a new manager
	 */
	private ServoyModelManager()
	{
	}

	/**
	 * Returns the singleton
	 */
	public final static ServoyModelManager getServoyModelManager()
	{
		return MANAGER;
	}

	/**
	 * Replaces the model that {@link #getServoyModel()} returns, for plain unit tests that run without an OSGi runtime or a workspace
	 * (a real {@link ServoyModel} needs both). Always pair it with a call with <code>null</code>, for instance in <code>@AfterEach</code>:
	 * the manager is a singleton shared by all tests in the JVM. Not for production code.
	 *
	 * @param model the model to return, null to use the real one again
	 */
	public static void setModelForTests(IDeveloperServoyModel model)
	{
		modelForTests = model;
	}

	private synchronized ServoyModel getRealModel()
	{
		if (servoyModel == null)
		{
			servoyModel = new ServoyModel();
			delegating = new DelegatingServoyModel(servoyModel);
		}
		return servoyModel;
	}

	public IDeveloperServoyModel getServoyModel()
	{
		IDeveloperServoyModel replaced = modelForTests;
		if (replaced != null) return replaced;
		final ServoyModel servoyModel = getRealModel();
		if (initializedCalled.compareAndSet(false, true))
		{
			servoyModel.installServerConfigSyncer();
			Activator.getDefault().addPostgressCheckedCallback(() -> {
				Job servoyModelCreator = new Job("Creating servoy model")
				{
					@Override
					protected IStatus run(IProgressMonitor monitor)
					{
						servoyModel.initialize();
						// notify the client debug handler that servoy model has been initialized.
						// on the mac the debug smart client must wait until the swt main thread is not busy,
						// otherwise the smart client frame will not paint.
						if (ApplicationServerRegistry.get().getDebugClientHandler() != null)
						{
							ApplicationServerRegistry.get().getDebugClientHandler().flagModelInitialised();
						}
						return Status.OK_STATUS;
					}
				};
				servoyModelCreator.setSystem(false);
				servoyModelCreator.schedule();
			});
		}
		if (servoyModel.isFlattenedSolutionLoaded()) return servoyModel;
		return getDelegating();
	}

	private synchronized DelegatingServoyModel getDelegating()
	{
		return delegating;
	}

	public boolean isServoyModelCreated()
	{
		return initializedCalled.get();
	}

	public void addDoneListener(IModelDoneListener listener)
	{
		getRealModel().addDoneListener(listener);
	}
}
