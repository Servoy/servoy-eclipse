package com.servoy.eclipse.ngclient.startup.plainjunit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.sablo.websocket.BaseWebsocketSession;
import org.sablo.websocket.WebsocketSessionKey;

import com.servoy.eclipse.ngclient.startup.NGClientWebsocketSessionFactory;
import com.servoy.j2db.IDebugClient;
import com.servoy.j2db.IDebugClientHandler;
import com.servoy.j2db.IDebugNGClient;
import com.servoy.j2db.server.ngclient.NGClient;
import com.servoy.j2db.server.ngclient.NGClientWebsocketSession;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IServiceRegistry;

class NGClientWebsocketSessionFactoryInitTest
{
	private MockedStatic<ApplicationServerRegistry> registry;
	private IServiceRegistry serviceRegistry;
	private final WebsocketSessionKey key = new WebsocketSessionKey("client", 1);

	@BeforeEach
	void setUp()
	{
		registry = mockStatic(ApplicationServerRegistry.class);
		serviceRegistry = mock(IServiceRegistry.class);
		registry.when(ApplicationServerRegistry::getServiceRegistry).thenReturn(serviceRegistry);
	}

	@AfterEach
	void tearDown()
	{
		registry.close();
	}

	private NGClientWebsocketSession session(NGClient developerClient) throws Exception
	{
		return assertInstanceOf(NGClientWebsocketSession.class,
			new NGClientWebsocketSessionFactory(() -> null, () -> developerClient).createSession(key));
	}

	@Test
	void createSessionUsesGivenKey() throws Exception
	{
		assertEquals(key, session(null).getSessionKey());
	}

	@Test
	void developerParameterUsesDeveloperClient() throws Exception
	{
		NGClient developer = mock(NGClient.class);
		NGClientWebsocketSession session = session(developer);

		session.init(Map.of("svy_developer", List.of("true")));

		assertSame(developer, session.getClient());
	}

	@Test
	void initWithExistingClientKeepsIt() throws Exception
	{
		NGClient developer = mock(NGClient.class);
		NGClientWebsocketSession session = session(developer);
		session.init(Map.of("svy_developer", List.of("true")));

		session.init(Map.of());

		assertSame(developer, session.getClient());
	}

	@Test
	void debugCreatesDebugClientAndExtendsWindowTimeout() throws Exception
	{
		IDebugClientHandler handler = mock(IDebugClientHandler.class);
		when(serviceRegistry.getService(IDebugClientHandler.class)).thenReturn(handler);
		NGClientWebsocketSession session = session(null);
		NGClient created = mock(NGClient.class, withSettings().extraInterfaces(IDebugClient.class));
		doReturn(created).when(handler).createDebugNGClient(session);
		assertEquals(Long.valueOf(BaseWebsocketSession.DEFAULT_WINDOW_TIMEOUT), session.getWindowTimeout());

		session.init(Map.of());

		assertSame(created, session.getClient());
		assertEquals(60L * 15, session.getWindowTimeout());
	}

	@Test
	void debugReusesLiveDebugClientOfSameSession() throws Exception
	{
		IDebugClientHandler handler = mock(IDebugClientHandler.class);
		when(serviceRegistry.getService(IDebugClientHandler.class)).thenReturn(handler);
		NGClientWebsocketSession session = session(null);
		NGClient existing = mock(NGClient.class, withSettings().extraInterfaces(IDebugNGClient.class));
		NGClientWebsocketSession existingSession = mock(NGClientWebsocketSession.class);
		when(existing.getWebsocketSession()).thenReturn(existingSession);
		when(existingSession.getSessionKey()).thenReturn(key);
		doReturn(existing).when(handler).getDebugNGClient();

		session.init(Map.of());

		assertSame(existing, session.getClient());
		assertNotNull(session.getClient());
	}
}
