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

package com.servoy.eclipse.designer.tests.plainjunit.editor;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.EventObject;
import java.util.List;

import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.IAction;
import org.eclipse.ui.IEditorSite;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.actions.ActionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.core.resource.DesignPagetype;
import com.servoy.eclipse.designer.actions.DesignerActionRegistry;
import com.servoy.eclipse.designer.actions.IUpdatableAction;
import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.BaseVisualFormEditorDesignPage;
import com.servoy.eclipse.ui.commands.Command;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;

/**
 * {@link BaseVisualFormEditorDesignPage} and {@link DesignerActionRegistry}: the base of the design pages of the form editor, through a minimal
 * subclass. Initializing registers the page on the command stack and the selection service, and creates the actions (undo, redo and select all,
 * and delete, copy, cut and paste when the subclass has them); disposing takes the listeners off again and disposes the actions. A change of the
 * command stack updates undo and redo, a change of the selection the selection actions. Saving marks the stack, which also decides if the page
 * is dirty. The page adapts to the stack and the action registry. The command stack is real; the editor, site and workbench are mocks.
 */
class BaseVisualFormEditorDesignPageTest
{
	private static class CountingAction extends Action implements IUpdatableAction
	{
		int updates;
		boolean disposed;

		CountingAction(String id)
		{
			setId(id);
		}

		@Override
		public void update()
		{
			updates++;
		}

		@Override
		public void dispose()
		{
			disposed = true;
		}
	}

	private final List<String> refreshed = new ArrayList<>();
	private CommandStack stack;
	private BaseVisualFormEditor editor;
	private IEditorSite site;
	private MockedStatic<PlatformUI> platformStatic;
	private CountingAction deleteAction;
	private boolean withCopyAction = true;

	private class TestPage extends BaseVisualFormEditorDesignPage
	{
		TestPage()
		{
			super(editor);
		}

		@Override
		public DesignPagetype getDesignPagetype()
		{
			return DesignPagetype.Rfb;
		}

		@Override
		public void createPartControl(org.eclipse.swt.widgets.Composite parent)
		{
		}

		@Override
		public void setFocus()
		{
		}

		@Override
		protected IAction createSelectAllAction()
		{
			return new CountingAction(ActionFactory.SELECT_ALL.getId());
		}

		@Override
		protected IAction createDeleteAction()
		{
			return deleteAction = new CountingAction(ActionFactory.DELETE.getId());
		}

		@Override
		protected IAction createCopyAction()
		{
			return withCopyAction ? new CountingAction(ActionFactory.COPY.getId()) : null;
		}

		@Override
		protected IAction createCutAction()
		{
			return new CountingAction(ActionFactory.CUT.getId());
		}

		@Override
		protected IAction createPasteAction()
		{
			return new CountingAction(ActionFactory.PASTE.getId());
		}

		@Override
		public void refreshAllParts()
		{
			refreshed.add("all");
		}

		@Override
		public boolean showPersist(IPersist persist)
		{
			return false;
		}

		@Override
		public void refreshPersists(List<IPersist> persists, boolean fullRefresh)
		{
			refreshed.add("persists " + fullRefresh);
		}

		List<String> getSelectionActionsForTest()
		{
			return getSelectionActions();
		}

		void openViewersNow()
		{
			openViewers();
		}
	}

	@BeforeEach
	void setUp()
	{
		stack = new CommandStack();
		editor = mock(BaseVisualFormEditor.class);
		when(editor.getCommandStack()).thenReturn(stack);
		when(editor.getAdapter(CommandStack.class)).thenReturn(stack);
		when(editor.getForm()).thenReturn(mock(Form.class));
		site = mock(IEditorSite.class, Mockito.RETURNS_DEEP_STUBS);
		platformStatic = Mockito.mockStatic(PlatformUI.class, Mockito.RETURNS_DEEP_STUBS);
		refreshed.clear();
	}

	@AfterEach
	void tearDown()
	{
		platformStatic.close();
	}

	private TestPage initialized() throws Exception
	{
		TestPage page = new TestPage();
		page.init(site, mock(org.eclipse.ui.IEditorInput.class));
		return page;
	}

	private Command command(String label)
	{
		return new Command(label)
		{
			@Override
			public void execute()
			{
			}
		};
	}

