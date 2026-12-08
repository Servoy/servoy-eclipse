package com.servoy.eclipse.ngclient.startup.resourceprovider.plainjunit;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.File;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.sablo.specification.Package.IPackageReader;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebServiceSpecProvider;

import com.servoy.eclipse.ngclient.startup.resourceprovider.ResourceProvider;

class ResourceProviderReaderNameTest
{
	@TempDir
	File tempDir;

	private MockedStatic<WebComponentSpecProvider> componentProviderStatic;
	private MockedStatic<WebServiceSpecProvider> serviceProviderStatic;

	@BeforeEach
	void setUp()
	{
		componentProviderStatic = mockStatic(WebComponentSpecProvider.class);
		serviceProviderStatic = mockStatic(WebServiceSpecProvider.class);
		componentProviderStatic.when(WebComponentSpecProvider::getInstance).thenReturn(mock(WebComponentSpecProvider.class));
		serviceProviderStatic.when(WebServiceSpecProvider::getInstance).thenReturn(mock(WebServiceSpecProvider.class));
	}

	@AfterEach
	void tearDown()
	{
		ResourceProvider.setPackages(List.of());
		serviceProviderStatic.close();
		componentProviderStatic.close();
	}

	/**
	 * A reader without a package name is filed under the file name of its getName() without directory and zip/jar
	 * extension. updatePackageResources removes by getPackageName(), so the reader is only found (and removed) when that
	 * file name is the key it was filed under; the reader reports no package name while being added and "foo" afterwards.
	 */
	@ParameterizedTest
	@ValueSource(strings = { "dir/sub/foo.zip", "dir\\sub\\foo.JAR", "foo" })
	void readerWithoutPackageNameIsFiledUnderItsFileName(String readerName)
	{
		File resource = new File(tempDir, "foo.zip");
		IPackageReader reader = mock(IPackageReader.class);
		when(reader.getPackageName()).thenReturn(null, "foo");
		when(reader.getName()).thenReturn(readerName);
		when(reader.getPackageType()).thenReturn(IPackageReader.WEB_COMPONENT);
		when(reader.getResource()).thenReturn(resource);
		ResourceProvider.setPackages(List.of(List.of(reader)));

		ResourceProvider.updatePackageResources(List.of(reader), List.of(), List.of(), List.of());

		assertNull(ResourceProvider.getComponentPackageReader(resource));
	}
}
