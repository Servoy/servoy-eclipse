package com.servoy.eclipse.exporter.ngdesktop.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.eclipse.jface.action.IAction;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.jface.resource.ResourceLocator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import com.servoy.eclipse.exporter.ngdesktop.Activator;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.views.solutionexplorer.actions.OpenWizardAction;
import com.servoy.j2db.persistence.SolutionMetaData;

class NGDesktopExporterProviderTest
{
	private final ImageDescriptor icon = mock(ImageDescriptor.class);

	private IAction exportActionFor(ServoyProject project)
	{
		IServoyModel model = mock(IServoyModel.class);
		when(model.getActiveProject()).thenReturn(project);
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class);
			MockedStatic<ResourceLocator> locator = mockStatic(ResourceLocator.class))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
			locator.when(() -> ResourceLocator.imageDescriptorFromBundle(anyString(), anyString())).thenReturn(Optional.empty());
			locator.when(() -> ResourceLocator.imageDescriptorFromBundle(Activator.PLUGIN_ID, "$nl$/icons/ng_export.png")).thenReturn(Optional.of(icon));
			return new NGDesktopExporterProvider().getExportAction();
		}
	}

	private static ServoyProject projectOfType(int solutionType)
	{
		ServoyProject project = mock(ServoyProject.class);
		SolutionMetaData metaData = mock(SolutionMetaData.class);
		when(metaData.getSolutionType()).thenReturn(solutionType);
		when(project.getSolutionMetaData()).thenReturn(metaData);
		return project;
	}

	@Test
	void noActiveProjectGivesNoAction()
	{
		assertNull(exportActionFor(null));
	}

	@ParameterizedTest
	@ValueSource(ints = { SolutionMetaData.SOLUTION, SolutionMetaData.NG_CLIENT_ONLY })
	void ngSolutionTypesGiveTheExportAction(int solutionType)
	{
		IAction action = exportActionFor(projectOfType(solutionType));

		OpenWizardAction wizardAction = assertInstanceOf(OpenWizardAction.class, action);
		assertAll(
			() -> assertEquals("NG Desktop Export", wizardAction.getText()),
			() -> assertEquals("NG Desktop Export", wizardAction.getToolTipText()),
			() -> assertSame(icon, wizardAction.getImageDescriptor(), "the bundle's ng_export icon is used"));
	}

	@ParameterizedTest
	@ValueSource(ints = { SolutionMetaData.MODULE, SolutionMetaData.SMART_CLIENT_ONLY, SolutionMetaData.WEB_CLIENT_ONLY, SolutionMetaData.LOGIN_SOLUTION, SolutionMetaData.AUTHENTICATOR, SolutionMetaData.NG_MODULE, SolutionMetaData.SERVICE, SolutionMetaData.MCP_SERVICE })
	void otherSolutionTypesGiveNoAction(int solutionType)
	{
		assertNull(exportActionFor(projectOfType(solutionType)));
	}
}
