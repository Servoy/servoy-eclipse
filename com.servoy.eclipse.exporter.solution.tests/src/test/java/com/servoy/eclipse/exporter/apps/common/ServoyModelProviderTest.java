package com.servoy.eclipse.exporter.apps.common;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.ResourcesPlugin;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.model.Activator;
import com.servoy.eclipse.model.DesignApplication;

class ServoyModelProviderTest
{
	@Test
	void modelIsCreatedOnceAndSharedByInstanceAndStaticAccess()
	{
		try (MockedStatic<ResourcesPlugin> resources = mockStatic(ResourcesPlugin.class))
		{
			resources.when(ResourcesPlugin::getWorkspace).thenReturn(mock(IWorkspace.class));
			ExportServoyModel first = ServoyModelProvider.getModel();

			assertSame(first, ServoyModelProvider.getModel());
			assertSame(first, new ServoyModelProvider().getServoyModel());
		}
	}

	@Test
	void serviceProviderIsTheDesignClientOfTheModelBundle()
	{
		DesignApplication designClient = mock(DesignApplication.class);
		Activator activator = mock(Activator.class);
		when(activator.getDesignClient()).thenReturn(designClient);
		try (MockedStatic<Activator> mocked = mockStatic(Activator.class))
		{
			mocked.when(Activator::getDefault).thenReturn(activator);

			assertSame(designClient, new ServoyModelProvider().getServiceProvider());
		}
	}
}
