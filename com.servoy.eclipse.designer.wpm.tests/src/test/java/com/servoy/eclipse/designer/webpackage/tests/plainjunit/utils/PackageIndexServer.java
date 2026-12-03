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

package com.servoy.eclipse.designer.webpackage.tests.plainjunit.utils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.sun.net.httpserver.HttpServer;

/**
 * A web package index on localhost for the web package manager tests: it serves the given bodies by path, answers 404 for anything else and
 * remembers which paths were asked for. Close it after the test.
 */
public final class PackageIndexServer implements AutoCloseable
{
	/** 2026-01-01 00:00:00 UTC */
	private static final long FIXED_ENTRY_TIME = 1767225600000L;

	private final HttpServer server;
	private final Map<String, byte[]> bodies = new ConcurrentHashMap<>();
	private final List<String> requested = new CopyOnWriteArrayList<>();

	public PackageIndexServer() throws IOException
	{
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			String path = exchange.getRequestURI().getPath();
			requested.add(path);
			byte[] body = bodies.get(path);
			if (body == null)
			{
				exchange.sendResponseHeaders(404, -1);
			}
			else
			{
				exchange.sendResponseHeaders(200, body.length);
				try (OutputStream out = exchange.getResponseBody())
				{
					out.write(body);
				}
			}
			exchange.close();
		});
		server.start();
	}

	/** the full url of a path on this server */
	public String url(String path)
	{
		return "http://127.0.0.1:" + server.getAddress().getPort() + path;
	}

	public PackageIndexServer serve(String path, String body)
	{
		bodies.put(path, body.getBytes(StandardCharsets.UTF_8));
		return this;
	}

	public PackageIndexServer serve(String path, byte[] body)
	{
		bodies.put(path, body);
		return this;
	}

	public List<String> requested()
	{
		return requested;
	}

	/**
	 * a valid zip with one entry of the given name and content; the entry has a fixed time, so the same content always gives the same bytes (a zip
	 * stores the modification time in 2 second steps, which made two zips of the same content made a moment apart differ)
	 */
	public static byte[] zip(String entryName, String content) throws IOException
	{
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(bytes))
		{
			ZipEntry entry = new ZipEntry(entryName);
			entry.setTime(FIXED_ENTRY_TIME);
			zip.putNextEntry(entry);
			zip.write(content.getBytes(StandardCharsets.UTF_8));
			zip.closeEntry();
		}
		return bytes.toByteArray();
	}

	@Override
	public void close()
	{
		server.stop(0);
	}
}
