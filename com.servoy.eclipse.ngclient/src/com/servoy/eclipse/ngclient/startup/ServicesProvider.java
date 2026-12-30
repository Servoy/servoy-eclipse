package com.servoy.eclipse.ngclient.startup;

import java.util.HashSet;
import java.util.Set;

import org.apache.tomcat.starter.IServicesProvider;

import com.servoy.eclipse.ngclient.startup.resourceprovider.DeveloperMediaResourcesServlet;
import com.servoy.eclipse.ngclient.startup.resourceprovider.ResourceProvider;
import com.servoy.j2db.server.ngclient.endpoint.NGClientEndpoint;
import com.servoy.j2db.server.ngclient.endpoint.RecordingEndpoint;


public class ServicesProvider implements IServicesProvider
{
	@Override
	public Set<Class< ? >> getAnnotatedClasses(String context)
	{
		// ng client stuff are only reported for the root context in developer.
		// the servlets and filters shared with the WAR come from the web-fragment.xml of servoy_ngclient (see com.servoy.eclipse.core.tomcat.BundlesProvider)
		if ("".equals(context))
		{
			HashSet<Class< ? >> set = new HashSet<Class< ? >>();
			set.add(DeveloperMediaResourcesServlet.class);
			set.add(NGClientEndpoint.class);
			set.add(RecordingEndpoint.class);
			set.add(ResourceProvider.class);
			return set;
		}
		return null;
	}
}
