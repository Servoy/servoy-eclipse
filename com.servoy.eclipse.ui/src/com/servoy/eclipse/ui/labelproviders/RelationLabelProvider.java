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

import org.eclipse.swt.graphics.Image;

import com.servoy.eclipse.core.util.EclipseDatabaseUtils;
import com.servoy.eclipse.ui.Activator;
import com.servoy.eclipse.ui.Messages;
import com.servoy.eclipse.ui.dialogs.RelationContentProvider.RelationsWrapper;
import com.servoy.eclipse.ui.util.UnresolvedValue;
import com.servoy.j2db.persistence.PersistEncapsulation;
import com.servoy.j2db.persistence.Relation;

/**
 * Label provider for relations.
 *
 * @author rgansevles
 *
 */
public class RelationLabelProvider extends SupportNameLabelProvider implements IPersistLabelProvider, IDefaultImageProvider
{
	public static final RelationLabelProvider INSTANCE_LAST_NAME_ONLY_NO_IMAGE = new RelationLabelProvider(Messages.LabelNone, false, true);
	public static final RelationLabelProvider INSTANCE_ALL_NO_IMAGE = new RelationLabelProvider(Messages.LabelNone, false, false);
	public static final RelationLabelProvider INSTANCE_LAST_NAME_ONLY = new RelationLabelProvider(Messages.LabelNone, true, true);
	public static final RelationLabelProvider INSTANCE_ALL = new RelationLabelProvider(Messages.LabelNone, true, false);

	// looked up at each use instead of at class init: without OSGi (the unit tests) a class-init lookup stays null for the whole run; loadImageFromBundle caches, so every call returns the same image
	private static Image relationImage()
	{
		return Activator.getDefault().loadImageFromBundle("relation.png");
	}

	private static Image globalRelationImage()
	{
		return Activator.getDefault().loadImageFromBundle("global_relation.png");
	}

	private static Image relationProtectedImage()
	{
		return Activator.getDefault().loadImageFromBundle("relation_protected.png");
	}

	private static Image globalRelationProtectedImage()
	{
		return Activator.getDefault().loadImageFromBundle("global_relation_protected.png");
	}

	private static Image relationPrivateImage()
	{
		return Activator.getDefault().loadImageFromBundle("relation_private.png");
	}

	private static Image globalRelationPrivateImage()
	{
		return Activator.getDefault().loadImageFromBundle("global_relation_private.png");
	}

	private final boolean lastNameOnly;
	private final boolean showImage;

	public RelationLabelProvider(String defaultText, boolean showImage, boolean lastNameOnly)
	{
		super(defaultText);
		this.showImage = showImage;
		this.lastNameOnly = lastNameOnly;
	}

	@Override
	public String getText(Object value)
	{
		if (value instanceof Relation[] && ((Relation[])value).length > 0)
		{
			if (lastNameOnly)
			{
				return ((Relation[])value)[((Relation[])value).length - 1].getName();
			}
			return EclipseDatabaseUtils.getRelationsString((Relation[])value);
		}
		if (value instanceof RelationsWrapper)
		{
			return getText(((RelationsWrapper)value).relations);
		}
		if (value instanceof UnresolvedValue)
		{
			return ((UnresolvedValue)value).getUnresolvedMessage();
		}
		return super.getText(value);
	}

	public static String getImageFileName(Relation relation)
	{
		String fileName = null;
		if (relation != null)
		{
			if (PersistEncapsulation.hasEncapsulation(relation, PersistEncapsulation.HIDE_IN_SCRIPTING_MODULE_SCOPE))
			{
				fileName = relation.isGlobal() ? "global_relation_private.png" : "relation_private.png";
			}
			else if (PersistEncapsulation.isModuleScope(relation, null))
			{
				fileName = relation.isGlobal() ? "global_relation_protected.png" : "relation_protected.png";
			}
			else
			{
				fileName = relation.isGlobal() ? "global_relation.png" : "relation.png";
			}
		}
		return fileName;
	}

	@Override
	public Image getDefaultImage()
	{
//		if (showImage)
//		{
		return relationImage();
//		}
//		return null;
	}

	@Override
	public Image getImage(Object element)
	{
		if (showImage)
		{
			if (element instanceof Relation)
			{
				if (PersistEncapsulation.hasEncapsulation((Relation)element, PersistEncapsulation.HIDE_IN_SCRIPTING_MODULE_SCOPE))
				{
					return ((Relation)element).isGlobal() ? globalRelationPrivateImage() : relationPrivateImage();
				}
				if (PersistEncapsulation.isModuleScope((Relation)element, null))
				{
					return ((Relation)element).isGlobal() ? globalRelationProtectedImage() : relationProtectedImage();
				}
				return ((Relation)element).isGlobal() ? globalRelationImage() : relationImage();
			}
			if (element instanceof Relation[] && ((Relation[])element).length > 0)
			{
				Relation[] relations = (Relation[])element;
				return getImage(relations[lastNameOnly ? relations.length - 1 : 0]);
			}
			if (element instanceof RelationsWrapper)
			{
				return getImage(((RelationsWrapper)element).relations);
			}
		}
		return super.getImage(element);
	}
}
