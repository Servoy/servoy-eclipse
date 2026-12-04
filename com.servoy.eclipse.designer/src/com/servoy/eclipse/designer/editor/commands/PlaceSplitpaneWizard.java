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

package com.servoy.eclipse.designer.editor.commands;

import org.eclipse.jface.viewers.ISelectionProvider;
import org.sablo.specification.ValuesConfig;

import com.servoy.eclipse.core.elements.IFieldPositioner;
import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.property.SetValueCommand;
import com.servoy.eclipse.ui.property.PersistPropertyHandler;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.StaticContentSpecLoader;
import com.servoy.j2db.persistence.TabPanel;

/**
 * Place SplitPane Wizard: the tab panel wizard with a horizontal split orientation, or the accordion orientation for the accordion panel wizard.
 */
public class PlaceSplitpaneWizard extends PlaceTabpanelWizard
{
	private final int orientation;
	private final String dialogTitle;

	public PlaceSplitpaneWizard(BaseVisualFormEditor editorPart, IFieldPositioner fieldPositioner, ISelectionProvider selectionProvider)
	{
		this(editorPart, fieldPositioner, selectionProvider, TabPanel.SPLIT_HORIZONTAL, "Select split pane form");
	}

	protected PlaceSplitpaneWizard(BaseVisualFormEditor editorPart, IFieldPositioner fieldPositioner, ISelectionProvider selectionProvider, int orientation,
		String dialogTitle)
	{
		super(editorPart, fieldPositioner, selectionProvider);
		this.orientation = orientation;
		this.dialogTitle = dialogTitle;
	}

	/**
	 * The accordion panel wizard.
	 */
	public static PlaceSplitpaneWizard accordion(BaseVisualFormEditor editorPart, IFieldPositioner fieldPositioner, ISelectionProvider selectionProvider)
	{
		return new PlaceSplitpaneWizard(editorPart, fieldPositioner, selectionProvider, TabPanel.ACCORDION_PANEL, "Select accordion panel form");
	}

	/**
	 * Always the form, also when a tab panel is selected.
	 */
	@Override
	protected IPersist getTarget()
	{
		return editorPart.getForm();
	}

	@Override
	protected DataRequest createRequest(IPersist target)
	{
		DataRequest request = super.createRequest(target);
		if (request != null)
		{
			request.getExtendedData().put(SetValueCommand.REQUEST_PROPERTY_PREFIX + StaticContentSpecLoader.PROPERTY_TABORIENTATION.getPropertyName(),
				Integer.valueOf(((ValuesConfig)PersistPropertyHandler.TAB_ORIENTATION_VALUES.getConfig()).getRealIndexOf(Integer.valueOf(orientation))));
		}
		return request;
	}

	@Override
	protected String getDialogTitle()
	{
		return dialogTitle;
	}
}
