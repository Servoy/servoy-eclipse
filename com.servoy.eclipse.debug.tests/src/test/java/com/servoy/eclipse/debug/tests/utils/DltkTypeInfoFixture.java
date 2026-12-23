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
package com.servoy.eclipse.debug.tests.utils;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;

import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.IContributor;
import org.eclipse.core.runtime.IExtensionRegistry;
import org.eclipse.core.runtime.Platform;
import org.eclipse.dltk.javascript.core.Types;
import org.eclipse.dltk.javascript.typeinfo.RTypes;
import org.eclipse.dltk.javascript.typeinfo.model.TypeInfoModelLoader;
import org.eclipse.dltk.javascript.typeinfo.model.TypeInfoModelPackage;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.URIConverter;
import org.mockito.MockedStatic;

/**
 * Loads, once per JVM, what the DLTK JavaScript type system and {@code TypeCreator} read in their static initializers when
 * they run inside OSGi: the builtin type models (Object, String, Array, ...) that DLTK finds through its
 * {@code org.eclipse.dltk.javascript.core.typeinfo} extension point, and the Servoy UI icons. Outside OSGi there is no
 * extension registry and no preference location, so without this {@link Types}, {@link RTypes} and {@code TypeCreator} fail
 * to initialize and stay unusable for the rest of the JVM.
 * <p>
 * Call {@link #ensureLoaded()} from a {@code @BeforeAll} of every test class that uses DLTK types, before any of them is
 * touched.
 */
public final class DltkTypeInfoFixture
{
	private static final String DLTK_JS_CORE = "org.eclipse.dltk.javascript.core";
	private static final String BUILTIN_MODEL = "resources/native-references.xml";

	private static boolean loaded;

	private DltkTypeInfoFixture()
	{
	}

	public static synchronized void ensureLoaded()
	{
		if (loaded) return;
		// registers the typeinfo EMF package, so the model files can be parsed
		TypeInfoModelPackage.eINSTANCE.getNsURI();
		URL builtin = builtinModelOfDltk();
		String url = builtin.toString();
		URIConverter.URI_MAP.put(URI.createURI("platform:/plugin/" + DLTK_JS_CORE + "/"),
			URI.createURI(url.substring(0, url.length() - BUILTIN_MODEL.length())));

		IConfigurationElement[] models = new IConfigurationElement[] { //
			model(BUILTIN_MODEL, "http://www.eclipse.org/dltk/javascript/typeinfo/builtin.xml"), //
			model("resources/functions.xml", "http://www.eclipse.org/dltk/javascript/typeinfo/functions.xml") };
		IExtensionRegistry registry = mock(IExtensionRegistry.class);
		doReturn(models).when(registry).getConfigurationElementsFor(anyString());
		try (MockedStatic<Platform> platform = mockStatic(Platform.class))
		{
			platform.when(Platform::getExtensionRegistry).thenReturn(registry);
			if (TypeInfoModelLoader.getInstance().getType("Array") == null)
			{
				throw new IllegalStateException("the DLTK builtin type models could not be loaded");
			}
			RTypes.any();
		}
		try (MockedStatic<com.servoy.eclipse.ui.Activator> ui = mockStatic(com.servoy.eclipse.ui.Activator.class))
		{
			// TypeCreator loads its icons in its static initializer; without a workbench they stay null
			Class.forName("com.servoy.eclipse.debug.script.TypeCreator", true, DltkTypeInfoFixture.class.getClassLoader());
		}
		catch (ClassNotFoundException e)
		{
			throw new IllegalStateException(e);
		}
		loaded = true;
	}

	/**
	 * The builtin model inside the jar (or bin folder) that holds {@link TypeInfoModelLoader} itself, so that another
	 * {@code resources/native-references.xml} earlier on a flat test classpath cannot be picked up instead.
	 */
	private static URL builtinModelOfDltk()
	{
		try
		{
			URL location = TypeInfoModelLoader.class.getProtectionDomain().getCodeSource().getLocation();
			URL builtin;
			if (location.getPath().endsWith(".jar"))
			{
				builtin = new URL("jar:" + location + "!/" + BUILTIN_MODEL);
			}
			else
			{
				builtin = new URL(location, BUILTIN_MODEL);
				// org.eclipse.dltk.javascript.core open as a workspace project: its classes are in bin/, its resources in the project root
				URL inProjectRoot = new URL(location, "../" + BUILTIN_MODEL);
				if (!exists(builtin) && exists(inProjectRoot)) builtin = inProjectRoot;
			}
			try (InputStream in = builtin.openStream())
			{
				return builtin;
			}
		}
		catch (IOException | RuntimeException e)
		{
			throw new IllegalStateException(BUILTIN_MODEL + " of " + DLTK_JS_CORE + " is not next to " + TypeInfoModelLoader.class.getName(), e);
		}
	}

	private static boolean exists(URL url)
	{
		try (InputStream in = url.openStream())
		{
			return true;
		}
		catch (IOException e)
		{
			return false;
		}
	}

	private static IConfigurationElement model(String resource, String uri)
	{
		IContributor contributor = mock(IContributor.class);
		doReturn(DLTK_JS_CORE).when(contributor).getName();
		IConfigurationElement element = mock(IConfigurationElement.class);
		doReturn(contributor).when(element).getContributor();
		doReturn("model").when(element).getName();
		doReturn(resource).when(element).getAttribute("resource");
		doReturn(uri).when(element).getAttribute("uri");
		return element;
	}
}
