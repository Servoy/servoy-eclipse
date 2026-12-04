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
package com.servoy.eclipse.designer.editor;

import java.util.ArrayList;
import java.util.EventObject;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jface.action.IAction;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorSite;
import org.eclipse.ui.ISelectionListener;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.actions.ActionFactory;
import org.eclipse.ui.part.EditorPart;
import org.eclipse.ui.views.contentoutline.IContentOutlinePage;
import org.eclipse.ui.views.properties.IPropertySheetPage;
import org.eclipse.ui.views.properties.PropertySheetPage;

import com.servoy.eclipse.core.resource.DesignPagetype;
import com.servoy.eclipse.designer.actions.CommandStackAction;
import com.servoy.eclipse.designer.actions.DesignerActionRegistry;
import com.servoy.eclipse.designer.actions.IUpdatableAction;
import com.servoy.eclipse.designer.outline.FormOutlinePage;
import com.servoy.eclipse.designer.property.UndoablePropertySheetEntry;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.eclipse.ui.commands.CommandStackListener;
import com.servoy.eclipse.ui.views.ModifiedPropertySheetPage;
import com.servoy.j2db.persistence.IPersist;

/**
 * Tab in form editor for designing the form visually.
 * <p>
 * It works on the command stack of the form editor and has the actions undo, redo, select all, delete, copy, cut and paste: the selection actions
 * are updated when the selection changes in the workbench, undo and redo when the command stack changes.
 *
 * @author rgansevles
 */

public abstract class BaseVisualFormEditorDesignPage extends EditorPart implements CommandStackListener, ISelectionListener
{
	protected final BaseVisualFormEditor editorPart;
	private ISelectionListener selectionChangedHandler;
	private ISelection currentSelection;

	private final DesignerActionRegistry actionRegistry = new DesignerActionRegistry();
	private final List<String> selectionActions = new ArrayList<>();
	private final List<String> stackActions = new ArrayList<>();

	public BaseVisualFormEditorDesignPage(BaseVisualFormEditor editorPart)
	{
		this.editorPart = editorPart;
	}

	public abstract DesignPagetype getDesignPagetype();

	/**
	 * The command stack of the form editor, shared by the design pages; a design page may be recreated.
	 */
	protected CommandStack getCommandStack()
	{
		return editorPart.getCommandStack();
	}

	@Override
	public void init(IEditorSite site, IEditorInput input) throws PartInitException
	{
		setSite(site);
		setInput(input);
		getCommandStack().addCommandStackListener(this);
		getSite().getWorkbenchWindow().getSelectionService().addSelectionListener(this);
		createActions();
		updateActions(stackActions);
	}

	@Override
	public void dispose()
	{
		getCommandStack().removeCommandStackListener(this);
		getSite().getWorkbenchWindow().getSelectionService().removeSelectionListener(this);
		actionRegistry.dispose();
		super.dispose();
	}

	@Override
	public void doSave(IProgressMonitor monitor)
	{
		getCommandStack().markSaveLocation();
	}

	@Override
	public void doSaveAs()
	{
		throw new RuntimeException("doSaveAs must be overridden");
	}

	@Override
	public boolean isDirty()
	{
		return getCommandStack().isDirty();
	}

	@Override
	public boolean isSaveAsAllowed()
	{
		return false;
	}

	/**
	 * @return the editorPart
	 */
	public BaseVisualFormEditor getEditorPart()
	{
		return editorPart;
	}

	protected DesignerActionRegistry getActionRegistry()
	{
		return actionRegistry;
	}

	protected List<String> getSelectionActions()
	{
		return selectionActions;
	}

	@Override
	public void commandStackChanged(EventObject event)
	{
		updateActions(stackActions);
	}

	protected void updateActions(List<String> actionIds)
	{
		for (String id : actionIds)
		{
			if (actionRegistry.getAction(id) instanceof IUpdatableAction action)
			{
				action.update();
			}
		}
	}

	protected void openViewers()
	{
		if (editorPart.getForm() != null)
		{
			getEditorSite().getShell().getDisplay().asyncExec(new Runnable()
			{
				public void run()
				{
					try
					{
						// So that we can get the editor up and displaying as soon as possible we will
						// push this off to
						// the next async cycle.
						if (!PlatformUI.getWorkbench().isClosing()) openViewers(getEditorSite()); // maybe workbench was closed meanwhile
					}
					catch (PartInitException e)
					{
						ServoyLog.logError(e);
					}
				}
			});
		}
	}

