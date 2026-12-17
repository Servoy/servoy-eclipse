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
package com.servoy.eclipse.jsunit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.osgi.framework.BundleContext;

import com.servoy.base.test.IJSUnitSuiteHandler;
import com.servoy.eclipse.jsunit.smart.DebugTestClient;
import com.servoy.eclipse.jsunit.smart.DebugTestClientType;
import com.servoy.eclipse.model.util.ModelUtils;
import com.servoy.j2db.IDebugClientHandler;
import com.servoy.j2db.util.StaticSingletonMap;

class ActivatorTest {
	@Test
	void startPublishesThePluginAndStopRemovesTheJSUnitBridge() throws Exception {
		Activator activator = new Activator();
		BundleContext context = mock(BundleContext.class, RETURNS_DEEP_STUBS);
		try (MockedStatic<ModelUtils> modelUtils = mockStatic(ModelUtils.class)) {
			activator.start(context);
			try {
				modelUtils.verify(() -> ModelUtils.assertUINotDisabled(Activator.PLUGIN_ID));
				assertSame(activator, Activator.getDefault());
				StaticSingletonMap.instance().put(IJSUnitSuiteHandler.SERVOY_BRIDGE_KEY, "bridge");
			} finally {
				activator.stop(context);
			}
		}
		assertNull(Activator.getDefault());
		assertFalse(StaticSingletonMap.instance().containsKey(IJSUnitSuiteHandler.SERVOY_BRIDGE_KEY));
	}

	@Test
	void startFailsWhenTheUIIsDisabled() {
		Activator activator = new Activator();
		try (MockedStatic<ModelUtils> modelUtils = mockStatic(ModelUtils.class)) {
			modelUtils.when(() -> ModelUtils.assertUINotDisabled(Activator.PLUGIN_ID))
					.thenThrow(new IllegalStateException("no ui"));
			assertThrows(IllegalStateException.class, () -> activator.start(mock(BundleContext.class)));
			assertNull(Activator.getDefault());
		}
	}

	@Test
	void jsUnitClientIsTheTestClientOfTheDebugClientHandler() {
		DebugTestClient client = mock(DebugTestClient.class);
		IDebugClientHandler handler = mock(IDebugClientHandler.class);
		doReturn(client).when(handler).getDebugClient(DebugTestClientType.INSTANCE);
		com.servoy.eclipse.core.Activator core = mock(com.servoy.eclipse.core.Activator.class);
		doReturn(handler).when(core).getDebugClientHandler();
		try (MockedStatic<com.servoy.eclipse.core.Activator> coreActivator = mockStatic(
				com.servoy.eclipse.core.Activator.class)) {
			coreActivator.when(com.servoy.eclipse.core.Activator::getDefault).thenReturn(core);
			assertSame(client, new Activator().getJSUnitClient());
		}
	}
}
