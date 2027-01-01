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

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.resource.DeviceResourceException;
import org.eclipse.jface.resource.ResourceManager;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.widgets.Display;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.osgi.framework.Bundle;

/**
 * {@link GradientColors} with a mocked {@link Display} so the system colors, and with them each of the three color groups, can be chosen.
 * The list background is white (255,255,255); the expected colors are the title background blended over it.
 */
public class GradientColorsTest
{
	private static final RGB WHITE = new RGB(255, 255, 255);
	private static final RGB DARK_SHADOW = new RGB(10, 20, 30);

	private final Display display = mock(Display.class);
	private final ResourceManager resources = mock(ResourceManager.class);

	private static Color color(RGB rgb)
	{
		Color color = mock(Color.class);
		doReturn(rgb).when(color).getRGB();
		return color;
	}

	private Color created(RGB rgb)
	{
		Color color = color(rgb);
		doReturn(color).when(resources).createColor(rgb);
		return color;
	}

	private void systemColors(RGB titleBackground)
	{
		doReturn(color(titleBackground)).when(display).getSystemColor(SWT.COLOR_TITLE_BACKGROUND);
		doReturn(color(WHITE)).when(display).getSystemColor(SWT.COLOR_LIST_BACKGROUND);
		doReturn(color(DARK_SHADOW)).when(display).getSystemColor(SWT.COLOR_WIDGET_DARK_SHADOW);
	}

	private void assertColors(RGB titleBackground, RGB border, RGB gradientEnd)
	{
		systemColors(titleBackground);
		Color borderColor = created(border);
		Color begin = created(WHITE);
		Color end = created(gradientEnd);
		Color title = created(DARK_SHADOW);

		GradientColors colors = new GradientColors(display, resources);

		assertSame(borderColor, colors.getBorder());
		assertSame(begin, colors.getGradientBegin());
		assertSame(end, colors.getGradientEnd());
		assertSame(title, colors.getTitleText());
	}

	@Test
	void lightTitleBackgroundUsesGroupOneOpacities()
	{
		// border 70%, gradient 30%: 200 over 255
		assertColors(new RGB(200, 200, 200), new RGB(216, 216, 216), new RGB(238, 238, 238));
	}

	@Test
	void mediumTitleBackgroundUsesGroupTwoOpacities()
	{
		// border 50%, gradient 20%: 150 over 255
		assertColors(new RGB(150, 150, 150), new RGB(202, 202, 202), new RGB(234, 234, 234));
	}

	@Test
	void darkTitleBackgroundUsesGroupThreeOpacities()
	{
		// border 30%, gradient 10%: 50 over 255
		assertColors(new RGB(50, 50, 50), new RGB(193, 193, 193), new RGB(234, 234, 234));
	}

	@Test
	void twoOfThreeComponentsDecideTheGroup()
	{
		// red and green are light, blue is dark: group one
		assertColors(new RGB(200, 200, 0), new RGB(216, 216, 76), new RGB(238, 238, 178));
	}

	@Test
	void colorThatCannotBeCreatedFallsBackToBlack()
	{
		systemColors(new RGB(200, 200, 200));
		Display device = mock(Display.class);
		Color black = color(new RGB(0, 0, 0));
		doReturn(black).when(device).getSystemColor(SWT.COLOR_BLACK);
		doReturn(device).when(resources).getDevice();
		doThrow(new DeviceResourceException(null)).when(resources).createColor(any(RGB.class));

		GradientColors colors = new GradientColors(display, resources);

		assertSame(black, colors.getBorder());
		assertSame(black, colors.getTitleText());
	}

	@Test
	void clearlyDifferentThemeBackgroundIsUsed()
	{
		RGB theme = new RGB(40, 40, 40);
		systemColors(new RGB(50, 50, 50));
		// theme background instead of white: border 30% of 50 over 40, gradient 10%
		Color begin = created(theme);
		Color border = created(new RGB(43, 43, 43));
		Color end = created(new RGB(41, 41, 41));

		GradientColors colors = withTheme("rgb(40, 40, 40)");

		assertSame(begin, colors.getGradientBegin());
		assertSame(border, colors.getBorder());
		assertSame(end, colors.getGradientEnd());
	}

	@Test
	void themeBackgroundCloseToTheListBackgroundIsIgnored()
	{
		systemColors(new RGB(200, 200, 200));
		Color begin = created(WHITE);

		GradientColors colors = withTheme("rgb(240, 240, 240)");

		assertSame(begin, colors.getGradientBegin());
	}

	@Test
	void unparsableThemeBackgroundIsIgnored()
	{
		systemColors(new RGB(200, 200, 200));
		Color begin = created(WHITE);

		GradientColors colors = withTheme(null);

		assertSame(begin, colors.getGradientBegin());
	}

	private GradientColors withTheme(String cssBackground)
	{
		try (MockedStatic<Platform> platform = Mockito.mockStatic(Platform.class);
			MockedStatic<E4ThemeColor> theme = Mockito.mockStatic(E4ThemeColor.class, Mockito.CALLS_REAL_METHODS))
		{
			platform.when(() -> Platform.getBundle("org.eclipse.e4.ui.css.swt.theme")).thenReturn(mock(Bundle.class));
			theme.when(() -> E4ThemeColor.getCssValueFromTheme(display, "background-color")).thenReturn(cssBackground);
			return new GradientColors(display, resources);
		}
	}

	@Test
	void disposeDisposesEveryColor()
	{
		systemColors(new RGB(200, 200, 200));
		Color border = created(new RGB(216, 216, 216));
		Color begin = created(WHITE);
		Color end = created(new RGB(238, 238, 238));
		Color title = created(DARK_SHADOW);
		GradientColors colors = new GradientColors(display, resources);

		colors.dispose();

		verify(border).dispose();
		verify(begin).dispose();
		verify(end).dispose();
		verify(title).dispose();
	}

	@Test
	void disposeWithoutColorsDoesNothing()
	{
		systemColors(new RGB(200, 200, 200));
		// the resource manager returns no colors at all
		doReturn(null).when(resources).createColor(any(RGB.class));

		new GradientColors(display, resources).dispose();

		verify(display, Mockito.atLeastOnce()).getSystemColor(anyInt());
	}
}
