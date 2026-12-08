package com.servoy.eclipse.ngclient.startup.plainjunit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.sablo.eventthread.IEventDispatcher;
import org.sablo.websocket.WebsocketSessionKey;

import com.servoy.eclipse.ngclient.startup.FormPreviewNGClient;
import com.servoy.eclipse.ngclient.startup.NGClientWebsocketSessionFactory;
import com.servoy.j2db.dataprocessing.IClientHost;
import com.servoy.j2db.plugins.IPluginManagerInternal;
import com.servoy.j2db.server.ngclient.NGClient;
import com.servoy.j2db.server.ngclient.NGClientWebsocketSession;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServer;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.server.shared.IClientManager;
import com.servoy.j2db.server.shared.IServiceRegistry;

class NGClientWebsocketSessionFactoryClientsTest
{
	private MockedStatic<ApplicationServerRegistry> registry;
	private final WebsocketSessionKey key = new WebsocketSessionKey("client", 1);

	@BeforeEach
	void setUp() throws Exception
	{
		FormPreviewNGClient.shutdownExisting();
		IApplicationServer server = mock(IApplicationServer.class);
		IClientHost host = mock(IClientHost.class);
		when(server.getClientHost()).thenReturn(host);
		when(host.register(any(), any())).thenReturn(new Object[] { "cid", Integer.valueOf(IClientManager.REGISTER_OK) });
		IApplicationServerSingleton singleton = mock(IApplicationServerSingleton.class);
		IPluginManagerInternal pm = mock(IPluginManagerInternal.class);
		when(singleton.getPluginManager()).thenReturn(pm);
		when(pm.createEfficientCopy(any())).thenReturn(pm);
		registry = mockStatic(ApplicationServerRegistry.class);
		registry.when(() -> ApplicationServerRegistry.getService(IApplicationServer.class)).thenReturn(server);
		registry.when(ApplicationServerRegistry::get).thenReturn(singleton);
		registry.when(ApplicationServerRegistry::exists).thenReturn(true);
		registry.when(ApplicationServerRegistry::getServiceRegistry).thenReturn(mock(IServiceRegistry.class));
	}

	@AfterEach
	void tearDown()
	{
		FormPreviewNGClient.shutdownExisting();
		registry.close();
	}

	private NGClientWebsocketSession session() throws Exception
	{
		return assertInstanceOf(NGClientWebsocketSession.class, NGClientWebsocketSessionFactory.forHeadless().createSession(key));
	}

	@Test
	void noDebugParameterCreatesPlainNGClient() throws Exception
	{
		NGClientWebsocketSession session = session();

		session.init(Map.of("nodebug", List.of("true")));

		assertEquals(NGClient.class, session.getClient().getClass());
	}

	@Test
	void noParametersAndNoDebugHandlerCreatesPlainNGClient() throws Exception
	{
		NGClientWebsocketSession session = session();

		session.init(Map.of());

		assertEquals(NGClient.class, session.getClient().getClass());
	}

	@Test
	void developerParameterWithoutDeveloperClientFallsBackToPlainNGClient() throws Exception
	{
		NGClientWebsocketSession session = session();

		session.init(Map.of("svy_developer", List.of("true")));

		assertEquals(NGClient.class, session.getClient().getClass());
	}

	@Test
	void missingServiceRegistryCreatesPlainNGClient() throws Exception
	{
		registry.when(ApplicationServerRegistry::getServiceRegistry).thenReturn(null);
		NGClientWebsocketSession session = session();

		session.init(Map.of());

		assertEquals(NGClient.class, session.getClient().getClass());
	}

	@Test
	void formPreviewParameterCreatesFormPreviewClient() throws Exception
	{
		NGClientWebsocketSession session = session();

		session.init(Map.of("formpreview", List.of("myForm")));

		FormPreviewNGClient client = assertInstanceOf(FormPreviewNGClient.class, session.getClient());
		assertEquals("myForm", client.getTargetFormName());
		assertSame(client, FormPreviewNGClient.getInstance());
	}

	@Test
	void formPreviewOnSameSessionKeyReusesAndRetargetsClient() throws Exception
	{
		session().init(Map.of("formpreview", List.of("first")));
		FormPreviewNGClient first = FormPreviewNGClient.getInstance();
		NGClientWebsocketSession second = session();

		try
		{
			second.init(Map.of("formpreview", List.of("second")));
		}
		catch (RuntimeException e)
		{
			// showing the form needs a live runtime window; the retarget bookkeeping already happened
		}

		assertEquals("second", first.getTargetFormName());
	}

	@Test
	void formPreviewOnOtherSessionKeyReplacesClient() throws Exception
	{
		session().init(Map.of("formpreview", List.of("first")));
		FormPreviewNGClient first = FormPreviewNGClient.getInstance();
		NGClientWebsocketSession other = assertInstanceOf(NGClientWebsocketSession.class,
			NGClientWebsocketSessionFactory.forHeadless().createSession(new WebsocketSessionKey("client", 2)));

		other.init(Map.of("formpreview", List.of("second")));

		assertSame(other.getClient(), FormPreviewNGClient.getInstance());
		assertFalse(first == FormPreviewNGClient.getInstance());
		assertTrue(first.isShutDown());
	}

	@Test
	void eventDispatcherTreatsDebugCommandReaderAsDispatchThread() throws Exception
	{
		NGClientWebsocketSession session = session();
		session.init(Map.of());
		IEventDispatcher dispatcher = session.getEventDispatcher();
		assertNotNull(dispatcher);
		AtomicBoolean onReader = new AtomicBoolean();
		Thread reader = new Thread(() -> onReader.set(dispatcher.isEventDispatchThread()), "Debug command reader");

		reader.start();
		reader.join();

		assertTrue(onReader.get());
		assertFalse(dispatcher.isEventDispatchThread(), "an ordinary thread is not the dispatch thread");
	}
}
