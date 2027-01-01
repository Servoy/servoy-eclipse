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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import org.eclipse.jface.resource.ColorRegistry;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.themes.ITheme;
import org.eclipse.ui.themes.IThemeManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.ServiceReference;
import org.w3c.dom.css.CSSStyleDeclaration;
import org.w3c.dom.css.CSSValue;

import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.eclipse.notification.tests.utils.SwtTestSupport;

public class E4ThemeColorTest
{
	private MockedStatic<ServoyLog> log;
	private MockedStatic<PlatformUI> platformUI;
	private final ColorRegistry colorRegistry = mock(ColorRegistry.class);

	@BeforeEach
	void mockWorkbenchTheme()
	{
		log = Mockito.mockStatic(ServoyLog.class);
		IWorkbench workbench = mock(IWorkbench.class);
		IThemeManager themeManager = mock(IThemeManager.class);
		ITheme theme = mock(ITheme.class);
		doReturn(themeManager).when(workbench).getThemeManager();
		doReturn(theme).when(themeManager).getCurrentTheme();
		doReturn(colorRegistry).when(theme).getColorRegistry();
		platformUI = Mockito.mockStatic(PlatformUI.class);
		platformUI.when(PlatformUI::getWorkbench).thenReturn(workbench);
	}

	@AfterEach
	void closeMocks()
	{
		log.close();
		platformUI.close();
		SwtTestSupport.disposeAllShells();
	}

	@Test
	void parsesRgbFunction()
	{
		assertEquals(new RGB(1, 22, 133), E4ThemeColor.getRGBFromCssString("rgb(1, 22, 133)"));
	}

	@Test
	void parsesNestedRgbFunction()
	{
		assertEquals(new RGB(4, 5, 6), E4ThemeColor.getRGBFromCssString("rgb(rgb(4,5,6))"));
	}

	@Test
	void parsesHexColor()
	{
		assertEquals(new RGB(0xaa, 0xbb, 0xcc), E4ThemeColor.getRGBFromCssString("#aabbcc"));
	}

	@Test
	void parsesHexAfterASecondHash()
	{
		assertEquals(new RGB(0x11, 0x22, 0x33), E4ThemeColor.getRGBFromCssString("#x#112233"));
	}

	@Test
	void hashNameIsLookedUpInTheThemeColorRegistryFirst()
	{
		RGB themed = new RGB(7, 8, 9);
		doReturn(themed).when(colorRegistry).getRGB("org.eclipse.ui.color");

		assertEquals(themed, E4ThemeColor.getRGBFromCssString("#org-eclipse-ui-color"));
	}

	@Test
	void tooShortHexIsLoggedAndGivesNull()
	{
		assertNull(E4ThemeColor.getRGBFromCssString("#abc"));
		log.verify(() -> ServoyLog.logError(any(E4CssParseException.class)));
	}

	@Test
	void rgbWithTwoValuesIsLoggedAndGivesNull()
	{
		assertNull(E4ThemeColor.getRGBFromCssString("rgb(1,2)"));
		log.verify(() -> ServoyLog.logError(any(E4CssParseException.class)));
	}

	@Test
	void nonNumericRgbIsLoggedAndGivesNull()
	{
		assertNull(E4ThemeColor.getRGBFromCssString("rgb(x,1,2)"));
		log.verify(() -> ServoyLog.logError(any(NumberFormatException.class)));
	}

	@Test
	void unknownFormatIsLoggedAndGivesNull()
	{
		assertNull(E4ThemeColor.getRGBFromCssString("red"));
		log.verify(() -> ServoyLog.logError(any(E4CssParseException.class)));
	}

	@Test
	void parseExceptionNamesTypeAndValue()
	{
		assertEquals("Cannot parse RGB value from :red", new E4CssParseException("RGB", "red").getMessage());
	}

	/** Stands in for org.eclipse.e4.ui.css.swt.theme.IThemeManager, which E4ThemeColor reaches by reflection. */
	public static class FakeThemeManager
	{
		private final Object engine;

