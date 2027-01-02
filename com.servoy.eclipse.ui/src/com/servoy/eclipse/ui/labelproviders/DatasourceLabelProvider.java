/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2010 Servoy BV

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
package com.servoy.eclipse.ui.labelproviders;

import org.eclipse.jface.viewers.LabelProvider;
import org.eclipse.swt.graphics.Image;

import com.servoy.eclipse.model.util.AbstractMemServerWrapper;
import com.servoy.eclipse.model.util.TableWrapper;
import com.servoy.eclipse.ui.Activator;
import com.servoy.eclipse.ui.Messages;
import com.servoy.eclipse.ui.dialogs.TableContentProvider;

/**
 * LabelProvider for data sources.
 *
 * @author rgansevles
 */

public class DatasourceLabelProvider extends LabelProvider implements IDefaultImageProvider
{
//	public static final DatasourceLabelProvider INSTANCE_IMAGE_FULLY_QUALIFIED = new DatasourceLabelProvider(Messages.LabelNone, true, true);
	public static final DatasourceLabelProvider INSTANCE_NO_IMAGE_FULLY_QUALIFIED = new DatasourceLabelProvider(Messages.LabelNone, false, true);
	public static final DatasourceLabelProvider INSTANCE_IMAGE_NAMEONLY = new DatasourceLabelProvider(Messages.LabelNone, true, false);
//	public static final DatasourceLabelProvider INSTANCE_NO_IMAGE_NAMEONLY = new DatasourceLabelProvider(Messages.LabelNone, false, false);

	// looked up at each use instead of at class init: without OSGi (the unit tests) a class-init lookup stays null for the whole run; loadImageFromBundle caches, so every call returns the same image
	private static Image serverImage()
	{
		return Activator.getDefault().loadImageFromBundle("server.png");
	}

	private static Image tableImage()
	{
		return Activator.getDefault().loadImageFromBundle("portal.png");
	}

	private static Image viewImage()
	{
		return Activator.getDefault().loadImageFromBundle("view.png");
	}

	private final String defaultText;
	private final boolean showImage;
	private final boolean fullyQualifiedName;

	public DatasourceLabelProvider(String defaultText, boolean showImage, boolean fullyQualifiedName)
	{
		this.defaultText = defaultText;
		this.showImage = showImage;
		this.fullyQualifiedName = fullyQualifiedName;
	}

	@Override
	public String getText(Object value)
	{
		if (value == null || TableContentProvider.TABLE_NONE.equals(value))
		{
			return defaultText;
		}

		if (value instanceof TableWrapper)
		{
			TableWrapper tw = ((TableWrapper)value);
			if (tw.getTableName() == null)
			{
				// server
				return tw.getServerName();
			}
			if (fullyQualifiedName)
			{
				return tw.getServerName() + '.' + tw.getTableName();
			}
			return tw.getTableName();
		}
		else if (value instanceof AbstractMemServerWrapper)
		{
			AbstractMemServerWrapper serverWrapper = (AbstractMemServerWrapper)value;
			if (serverWrapper.getTableName() != null)
			{
				if (fullyQualifiedName) return serverWrapper.getLabel() + "/" + serverWrapper.getTableName();
				return serverWrapper.getTableName();
			}
			return serverWrapper.getLabel();
		}

		return Messages.LabelUnresolved;
	}

	@Override
	public Image getImage(Object element)
	{
		if (showImage && !TableContentProvider.TABLE_NONE.equals(element))
		{
			if (element instanceof TableWrapper)
			{
				TableWrapper tw = ((TableWrapper)element);
				if (tw.getTableName() == null)
				{
					// server
					return serverImage();
				}
				if (tw.isView()) return viewImage();
				return tableImage();
			}
			else if (element instanceof AbstractMemServerWrapper)
			{
				if (((AbstractMemServerWrapper)element).getTableName() == null)
				{
					// server
					return serverImage();
				}
				return tableImage();
			}
		}
		return super.getImage(element);
	}

	@Override
	public Image getDefaultImage()
	{
		return tableImage();
	}
}
