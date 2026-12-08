package com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils;

import java.io.IOException;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.jobs.Job;

import com.servoy.eclipse.ngclient.ui.IRunNPMCommand;

/**
 * What RunNPMCommand and RunPNPMCommand have in common, so one set of scenarios
 * can run against both.
 */
public interface ScriptedCommand extends IRunNPMCommand {
	void runCommand(IProgressMonitor monitor) throws IOException, InterruptedException;

	IStatus runInWorkspace(IProgressMonitor monitor) throws CoreException;

	int getExitCode();

	void setNextJob(Job nextJob);

	boolean belongsTo(Object family);

	/** Runs the cancel handling of the job on the calling thread. */
	void cancelNow();
}
