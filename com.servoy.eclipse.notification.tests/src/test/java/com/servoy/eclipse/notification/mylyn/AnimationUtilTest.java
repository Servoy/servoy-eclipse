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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.swt.widgets.Shell;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.notification.mylyn.AnimationUtil.FadeJob;
import com.servoy.eclipse.notification.tests.utils.SwtTestSupport;

/**
 * {@link AnimationUtil} with a mocked {@link Shell} that remembers the alpha it is given. A real shell cannot be used: on Linux/GTK without a
 * compositor (the Jenkins agent) setAlpha is ignored and getAlpha always answers 255. The fade jobs still run for real and reach the shell
 * through the real {@code Display.syncExec}, so the events are pumped on the display of the test thread.
 */
public class AnimationUtilTest
{
	private final Shell shell = mock(Shell.class);
	private final AtomicInteger alpha = new AtomicInteger();
	private final AtomicBoolean disposed = new AtomicBoolean();
	private final List<Integer> faded = new CopyOnWriteArrayList<>();

	@BeforeEach
	void mockShell()
	{
		SwtTestSupport.display();
		when(shell.getAlpha()).thenAnswer(invocation -> Integer.valueOf(alpha.get()));
		doAnswer(invocation -> {
			alpha.set(invocation.<Integer> getArgument(0).intValue());
			return null;
		}).when(shell).setAlpha(anyInt());
		when(shell.isDisposed()).thenAnswer(invocation -> Boolean.valueOf(disposed.get()));
	}

	private void record(Shell s, int value)
	{
		faded.add(Integer.valueOf(value));
	}

	private int lastFaded()
	{
		return faded.isEmpty() ? -1 : faded.get(faded.size() - 1).intValue();
	}

	@Test
	void fadeInGoesUpInStepsTo255()
	{
		alpha.set(0);

		AnimationUtil.fadeIn(shell, this::record);
		SwtTestSupport.pumpUntil(() -> lastFaded() == 255, 10_000);

		assertEquals(AnimationUtil.FADE_IN_INCREMENT, faded.get(0).intValue());
		assertEquals(2 * AnimationUtil.FADE_IN_INCREMENT, faded.get(1).intValue());
		assertEquals(255, alpha.get());
	}

	@Test
	void fastFadeInUsesDoubleSteps()
	{
		alpha.set(0);

		AnimationUtil.fastFadeIn(shell, this::record);
		SwtTestSupport.pumpUntil(() -> lastFaded() == 255, 10_000);

		assertEquals(2 * AnimationUtil.FADE_IN_INCREMENT, faded.get(0).intValue());
	}

	@Test
	void fadeOutGoesDownTo0()
	{
		alpha.set(255);

		AnimationUtil.fadeOut(shell, this::record);
		SwtTestSupport.pumpUntil(() -> lastFaded() == 0, 10_000);

		assertEquals(255 + AnimationUtil.FADE_OUT_INCREMENT, faded.get(0).intValue());
		assertEquals(0, alpha.get());
	}

	@Test
	void fadeStopsWhenTheShellIsDisposed()
	{
		alpha.set(0);
		FadeJob job = AnimationUtil.fadeIn(shell, this::record);
		SwtTestSupport.pumpUntil(() -> !faded.isEmpty(), 10_000);

		disposed.set(true);
		int seen = faded.size();
		SwtTestSupport.pumpFor(400);

		assertEquals(seen, faded.size());
		job.cancel();
	}

	@Test
	void cancelAndWaitCanJumpToTheFinalAlpha()
	{
		alpha.set(0);
		FadeJob job = AnimationUtil.fadeIn(shell, null);

		job.cancelAndWait(true);

		assertEquals(255, alpha.get());
	}

	@Test
	void cancelAndWaitWithoutAlphaLeavesTheShellAlone()
	{
		alpha.set(0);
		FadeJob job = AnimationUtil.fadeOut(shell, null);

		job.cancelAndWait(false);
		SwtTestSupport.pumpFor(200);

		verify(shell, never()).setAlpha(anyInt());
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
