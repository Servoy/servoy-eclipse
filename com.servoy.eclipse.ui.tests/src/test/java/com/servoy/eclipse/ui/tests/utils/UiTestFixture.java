/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2027 Servoy BV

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

package com.servoy.eclipse.ui.tests.utils;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.jface.dialogs.DialogSettings;
import org.eclipse.jface.dialogs.IDialogSettings;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.preference.PreferenceStore;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.PaletteData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.ISharedImages;
import org.eclipse.ui.IWorkbenchPreferenceConstants;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.PlatformUI;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.eclipse.ui.Activator;

/**
 * Shared setup for the unit tests of com.servoy.eclipse.ui that need the ui plugin, the Servoy model or a real SWT display, without
 * OSGi and without a workbench. Open it in {@code @BeforeEach} and close it in {@code @AfterEach}; closing restores every static it
 * replaced, so tests do not leak into each other.
 * <ul>
 * <li>a real {@link Display} of the test thread and a parent {@link Shell} ({@link #shell()}); never assert shell alpha: GTK without a
 * compositor (the Linux Jenkins agent) ignores it</li>
 * <li>the ui {@link Activator}: a Mockito mock installed with {@link Activator#setDefaultForTests(Activator)}; its images are 8x8 images
 * created in memory (one per name, disposed on close, so image identity works as with the real cache) and its dialog settings are a real
 * {@link DialogSettings}, its eclipse preferences an in-memory node ({@link TestPreferences}); the static image descriptor lookups are answered the same way</li>
 * <li>the Servoy model: a mock of {@link IDeveloperServoyModel} installed with {@link ServoyModelManager#setModelForTests}; stub it per
 * test</li>
 * <li>{@link PlatformUI}: a mocked workbench ({@link #workbench()}) with in-memory shared images, and a real in-memory preference store
 * as the workbench preference store</li>
 * <li>{@link ServoyLog}: mocked, so a test can verify what is logged ({@link #log()})</li>
 * <li>{@link MessageDialog}: mocked, so no modal dialog can block a test; openConfirm/openQuestion answer {@link #answerDialogs(boolean)},
 * and every call is recorded ({@link #dialogTitles()})</li>
 * </ul>
 */
public final class UiTestFixture implements AutoCloseable
{
	private final Display display;
	private final Shell shell;
	private final Activator activator;
	private final IDeveloperServoyModel model;
	private final DialogSettings dialogSettings = new DialogSettings("test");
	/** the plugin's instance preferences: an in-memory node (the real InstanceScope needs the OSGi preferences service) */
	private final IEclipsePreferences eclipsePreferences = TestPreferences.create();
	private final Map<String, Image> images = new HashMap<>();
	private final List<String> dialogTitles = new ArrayList<>();
	private final MockedStatic<Activator> activatorStatics;
	private final MockedStatic<ServoyLog> log;
	private final MockedStatic<MessageDialog> messageDialogs;
	private final MockedStatic<PlatformUI> platformUI;
	private final IWorkbench workbench = mock(IWorkbench.class);
	private final PreferenceStore workbenchPreferences = new PreferenceStore();
	private boolean dialogAnswer = true;

	public UiTestFixture()
	{
		display = Display.getDefault();
		shell = new Shell(display);

		activator = mock(Activator.class);
		doAnswer(invocation -> image(invocation.getArgument(0))).when(activator).loadImageFromBundle(anyString());
		doAnswer(invocation -> image(invocation.getArgument(0))).when(activator).loadImageFromBundle(anyString(), anyBoolean());
		doAnswer(invocation -> image(invocation.getArgument(0))).when(activator).loadImageFromOldLocation(anyString());
		doAnswer(invocation -> image(invocation.getArgument(0))).when(activator).loadImageFromOldLocation(anyString(), anyBoolean());
		doReturn(dialogSettings).when(activator).getDialogSettings();
		doReturn(eclipsePreferences).when(activator).getEclipsePreferences();
		Activator.setDefaultForTests(activator);

		// the static lookups of Activator go to the bundle (imageDescriptorFromPlugin): answer them in memory, keep the rest real
		activatorStatics = mockStatic(Activator.class, Mockito.CALLS_REAL_METHODS);
		activatorStatics.when(() -> Activator.loadImageDescriptorFromBundle(anyString())).thenAnswer(invocation -> imageDescriptor());
		activatorStatics.when(() -> Activator.loadImageDescriptorFromOldLocations(anyString())).thenAnswer(invocation -> imageDescriptor());
		activatorStatics.when(() -> Activator.loadDefaultImageDescriptorFromBundle(anyString())).thenAnswer(invocation -> imageDescriptor());
		activatorStatics.when(() -> Activator.getImageDescriptor(anyString())).thenAnswer(invocation -> imageDescriptor());

		// the workbench: its preference store (FilteredTree reads it) is a real in-memory store, its shared images are in-memory images
		ISharedImages sharedImages = mock(ISharedImages.class);
		doAnswer(invocation -> image("shared:" + invocation.getArgument(0))).when(sharedImages).getImage(anyString());
		doAnswer(invocation -> imageDescriptor()).when(sharedImages).getImageDescriptor(anyString());
		doReturn(sharedImages).when(workbench).getSharedImages();
		doReturn(display).when(workbench).getDisplay();
		platformUI = mockStatic(PlatformUI.class);
		platformUI.when(PlatformUI::getWorkbench).thenReturn(workbench);
		// the workbench default: show the filter field of filtered trees
		workbenchPreferences.setValue(IWorkbenchPreferenceConstants.SHOW_FILTERED_TEXTS, true);
		platformUI.when(PlatformUI::getPreferenceStore).thenReturn(workbenchPreferences);
		platformUI.when(PlatformUI::isWorkbenchRunning).thenReturn(Boolean.FALSE);

		model = mock(IDeveloperServoyModel.class);
		ServoyModelManager.setModelForTests(model);

		log = mockStatic(ServoyLog.class);

		messageDialogs = mockStatic(MessageDialog.class);
		messageDialogs.when(() -> MessageDialog.openConfirm(Mockito.any(), anyString(), anyString())).thenAnswer(invocation -> {
			dialogTitles.add(invocation.getArgument(1));
			return Boolean.valueOf(dialogAnswer);
		});
		messageDialogs.when(() -> MessageDialog.openQuestion(Mockito.any(), anyString(), anyString())).thenAnswer(invocation -> {
			dialogTitles.add(invocation.getArgument(1));
			return Boolean.valueOf(dialogAnswer);
		});
		messageDialogs.when(() -> MessageDialog.openError(Mockito.any(), anyString(), anyString())).thenAnswer(invocation -> {
			dialogTitles.add(invocation.getArgument(1));
			return null;
		});
		messageDialogs.when(() -> MessageDialog.openWarning(Mockito.any(), anyString(), anyString())).thenAnswer(invocation -> {
			dialogTitles.add(invocation.getArgument(1));
			return null;
		});
		messageDialogs.when(() -> MessageDialog.openInformation(Mockito.any(), anyString(), anyString())).thenAnswer(invocation -> {
			dialogTitles.add(invocation.getArgument(1));
			return null;
		});
	}

