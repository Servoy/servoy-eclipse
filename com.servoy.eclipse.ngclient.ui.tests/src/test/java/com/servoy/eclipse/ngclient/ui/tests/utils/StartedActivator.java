package com.servoy.eclipse.ngclient.ui.tests.utils;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;

import java.io.File;
import java.lang.reflect.Field;
import java.net.URL;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

import org.eclipse.core.runtime.IExtensionRegistry;
import org.eclipse.core.runtime.ILog;
import org.mockito.MockedStatic;
import org.osgi.framework.Bundle;

import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.ngclient.ui.Activator;

/**
 * A started {@link Activator} for plain tests: a spy (so the final Plugin accessors that need a running bundle can be
 * stubbed) whose log, state location and bundle are mocks / a temp folder, and that is the
 * {@link Activator#getInstance()} until {@link #close()}. Closing puts back the Activator singleton, the node
 * extraction guard, the replaceable suppliers and the system properties the Activator reads, and releases the static
 * mock of the {@link ServoyModelFinder} (which answers null unless the test stubs it).
 */
public final class StartedActivator implements AutoCloseable {
	private static final String[] PROPERTIES = { "servoy.ng2.target.folder", "servoy.nodePath", "servoy.npmPath",
			"servoy.pnpmPath", "servoy.jsRuntime" };

	public final Activator activator;
	public final ILog log = mock(ILog.class);
	public final Bundle bundle = mock(Bundle.class);
	public final com.servoy.eclipse.model.Activator modelActivator = mock(com.servoy.eclipse.model.Activator.class);
	public final MockedStatic<ServoyModelFinder> finder;

	private final boolean originalDisabled;
	private final Map<String, String> originalProperties = new HashMap<>();
	private final Supplier<File> originalStateLocation = Activator.stateLocationDirSupplier;
	private final BiFunction<String, String, URL> originalResourceLookup = Activator.bundleResourceLookup;
	private final Function<String, String> originalVersionLookup = Activator.bundleVersionLookup;
	private final Supplier<ILog> originalLogSupplier = Activator.extractionLogSupplier;
	private final Supplier<IExtensionRegistry> originalRegistrySupplier = Activator.extensionRegistrySupplier;
	private final BooleanSupplier originalPnpmMode = Activator.pnpmModeSupplier;

	/**
	 * @param ng2TargetFolder the value of servoy.ng2.target.folder while starting, or null for none
	 */
	public StartedActivator(Path stateDir, String ng2TargetFolder) throws Exception {
		originalDisabled = Activator.isNodeExtractionAndTitaniumBuildDisabled();
		for (String property : PROPERTIES) {
			originalProperties.put(property, System.getProperty(property));
			System.clearProperty(property);
		}
		if (ng2TargetFolder != null)
			System.setProperty("servoy.ng2.target.folder", ng2TargetFolder);

		activator = spy(new Activator());
		doReturn(log).when(activator).getLog();
		doReturn(new org.eclipse.core.runtime.Path(stateDir.toString())).when(activator).getStateLocation();
		doReturn(bundle).when(activator).getBundle();
		try (MockedStatic<com.servoy.eclipse.model.Activator> model = mockStatic(
				com.servoy.eclipse.model.Activator.class)) {
			model.when(com.servoy.eclipse.model.Activator::getDefault).thenReturn(modelActivator);
			activator.start(null);
		}
		finder = mockStatic(ServoyModelFinder.class);
	}

	public void setProperty(String name, String value) {
		System.setProperty(name, value);
	}

	/**
	 * Turns the node extraction guard off without starting an extraction (the switch from on to off normally extracts and
	 * waits on the current instance, so a plain mock is the instance while it is switched).
	 */
	public void allowExtraction() {
		if (Activator.isNodeExtractionAndTitaniumBuildDisabled()) {
			setInstance(mock(Activator.class));
			Activator.setNodeExtractionAndTitaniumBuildDisabled(false);
			setInstance(activator);
		}
		assertFalse(Activator.isNodeExtractionAndTitaniumBuildDisabled());
	}

	/** Turns the node extraction guard on (nothing is extracted by that). */
	public void disableExtraction() {
		Activator.setNodeExtractionAndTitaniumBuildDisabled(true);
	}

	@Override
	public void close() {
		try {
			if (Activator.isNodeExtractionAndTitaniumBuildDisabled() != originalDisabled) {
				if (originalDisabled) {
					Activator.setNodeExtractionAndTitaniumBuildDisabled(true);
				} else {
					// switching the guard off starts and waits for the extraction of the current instance: hand
					// that to a plain mock so nothing is extracted and nothing blocks
					setInstance(mock(Activator.class));
					Activator.setNodeExtractionAndTitaniumBuildDisabled(false);
				}
			}
		} finally {
			finder.close();
			setInstance(null);
			Activator.stateLocationDirSupplier = originalStateLocation;
			Activator.bundleResourceLookup = originalResourceLookup;
			Activator.bundleVersionLookup = originalVersionLookup;
			Activator.extractionLogSupplier = originalLogSupplier;
			Activator.extensionRegistrySupplier = originalRegistrySupplier;
			Activator.pnpmModeSupplier = originalPnpmMode;
			originalProperties.forEach((name, value) -> {
				if (value == null)
					System.clearProperty(name);
				else
					System.setProperty(name, value);
			});
		}
	}

	/**
	 * Reflection is the last resort here: Activator#start (Activator.java, first statement) stores 'this' in the private
	 * static field 'plugin' and no public API ever clears it or replaces it again (stop() leaves it alone), while a stale
	 * instance would leak into every later test that expects Activator.getInstance() to be null.
	 */
	private static void setInstance(Activator instance) {
		try {
			Field field = Activator.class.getDeclaredField("plugin");
			field.setAccessible(true);
			field.set(null, instance);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}
}
