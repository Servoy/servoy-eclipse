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

package com.servoy.eclipse.notification.mylyn;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.notification.tests.utils.SwtTestSupport;

public class ScalingHyperlinkTest
{
	private static final String LONG_TEXT = "A notification title that is much too long for a narrow link";

	private Shell shell;
	private GC gc;

	@BeforeEach
	void createShell()
	{
		shell = new Shell(SwtTestSupport.display());
		gc = new GC(shell);
	}

	@AfterEach
	void disposeShell()
	{
		gc.dispose();
		SwtTestSupport.disposeAllShells();
	}

	@Test
	void textThatFitsIsNotShortened()
	{
		ScalingHyperlink link = new ScalingHyperlink(shell, SWT.NONE);

		assertEquals("short", link.shortenText(gc, "short", 1000));
	}

	@Test
	void tooWideTextIsCutAtTheEndWithAnEllipsis()
	{
		ScalingHyperlink link = new ScalingHyperlink(shell, SWT.NONE);
		int width = gc.textExtent(LONG_TEXT).x / 2;

		String shortened = link.shortenText(gc, LONG_TEXT, width);

		assertTrue(shortened.endsWith("..."), shortened);
		assertTrue(LONG_TEXT.startsWith(shortened.substring(0, shortened.length() - 3)), shortened);
		assertTrue(gc.textExtent(shortened).x < width, shortened);
	}

	@Test
	void textIsKeptWhenNothingFits()
	{
		ScalingHyperlink link = new ScalingHyperlink(shell, SWT.NONE);

		assertEquals(LONG_TEXT, link.shortenText(gc, LONG_TEXT, 1));
	}

	@Test
	void shortStyleNeverShortens()
	{
		ScalingHyperlink link = new ScalingHyperlink(shell, SWT.SHORT);

		assertEquals(LONG_TEXT, link.shortenText(gc, LONG_TEXT, 10));
	}

	@Test
	void nullTextStaysNull()
	{
		assertNull(new ScalingHyperlink(shell, SWT.NONE).shortenText(gc, null, 10));
	}

	@Test
	void hoverUnderlinesOnlyAfterRegisteringTheListener()
	{
		ScalingHyperlink link = new ScalingHyperlink(shell, SWT.NONE);
		link.notifyListeners(SWT.MouseEnter, new Event());
		assertFalse(link.isUnderlined());

		link.registerMouseTrackListener();
		link.notifyListeners(SWT.MouseEnter, new Event());
		assertTrue(link.isUnderlined());
		link.notifyListeners(SWT.MouseExit, new Event());
		assertFalse(link.isUnderlined());

		link.dispose();
		assertTrue(link.isDisposed());
	}

	@Test
	void strikeThroughDrawsALineOverTheText()
	{
		ScalingHyperlink link = new ScalingHyperlink(shell, SWT.NONE);
		link.setText("struck");
		link.setStrikeThrough(true);
		assertTrue(link.isStrikeThrough());

		Rectangle bounds = new Rectangle(0, 0, 100, 20);
		Image plain = paint(link, false, bounds);
		Image struck = paint(link, true, bounds);
		try
		{
			assertFalse(java.util.Arrays.equals(plain.getImageData().data, struck.getImageData().data),
				"the strike-through line changes the painted pixels");
		}
		finally
		{
			plain.dispose();
			struck.dispose();
		}
	}

	private static Image paint(ScalingHyperlink link, boolean strikeThrough, Rectangle bounds)
	{
		link.setStrikeThrough(strikeThrough);
		Image image = new Image(link.getDisplay(), bounds.width, bounds.height);
		GC imageGC = new GC(image);
		imageGC.setBackground(link.getDisplay().getSystemColor(SWT.COLOR_WHITE));
		imageGC.fillRectangle(bounds);
		imageGC.setForeground(link.getDisplay().getSystemColor(SWT.COLOR_BLACK));
		link.paintText(imageGC, bounds);
		imageGC.dispose();
		return image;
	}
}
