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

package com.servoy.eclipse.ui.util;

import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.jface.viewers.DecorationOverlayIcon;
import org.eclipse.jface.viewers.IDecoration;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageDataProvider;
import org.eclipse.swt.graphics.PaletteData;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.RGB;

/**
 * A {@link DecorationOverlayIcon} that makes sure a decoration placed in one of the 4 corner quadrants
 * ({@link IDecoration#TOP_LEFT}, {@link IDecoration#TOP_RIGHT}, {@link IDecoration#BOTTOM_LEFT}, {@link IDecoration#BOTTOM_RIGHT})
 * never covers more than that quadrant.<br/>
 * <br/>
 * The plain {@link DecorationOverlayIcon} draws a decoration at its natural size, so a decoration that is bigger than half of the
 * base image (for example a 16x16 svg used on a 16x16 icon) ends up covering the whole icon. This class scales such a decoration down,
 * keeping its aspect ratio, so that it fits into a quadrant (half the width and half the height of the base image). Decorations that
 * already fit (for example 2x3 or 8x8 for a 16x16 base image) are drawn unchanged.<br/>
 * <br/>
 * {@link IDecoration#UNDERLAY} and {@link IDecoration#REPLACE} are meant to cover the whole image, so those are never scaled.
 */
public class ScalingDecorationOverlayIcon extends DecorationOverlayIcon
{
	private final Image baseImage;
	private final ImageDescriptor baseImageDescriptor;
	private final ImageDescriptor[] overlayDescriptors;

	/**
	 * @see DecorationOverlayIcon#DecorationOverlayIcon(Image, ImageDescriptor[])
	 */
	public ScalingDecorationOverlayIcon(Image baseImage, ImageDescriptor[] overlaysArray)
	{
		super(baseImage, overlaysArray);
		this.baseImage = baseImage;
		this.baseImageDescriptor = null;
		this.overlayDescriptors = overlaysArray;
	}

	/**
	 * @see DecorationOverlayIcon#DecorationOverlayIcon(Image, ImageDescriptor, int)
	 */
	public ScalingDecorationOverlayIcon(Image baseImage, ImageDescriptor overlayImage, int quadrant)
	{
		this(baseImage, createArrayFrom(overlayImage, quadrant));
	}

	/**
	 * @see DecorationOverlayIcon#DecorationOverlayIcon(ImageDescriptor, ImageDescriptor, int)
	 */
	public ScalingDecorationOverlayIcon(ImageDescriptor baseImageDescriptor, ImageDescriptor overlayImageDescriptor, int quadrant)
	{
		super(baseImageDescriptor, overlayImageDescriptor, quadrant);
		this.baseImage = null;
		this.baseImageDescriptor = baseImageDescriptor;
		this.overlayDescriptors = createArrayFrom(overlayImageDescriptor, quadrant);
	}

	private static ImageDescriptor[] createArrayFrom(ImageDescriptor overlayImage, int quadrant)
	{
		ImageDescriptor[] descs = new ImageDescriptor[IDecoration.REPLACE + 1];
		descs[quadrant] = overlayImage;
		return descs;
	}

	@Override
	protected void drawCompositeImage(int width, int height)
	{
		ImageDescriptor underlay = getOverlay(IDecoration.UNDERLAY);
		if (underlay != null)
		{
			drawImage(createCachedImageDataProvider(underlay), 0, 0);
		}

		ImageDescriptor replace = getOverlay(IDecoration.REPLACE);
		if (replace != null)
		{
			drawImage(createCachedImageDataProvider(replace), 0, 0);
		}
		else
		{
			drawImage(baseImage != null ? createCachedImageDataProvider(baseImage) : createCachedImageDataProvider(baseImageDescriptor), 0, 0);
		}

		for (int quadrant = IDecoration.TOP_LEFT; quadrant <= IDecoration.BOTTOM_RIGHT; quadrant++)
		{
			ImageDescriptor overlay = getOverlay(quadrant);
			if (overlay != null) drawQuadrantOverlay(overlay, quadrant, width, height);
		}
	}

	private ImageDescriptor getOverlay(int index)
	{
		return index < overlayDescriptors.length ? overlayDescriptors[index] : null;
	}

