package com.servoy.eclipse.exporter.apps.common;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import org.eclipse.core.resources.IResourceChangeListener;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.ResourcesPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.model.IFormComponentListener;

class ExportServoyModelTest
{
	private MockedStatic<ResourcesPlugin> resources;

	@BeforeEach
	void mockWorkspace()
	{
		resources = org.mockito.Mockito.mockStatic(ResourcesPlugin.class);
		IWorkspace workspace = mock(IWorkspace.class);
		org.eclipse.core.resources.IWorkspaceRoot root = mock(org.eclipse.core.resources.IWorkspaceRoot.class);
		org.mockito.Mockito.when(root.getProjects()).thenReturn(new org.eclipse.core.resources.IProject[0]);
		org.mockito.Mockito.when(workspace.getRoot()).thenReturn(root);
		resources.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);
	}

	@AfterEach
	void closeWorkspaceMock()
	{
		resources.close();
	}

	@Test
	void listenerRegistrationsAreIgnored()
	{
		ExportServoyModel model = new ExportServoyModel();
		IResourceChangeListener resourceListener = mock(IResourceChangeListener.class);
		IFormComponentListener formListener = mock(IFormComponentListener.class);

		model.addResourceChangeListener(resourceListener);
		model.addResourceChangeListener(resourceListener, 5);
		model.removeResourceChangeListener(resourceListener);
		model.addFormComponentListener(formListener);
		model.fireFormComponentChanged();
		model.removeFormComponentListener(formListener);

		verifyNoInteractions(resourceListener, formListener);
	}

}
