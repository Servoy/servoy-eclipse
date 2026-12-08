package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import java.util.List;

import com.servoy.eclipse.ngclient.ui.RunPNPMCommand;
import com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils.AbstractRunCommandScenarios;
import com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils.ProcessStarter;
import com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils.ScriptedCommand;
import com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils.ScriptedPnpmCommand;

class RunPnpmCommandScenariosTest extends AbstractRunCommandScenarios {
	@Override
	protected ScriptedCommand create(String family, List<String> args, ProcessStarter starter) {
		if (family == null)
			return new ScriptedPnpmCommand(pnpm, node, project.toFile(), args, starter);
		return new ScriptedPnpmCommand(family, pnpm, node, project.toFile(), args, starter);
	}

	@Override
	protected boolean ngBuildRunning() {
		return RunPNPMCommand.isNGBuildRunning();
	}
}
