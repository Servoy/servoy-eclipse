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

package com.servoy.eclipse.ngclient.ui.tests.utils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * An in-memory stand-in for the "/node" part of the plugin bundle: serves the
 * entries the way Bundle#findEntries does (directories end with a slash,
 * non-recursive lists only the direct children) with a settable last-modified
 * per file.
 */
public class FakeBundleTree {
	public static final long OLD = 1000L;

	private static final class Item {
		byte[] content;
		long lastModified;
		boolean broken;

		Item(byte[] content, long lastModified) {
			this.content = content;
			this.lastModified = lastModified;
		}
	}

	private final Map<String, Item> files = new TreeMap<>();
	private boolean relativeUrls;

	private final URLStreamHandler handler = new URLStreamHandler() {
		@Override
		protected URLConnection openConnection(URL url) throws IOException {
			String key = relativeUrls && !url.getFile().startsWith("/") ? "/" + url.getFile() : url.getFile();
			Item item = files.get(key);
			if (item == null || item.broken)
				throw new IOException("no such bundle entry " + url.getFile());
			return new URLConnection(url) {
				@Override
				public void connect() {
				}

				@Override
				public InputStream getInputStream() {
					return new ByteArrayInputStream(item.content);
				}

				@Override
				public long getLastModified() {
					return item.lastModified;
				}
			};
		}
	};

	/** a small but representative "/node" folder of the plugin */
	public static FakeBundleTree standard() {
		return new FakeBundleTree()
				.put("/node/package.json",
						"{\"name\":\"root\",\"dependencies\":{\"@servoy/public\":\"file:dist-public\",\"rxjs\":\"7\"}}")
				.put("/node/package_solution.json", "{\"name\":\"solution\"}")
				.put("/node/src/app/app.component.ts", "app-component")
				.put("/node/src/app/app.component.spec.ts", "ignored-spec")
				.put("/node/projects/lib/index.ts", "lib-index").put("/node/node_modules/x/y.js", "ignored-module")
				.put("/node/dist/main.js", "ignored-dist").put("/node/scripts/build.js", "ignored-script");
	}

	public FakeBundleTree put(String path, String content) {
		return put(path, content, OLD);
	}

	public FakeBundleTree put(String path, String content, long lastModified) {
		files.put(path, new Item(content.getBytes(StandardCharsets.UTF_8), lastModified));
		return this;
	}

	public FakeBundleTree touch(String path, long lastModified) {
		files.get(path).lastModified = lastModified;
		return this;
	}

	/**
	 * from now on the entry urls have no leading slash ("node/src/a.ts"), the way some bundle entries are reported
	 */
	public FakeBundleTree relativeUrls() {
		relativeUrls = true;
		return this;
	}

	/** the entry is still listed but opening it fails */
	public FakeBundleTree breakEntry(String path) {
		files.get(path).broken = true;
		return this;
	}

	public FakeBundleTree remove(String path) {
		files.remove(path);
		return this;
	}

	public URL entry(String path) {
		return files.containsKey(path) ? url(path) : null;
	}

	public Enumeration<URL> find(String path, boolean recurse) {
		String base = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
		if (!base.startsWith("/"))
			base = "/" + base;
		String prefix = base + "/";
		TreeSet<String> all = new TreeSet<>();
		for (String file : files.keySet()) {
			if (!file.startsWith(prefix))
				continue;
			all.add(file);
			int slash = file.indexOf('/', prefix.length());
			while (slash != -1) {
				all.add(file.substring(0, slash + 1));
				slash = file.indexOf('/', slash + 1);
			}
		}
		java.util.List<URL> result = new java.util.ArrayList<>();
		for (String entry : all) {
			String rest = entry.substring(prefix.length());
			if (rest.endsWith("/"))
				rest = rest.substring(0, rest.length() - 1);
			if (recurse || rest.indexOf('/') == -1)
				result.add(url(entry));
		}
		return Collections.enumeration(result);
	}

	@SuppressWarnings("deprecation")
	private URL url(String file) {
		try {
			return new URL("fakebundle", "", -1, relativeUrls ? file.substring(1) : file, handler);
		} catch (java.net.MalformedURLException e) {
			throw new IllegalStateException(e);
		}
	}
}
