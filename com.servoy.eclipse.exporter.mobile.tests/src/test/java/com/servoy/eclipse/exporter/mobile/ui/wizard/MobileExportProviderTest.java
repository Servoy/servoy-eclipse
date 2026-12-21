package com.servoy.eclipse.exporter.mobile.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;

import java.util.List;

import org.eclipse.jface.action.IAction;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import com.servoy.eclipse.exporter.mobile.Activator;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.views.solutionexplorer.actions.OpenWizardAction;
import com.servoy.j2db.persistence.SolutionMetaData;

/**
 * The export action of the mobile export provider, with the model finder, the plugin image lookup and the wizard action mocked.
 */
class MobileExportProviderTest
{
	private MockedStatic<ServoyModelFinder> finder;
	private MockedStatic<AbstractUIPlugin> uiPlugin;
	private final IServoyModel model = mock(IServoyModel.class);
	private final ImageDescriptor icon = mock(ImageDescriptor.class);

	@BeforeEach
	void setUp()
	{
		finder = mockStatic(ServoyModelFinder.class);
		finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		uiPlugin = mockStatic(AbstractUIPlugin.class);
		uiPlugin.when(() -> AbstractUIPlugin.imageDescriptorFromPlugin(Activator.PLUGIN_ID, "icons/mobile.png")).thenReturn(icon);
	}

	@AfterEach
	void tearDown()
	{
		uiPlugin.close();
		finder.close();
	}

	private void activeSolutionOfType(int solutionType)
	{
		ServoyProject project = mock(ServoyProject.class);
		SolutionMetaData metaData = mock(SolutionMetaData.class);
		doReturn(Integer.valueOf(solutionType)).when(metaData).getSolutionType();
		doReturn(metaData).when(project).getSolutionMetaData();
		doReturn(project).when(model).getActiveProject();
	}

	@Test
	void mobileSolutionGetsTheMobileExportWizardAction()
	{
		activeSolutionOfType(SolutionMetaData.MOBILE);
		try (MockedConstruction<OpenWizardAction> actions = mockConstruction(OpenWizardAction.class,
			(action, context) -> assertEquals(List.of(ExportMobileWizard.class, icon, "Mobile Export"), context.arguments())))
		{
			IAction action = new MobileExportProvider().getExportAction();

			assertAll(() -> assertEquals(1, actions.constructed().size()), () -> assertSame(actions.constructed().get(0), action));
		}
	}

	@Test
	void otherSolutionTypeHasNoAction()
	{
		activeSolutionOfType(SolutionMetaData.NG_CLIENT_ONLY);
		try (MockedConstruction<OpenWizardAction> actions = mockConstruction(OpenWizardAction.class))
		{
			assertAll(() -> assertNull(new MobileExportProvider().getExportAction()), () -> assertEquals(0, actions.constructed().size()));
		}
	}

	@Test
	void noActiveProjectHasNoAction()
	{
		try (MockedConstruction<OpenWizardAction> actions = mockConstruction(OpenWizardAction.class))
		{
			assertAll(() -> assertNull(new MobileExportProvider().getExportAction()), () -> assertEquals(0, actions.constructed().size()));
		}
	}
}
