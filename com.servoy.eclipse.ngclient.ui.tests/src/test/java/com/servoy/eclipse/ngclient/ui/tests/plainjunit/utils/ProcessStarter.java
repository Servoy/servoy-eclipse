package com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils;

import java.io.IOException;

/**
 * Scripts what {@code startProcess(ProcessBuilder)} of the RunNPMCommand /
 * RunPNPMCommand test subclasses returns.
 */
@FunctionalInterface
public interface ProcessStarter {
	Process start(ProcessBuilder builder) throws IOException;
}
