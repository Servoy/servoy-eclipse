package com.servoy.eclipse.exporter.setuppipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import org.eclipse.jface.action.IAction;
import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.views.solutionexplorer.actions.OpenWizardAction;
import com.servoy.j2db.persistence.SolutionMetaData;

class SetupPipelineProviderTest
{
	private static IAction exportActionFor(ServoyProject project)
	{
		IServoyModel model = mock(IServoyModel.class);
		when(model.getActiveProject()).thenReturn(project);
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class);
			MockedStatic<AbstractUIPlugin> ui = mockStatic(AbstractUIPlugin.class))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
			ui.when(() -> AbstractUIPlugin.imageDescriptorFromPlugin(anyString(), anyString())).thenReturn(null);
			return new SetupPipelineProvider().getExportAction();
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
	@ValueSource(ints = { SolutionMetaData.SOLUTION, SolutionMetaData.SMART_CLIENT_ONLY, SolutionMetaData.WEB_CLIENT_ONLY, SolutionMetaData.NG_CLIENT_ONLY,
		SolutionMetaData.SERVICE })
	void exportableSolutionTypesGiveSetupPipelineAction(int solutionType)
	{
		IAction action = exportActionFor(projectOfType(solutionType));
		assertInstanceOf(OpenWizardAction.class, action);
		assertEquals("Setup Pipeline", action.getText());
	}

	@ParameterizedTest
	@ValueSource(ints = { SolutionMetaData.MODULE, SolutionMetaData.LOGIN_SOLUTION, SolutionMetaData.AUTHENTICATOR, SolutionMetaData.NG_MODULE,
		SolutionMetaData.MCP_SERVICE })
	void otherSolutionTypesGiveNoAction(int solutionType)
	{
		assertNull(exportActionFor(projectOfType(solutionType)));
	}
}
