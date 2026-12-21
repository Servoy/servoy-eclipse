package com.servoy.eclipse.exporter.mobile.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;

import org.eclipse.jface.dialogs.DialogSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.Activator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * The mobile client start handler with the UI plugin (whose dialog settings the handler class reads when it is loaded), the Servoy model
 * and the application server mocked. execute only schedules a job, which is not run here.
 */
class StartMobileClientHandlerTest
{
	private MockedStatic<Activator> activator;
	private MockedStatic<ApplicationServerRegistry> registry;
	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);

	@BeforeEach
	void setUp()
	{
		activator = mockStatic(Activator.class);
		Activator plugin = mock(Activator.class);
		activator.when(Activator::getDefault).thenReturn(plugin);
		doReturn(new DialogSettings("workbench")).when(plugin).getDialogSettings();
		IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
		doReturn(Integer.valueOf(8183)).when(appServer).getWebServerPort();
		registry = mockStatic(ApplicationServerRegistry.class);
		registry.when(ApplicationServerRegistry::get).thenReturn(appServer);
		ServoyProject project = mock(ServoyProject.class);
		Solution solution = mock(Solution.class);
		doReturn("mobileSol").when(solution).getName();
		doReturn(solution).when(project).getSolution();
		doReturn(project).when(model).getActiveProject();
		ServoyModelManager.setModelForTests(model);
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
		registry.close();
		activator.close();
	}

	@Test
	void defaultApplicationUrlIsTheWarOfTheActiveSolutionOnTheLocalWebServer()
	{
		assertEquals("http://localhost:8183/mobileSol/index.html", StartMobileClientHandler.getDefaultApplicationURL());
	}

	@Test
	void handlerListensToActiveProjectChanges()
	{
		StartMobileClientHandler handler = new StartMobileClientHandler();

		verify(model).addActiveProjectListener(handler);
	}
}
