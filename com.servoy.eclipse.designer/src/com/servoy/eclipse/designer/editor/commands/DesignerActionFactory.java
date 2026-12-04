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
package com.servoy.eclipse.designer.editor.commands;

import org.eclipse.jface.resource.ImageDescriptor;

import com.servoy.eclipse.designer.Activator;


/**
 * Ids, texts and images of the actions in the form designer. The ids of the rfb commands are the command ids in plugin.xml, the editor shows
 * their key bindings in its context menu.
 *
 * @author rgansevles
 */

public final class DesignerActionFactory
{
	private DesignerActionFactory()
	{
	}

	public static final String GROUP_ID = "com.servoy.eclipse.designer.rfb.group";
	public static final String UNGROUP_ID = "com.servoy.eclipse.designer.rfb.ungroup";
	public static final String BRING_TO_FRONT_ID = "com.servoy.eclipse.designer.rfb.bringtofront";
	public static final String SEND_TO_BACK_ID = "com.servoy.eclipse.designer.rfb.sendtoback";
	public static final String BRING_TO_FRONT_ONE_STEP_ID = "com.servoy.eclipse.designer.rfb.bringtofrontonestep";
	public static final String SEND_TO_BACK_ONE_STEP_ID = "com.servoy.eclipse.designer.rfb.sendtobackonestep";
	public static final String SET_TAB_SEQUENCE_ID = "com.servoy.eclipse.designer.rfb.settabseq";
	public static final String SAME_WIDTH_ID = "com.servoy.eclipse.designer.rfb.samewidth";
	public static final String SAME_HEIGHT_ID = "com.servoy.eclipse.designer.rfb.sameheight";
	public static final String TOGGLE_ANCHORING_TOP_ID = "com.servoy.eclipse.designer.rfb.anchorTop";
	public static final String TOGGLE_ANCHORING_RIGHT_ID = "com.servoy.eclipse.designer.rfb.anchorRight";
	public static final String TOGGLE_ANCHORING_BOTTOM_ID = "com.servoy.eclipse.designer.rfb.anchorBottom";
	public static final String TOGGLE_ANCHORING_LEFT_ID = "com.servoy.eclipse.designer.rfb.anchorLeft";

	public static final String SAVE_AS_TEMPLATE_ID = "save-as-template-id";
	public static final String SAVE_AS_TEMPLATE_TEXT = "Save as template...";
	public static final String SAVE_AS_TEMPLATE_TOOLTIP = SAVE_AS_TEMPLATE_TEXT;
	public static final ImageDescriptor SAVE_AS_TEMPLATE_IMAGE = Activator.loadImageDescriptorFromBundle("template_save.png");
}
