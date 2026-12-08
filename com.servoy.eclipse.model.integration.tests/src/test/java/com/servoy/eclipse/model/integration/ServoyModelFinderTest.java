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

package com.servoy.eclipse.model.integration;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.extensions.IServoyEnvironmentProvider;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.ServoyModelFinder;

/**
 * Integration test of the binding between the model plugin and the core plugin: the model is only reachable through the
 * extension point com.servoy.eclipse.model.modelProvider, which com.servoy.eclipse.core contributes. Runs in an OSGi runtime
 * with both bundles, uses the public API only.
 */
@SuppressWarnings("nls")
class ServoyModelFinderTest
{
	@Test
	void modelProviderContributedByCoreIsFound()
	{
		IServoyEnvironmentProvider provider = ServoyModelFinder.getServoyModelProvider();

		assertNotNull(provider, "the model provider extension of com.servoy.eclipse.core must be found through the extension registry");
	}

	@Test
	void servoyModelIsTheOneOfTheProvider()
	{
		IServoyModel model = ServoyModelFinder.getServoyModel();

		assertNotNull(model, "getServoyModel() must return the model of the core plugin");
		assertSame(ServoyModelFinder.getServoyModelProvider().getServoyModel(), model);
	}
}