		public FakeThemeManager(Object engine)
		{
			this.engine = engine;
		}

		public Object getEngineForDisplay(Display display)
		{
			return engine;
		}
	}

	/** Stands in for the CSS engine: answers a style for one shell only. */
	public static class FakeEngine
	{
		private final Shell styledShell;
		private final CSSStyleDeclaration style;

		public FakeEngine(Shell styledShell, CSSStyleDeclaration style)
		{
			this.styledShell = styledShell;
			this.style = style;
		}

		public Object getStyle(Object widget)
		{
			return widget == styledShell ? style : "not a style";
		}
	}

	private static String cssValueFromTheme(BundleContext context)
	{
		Bundle bundle = mock(Bundle.class);
		doReturn(context).when(bundle).getBundleContext();
		try (MockedStatic<FrameworkUtil> framework = Mockito.mockStatic(FrameworkUtil.class))
		{
			framework.when(() -> FrameworkUtil.getBundle(GradientColors.class)).thenReturn(bundle);
			return E4ThemeColor.getCssValueFromTheme(SwtTestSupport.display(), "background-color");
		}
	}

	private static BundleContext contextWithThemeManager(Object themeManager)
	{
		BundleContext context = mock(BundleContext.class);
		ServiceReference<?> reference = mock(ServiceReference.class);
		doReturn(reference).when(context).getServiceReference("org.eclipse.e4.ui.css.swt.theme.IThemeManager");
		doReturn(themeManager).when(context).getService(reference);
		return context;
	}

	private static CSSStyleDeclaration style(String cssText)
	{
		CSSStyleDeclaration style = mock(CSSStyleDeclaration.class);
		if (cssText != null)
		{
			CSSValue value = mock(CSSValue.class);
			doReturn(cssText).when(value).getCssText();
			doReturn(value).when(style).getPropertyCSSValue("background-color");
		}
		return style;
	}

	@Test
	void readsTheBackgroundFromTheStyleOfAShell()
	{
		// the first shell has no style, the engine answers for the second one only
		new Shell(SwtTestSupport.display());
		Shell styled = new Shell(SwtTestSupport.display());

		assertEquals("rgb(1, 2, 3)", cssValueFromTheme(contextWithThemeManager(new FakeThemeManager(new FakeEngine(styled, style("rgb(1, 2, 3)"))))));
	}

	@Test
	void styleWithoutTheValueGivesNull()
	{
		Shell styled = new Shell(SwtTestSupport.display());

		assertNull(cssValueFromTheme(contextWithThemeManager(new FakeThemeManager(new FakeEngine(styled, style(null))))));
	}

	@Test
	void noStyledShellGivesNull()
	{
		new Shell(SwtTestSupport.display());

		assertNull(cssValueFromTheme(contextWithThemeManager(new FakeThemeManager(new FakeEngine(null, style("rgb(1,2,3)"))))));
	}

	@Test
	void noEngineGivesNull()
	{
		assertNull(cssValueFromTheme(contextWithThemeManager(new FakeThemeManager(null))));
	}

	@Test
	void noThemeManagerServiceGivesNull()
	{
		assertNull(cssValueFromTheme(contextWithThemeManager(null)));
	}

	@Test
	void noServiceReferenceGivesNull()
	{
		assertNull(cssValueFromTheme(mock(BundleContext.class)));
	}

	@Test
	void reflectionFailureIsLoggedAndGivesNull()
	{
		BundleContext context = mock(BundleContext.class);
		doThrow(new IllegalStateException("context gone")).when(context).getServiceReference("org.eclipse.e4.ui.css.swt.theme.IThemeManager");

		assertNull(cssValueFromTheme(context));
		log.verify(() -> ServoyLog.logError(any(Exception.class)));
	}

	@Test
	void themeManagerWithoutTheExpectedMethodIsLoggedAndGivesNull()
	{
		assertNull(cssValueFromTheme(contextWithThemeManager("not a theme manager")));
		log.verify(() -> ServoyLog.logError(any(NoSuchMethodException.class)));
	}
}