	/*
	 * Open the VCE Viewers if required to.
	 */
	protected void openViewers(IEditorSite site) throws PartInitException
	{
		// // Open the properties and Java beans viewer if we are in the Java or Java Browsing
		// perspective
		IWorkbenchPage page = site.getWorkbenchWindow().getActivePage();
		if (page == null)
		{
			return;
		}
		//
		// // Calling showView will open the editor if it isn't already opened, and bring it to the
		// front
		// // if it already is
		site.getPage().showView("org.eclipse.ui.views.PropertySheet", null, IWorkbenchPage.VIEW_VISIBLE);
	}

	protected abstract IAction createSelectAllAction();

	protected abstract IAction createDeleteAction();

	protected abstract IAction createCopyAction();

	protected abstract IAction createCutAction();

	protected abstract IAction createPasteAction();

	protected void createActions()
	{
		IAction action = new CommandStackAction.Undo(editorPart);
		actionRegistry.registerAction(action);
		stackActions.add(action.getId());

		action = new CommandStackAction.Redo(editorPart);
		actionRegistry.registerAction(action);
		stackActions.add(action.getId());

		actionRegistry.registerAction(createSelectAllAction());

		registerSelectionAction(createDeleteAction());
		registerSelectionAction(createCopyAction());
		registerSelectionAction(createCutAction());
		registerSelectionAction(createPasteAction());
	}

	private void registerSelectionAction(IAction action)
	{
		if (action != null)
		{
			actionRegistry.registerAction(action);
			selectionActions.add(action.getId());
		}
	}

	@SuppressWarnings("unchecked")
	@Override
	public <T> T getAdapter(final Class<T> type)
	{
		if (type == IPropertySheetPage.class)
		{
			Map<String, IAction> actions = new HashMap<String, IAction>();
			actions.put(ActionFactory.UNDO.getId(), actionRegistry.getAction(ActionFactory.UNDO.getId()));
			actions.put(ActionFactory.REDO.getId(), actionRegistry.getAction(ActionFactory.REDO.getId()));
			PropertySheetPage page = new ModifiedPropertySheetPage(actions);
			page.setRootEntry(new UndoablePropertySheetEntry(getCommandStack()));
			return (T)page;
		}
		if (type == IContentOutlinePage.class)
		{
			return (T)new FormOutlinePage(editorPart.getForm(), actionRegistry);
		}
		if (type == CommandStack.class)
		{
			return (T)getCommandStack();
		}
		if (type == DesignerActionRegistry.class)
		{
			return (T)actionRegistry;
		}
		return super.getAdapter(type);
	}

	public abstract void refreshAllParts();

	public abstract boolean showPersist(IPersist persist);

	public abstract void refreshPersists(List<IPersist> persists, boolean fullRefresh);

	@Override
	public void selectionChanged(final IWorkbenchPart part, ISelection newSelection)
	{
		// handle the selection when ui thread comes available, in case of may selection changed events, only the last one is handled, the others are skipped
		if (selectionChangedHandler == null)
		{
			selectionChangedHandler = createSelectionChangedHandler();
		}
		currentSelection = newSelection;

		Display.getCurrent().asyncExec(new Runnable()
		{
			public void run()
			{
				if (editorPart.isClosing() || editorPart.getSite() == null || editorPart.getSite().getWorkbenchWindow() == null || getEditorSite() == null ||
					getEditorSite().getShell() == null || getEditorSite().getShell().isDisposed())
				{
					return;
				}

				ISelection selection = currentSelection;
				if (selection == null)
				{
					// already handled
					return;
				}
				currentSelection = null;

				selectionChangedHandler.selectionChanged(part, selection);
			}
		});
	}

	protected ISelectionListener createSelectionChangedHandler()
	{
		return new ISelectionListener()
		{
			@Override
			public void selectionChanged(IWorkbenchPart part, ISelection selection)
			{
				updateActions(getSelectionActions());
			}
		};
	}
}
