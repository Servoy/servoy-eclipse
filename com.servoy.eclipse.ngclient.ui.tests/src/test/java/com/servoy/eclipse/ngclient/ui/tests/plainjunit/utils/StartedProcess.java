package com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils;

import java.io.File;
import java.util.List;
import java.util.Map;

/**
 * What a run command handed to the {@link ProcessBuilder} when it started a
 * process.
 */
public record StartedProcess(List<String> command, Map<String, String> environment, File directory) {
}
