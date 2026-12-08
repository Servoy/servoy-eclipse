package com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils;

import java.io.File;
import java.io.IOException;
import java.util.List;

import com.servoy.eclipse.ngclient.ui.RunNPMCommand;

/**
 * A {@link RunNPMCommand} whose process is supplied by a
 * {@link ProcessStarter}.
 */
public class ScriptedNpmCommand extends RunNPMCommand implements ScriptedCommand {
	private final ProcessStarter starter;

	public ScriptedNpmCommand(File node, File npm, File project, List<String> args, ProcessStarter starter) {
		super(node, npm, project, args);
		this.starter = starter;
	}

	public ScriptedNpmCommand(String family, File node, File npm, File project, List<String> args,
			ProcessStarter starter) {
		super(family, node, npm, project, args);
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