	private Image image(String name)
	{
		return images.computeIfAbsent(name, key -> imageDescriptor().createImage(display));
	}

	/**
	 * An 8x8 image created in memory; stands in for the plugin icons, which cannot be loaded without an OSGi bundle.
	 */
	public static ImageDescriptor imageDescriptor()
	{
		return ImageDescriptor.createFromImageDataProvider(zoom -> new ImageData(8, 8, 24, new PaletteData(0xFF0000, 0xFF00, 0xFF)));
	}

	public Display display()
	{
		return display;
	}

	public Shell shell()
	{
		return shell;
	}

	public Activator activator()
	{
		return activator;
	}

	/** the mocked workbench that PlatformUI.getWorkbench() returns; stub its services per test */
	public IWorkbench workbench()
	{
		return workbench;
	}

	public IDeveloperServoyModel model()
	{
		return model;
	}

	/** the ui plugin's instance preferences (DesignerPreferences and the property sheet read them); set values per test */
	public IEclipsePreferences eclipsePreferences()
	{
		return eclipsePreferences;
	}

	public IDialogSettings dialogSettings()
	{
		return dialogSettings;
	}

	public MockedStatic<ServoyLog> log()
	{
		return log;
	}

	/**
	 * The image the fixture hands out for the given icon name (the same instance for every call, like the real cache).
	 */
	public Image imageFor(String name)
	{
		return image(name);
	}

	/**
	 * What openConfirm/openQuestion answer from now on (default true).
	 */
	public void answerDialogs(boolean answer)
	{
		dialogAnswer = answer;
	}

	/**
	 * The titles of the MessageDialogs the code opened, in order.
	 */
	public List<String> dialogTitles()
	{
		return dialogTitles;
	}

	/**
	 * Runs all queued events (asyncExec/syncExec, layout, paint).
	 */
	public void pump()
	{
		while (display.readAndDispatch())
		{
			// keep dispatching
		}
	}

	/**
	 * Dispatches events until the condition holds; fails when it does not hold within maxMillis.
	 */
	public void pumpUntil(BooleanSupplier condition, long maxMillis)
	{
		long deadline = System.currentTimeMillis() + maxMillis;
		while (!condition.getAsBoolean())
		{
			if (System.currentTimeMillis() > deadline) throw new AssertionError("condition not reached within " + maxMillis + " ms");
			if (!display.readAndDispatch())
			{
				try
				{
					Thread.sleep(10);
				}
				catch (InterruptedException ex)
				{
					Thread.currentThread().interrupt();
					throw new AssertionError(ex);
				}
			}
		}
	}

	/**
	 * All controls of the given type below parent, depth first in child order.
	 */
	public static <T extends Control> List<T> findAll(Composite parent, Class<T> type)
	{
		List<T> result = new ArrayList<>();
		collect(parent, type, result);
		return result;
	}

	private static <T extends Control> void collect(Composite parent, Class<T> type, List<T> result)
	{
		for (Control child : parent.getChildren())
		{
			if (type.isInstance(child)) result.add(type.cast(child));
			if (child instanceof Composite composite) collect(composite, type, result);
		}
	}

	/**
	 * Restores every static this fixture replaced, also when disposing the widgets of a failed test throws: otherwise the static mocks stay
	 * registered on the thread and every following test fails with "static mocking is already registered". The first failure is rethrown.
	 */
	@Override
	public void close()
	{
		RuntimeException failure = null;
		for (Runnable step : new Runnable[] { () -> {
			for (Shell open : display.getShells())
			{
				if (!open.isDisposed()) open.dispose();
			}
			pump();
		}, () -> images.values().forEach(Image::dispose), images::clear, messageDialogs::close, platformUI::close, log::close,
			() -> ServoyModelManager.setModelForTests(null), activatorStatics::close, () -> Activator.setDefaultForTests(null) })
		{
			try
			{
				step.run();
			}
			catch (RuntimeException e)
			{
				if (failure == null) failure = e;
				else failure.addSuppressed(e);
			}
		}
		if (failure != null) throw failure;
	}
}
