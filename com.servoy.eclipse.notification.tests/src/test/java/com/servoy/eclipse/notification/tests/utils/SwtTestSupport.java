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

package com.servoy.eclipse.notification.tests.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.PaletteData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;

/**
 * Helpers for the unit tests that run on a real SWT display (no OSGi, no workbench): event pumping with a deadline, an in-memory image
 * instead of a bundle icon, and control lookup.
 */
public final class SwtTestSupport
{
	private SwtTestSupport()
	{
	}

	/**
	 * The display of the test thread. All SWT calls of a test must happen on the thread that first calls this.
	 */
	public static Display display()
	{
		return Display.getDefault();
	}

	/**
	 * Runs all queued events (asyncExec/syncExec from jobs, layout, paint).
	 */
	public static void pump()
	{
		Display display = display();
		while (display.readAndDispatch())
		{
			// keep dispatching
		}
	}

	/**
	 * Dispatches events until the condition holds; fails when it does not hold within maxMillis.
	 */
	public static void pumpUntil(BooleanSupplier condition, long maxMillis)
	{
		Display display = display();
		long deadline = System.currentTimeMillis() + maxMillis;
		while (!condition.getAsBoolean())
		{
			if (System.currentTimeMillis() > deadline)
			{
				throw new AssertionError("condition not reached within " + maxMillis + " ms");
			}
			if (!display.readAndDispatch())
			{
				sleep(10);
			}
		}
	}

	/**
	 * Dispatches events for the given time.
	 */
	public static void pumpFor(long millis)
	{
		Display display = display();
		long end = System.currentTimeMillis() + millis;
		while (System.currentTimeMillis() < end)
		{
			if (!display.readAndDispatch())
			{
				sleep(10);
			}
		}
	}

	private static void sleep(long millis)
	{
		try
		{
			Thread.sleep(millis);
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			throw new AssertionError(e);
		}
	}

	/**
	 * An 8x8 image created in memory; stands in for the plugin icons, which cannot be loaded without an OSGi bundle.
	 */
	public static ImageDescriptor imageDescriptor()
	{
		return ImageDescriptor.createFromImageDataProvider(zoom -> new ImageData(8, 8, 24, new PaletteData(0xFF0000, 0xFF00, 0xFF)));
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
	 * Disposes every shell that a test left open (popups create an extra parent shell that is never disposed).
	 */
	public static void disposeAllShells()
	{
		for (Shell shell : display().getShells())
		{
			if (!shell.isDisposed()) shell.dispose();
		}
		pump();
	}
}
