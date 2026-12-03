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

package com.servoy.eclipse.designer.webpackage.tests.plainjunit.endpoint;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.webpackage.endpoint.WebPackageManagerEndpoint;
import com.servoy.eclipse.designer.webpackage.endpoint.WebPackagesServiceHandler;
import com.servoy.eclipse.designer.webpackage.endpoint.WpmTestAccess;

import jakarta.websocket.RemoteEndpoint;
import jakarta.websocket.Session;

/**
 * {@link WebPackageManagerEndpoint}: the websocket of the web package manager page. A message that arrives in parts is handled once it is
 * complete, the answer goes back over the open session, and closing disposes the services. The service handler and the session are mocks.
 */
class WebPackageManagerEndpointTest
{
	private WebPackagesServiceHandler handler;
	private WebPackageManagerEndpoint endpoint;
	private Session session;
	private RemoteEndpoint.Basic remote;

	@BeforeEach
	void setUp() throws Exception
	{
		handler = mock(WebPackagesServiceHandler.class);
		endpoint = WpmTestAccess.endpoint(e -> handler);
		session = mock(Session.class);
		remote = mock(RemoteEndpoint.Basic.class);
		when(session.getBasicRemote()).thenReturn(remote);
		when(Boolean.valueOf(session.isOpen())).thenReturn(Boolean.TRUE);
		endpoint.start(session);
	}

	@Test
	@DisplayName("a message in parts is handled as one when the last part arrives, and the answer is sent")
	void partialMessage() throws Exception
	{
		when(handler.handleMessage("{\"method\":\"getRepositories\"}")).thenReturn("answer");

		endpoint.incoming("{\"method\":", false);
		verify(handler, never()).handleMessage(anyString());
		endpoint.incoming("\"getRepositories\"}", true);
		endpoint.incoming("{\"method\":\"getRepositories\"}", true);

		assertAll(() -> verify(handler, org.mockito.Mockito.times(2)).handleMessage("{\"method\":\"getRepositories\"}"),
			() -> verify(remote, org.mockito.Mockito.times(2)).sendText("answer"));
	}

	@Test
	@DisplayName("no answer, a closed session or no session sends nothing; a failing send is only logged")
	void nothingToSend() throws Exception
	{
		endpoint.incoming("{}", true);
		when(Boolean.valueOf(session.isOpen())).thenReturn(Boolean.FALSE);
		endpoint.send("closed");
		verify(remote, never()).sendText(anyString());

		when(Boolean.valueOf(session.isOpen())).thenReturn(Boolean.TRUE);
		doThrow(new IOException("gone")).when(remote).sendText("fails");
		endpoint.send("fails");
		verify(remote).sendText("fails");
	}

	@Test
	@DisplayName("closing disposes the services and drops the session")
	void close() throws Exception
	{
		endpoint.onClose(null);
		endpoint.send("after close");

		assertAll(() -> verify(handler).dispose(), () -> verify(remote, never()).sendText(anyString()));
	}
}
