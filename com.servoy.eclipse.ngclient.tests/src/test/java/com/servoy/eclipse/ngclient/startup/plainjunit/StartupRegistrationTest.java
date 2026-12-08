package com.servoy.eclipse.ngclient.startup.plainjunit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceFactory;
import org.sablo.filter.SeparateSessionFilter;
import org.sablo.websocket.IWebsocketSessionFactory;
import org.sablo.websocket.WebsocketSessionManager;

import com.servoy.eclipse.ngclient.startup.Activator;
import com.servoy.eclipse.ngclient.startup.NGClientWebsocketSessionFactory;
import com.servoy.eclipse.ngclient.startup.ServicesProvider;
import com.servoy.eclipse.ngclient.startup.resourceprovider.DeveloperMediaResourcesServlet;
import com.servoy.eclipse.ngclient.startup.resourceprovider.ResourceProvider;
import com.servoy.j2db.server.ngclient.NGClientEntryFilter;
import com.servoy.j2db.server.ngclient.WebsocketSessionFactory;

class StartupRegistrationTest
{
	@Test
	void rootContextReportsDeveloperNGClientClasses()
	{
		Set<Class< ? >> classes = new ServicesProvider().getAnnotatedClasses("");

		assertTrue(classes.contains(ResourceProvider.class));
		assertTrue(classes.contains(DeveloperMediaResourcesServlet.class));
		assertTrue(classes.contains(NGClientEntryFilter.class));
	}

	@Test
	void nonRootContextReportsNothing()
	{
		assertNull(new ServicesProvider().getAnnotatedClasses("other"));
	}

	@Test
	void registerServicesRegistersSeparateSessionFilterFactory()
	{
		BundleContext context = mock(BundleContext.class);
		try (MockedStatic<com.servoy.j2db.server.main.Activator> main = mockStatic(com.servoy.j2db.server.main.Activator.class))
		{
			main.when(com.servoy.j2db.server.main.Activator::getContext).thenReturn(context);

			new ServicesProvider().registerServices();
		}

		verify(context).registerService(eq(SeparateSessionFilter.class.getName()), any(ServiceFactory.class), eq(null));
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
