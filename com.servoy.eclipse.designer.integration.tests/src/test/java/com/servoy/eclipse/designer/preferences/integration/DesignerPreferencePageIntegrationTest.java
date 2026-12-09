/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2026 Servoy BV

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

package com.servoy.eclipse.designer.preferences.integration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Spinner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import com.servoy.eclipse.designer.preferences.DesignerPreferencePage;
import com.servoy.eclipse.integration.support.DialogGuardBase;
import com.servoy.eclipse.integration.support.RunOnDisplayThreadExtension;
import com.servoy.eclipse.ui.preferences.DesignerPreferences;

/**
 * The preference page of the form designer on a real shell of the workbench: its fields show the stored designer preferences, OK stores what the
 * fields show, and restore defaults puts the default of every setting in the fields. The preferences of the developer are put back after each test.
 */
@ExtendWith(RunOnDisplayThreadExtension.class)
@DisplayName("designer preference page")
public class DesignerPreferencePageIntegrationTest extends DialogGuardBase
{
	private Shell shell;
	private DesignerPreferencePage page;
	private Snapshot before;

	/** the settings of the page, to put the preferences back after a test */
	private record Snapshot(int copyPasteOffset, int commonlyUsedSize, int stepSize, int largeStepSize, boolean sameSize, boolean anchor,
		boolean marqueeOuter, int alignment, int equalDistance, int equalSize)
	{
		static Snapshot of(DesignerPreferences prefs)
		{
			return new Snapshot(prefs.getCopyPasteOffset(), prefs.getCommonlyUsedSize(), prefs.getStepSize(), prefs.getLargeStepSize(),
				prefs.getShowSameSizeFeedback(), prefs.getShowAnchorFeedback(), prefs.getMarqueeSelectOuter(), prefs.getTitaniumAlignmentThreshold(),
				prefs.getTitaniumSnapEqualDistanceThreshold(), prefs.getTitaniumSnapEqualSizeThreshold());
		}

		void restore()
		{
			DesignerPreferences prefs = new DesignerPreferences();
			prefs.setCopyPasteOffset(copyPasteOffset);
			prefs.setCommonlyUsedSize(commonlyUsedSize);
			prefs.setStepSize(stepSize, largeStepSize);
			prefs.setShowSameSizeFeedback(sameSize);
			prefs.setShowAnchorFeedback(anchor);
			prefs.setMarqueeSelectOuter(marqueeOuter);
			prefs.setTitaniumAlignmentThreshold(alignment);
			prefs.setTitaniumSnapEqualDistanceThreshold(equalDistance);
			prefs.setTitaniumSnapEqualSizeThreshold(equalSize);
			prefs.save();
		}
	}

	@BeforeEach
	public void setUp()
	{
		before = Snapshot.of(new DesignerPreferences());
		shell = new Shell(Display.getCurrent());
		shell.setLayout(new FillLayout());
		page = new DesignerPreferencePage();
		page.init(null);
		page.createControl(shell);
	}

	@AfterEach
	public void tearDown()
	{
		page.dispose();
		shell.dispose();
		before.restore();
	}

	private static <T extends Control> List<T> widgets(Control control, Class<T> type)
	{
		List<T> found = new ArrayList<>();
		if (type.isInstance(control)) found.add(type.cast(control));
		if (control instanceof Composite composite)
		{
			for (Control child : composite.getChildren())
				found.addAll(widgets(child, type));
		}
		return found;
	}

	/** the spinners in the order of the page: copy/paste offset, commonly used size, the three guide thresholds, small step, large step */
	private List<Spinner> spinners()
	{
		return widgets(page.getControl(), Spinner.class);
	}

	private Button check(String text)
	{
		return widgets(page.getControl(), Button.class).stream().filter(b -> text.equals(b.getText())).findFirst().orElseThrow();
	}

