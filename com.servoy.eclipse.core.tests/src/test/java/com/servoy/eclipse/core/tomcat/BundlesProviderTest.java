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

package com.servoy.eclipse.core.tomcat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;
import org.sablo.filter.SecurityFilter;

import com.servoy.j2db.server.ngclient.NGClientEntryFilter;
import com.servoy.j2db.server.servlets.WebServicesServlet;
import com.servoy.mcp.McpServlet;

/**
 * {@link BundlesProvider}: the bundles whose META-INF/web-fragment.xml the Developer Tomcat reads (SVY-22029). The bundle lookup is
 * FrameworkUtil.getBundle, a static OSGi utility that BundlesProvider calls directly; mockStatic is used because outside OSGi it answers
 * null for every class, and a wrapper method would only exist for this test.
 */
class BundlesProviderTest
{
	private final Bundle j2dbServer = mock(Bundle.class, "j2db_server");
	private final Bundle sablo = mock(Bundle.class, "sablo");
	private final Bundle ngclient = mock(Bundle.class, "servoy_ngclient");
	private final Bundle mcp = mock(Bundle.class, "servoy_mcp");
	private MockedStatic<FrameworkUtil> frameworkUtil;

	@BeforeEach
	void mockTheBundleLookup()
	{
		frameworkUtil = mockStatic(FrameworkUtil.class);
		frameworkUtil.when(() -> FrameworkUtil.getBundle(WebServicesServlet.class)).thenReturn(j2dbServer);
		frameworkUtil.when(() -> FrameworkUtil.getBundle(SecurityFilter.class)).thenReturn(sablo);
		frameworkUtil.when(() -> FrameworkUtil.getBundle(NGClientEntryFilter.class)).thenReturn(ngclient);
		frameworkUtil.when(() -> FrameworkUtil.getBundle(McpServlet.class)).thenReturn(mcp);
	}

	@AfterEach
	void close()
	{
		frameworkUtil.close();
	}

	@Test
	void theRootContextGetsTheFourBundlesInTheAbsoluteOrderingOfTheWar()
	{
		assertEquals(List.of(j2dbServer, sablo, ngclient, mcp), new BundlesProvider().getAbsoluteOrderingBundles(""));
	}

	@ParameterizedTest
	@ValueSource(strings = { "/other", "/servoy-admin", "ROOT" })
	void anyOtherContextGetsNoBundles(String context)
	{
		assertEquals(List.of(), new BundlesProvider().getAbsoluteOrderingBundles(context));
	}

	@Test
	void aBundleThatIsNotFoundIsLeftOut()
	{
		frameworkUtil.when(() -> FrameworkUtil.getBundle(SecurityFilter.class)).thenReturn(null);

		assertEquals(List.of(j2dbServer, ngclient, mcp), new BundlesProvider().getAbsoluteOrderingBundles(""));
	}

	@Test
	void outsideOsgiNoBundleIsFound_soTheListIsEmpty()
	{
		frameworkUtil.close();
		frameworkUtil = mockStatic(FrameworkUtil.class); // every getBundle answers null, as FrameworkUtil does outside OSGi

		assertEquals(List.of(), new BundlesProvider().getAbsoluteOrderingBundles(""));
	}
}