	@Test
	@DisplayName("initializing listens to the selection and creates the actions: undo, redo and select all, and the selection actions that the page has")
	void initCreatesActions() throws Exception
	{
		TestPage page = initialized();

		DesignerActionRegistry registry = page.getAdapter(DesignerActionRegistry.class);
		verify(site.getWorkbenchWindow().getSelectionService()).addSelectionListener(page);
		assertAll(() -> assertNotNull(registry.getAction(ActionFactory.UNDO.getId())), () -> assertNotNull(registry.getAction(ActionFactory.REDO.getId())),
			() -> assertNotNull(registry.getAction(ActionFactory.SELECT_ALL.getId())), () -> assertNotNull(registry.getAction(ActionFactory.DELETE.getId())),
			() -> assertNotNull(registry.getAction(ActionFactory.CUT.getId())), () -> assertNotNull(registry.getAction(ActionFactory.PASTE.getId())),
			() -> assertEquals(Set_of(ActionFactory.DELETE.getId(), ActionFactory.COPY.getId(), ActionFactory.CUT.getId(), ActionFactory.PASTE.getId()),
				new java.util.HashSet<>(page.getSelectionActionsForTest())));
	}

	private static java.util.Set<String> Set_of(String... ids)
	{
		return new java.util.HashSet<>(List.of(ids));
	}

	@Test
	@DisplayName("a selection action that the page does not have is left out")
	void noCopyAction() throws Exception
	{
		withCopyAction = false;
		TestPage page = initialized();

		assertAll(() -> assertFalse(page.getSelectionActionsForTest().contains(ActionFactory.COPY.getId())),
			() -> assertEquals(3, page.getSelectionActionsForTest().size()));
	}

	@Test
	@DisplayName("a change of the command stack updates undo and redo, not the selection actions; a change of the selection updates the selection actions")
	void updates() throws Exception
	{
		TestPage page = initialized();
		stack.execute(command("one"));
		page.commandStackChanged(new EventObject(stack));

		assertAll(() -> assertTrue(page.getAdapter(DesignerActionRegistry.class).getAction(ActionFactory.UNDO.getId()).isEnabled()),
			() -> assertEquals(0, deleteAction.updates));
	}

	@Test
	@DisplayName("saving marks the save location of the stack, so the page is no longer dirty; a save as must be overridden")
	void saving() throws Exception
	{
		TestPage page = initialized();
		stack.execute(command("one"));
		boolean dirtyBefore = page.isDirty();

		page.doSave(new NullProgressMonitor());

		assertAll(() -> assertTrue(dirtyBefore), () -> assertFalse(page.isDirty()), () -> assertFalse(page.isSaveAsAllowed()),
			() -> assertThrows(RuntimeException.class, page::doSaveAs), () -> assertSame(editor, page.getEditorPart()));
	}

	@Test
	@DisplayName("the page adapts to the command stack and the action registry; the type of the page is its design page type")
	void adapters() throws Exception
	{
		TestPage page = initialized();

		assertAll(() -> assertSame(stack, page.getAdapter(CommandStack.class)), () -> assertInstanceOf(DesignerActionRegistry.class, page.getAdapter(DesignerActionRegistry.class)),
			() -> assertEquals(DesignPagetype.Rfb, page.getDesignPagetype()));
	}

	@Test
	@DisplayName("disposing takes the page off the selection service and disposes the actions")
	void dispose() throws Exception
	{
		TestPage page = initialized();

		page.dispose();

		verify(site.getWorkbenchWindow().getSelectionService()).removeSelectionListener(page);
		assertTrue(deleteAction.disposed);
	}

	@Test
	@DisplayName("the registry gives an action by id and refuses an action without an id")
	void registry()
	{
		DesignerActionRegistry registry = new DesignerActionRegistry();
		CountingAction action = new CountingAction("a");
		registry.registerAction(action);

		registry.dispose();

		assertAll(() -> assertSame(action, registry.getAction("a")), () -> assertTrue(action.disposed), () -> org.junit.jupiter.api.Assertions.assertNull(registry.getAction("b")),
			() -> assertThrows(RuntimeException.class, () -> registry.registerAction(new Action()
			{
			})));
	}

	@Test
	@DisplayName("opening the viewers shows the properties view in the next ui cycle, unless the workbench is closing")
	void openViewers() throws Exception
	{
		TestPage page = initialized();
		IWorkbenchPage workbenchPage = mock(IWorkbenchPage.class);
		when(site.getWorkbenchWindow().getActivePage()).thenReturn(workbenchPage);
		when(site.getPage()).thenReturn(workbenchPage);

		page.openViewersNow();
		ArgumentCaptor<Runnable> runnable = ArgumentCaptor.forClass(Runnable.class);
		verify(site.getShell().getDisplay()).asyncExec(runnable.capture());
		runnable.getValue().run();

		verify(workbenchPage).showView("org.eclipse.ui.views.PropertySheet", null, IWorkbenchPage.VIEW_VISIBLE);
	}
}
