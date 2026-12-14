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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.IExtension;
import org.eclipse.core.runtime.IExtensionPoint;
import org.eclipse.core.runtime.IExtensionRegistry;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.Status;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.doc.IDocumentationManagerProvider;
import com.servoy.j2db.ClientVersion;

/**
 * The parts of the core plugin's activator that find the plugins contributed to its extension points and that read the version of the
 * application server; the extension registry is a mock.
 */
class ActivatorTest
{
	private static final String EXTENSION_ID = "com.servoy.eclipse.core.test";

	private MockedStatic<Platform> platform;
	private final IExtensionRegistry registry = mock(IExtensionRegistry.class);
	private final Activator activator = new Activator();

	@TempDir
	Path appServer;

	@BeforeEach
	void setUp()
	{
		platform = mockStatic(Platform.class);
		platform.when(Platform::getExtensionRegistry).thenReturn(registry);
	}

	@AfterEach
	void tearDown()
	{
		platform.close();
	}

	/** the extension point with one extension per array of configuration elements */
	private void extensionPoint(String id, IConfigurationElement[]... extensions)
	{
		IExtension[] all = new IExtension[extensions.length];
		for (int i = 0; i < extensions.length; i++)
		{
			all[i] = mock(IExtension.class);
			when(all[i].getConfigurationElements()).thenReturn(extensions[i]);
		}
		IExtensionPoint point = mock(IExtensionPoint.class);
		when(point.getExtensions()).thenReturn(all);
		when(registry.getExtensionPoint(id)).thenReturn(point);
	}

	private static IConfigurationElement creating(Object extension) throws CoreException
	{
		IConfigurationElement element = mock(IConfigurationElement.class);
		when(element.createExecutableExtension("class")).thenReturn(extension);
		return element;
	}

	// ---- createExtensionPoint ----

	@Test
	void theClassOfTheFirstContributionIsCreated() throws Exception
	{
		Object first = new Object();
		IConfigurationElement other = creating(new Object());
		extensionPoint(EXTENSION_ID, new IConfigurationElement[] { creating(first), other }, new IConfigurationElement[] { creating(new Object()) });

		assertSame(first, activator.createExtensionPoint(EXTENSION_ID));
		verify(other, times(0)).createExecutableExtension("class");
	}

	@Test
	void anExtensionPointWithoutAUsableContributionGivesNothing() throws Exception
	{
		extensionPoint(EXTENSION_ID);
		assertNull(activator.createExtensionPoint(EXTENSION_ID), "no extension");

		extensionPoint(EXTENSION_ID, new IConfigurationElement[0]);
		assertNull(activator.createExtensionPoint(EXTENSION_ID), "an extension without elements");

		IConfigurationElement failing = mock(IConfigurationElement.class);
		when(failing.createExecutableExtension("class")).thenThrow(new CoreException(Status.error("no such class")));
		extensionPoint(EXTENSION_ID, new IConfigurationElement[] { failing });
		assertNull(activator.createExtensionPoint(EXTENSION_ID), "the class cannot be created");
	}

	// ---- getDocumentationManagerProvider ----

	@Test
	void theDocumentationManagerProviderIsCreatedOnceFromItsExtensionPoint() throws Exception
	{
		IDocumentationManagerProvider provider = mock(IDocumentationManagerProvider.class);
		IConfigurationElement element = creating(provider);
		extensionPoint(IDocumentationManagerProvider.EXTENSION_ID, new IConfigurationElement[] { element, creating(new Object()) },
			new IConfigurationElement[0]);

		assertSame(provider, activator.getDocumentationManagerProvider());
		assertSame(provider, activator.getDocumentationManagerProvider());

		verify(element, times(1)).createExecutableExtension("class");
	}

	@Test
	void withoutAUsableDocumentationPluginThereIsNoProviderAndItIsLookedUpAgain() throws Exception
	{
		extensionPoint(IDocumentationManagerProvider.EXTENSION_ID);
		assertNull(activator.getDocumentationManagerProvider(), "no extension");

		extensionPoint(IDocumentationManagerProvider.EXTENSION_ID, new IConfigurationElement[0]);
		assertNull(activator.getDocumentationManagerProvider(), "an extension without elements");

		IConfigurationElement failing = mock(IConfigurationElement.class);
		when(failing.createExecutableExtension("class")).thenThrow(new CoreException(Status.error("no such class")));
		extensionPoint(IDocumentationManagerProvider.EXTENSION_ID, new IConfigurationElement[] { failing });
		assertNull(activator.getDocumentationManagerProvider(), "the class cannot be created");

		IDocumentationManagerProvider provider = mock(IDocumentationManagerProvider.class);
		extensionPoint(IDocumentationManagerProvider.EXTENSION_ID, new IConfigurationElement[] { creating(provider) });
		assertSame(provider, activator.getDocumentationManagerProvider(), "found once the plugin is there");
	}

	// ---- the version of the application server ----

	@Test
	void theVersionFileOfTheApplicationServerGivesItsVersion() throws Exception
	{
		Files.createDirectories(appServer.resolve("lib"));
		Files.writeString(appServer.resolve("lib/version.txt"), "2025", StandardCharsets.UTF_8);

		assertEquals(Integer.valueOf(2025), activator.readApplicationServerVersion(appServer.toString()));
	}

	@Test
	void aNewApplicationServerGetsTheVersionFileOfThisRelease() throws Exception
	{
		Files.createDirectories(appServer.resolve("lib"));

		assertNull(activator.readApplicationServerVersion(appServer.toString()), "nothing to compare with");

		assertEquals(Integer.toString(ClientVersion.getReleaseNumber()),
			Files.readString(appServer.resolve("lib/version.txt"), StandardCharsets.UTF_8));
	}

	@Test
	void anUnreadableVersionFileGivesNoVersion() throws Exception
	{
		Files.createDirectories(appServer.resolve("lib"));
		Files.writeString(appServer.resolve("lib/version.txt"), "not a number", StandardCharsets.UTF_8);

		assertNull(activator.readApplicationServerVersion(appServer.toString()));
		assertEquals("not a number", Files.readString(appServer.resolve("lib/version.txt"), StandardCharsets.UTF_8), "and is left alone");
	}
}
