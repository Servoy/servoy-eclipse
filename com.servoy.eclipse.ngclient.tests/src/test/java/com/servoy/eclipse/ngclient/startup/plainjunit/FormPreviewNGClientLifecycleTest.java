package com.servoy.eclipse.ngclient.startup.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.sablo.eventthread.IEventDispatcher;
import org.sablo.websocket.WebsocketSessionKey;

import com.servoy.eclipse.ngclient.startup.FormPreviewNGClient;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.IModeManager;
import com.servoy.j2db.dataprocessing.IClientHost;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.plugins.IPluginManagerInternal;
import com.servoy.j2db.server.ngclient.NGClientWebsocketSession;
import com.servoy.j2db.server.ngclient.NGFormManager;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServer;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.server.shared.IClientManager;

class FormPreviewNGClientLifecycleTest
{
	private MockedStatic<ApplicationServerRegistry> reg;
	private NGClientWebsocketSession session;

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
		reg = mockStatic(ApplicationServerRegistry.class);
		reg.when(() -> ApplicationServerRegistry.getService(IApplicationServer.class)).thenReturn(server);
		reg.when(ApplicationServerRegistry::get).thenReturn(singleton);
		reg.when(ApplicationServerRegistry::exists).thenReturn(true);
		session = mock(NGClientWebsocketSession.class);
		when(session.getSessionKey()).thenReturn(new WebsocketSessionKey("client", 1));
	}

	@AfterEach
	void tearDown()
	{
		FormPreviewNGClient.shutdownExisting();
		reg.close();
	}

	@Test
	void constructorRegistersInstance() throws Exception
	{
		FormPreviewNGClient client = new FormPreviewNGClient(session, null, "f");

		assertSame(client, FormPreviewNGClient.getInstance());
		assertEquals("f", client.getTargetFormName());
	}

	@Test
	void showDefaultLoginSetsFakeUser() throws Exception
	{
		FormPreviewNGClient client = new FormPreviewNGClient(session, null, "f");

		client.showDefaultLogin();

		assertEquals("formpreview_user", client.getClientInfo().getUserUid());
		assertEquals("FormPreview", client.getClientInfo().getUserName());
	}

	@Test
	void secondClientReplacesFirstAndShutsItDown() throws Exception
	{
		FormPreviewNGClient first = new FormPreviewNGClient(session, null, "a");

		FormPreviewNGClient second = new FormPreviewNGClient(session, null, "b");

		assertSame(second, FormPreviewNGClient.getInstance());
		assertEquals(true, first.isShutDown());
	}

	@Test
	void makeSolutionSettingsRegistersAllFormsAndSwitchesToEditMode() throws Exception
	{
		FormPreviewNGClient.setPendingTargetFormName("target");
		Form target = mock(Form.class);
		doReturn("target").when(target).getName();
		Form other = mock(Form.class);
		doReturn("other").when(other).getName();
		FlattenedSolution fs = mock(FlattenedSolution.class);
		doReturn(List.of(target, other).iterator()).when(fs).getForms(true);
		doReturn(true).when(fs).formCanBeInstantiated(target);
		doReturn(false).when(fs).formCanBeInstantiated(other);
		FormPreviewNGClient client = new FormPreviewNGClient(session, null, "target")
		{
			@Override
			public FlattenedSolution getFlattenedSolution()
			{
				return fs;
			}
		};
		NGFormManager formManager = (NGFormManager)client.getFormManager();

		try
		{
			formManager.makeSolutionSettings(mock(Solution.class));
		}
		catch (RuntimeException e)
		{
			// showing the form needs a live runtime window; the form registration already happened
		}

		assertAll(() -> assertSame(target, formManager.getPossibleForm("target")), () -> assertSame(other, formManager.getPossibleForm("other")),
			() -> assertEquals(IModeManager.EDIT_MODE, client.getModeManager().getMode()));
	}

	@Test
	void retargetUpdatesTargetFormName() throws Exception
	{
		IEventDispatcher dispatcher = mock(IEventDispatcher.class);
		when(dispatcher.isEventDispatchThread()).thenReturn(true);
		when(session.getEventDispatcher(false)).thenReturn(dispatcher);
		FormPreviewNGClient client = new FormPreviewNGClient(session, null, "a");

		try
		{
			client.retarget("b");
		}
		catch (RuntimeException e)
		{
			// showing the form needs a live runtime window
		}

		assertEquals("b", client.getTargetFormName());
	}

	@Test
	void runPreviewRefreshPostsToSessionDispatcher() throws Exception
	{
		IEventDispatcher dispatcher = mock(IEventDispatcher.class);
		when(dispatcher.isEventDispatchThread()).thenReturn(false);
		when(session.getEventDispatcher(false)).thenReturn(dispatcher);
		FormPreviewNGClient client = new FormPreviewNGClient(session, null, "f");
		Runnable action = () -> {
		};

		client.runPreviewRefresh(action);

		org.mockito.Mockito.verify(dispatcher).addEvent(action);
		assertNotNull(client.getFormManager());
	}
}