	private void drawQuadrantOverlay(ImageDescriptor overlay, int quadrant, int width, int height)
	{
		CachedImageDataProvider provider = createCachedImageDataProvider(overlay);
		int overlayWidth = provider.getWidth();
		int overlayHeight = provider.getHeight();

		ImageDataProvider toDraw = provider;
		Point fit = computeFitSize(overlayWidth, overlayHeight, width / 2, height / 2);
		if (fit.x != overlayWidth || fit.y != overlayHeight)
		{
			ImageData source = loadSourceImageData(overlay, provider);
			if (source != null)
			{
				ImageData scaled = scaleDown(source, autoScaleUp(fit.x), autoScaleUp(fit.y));
				toDraw = zoom -> scaled;
				overlayWidth = fit.x;
				overlayHeight = fit.y;
			}
		}

		boolean right = quadrant == IDecoration.TOP_RIGHT || quadrant == IDecoration.BOTTOM_RIGHT;
		boolean bottom = quadrant == IDecoration.BOTTOM_LEFT || quadrant == IDecoration.BOTTOM_RIGHT;
		drawImage(toDraw, right ? width - overlayWidth : 0, bottom ? height - overlayHeight : 0);
	}

	/**
	 * Gets the best (highest resolution) pixel data available for the overlay, to have the most detail when scaling it down.
	 * Vector images (svg) can provide a higher zoom than the one that is currently drawn; bitmaps fall back to the current zoom or 100%.
	 */
	private ImageData loadSourceImageData(ImageDescriptor overlay, CachedImageDataProvider provider)
	{
		ImageData data = overlay.getImageData(getZoomLevel() * 2);
		if (data == null) data = provider.getImageData(getZoomLevel());
		if (data == null) data = provider.getImageData(100);
		return data;
	}

	/**
	 * Computes the size that an image of width x height must get in order to fit into maxWidth x maxHeight, keeping its aspect ratio.
	 * An image that already fits is never changed (it is never scaled up).
	 */
	public static Point computeFitSize(int width, int height, int maxWidth, int maxHeight)
	{
		if ((width <= maxWidth && height <= maxHeight) || width <= 0 || height <= 0 || maxWidth <= 0 || maxHeight <= 0)
		{
			return new Point(width, height);
		}
		double scale = Math.min((double)maxWidth / width, (double)maxHeight / height);
		return new Point(Math.max(1, Math.min(maxWidth, (int)Math.round(width * scale))),
			Math.max(1, Math.min(maxHeight, (int)Math.round(height * scale))));
	}

	/**
	 * Scales the given image data (down) to the given size in pixels, averaging the covered source pixels (box filter on
	 * alpha-premultiplied colors) so that small results stay smooth. Returns 24 bit data with an alpha channel.
	 */
	public static ImageData scaleDown(ImageData src, int targetWidth, int targetHeight)
	{
		ImageData dst = new ImageData(targetWidth, targetHeight, 24, new PaletteData(0xFF, 0xFF00, 0xFF0000));
		dst.alphaData = new byte[targetWidth * targetHeight];

		ImageData mask = src.maskData != null && src.alphaData == null ? src.getTransparencyMask() : null;
		double xRatio = (double)src.width / targetWidth;
		double yRatio = (double)src.height / targetHeight;

		for (int dy = 0; dy < targetHeight; dy++)
		{
			double y0 = dy * yRatio;
			double y1 = (dy + 1) * yRatio;
			for (int dx = 0; dx < targetWidth; dx++)
			{
				double x0 = dx * xRatio;
				double x1 = (dx + 1) * xRatio;
				double red = 0, green = 0, blue = 0, alphaSum = 0, weightSum = 0;
				for (int sy = (int)Math.floor(y0); sy < Math.ceil(y1) && sy < src.height; sy++)
				{
					double wy = Math.min(y1, sy + 1) - Math.max(y0, sy);
					for (int sx = (int)Math.floor(x0); sx < Math.ceil(x1) && sx < src.width; sx++)
					{
						double weight = wy * (Math.min(x1, sx + 1) - Math.max(x0, sx));
						int pixel = src.getPixel(sx, sy);
						int alpha = src.getAlpha(sx, sy);
						if ((mask != null && mask.getPixel(sx, sy) == 0) || (src.transparentPixel != -1 && src.transparentPixel == pixel)) alpha = 0;
						RGB rgb = src.palette.getRGB(pixel);
						double premultipliedWeight = weight * alpha / 255.0;
						red += rgb.red * premultipliedWeight;
						green += rgb.green * premultipliedWeight;
						blue += rgb.blue * premultipliedWeight;
						alphaSum += premultipliedWeight;
						weightSum += weight;
					}
				}
				if (alphaSum > 0 && weightSum > 0)
				{
					int r = (int)Math.round(red / alphaSum);
					int g = (int)Math.round(green / alphaSum);
					int b = (int)Math.round(blue / alphaSum);
					dst.setPixel(dx, dy, ((r & 0xFF) << 0) | ((g & 0xFF) << 8) | ((b & 0xFF) << 16));
					dst.setAlpha(dx, dy, (int)Math.round(255 * alphaSum / weightSum));
				}
			}
		}
		return dst;
	}
}
