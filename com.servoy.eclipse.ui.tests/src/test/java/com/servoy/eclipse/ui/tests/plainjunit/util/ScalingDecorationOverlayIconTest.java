package com.servoy.eclipse.ui.tests.plainjunit.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.PaletteData;
import org.eclipse.swt.graphics.Point;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.ui.util.ScalingDecorationOverlayIcon;

/**
 * Tests the sizing/scaling logic of {@link ScalingDecorationOverlayIcon}: decorations that fit into a quadrant of the base image
 * must stay as they are, bigger ones must be scaled down (keeping aspect ratio) to fit into that quadrant.
 */
class ScalingDecorationOverlayIconTest
{
	private static final int QUADRANT = 8; // quadrant of a 16x16 base image

	@Test
	@DisplayName("decorations that already fit in the quadrant are not changed")
	void smallDecorationsAreKept()
	{
		assertEquals(new Point(2, 3), ScalingDecorationOverlayIcon.computeFitSize(2, 3, QUADRANT, QUADRANT));
		assertEquals(new Point(8, 8), ScalingDecorationOverlayIcon.computeFitSize(8, 8, QUADRANT, QUADRANT));
		assertEquals(new Point(8, 1), ScalingDecorationOverlayIcon.computeFitSize(8, 1, QUADRANT, QUADRANT));
	}

	@Test
	@DisplayName("a decoration that is as big as the base image is scaled to the quadrant")
	void fullSizeDecorationIsScaledToQuadrant()
	{
		assertEquals(new Point(8, 8), ScalingDecorationOverlayIcon.computeFitSize(16, 16, QUADRANT, QUADRANT));
	}

	@Test
	@DisplayName("a decoration that is just 1 pixel too big in one direction is scaled")
	void justTooBigIsScaled()
	{
		assertEquals(new Point(8, 7), ScalingDecorationOverlayIcon.computeFitSize(9, 8, QUADRANT, QUADRANT));
	}

	@Test
	@DisplayName("aspect ratio is kept for non square decorations")
	void aspectRatioIsKept()
	{
		// 100x50 -> limited by width: 8 x 4
		assertEquals(new Point(8, 4), ScalingDecorationOverlayIcon.computeFitSize(100, 50, QUADRANT, QUADRANT));
		// 50x100 -> limited by height: 4 x 8
		assertEquals(new Point(4, 8), ScalingDecorationOverlayIcon.computeFitSize(50, 100, QUADRANT, QUADRANT));
	}

	@Test
	@DisplayName("very thin decorations never get a 0 sized side")
	void neverZeroSized()
	{
		assertEquals(new Point(8, 1), ScalingDecorationOverlayIcon.computeFitSize(1000, 2, QUADRANT, QUADRANT));
	}

	@Test
	@DisplayName("works for bigger base images (32x32 -> 16x16 quadrant)")
	void biggerBaseImage()
	{
		assertEquals(new Point(16, 16), ScalingDecorationOverlayIcon.computeFitSize(32, 32, 16, 16));
		assertEquals(new Point(16, 16), ScalingDecorationOverlayIcon.computeFitSize(16, 16, 16, 16));
	}

	@Test
	@DisplayName("scaleDown produces the requested size and keeps a uniform opaque color")
	void scaleDownOpaqueUniform()
	{
		ImageData src = new ImageData(16, 16, 24, new PaletteData(0xFF, 0xFF00, 0xFF0000));
		int orange = 0xFF | (0x8C << 8) | (0x1A << 16); // r=255 g=140 b=26 (palette is r=0xFF, g=0xFF00, b=0xFF0000)
		for (int x = 0; x < 16; x++)
			for (int y = 0; y < 16; y++)
				src.setPixel(x, y, orange);

		ImageData dst = ScalingDecorationOverlayIcon.scaleDown(src, 8, 8);

		assertEquals(8, dst.width);
		assertEquals(8, dst.height);
		for (int x = 0; x < 8; x++)
		{
			for (int y = 0; y < 8; y++)
			{
				assertEquals(255, dst.getAlpha(x, y), "pixel " + x + "," + y + " must be opaque");
				assertEquals(orange, dst.getPixel(x, y), "pixel " + x + "," + y + " must keep the color");
			}
		}
	}

	@Test
	@DisplayName("scaleDown keeps transparent areas transparent and does not bleed their color into opaque pixels")
	void scaleDownKeepsTransparency()
	{
		// left half opaque red, right half fully transparent (with a bright green color that must not bleed in)
		ImageData src = new ImageData(16, 16, 24, new PaletteData(0xFF, 0xFF00, 0xFF0000));
		src.alphaData = new byte[16 * 16];
		int red = 0xFF;
		int green = 0xFF00;
		for (int x = 0; x < 16; x++)
		{
			for (int y = 0; y < 16; y++)
			{
				boolean left = x < 8;
				src.setPixel(x, y, left ? red : green);
				src.setAlpha(x, y, left ? 255 : 0);
			}
		}

		ImageData dst = ScalingDecorationOverlayIcon.scaleDown(src, 8, 8);

		for (int y = 0; y < 8; y++)
		{
			for (int x = 0; x < 4; x++)
			{
				assertEquals(255, dst.getAlpha(x, y), "left pixel " + x + "," + y + " must be opaque");
				assertEquals(red, dst.getPixel(x, y), "left pixel " + x + "," + y + " must stay red");
			}
			for (int x = 4; x < 8; x++)
			{
				assertEquals(0, dst.getAlpha(x, y), "right pixel " + x + "," + y + " must be transparent");
			}
		}
	}

	@Test
	@DisplayName("scaleDown averages a half transparent edge pixel to a partial alpha, with the color of the opaque part")
	void scaleDownPartialCoverage()
	{
		// 2x1 source: opaque red | transparent  -> scaled to 1x1 => alpha ~ 50%, color red
		ImageData src = new ImageData(2, 1, 24, new PaletteData(0xFF, 0xFF00, 0xFF0000));
		src.alphaData = new byte[2];
		src.setPixel(0, 0, 0xFF);
		src.setAlpha(0, 0, 255);
		src.setPixel(1, 0, 0xFF00);
		src.setAlpha(1, 0, 0);

		ImageData dst = ScalingDecorationOverlayIcon.scaleDown(src, 1, 1);

		assertTrue(Math.abs(dst.getAlpha(0, 0) - 128) <= 1, "alpha should be about half but was " + dst.getAlpha(0, 0));
		assertEquals(0xFF, dst.getPixel(0, 0), "color must be the one of the opaque part (red)");
	}
}
