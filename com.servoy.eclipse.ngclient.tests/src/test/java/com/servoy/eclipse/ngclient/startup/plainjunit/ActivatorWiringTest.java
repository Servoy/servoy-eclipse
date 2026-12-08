package com.servoy.eclipse.ngclient.startup.plainjunit;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.osgi.framework.BundleContext;
import org.sablo.websocket.IWebsocketSessionFactory;
import org.sablo.websocket.WebsocketSessionKey;
import org.sablo.websocket.WebsocketSessionManager;

import com.servoy.eclipse.ngclient.startup.Activator;
import com.servoy.j2db.server.ngclient.NGClient;
import com.servoy.j2db.server.ngclient.NGClientWebsocketSession;
import com.servoy.j2db.server.ngclient.WebsocketSessionFactory;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;

class ActivatorWiringTest
{
	@AfterEach
	void tearDown()
	{
		Activator.setDesignerCallback(null);
		Activator.setDeveloperNGClient(null);
	}

	@Test
	void bundleGettersReturnNullOutsideOsgi()
	{
		assertNull(Activator.getNClientBundle());
		assertNull(Activator.getSaboBundle());
	}

	@Test
	void registeredFactoryUsesDeveloperNGClientSetAfterStart() throws Exception
	{
		NGClient developer = mock(NGClient.class);
		ArgumentCaptor<IWebsocketSessionFactory> factory = ArgumentCaptor.forClass(IWebsocketSessionFactory.class);
		try (MockedStatic<WebsocketSessionManager> manager = mockStatic(WebsocketSessionManager.class);
			MockedStatic<ApplicationServerRegistry> registry = mockStatic(ApplicationServerRegistry.class))
		{
			registry.when(ApplicationServerRegistry::getServiceRegistry).thenReturn(null);
			Activator activator = new Activator();
			BundleContext context = mock(BundleContext.class);
			activator.start(context);
			manager.verify(() -> WebsocketSessionManager.setWebsocketSessionFactory(eq(WebsocketSessionFactory.CLIENT_ENDPOINT), factory.capture()));
			Activator.setDesignerCallback(mock(com.servoy.j2db.IDesignerCallback.class));
			Activator.setDeveloperNGClient(developer);

			NGClientWebsocketSession session = (NGClientWebsocketSession)factory.getValue().createSession(new WebsocketSessionKey("client", 1));
			session.init(Map.of("svy_developer", List.of("true")));
			activator.stop(context);

			assertSame(developer, session.getClient());
		}
	}
}
