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

package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;

import org.eclipse.core.runtime.NullProgressMonitor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import com.servoy.eclipse.model.ING2WarExportModel;
import com.servoy.eclipse.model.war.exporter.ITiNGExportModel;
import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.NodeFolderCreatorJob;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener;
import com.servoy.eclipse.ngclient.ui.tests.utils.ProjectFiles;

/**
 * SVY-21834 - the real (not construction mocked) production build job created
 * by exportNG2ToWar, with the build switched off for automated runs: the job
 * returns CANCEL immediately, which keeps the old behaviour of the export (the
 * existing build output is packaged).
 */
class WebPackagesListenerDisabledBuildTest {
	@TempDir
	File tmp;

	@Test
	void anExportWithADisabledBuildPackagesTheExistingOutput() throws IOException {
		Activator activator = mock(Activator.class);
		when(activator.getMainTargetFolder()).thenReturn(tmp);
		ProjectFiles.write(tmp, "sol_dist/dist/app/browser/index.html", "<html>old build</html>");
		ProjectFiles.write(tmp, "sol_dist/dist/app/browser/main.js", "old main");
		ITiNGExportModel war = mock(ITiNGExportModel.class);
		when(war.exportNG2Mode()).thenReturn("dev");
		ING2WarExportModel model = mock(ING2WarExportModel.class);
		when(model.getSolutionName()).thenReturn("sol");
		when(model.getModel()).thenReturn(war);
		when(model.getProgressMonitor()).thenReturn(new NullProgressMonitor());
		File exportLocation = new File(tmp, "war");
		when(model.getExportLocation()).thenReturn(exportLocation);

		try (MockedStatic<Activator> activatorStatic = mockStatic(Activator.class, CALLS_REAL_METHODS);
				MockedConstruction<NodeFolderCreatorJob> nodeJobs = mockConstruction(NodeFolderCreatorJob.class)) {
			activatorStatic.when(Activator::getInstance).thenReturn(activator);
			activatorStatic.when(Activator::isNodeExtractionAndTitaniumBuildDisabled).thenReturn(Boolean.TRUE);

			WebPackagesListener.exportNG2ToWar(model);

			assertEquals(1, nodeJobs.constructed().size());
		}

		assertEquals("old main", ProjectFiles.read(exportLocation, "main.js"));
		assertEquals("<html>old build</html>", ProjectFiles.read(exportLocation, "WEB-INF/angular-index.html"));
	}
}
