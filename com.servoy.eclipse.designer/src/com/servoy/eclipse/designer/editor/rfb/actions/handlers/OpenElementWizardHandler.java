/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2014 Servoy BV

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
package com.servoy.eclipse.designer.editor.rfb.actions.handlers;

import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.swt.widgets.Display;
import org.json.JSONObject;
import org.sablo.websocket.IServerService;

import com.servoy.eclipse.core.elements.IFieldPositioner;
import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.commands.PlaceElementWizard;
import com.servoy.eclipse.designer.editor.commands.PlaceFieldWizard;
import com.servoy.eclipse.designer.editor.commands.PlaceMediaWizard;
import com.servoy.eclipse.designer.editor.commands.PlacePortalWizard;
import com.servoy.eclipse.designer.editor.commands.PlaceSplitpaneWizard;
import com.servoy.eclipse.designer.editor.commands.PlaceTabpanelWizard;
import com.servoy.eclipse.designer.editor.commands.SaveAsTemplateAction;

/**
 * Opens a wizard of the form editor: place field, image, portal, tab panel, split pane or accordion panel, or save the selection as template.
 *
 * @author user
 */
public class OpenElementWizardHandler implements IServerService
{
	private final IFieldPositioner fieldPositioner;
	private final ISelectionProvider selectionProvider;
	private final BaseVisualFormEditor editorPart;

	private PlaceElementWizard fieldWizard, imageWizard, portalWizard, tabsWizard, splitWizard, accordionWizard;
	private SaveAsTemplateAction saveAsTemplateAction;

	public OpenElementWizardHandler(BaseVisualFormEditor editorPart, IFieldPositioner fieldPositioner, ISelectionProvider selectionProvider)
	{
		this.editorPart = editorPart;
		this.fieldPositioner = fieldPositioner;
		this.selectionProvider = selectionProvider;
	}

	void run(String wizardType)
	{
		if ("field".equals(wizardType))
		{
			if (fieldWizard == null) fieldWizard = new PlaceFieldWizard(editorPart, fieldPositioner);
			fieldWizard.run();
		}
		else if ("image".equals(wizardType))
		{
			if (imageWizard == null) imageWizard = new PlaceMediaWizard(editorPart, fieldPositioner);
			imageWizard.run();
		}
		else if ("portal".equals(wizardType))
		{
			if (portalWizard == null) portalWizard = new PlacePortalWizard(editorPart, fieldPositioner);
			portalWizard.run();
		}
		else if ("tabpanel".equals(wizardType))
		{
			if (tabsWizard == null) tabsWizard = new PlaceTabpanelWizard(editorPart, fieldPositioner, selectionProvider);
			tabsWizard.run();
		}
		else if ("splitpane".equals(wizardType))
		{
			if (splitWizard == null) splitWizard = new PlaceSplitpaneWizard(editorPart, fieldPositioner, selectionProvider);
			splitWizard.run();
		}
		else if ("accordion".equals(wizardType))
		{
			if (accordionWizard == null) accordionWizard = PlaceSplitpaneWizard.accordion(editorPart, fieldPositioner, selectionProvider);
			accordionWizard.run();
		}
		else if ("saveastemplate".equals(wizardType))
		{
			if (saveAsTemplateAction == null)
			{
				saveAsTemplateAction = new SaveAsTemplateAction(editorPart)
				{
					@Override
					protected ISelection getSelection()
					{
						return selectionProvider.getSelection();
					}
				};
			}
			saveAsTemplateAction.run();
		}
	}

	public Object executeMethod(String methodName, final JSONObject args)
	{
		Display.getDefault().asyncExec(new Runnable()
		{
			public void run()
			{
				OpenElementWizardHandler.this.run(args.optString("elementType"));
			}
		});
		return null;
	}
}
