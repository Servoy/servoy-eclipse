package com.servoy.eclipse.ngclient.ui;

import java.util.List;

import com.servoy.eclipse.ngclient.ui.tests.utils.ProcessStarter;
import com.servoy.eclipse.ngclient.ui.tests.utils.ScriptedCommand;
import com.servoy.eclipse.ngclient.ui.tests.utils.ScriptedNpmCommand;

class RunNpmCommandScenariosTest extends AbstractRunCommandScenarios {
	@Override
	protected ScriptedCommand create(String family, List<String> args, ProcessStarter starter) {
		if (family == null)
			return new ScriptedNpmCommand(node, npmCli, project.toFile(), args, starter);
		return new ScriptedNpmCommand(family, node, npmCli, project.toFile(), args, starter);
	}

	@Override
	protected boolean ngBuildRunning() {
		return RunNPMCommand.isNGBuildRunning();
	}
}
