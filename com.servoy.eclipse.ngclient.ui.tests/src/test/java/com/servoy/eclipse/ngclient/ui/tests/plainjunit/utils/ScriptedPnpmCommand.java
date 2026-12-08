package com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils;

import java.io.File;
import java.io.IOException;
import java.util.List;

import com.servoy.eclipse.ngclient.ui.RunPNPMCommand;

/**
 * A {@link RunPNPMCommand} whose processes are supplied by a
 * {@link ProcessStarter}.
 */
public class ScriptedPnpmCommand extends RunPNPMCommand implements ScriptedCommand {
	private final ProcessStarter starter;

	public ScriptedPnpmCommand(File pnpm, File node, File project, List<String> args, ProcessStarter starter) {
		super(pnpm, node, project, args);
		this.starter = starter;
	}

	public ScriptedPnpmCommand(String family, File pnpm, File node, File project, List<String> args,
			ProcessStarter starter) {
		super(family, pnpm, node, project, args);
		this.starter = starter;
	}

	@Override
	protected Process startProcess(ProcessBuilder builder) throws IOException {
		return starter.start(builder);
	}

	@Override
	public void cancelNow() {
		canceling();
	}
}
