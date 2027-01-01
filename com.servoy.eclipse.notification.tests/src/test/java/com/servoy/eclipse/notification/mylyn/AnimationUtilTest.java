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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.swt.widgets.Shell;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.notification.mylyn.AnimationUtil.FadeJob;
import com.servoy.eclipse.notification.tests.utils.SwtTestSupport;

public class AnimationUtilTest
{
	private Shell shell;
	private final List<Integer> alphas = new CopyOnWriteArrayList<>();

	@BeforeEach
	void createShell()
	{
		shell = new Shell(SwtTestSupport.display());
		shell.open();
	}

	@AfterEach
	void disposeShell()
	{
		SwtTestSupport.disposeAllShells();
	}

	private int lastAlpha()
	{
		return alphas.isEmpty() ? -1 : alphas.get(alphas.size() - 1).intValue();
	}

	@Test
	void fadeInGoesUpInStepsTo255()
	{
		shell.setAlpha(0);

		AnimationUtil.fadeIn(shell, (s, alpha) -> alphas.add(Integer.valueOf(alpha)));
		SwtTestSupport.pumpUntil(() -> lastAlpha() == 255, 10_000);

		assertEquals(AnimationUtil.FADE_IN_INCREMENT, alphas.get(0).intValue());
		assertEquals(255, shell.getAlpha());
	}

	@Test
	void fastFadeInUsesDoubleSteps()
	{
		shell.setAlpha(0);

		AnimationUtil.fastFadeIn(shell, (s, alpha) -> alphas.add(Integer.valueOf(alpha)));
		SwtTestSupport.pumpUntil(() -> lastAlpha() == 255, 10_000);

		assertEquals(2 * AnimationUtil.FADE_IN_INCREMENT, alphas.get(0).intValue());
	}

	@Test
	void fadeOutGoesDownTo0()
	{
		shell.setAlpha(255);

		AnimationUtil.fadeOut(shell, (s, alpha) -> alphas.add(Integer.valueOf(alpha)));
		SwtTestSupport.pumpUntil(() -> lastAlpha() == 0, 10_000);

		assertEquals(255 + AnimationUtil.FADE_OUT_INCREMENT, alphas.get(0).intValue());
		assertEquals(0, shell.getAlpha());
	}

	@Test
	void fadeStopsWhenTheShellIsDisposed()
	{
		shell.setAlpha(0);
		FadeJob job = AnimationUtil.fadeIn(shell, (s, alpha) -> alphas.add(Integer.valueOf(alpha)));
		SwtTestSupport.pumpUntil(() -> !alphas.isEmpty(), 10_000);

		shell.dispose();
		int seen = alphas.size();
		SwtTestSupport.pumpFor(400);

		assertEquals(seen, alphas.size());
		job.cancel();
	}

	@Test
	void cancelAndWaitCanJumpToTheFinalAlpha()
	{
		shell.setAlpha(0);
		FadeJob job = AnimationUtil.fadeIn(shell, null);

		job.cancelAndWait(true);

		assertEquals(255, shell.getAlpha());
	}

	@Test
	void cancelAndWaitWithoutAlphaKeepsTheCurrentAlpha()
	{
		shell.setAlpha(0);
		FadeJob job = AnimationUtil.fadeOut(shell, null);

		job.cancelAndWait(false);
		SwtTestSupport.pumpFor(200);

		assertEquals(0, shell.getAlpha());
	}

	@Test
	void invalidIncrementOrDelayIsRejected()
	{
		assertThrows(IllegalArgumentException.class, () -> new FadeJob(shell, 0, 80, null));
		assertThrows(IllegalArgumentException.class, () -> new FadeJob(shell, 256, 80, null));
		assertThrows(IllegalArgumentException.class, () -> new FadeJob(shell, -256, 80, null));
		IllegalArgumentException delay = assertThrows(IllegalArgumentException.class, () -> new FadeJob(shell, 10, 0, null));
		assertTrue(delay.getMessage().contains("delay"));
	}
}
