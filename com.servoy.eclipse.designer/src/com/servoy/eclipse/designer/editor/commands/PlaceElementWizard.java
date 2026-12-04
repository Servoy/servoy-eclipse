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

import org.eclipse.swt.widgets.Shell;

import com.servoy.eclipse.core.Activator;
import com.servoy.eclipse.core.elements.IFieldPositioner;
import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.VisualFormEditor;
import com.servoy.eclipse.designer.editor.rfb.RfbVisualFormEditorDesignPage;
import com.servoy.eclipse.ui.commands.Command;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.eclipse.ui.commands.CompoundCommand;
import com.servoy.j2db.IApplication;
import com.servoy.j2db.persistence.CSSPositionUtils;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.ISupportFormElements;
import com.servoy.j2db.persistence.LayoutContainer;

/**
 * A wizard of the form editor that asks what to place (in a dialog) and places it on the form of the editor, or in the css position container the
 * editor shows; the placing is one command on the command stack of the editor, so it can be undone.
 *
 * @author rgansevles
 */
public abstract class PlaceElementWizard
{
	protected final BaseVisualFormEditor editorPart;
	protected final IFieldPositioner fieldPositioner;
	protected final IApplication application;
	private final Object requestType;

	protected PlaceElementWizard(BaseVisualFormEditor editorPart, IFieldPositioner fieldPositioner, Object requestType)
	{
		this.editorPart = editorPart;
		this.fieldPositioner = fieldPositioner;
		this.requestType = requestType;
		this.application = Activator.getDefault().getDesignClient();
	}

	public Object getRequestType()
	{
		return requestType;
	}

	protected Shell getShell()
	{
		return editorPart.getSite().getShell();
	}

	/**
	 * The form of the editor for {@link IRepository#FORMS}, else null.
	 */
	protected IPersist getContext(int typeId)
	{
		return typeId == IRepository.FORMS ? editorPart.getForm() : null;
	}

	/**
	 * The element the wizard places in, the form of the editor by default.
	 */
	protected IPersist getTarget()
	{
		return editorPart.getForm();
	}

	/**
	 * Asks what to place, null when there is nothing to place or the user canceled.
	 */
	protected abstract DataRequest createRequest(IPersist target);

	/**
	 * Asks what to place and places it.
	 */
	public void run()
	{
		IPersist target = getTarget();
		DataRequest request = createRequest(target);
		if (request == null)
		{
			return;
		}
		Command command = createCommand(target, request);
		if (command == null)
		{
			return;
		}
		CompoundCommand compoundCommand = new CompoundCommand();
		compoundCommand.add(command);
		if (compoundCommand.canExecute())
		{
			editorPart.getAdapter(CommandStack.class).execute(compoundCommand);
		}
	}

	/**
	 * The command that places what the request asks for on the form (or the css position container that the editor shows), null when the request is
	 * not for a placing.
	 */
	protected Command createCommand(IPersist target, DataRequest request)
	{
		Form form = editorPart.getForm();
		ISupportFormElements parent = form;
		if (editorPart.getGraphicaleditor() instanceof RfbVisualFormEditorDesignPage rfbPage)
		{
			if (rfbPage.getShowedContainer() instanceof LayoutContainer &&
				CSSPositionUtils.isCSSPositionContainer((LayoutContainer)rfbPage.getShowedContainer()))
			{
				parent = rfbPage.getShowedContainer();
			}
		}

		Object type = request.getType();
		if (VisualFormEditor.REQ_PLACE_TAB.equals(type) || VisualFormEditor.REQ_PLACE_MEDIA.equals(type) || VisualFormEditor.REQ_PLACE_BEAN.equals(type) ||
			VisualFormEditor.REQ_PLACE_BUTTON.equals(type) || VisualFormEditor.REQ_PLACE_LABEL.equals(type) ||
			VisualFormEditor.REQ_PLACE_RECT_SHAPE.equals(type) || VisualFormEditor.REQ_PLACE_TEMPLATE.equals(type) ||
			VisualFormEditor.REQ_PLACE_COMPONENT.equals(type))
		{
			return new FormPlaceElementCommand(application, parent, request.getData(), type, request.getExtendedData(), fieldPositioner, null, null, form);
		}
		if (VisualFormEditor.REQ_PLACE_PORTAL.equals(type) && request instanceof DataFieldRequest dataFieldRequest)
		{
			return new FormPlacePortalCommand(application, parent, dataFieldRequest.getData(), type, dataFieldRequest.getExtendedData(), fieldPositioner,
				null, null, dataFieldRequest.fillText, dataFieldRequest.fillName, dataFieldRequest.placeAsLabels, dataFieldRequest.placeWithLabels, form);
		}
		if (VisualFormEditor.REQ_PLACE_FIELD.equals(type) && request instanceof DataFieldRequest dataFieldRequest)
		{
			return new FormPlaceFieldCommand(application, parent, type, dataFieldRequest.getExtendedData(), form, fieldPositioner, null, null, form,
				dataFieldRequest);
		}
		return null;
	}
}
