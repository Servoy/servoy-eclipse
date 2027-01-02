/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2027 Servoy BV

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

package com.servoy.eclipse.ui.tests.utils;

import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import org.eclipse.core.databinding.observable.Realm;
import org.eclipse.jface.databinding.swt.DisplayRealm;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IEditorSite;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PartInitException;

/**
 * Opens an Eclipse editor part without a workbench: a mocked {@link IEditorSite} whose shell, window and page are those of the
 * {@link UiTestFixture}, then {@code init(site, input)} and {@code createPartControl} on a real composite, all inside the SWT data
 * binding realm of the display (editors that bind widgets need a default realm, the workbench sets one).
 */
public final class EditorHarness<E extends IEditorPart> implements AutoCloseable
{
	private final UiTestFixture ui;
	private final E editor;
	private final IEditorSite site = mock(IEditorSite.class);
	private final IWorkbenchWindow window = mock(IWorkbenchWindow.class);
	private final IWorkbenchPage page = mock(IWorkbenchPage.class);
	private final Shell editorShell;
	private final Realm realm;
	private boolean closed;

	public EditorHarness(UiTestFixture ui, E editor, IEditorInput input) throws PartInitException
	{
		this.ui = ui;
		this.editor = editor;
		editorShell = new Shell(ui.display());
		editorShell.setLayout(new FillLayout());
		editorShell.setSize(1000, 800);
		doReturn(editorShell).when(site).getShell();
		doReturn(window).when(site).getWorkbenchWindow();
		doReturn(page).when(site).getPage();
		doReturn(editorShell).when(window).getShell();
		doReturn(page).when(window).getActivePage();
		realm = DisplayRealm.getRealm(ui.display());

		PartInitException[] failure = new PartInitException[1];
		inRealm(() -> {
			try
			{
				editor.init(site, input);
				Composite parent = new Composite(editorShell, SWT.NONE);
				parent.setLayout(new FillLayout());
				editor.createPartControl(parent);
				editorShell.layout(true, true);
			}
			catch (PartInitException e)
			{
				failure[0] = e;
			}
		});
		if (failure[0] != null) throw failure[0];
		pump();
	}

	/**
	 * Runs the code with the SWT realm as default realm, as the workbench does for all UI code.
	 */
	public void inRealm(Runnable code)
	{
		Realm.runWithDefault(realm, code);
	}

	/**
	 * Runs the queued asyncExecs (editors refresh and flag dirty asynchronously) inside the realm.
	 */
	public void pump()
	{
		inRealm(ui::pump);
	}

	public E editor()
	{
		return editor;
	}

	public IEditorSite site()
	{
		return site;
	}

	public IWorkbenchPage page()
	{
		return page;
	}

	public Shell shell()
	{
		return editorShell;
	}

	@Override
	public void close()
	{
		if (closed) return;
		closed = true;
		inRealm(() -> {
			editor.dispose();
			if (!editorShell.isDisposed()) editorShell.dispose();
			ui.pump();
		});
	}
}
