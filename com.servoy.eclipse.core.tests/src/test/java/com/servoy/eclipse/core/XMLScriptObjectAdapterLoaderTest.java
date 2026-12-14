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
package com.servoy.eclipse.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.CleanupMode;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import com.servoy.eclipse.core.doc.IDocumentationManagerProvider;
import com.servoy.j2db.documentation.IDocumentationManager;
import com.servoy.j2db.documentation.IObjectDocumentation;
import com.servoy.j2db.documentation.XMLScriptObjectAdapter;
import com.servoy.j2db.plugins.IClientPlugin;
import com.servoy.j2db.plugins.PluginManager;
import com.servoy.j2db.scripting.IScriptObject;
import com.servoy.j2db.scripting.ScriptObjectRegistry;
import com.servoy.j2db.util.JarManager.Extension;
import com.servoy.j2db.util.JarManager.ExtensionResource;

/**
 * Registering the documentation of a script object (from the servoy-extension.xml of a plugin jar) with the script object registry, so
 * the code completion and the solution explorer know its members and return types. The registry is the real one; each test registers its
 * own classes.
 */
class XMLScriptObjectAdapterLoaderTest
{
	/** script object classes that only these tests register */
	static class Documented
	{
	}

	static class DocumentedWithReturnTypes
	{
	}

	static class PluginScriptObject
	{
	}

	/**
	 * not deleted after the test: loadDocumentationForPlugins opens the plugin jar as a ZipFile and does not close it, so on Windows the jar
	 * stays locked until the ZipFile is garbage collected
	 */
	@TempDir(cleanup = CleanupMode.NEVER)
	Path dir;

	private static IObjectDocumentation documentationOf(Class< ? > clz)
	{
		IObjectDocumentation doc = mock(IObjectDocumentation.class);
		when(doc.getQualifiedName()).thenReturn(clz.getName());
		return doc;
	}

	@Test
	void theDocumentationOfAClassIsRegisteredAsItsScriptObject() throws Exception
	{
		IObjectDocumentation doc = documentationOf(Documented.class);

		XMLScriptObjectAdapterLoader.registerReturnTypesFromDoc(getClass().getClassLoader(), doc);

		IScriptObject registered = ScriptObjectRegistry.getScriptObjectForClass(Documented.class);
		XMLScriptObjectAdapter adapter = assertInstanceOf(XMLScriptObjectAdapter.class, registered);
		assertSame(doc, adapter.getObjectDocumentation());
	}

	@Test
	void theReturnTypesOfAnExistingScriptObjectAreKept() throws Exception
	{
		IScriptObject original = mock(IScriptObject.class);
		when(original.getAllReturnedTypes()).thenReturn(new Class< ? >[] { String.class, Integer.class });
		ScriptObjectRegistry.registerScriptObjectForClass(DocumentedWithReturnTypes.class, original);

		XMLScriptObjectAdapterLoader.registerReturnTypesFromDoc(getClass().getClassLoader(), documentationOf(DocumentedWithReturnTypes.class));

		XMLScriptObjectAdapter adapter = (XMLScriptObjectAdapter)ScriptObjectRegistry.getScriptObjectForClass(DocumentedWithReturnTypes.class);
		assertArrayEquals(new Class< ? >[] { String.class, Integer.class }, adapter.getAllReturnedTypes());
	}

	@Test
	void documentationOfAClassThatDoesNotExistIsAnError()
	{
		IObjectDocumentation doc = mock(IObjectDocumentation.class);
		when(doc.getQualifiedName()).thenReturn("com.servoy.unknown.NoSuchScriptObject");

		assertThrows(ClassNotFoundException.class, () -> XMLScriptObjectAdapterLoader.registerReturnTypesFromDoc(getClass().getClassLoader(), doc));
	}

	@Test
	void theDocumentationOfAPluginIsTheExtensionFileInThePackageOfThePluginClass()
	{
		assertEquals("com/servoy/extensions/plugins/http/servoy-extension.xml",
			XMLScriptObjectAdapterLoader.getPluginDocXMLForClass("com.servoy.extensions.plugins.http.HttpProvider"));
		assertEquals("servoy-extension.xml", XMLScriptObjectAdapterLoader.getPluginDocXMLForClass("DefaultPackagePlugin"));
	}

	/** a plugin jar with the given entries, and the plugin manager that finds it */
	@SuppressWarnings("unchecked")
	private PluginManager pluginManagerWithJar(String... entries) throws Exception
	{
		File jar = dir.resolve("plugin.jar").toFile();
		try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(jar)))
		{
			for (String entry : entries)
			{
				zip.putNextEntry(new ZipEntry(entry));
				zip.write("<servoydoc/>".getBytes(StandardCharsets.UTF_8));
				zip.closeEntry();
			}
		}
		Extension<IClientPlugin> extension = new Extension<>(new ExtensionResource(jar.toURI().toURL(), jar.lastModified()),
			(Class<IClientPlugin>)(Class< ? >)FakePlugin.class, IClientPlugin.class);
		PluginManager pluginManager = mock(PluginManager.class);
		when(pluginManager.loadClientPluginDefs()).thenReturn(new Extension[] { extension });
		when(pluginManager.getClassLoader()).thenReturn(getClass().getClassLoader());
		return pluginManager;
	}

	/** stands in for a client plugin class: only its package is used to find the documentation in the jar */
	abstract static class FakePlugin implements IClientPlugin
	{
	}

	@Test
	void theDocumentationInAPluginJarIsReadAndRegistered() throws Exception
	{
		String docPath = XMLScriptObjectAdapterLoader.getPluginDocXMLForClass(FakePlugin.class.getCanonicalName());
		PluginManager pluginManager = pluginManagerWithJar(docPath);
		IDocumentationManager docManager = mock(IDocumentationManager.class);
		TreeMap<String, IObjectDocumentation> objects = new TreeMap<>();
		objects.put(PluginScriptObject.class.getName(), documentationOf(PluginScriptObject.class));
		when(docManager.getObjects()).thenReturn(objects);
		IDocumentationManagerProvider provider = mock(IDocumentationManagerProvider.class);
		when(provider.fromXML(any(InputStream.class), eq(getClass().getClassLoader()))).thenReturn(docManager);

		XMLScriptObjectAdapterLoader.loadDocumentationForPlugins(pluginManager, provider);

		ArgumentCaptor<InputStream> xml = ArgumentCaptor.forClass(InputStream.class);
		verify(provider).fromXML(xml.capture(), eq(getClass().getClassLoader()));
		assertInstanceOf(XMLScriptObjectAdapter.class, ScriptObjectRegistry.getScriptObjectForClass(PluginScriptObject.class));
	}

	@Test
	void aPluginJarWithoutDocumentationIsSkipped() throws Exception
	{
		PluginManager pluginManager = pluginManagerWithJar("META-INF/MANIFEST.MF");
		IDocumentationManagerProvider provider = mock(IDocumentationManagerProvider.class);

		XMLScriptObjectAdapterLoader.loadDocumentationForPlugins(pluginManager, provider);

		verify(provider, never()).fromXML(any(InputStream.class), any());
	}
}
