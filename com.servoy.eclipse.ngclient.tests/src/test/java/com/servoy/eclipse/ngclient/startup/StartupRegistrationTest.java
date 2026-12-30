package com.servoy.eclipse.ngclient.startup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.osgi.framework.BundleContext;
import org.sablo.websocket.IWebsocketSessionFactory;
import org.sablo.websocket.WebsocketSessionManager;

import com.servoy.eclipse.ngclient.startup.resourceprovider.DeveloperMediaResourcesServlet;
import com.servoy.eclipse.ngclient.startup.resourceprovider.ResourceProvider;
import com.servoy.j2db.server.ngclient.WebsocketSessionFactory;
import com.servoy.j2db.server.ngclient.endpoint.NGClientEndpoint;
import com.servoy.j2db.server.ngclient.endpoint.RecordingEndpoint;

class StartupRegistrationTest
{
	@Test
	void rootContextReportsDeveloperNGClientClasses()
	{
		Set<Class< ? >> classes = new ServicesProvider().getAnnotatedClasses("");

		// the servlets and filters shared with the WAR come from the web-fragment.xml of servoy_ngclient (SVY-22029)
		assertEquals(Set.of(DeveloperMediaResourcesServlet.class, ResourceProvider.class, NGClientEndpoint.class, RecordingEndpoint.class),
			classes);
	}

	@Test
	void nonRootContextReportsNothing()
	{
		assertNull(new ServicesProvider().getAnnotatedClasses("other"));
	}

	@Test
	void startRegistersNGClientSessionFactoryForClientEndpoint() throws Exception
	{
		try (MockedStatic<WebsocketSessionManager> manager = mockStatic(WebsocketSessionManager.class))
		{
			new Activator().start(mock(BundleContext.class));

			org.mockito.ArgumentCaptor<IWebsocketSessionFactory> factory = org.mockito.ArgumentCaptor.forClass(IWebsocketSessionFactory.class);
			manager.verify(() -> WebsocketSessionManager.setWebsocketSessionFactory(eq(WebsocketSessionFactory.CLIENT_ENDPOINT), factory.capture()));
			assertInstanceOf(NGClientWebsocketSessionFactory.class, factory.getValue());
			assertFalse(factory.getValue() instanceof WebsocketSessionFactory, "the plain factory must not win the client endpoint slot");
		}
	}
}
