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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.apache.tomcat.starter.IBundlesProvider;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;
import org.sablo.filter.SecurityFilter;

import com.servoy.j2db.server.ngclient.NGClientEntryFilter;
import com.servoy.j2db.server.servlets.WebServicesServlet;
import com.servoy.mcp.McpServlet;

/**
 * Supplies the bundles whose META-INF/web-fragment.xml the Developer Tomcat reads for the ROOT context.
 * The order is the absolute-ordering of the WAR web.xml, without the log4j entries.
 *
 * @author jcompagner
 * @since 2027.3
 */
public class BundlesProvider implements IBundlesProvider
{
	@Override
	public List<Bundle> getAbsoluteOrderingBundles(String context)
	{
		if (!"".equals(context)) return Collections.emptyList();

		List<Bundle> bundles = new ArrayList<>();
		// j2db_server, sablo, servoy_ngclient, servoy_mcp (WAR absolute-ordering order)
		for (Class< ? > cls : new Class< ? >[] { WebServicesServlet.class, SecurityFilter.class, NGClientEntryFilter.class, McpServlet.class })
		{
			Bundle bundle = FrameworkUtil.getBundle(cls);
			if (bundle != null) bundles.add(bundle);
		}
		return bundles;
	}
}
