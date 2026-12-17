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
package com.servoy.eclipse.jsunit.scriptunit;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;

import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.Status;
import org.eclipse.debug.core.ILaunch;
import org.eclipse.debug.core.ILaunchConfiguration;
import org.eclipse.dltk.core.IModelElement;
import org.eclipse.dltk.core.IScriptProject;
import org.eclipse.dltk.core.ISourceModule;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;

class JSUnitTestingEngineTest
{
	private final JSUnitTestingEngine engine = new JSUnitTestingEngine();

	@Test
	void scriptsCannotBeRunAsTestsDirectly() throws Exception
	{
		assertSame(Status.CANCEL_STATUS, engine.validateContainer(mock(IModelElement.class)));
		assertSame(Status.CANCEL_STATUS, engine.validateSourceModule(mock(ISourceModule.class)));
		assertNull(engine.getMainScriptPath(mock(ILaunchConfiguration.class), null));
		assertNull(engine.getAdapter(Object.class));
	}

	@Test
	void configureLaunchNeedsNoInterpreter() throws Exception
	{
		ILaunchConfiguration configuration = mock(ILaunchConfiguration.class);
		ILaunch launch = mock(ILaunch.class);
		engine.configureLaunch(null, configuration, launch);
		verifyNoInteractions(configuration, launch);
	}

	@Test
	void testRunnerUIIsTheJSUnitOneForTheProject()
	{
		IScriptProject project = mock(IScriptProject.class);
		ServoyModelManager.setModelForTests(mock(IDeveloperServoyModel.class));
		try (MockedStatic<Platform> platform = mockStatic(Platform.class))
		{
			platform.when(Platform::getOS).thenReturn(Platform.OS_LINUX);
			JSUnitTestRunnerUI ui = assertInstanceOf(JSUnitTestRunnerUI.class, engine.getTestRunnerUI(project, mock(ILaunchConfiguration.class)));
			assertSame(engine, ui.getTestingEngine());
			assertSame(project, ui.getProject());
		}
		finally
		{
			ServoyModelManager.setModelForTests(null);
		}
	}
}
