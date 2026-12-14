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

package com.servoy.eclipse.model;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.servoy.eclipse.model.extensions.IServoyEnvironmentProvider;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * Test-side access to the static lookups of the model bundle, for the plain JUnit tests of the mobile exporter that run without an OSGi runtime.
 * <p>
 * It is in the package of {@link ServoyModelFinder} on purpose: {@code setServoyModelProvider} is package-private, and a test in another
 * package would need reflection. A small copy of the same helper in com.servoy.eclipse.model.tests, so this fragment does not depend on that
 * other test fragment. Always pair an install with {@link #reset()} (e.g. in {@code @AfterEach}): both lookups are static and shared by all
 * tests in the JVM.
 * </p>
 */
public final class MobileModelTestAccess
{
	private MobileModelTestAccess()
	{
	}

	/**
	 * Installs a Mockito mock as the model returned by {@link ServoyModelFinder#getServoyModel()} and returns it for stubbing.
	 */
	public static IServoyModel installMockServoyModel()
	{
		IServoyModel model = mock(IServoyModel.class);
		IServoyEnvironmentProvider provider = mock(IServoyEnvironmentProvider.class);
		when(provider.getServoyModel()).thenReturn(model);
		ServoyModelFinder.setServoyModelProvider(provider);
		return model;
	}

	/**
	 * Installs a Mockito mock as the application server returned by {@link ApplicationServerRegistry#get()} and returns it for stubbing.
	 */
	public static IApplicationServerSingleton installMockApplicationServer()
	{
		IApplicationServerSingleton server = mock(IApplicationServerSingleton.class);
		ApplicationServerRegistry.destroy();
		ApplicationServerRegistry.setApplicationServerSingleton(server);
		return server;
	}

	/** Removes the installed model and application server again. */
	public static void reset()
	{
		ServoyModelFinder.setServoyModelProvider(null);
		ApplicationServerRegistry.destroy();
	}
}