	@Test
	@DisplayName("the fields show the stored preferences")
	public void fieldsShowThePreferences()
	{
		DesignerPreferences prefs = new DesignerPreferences();
		List<Spinner> spinners = spinners();

		assertAll(() -> assertEquals(7, spinners.size()), () -> assertEquals(prefs.getCopyPasteOffset(), spinners.get(0).getSelection()),
			() -> assertEquals(prefs.getCommonlyUsedSize(), spinners.get(1).getSelection()),
			() -> assertEquals(prefs.getTitaniumAlignmentThreshold(), spinners.get(2).getSelection()),
			() -> assertEquals(prefs.getStepSize(), spinners.get(5).getSelection()),
			() -> assertEquals(prefs.getLargeStepSize(), spinners.get(6).getSelection()),
			() -> assertEquals(prefs.getMarqueeSelectOuter(), check("Marquee selects only elements fully in lasso").getSelection()),
			() -> assertEquals(prefs.getShowAnchorFeedback(), check("Show anchoring feedback").getSelection()));
	}

	@Test
	@DisplayName("OK stores what the fields show")
	public void okStores()
	{
		List<Spinner> spinners = spinners();
		spinners.get(0).setSelection(37);
		spinners.get(1).setSelection(3);
		spinners.get(5).setSelection(7);
		spinners.get(6).setSelection(33);
		Button sameSize = check("Show same-size feedback");
		boolean sameSizeBefore = sameSize.getSelection();
		sameSize.setSelection(!sameSizeBefore);

		boolean ok = page.performOk();
		DesignerPreferences stored = new DesignerPreferences();

		assertAll(() -> assertTrue(ok), () -> assertEquals(37, stored.getCopyPasteOffset()), () -> assertEquals(3, stored.getCommonlyUsedSize()),
			() -> assertEquals(7, stored.getStepSize()), () -> assertEquals(33, stored.getLargeStepSize()),
			() -> assertEquals(!sameSizeBefore, stored.getShowSameSizeFeedback()));
	}

	@Test
	@DisplayName("restore defaults puts the default of every setting in the fields")
	public void restoreDefaults()
	{
		List<Spinner> spinners = spinners();
		spinners.get(0).setSelection(55);
		spinners.get(2).setSelection(1);
		check("Show anchoring feedback").setSelection(!DesignerPreferences.SHOW_ANCHORING_DEFAULT);

		// the Restore Defaults button that the preference page adds below its fields calls performDefaults
		Button restore = widgets(shell, Button.class).stream().filter(b -> b.getText().replace("&", "").equals("Restore Defaults")).findFirst()
			.orElseThrow(() -> new AssertionError("the page should have a Restore Defaults button"));
		restore.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());

		assertAll(() -> assertEquals(DesignerPreferences.COPY_PASTE_OFFSET_DEFAULT, spinners.get(0).getSelection()),
			() -> assertEquals(DesignerPreferences.COMMONLY_USED_SIZE_DEFAULT, spinners.get(1).getSelection()),
			() -> assertEquals(DesignerPreferences.TITANIUM_ALIGNMENT_THRESHOLD_DEFAULT, spinners.get(2).getSelection()),
			() -> assertEquals(DesignerPreferences.TITANIUM_SNAP_EQUAL_DISTANCE_THRESHOLD_DEFAULT, spinners.get(3).getSelection()),
			() -> assertEquals(DesignerPreferences.TITANIUM_SNAP_EQUAL_SIZE_THRESHOLD_DEFAULT, spinners.get(4).getSelection()),
			() -> assertEquals(DesignerPreferences.STEP_SIZE_DEFAULT, spinners.get(5).getSelection()),
			() -> assertEquals(DesignerPreferences.LARGE_STEP_SIZE_DEFAULT, spinners.get(6).getSelection()),
			() -> assertEquals(DesignerPreferences.SHOW_ANCHORING_DEFAULT, check("Show anchoring feedback").getSelection()),
			() -> assertEquals(DesignerPreferences.SHOW_SAME_SIZE_DEFAULT, check("Show same-size feedback").getSelection()),
			() -> assertEquals(DesignerPreferences.MARQUEE_SELECT_OUTER_DEFAULT, check("Marquee selects only elements fully in lasso").getSelection()));
	}
}
