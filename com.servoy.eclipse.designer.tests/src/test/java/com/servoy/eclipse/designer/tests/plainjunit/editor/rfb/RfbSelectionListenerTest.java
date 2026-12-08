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

package com.servoy.eclipse.designer.tests.plainjunit.editor.rfb;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.runtime.IAdapterManager;
import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.views.contentoutline.ContentOutline;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.sablo.websocket.IClientService;

import com.servoy.eclipse.designer.editor.rfb.EditorWebsocketSession;
import com.servoy.eclipse.designer.editor.rfb.RfbSelectionListener;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.FormElementGroup;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.PersistIdentifier;

/**
 * {@link RfbSelectionListener}: sends the selection of the IDE to the browser editor. Only persists of the form (or of a form it inherits from) and
 * groups of the form are sent, as the identifiers that the browser editor knows; a persist in the context of another form is left out. A selection
 * that did not change is not sent again, unless forced, and an empty selection tells the editor that nothing is selected. A selection from the outline
 * is also set on the selection provider of the editor at once. The runnables are run at once (the ui thread and the event dispatcher are mocks); the
 * adapter manager gives back what is asked for when it is of that type; the elements and form are real.
 */
class RfbSelectionListenerTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<Platform> platformStatic;
	private MockedStatic<Display> displayStatic;
	private MockedStatic<ServoyModelFinder> finderStatic;
	private Solution solution;
	private Form form;
	private GraphicalComponent button;
	private ISelectionProvider selectionProvider;
	private RfbSelectionListener listener;
	private final List<Object[]> sent = new ArrayList<>();
	private FlattenedSolution flattened;

	@BeforeEach
	void setUp() throws Exception
	{
		solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		button = form.createNewGraphicalComponent(new Point(0, 0));
		button.setName("b1");
		flattened = mock(FlattenedSolution.class);
		when(flattened.getFormHierarchy(form)).thenReturn(List.of(form));
		IServoyModel model = mock(IServoyModel.class);
		when(model.getFlattenedSolution()).thenReturn(flattened);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);

		IAdapterManager adapters = mock(IAdapterManager.class);
		when(adapters.getAdapter(Mockito.any(), Mockito.<Class<Object>> any()))
			.thenAnswer(i -> i.getArgument(1, Class.class).isInstance(i.getArgument(0)) ? i.getArgument(0) : null);
		platformStatic = Mockito.mockStatic(Platform.class);
		platformStatic.when(Platform::getAdapterManager).thenReturn(adapters);

		Display display = mock(Display.class);
		Mockito.doAnswer(i -> {
			i.<Runnable> getArgument(0).run();
			return null;
		}).when(display).asyncExec(any());
		displayStatic = Mockito.mockStatic(Display.class);
		displayStatic.when(Display::getCurrent).thenReturn(display);

		EditorWebsocketSession session = mock(EditorWebsocketSession.class, Mockito.RETURNS_DEEP_STUBS);
		Mockito.doAnswer(i -> {
			i.<Runnable> getArgument(0).run();
			return null;
		}).when(session.getEventDispatcher()).addEvent(any(Runnable.class));
		IClientService service = session.getClientService(EditorWebsocketSession.EDITOR_SERVICE);
		Mockito.doAnswer(i -> {
			Object[] args = i.getArgument(1);
			sent.add((Object[])args[0]);
			return null;
		}).when(service).executeAsyncServiceCall(Mockito.eq("updateSelection"), any());
		selectionProvider = mock(ISelectionProvider.class);
		listener = new RfbSelectionListener(form, session, selectionProvider);
	}

	@AfterEach
	void tearDown()
	{
		displayStatic.close();
		platformStatic.close();
		finderStatic.close();
	}

	private String id(IPersist persist)
	{
		return PersistIdentifier.fromSimpleUUID(persist.getUUID()).toJSONString();
	}

	private List<String> lastSent()
	{
		Object[] last = sent.get(sent.size() - 1);
		List<String> ids = new ArrayList<>();
		for (Object o : last)
			ids.add((String)o);
		return ids;
	}

	@Test
	@DisplayName("an element of the form is sent with its identifier; the same selection again is not sent, a forced update sends it again")
	void sendsOnlyChanges()
	{
		ISelection selection = new StructuredSelection(button);

		listener.selectionChanged(mock(IWorkbenchPart.class), selection);
		listener.selectionChanged(mock(IWorkbenchPart.class), selection);
		int afterSecond = sent.size();
		listener.updateSelection(true);

		assertAll(() -> assertEquals(1, afterSecond), () -> assertEquals(2, sent.size()), () -> assertEquals(List.of(id(button)), lastSent()));
	}

	@Test
	@DisplayName("an empty selection tells the editor that nothing is selected")
	void emptySelection()
	{
		listener.selectionChanged(mock(IWorkbenchPart.class), new StructuredSelection(button));
		listener.selectionChanged(mock(IWorkbenchPart.class), StructuredSelection.EMPTY);

		assertAll(() -> assertEquals(2, sent.size()), () -> assertTrue(lastSent().isEmpty()));
	}

	@Test
	@DisplayName("a selection that is not structured is ignored")
	void notStructured()
	{
		listener.selectionChanged(mock(IWorkbenchPart.class), new org.eclipse.jface.text.TextSelection(0, 0));

		assertTrue(sent.isEmpty());
	}

	@Test
	@DisplayName("a persist context of another form is left out, one of this form is kept")
	void otherFormContext() throws Exception
	{
		Form other = solution.createNewForm(VALIDATOR, null, "f2", null, false, new Dimension(300, 200));

		listener.selectionChanged(mock(IWorkbenchPart.class), new StructuredSelection(List.of(PersistContext.create(button, other), PersistContext.create(button, form))));

		assertEquals(List.of(id(button)), lastSent());
	}

	@Test
	@DisplayName("an element of a form that this form inherits from is sent; one of an unrelated form is not")
	void inheritedAndUnrelated() throws Exception
	{
		Form superForm = solution.createNewForm(VALIDATOR, null, "parentForm", null, false, new Dimension(300, 200));
		GraphicalComponent inherited = superForm.createNewGraphicalComponent(new Point(0, 0));
		Form unrelated = solution.createNewForm(VALIDATOR, null, "unrelated", null, false, new Dimension(300, 200));
		GraphicalComponent foreign = unrelated.createNewGraphicalComponent(new Point(0, 0));
		when(flattened.getFormHierarchy(form)).thenReturn(List.of(form, superForm));

		listener.selectionChanged(mock(IWorkbenchPart.class), new StructuredSelection(List.of(foreign, inherited)));

		assertEquals(List.of(id(inherited)), lastSent());
	}

	@Test
	@DisplayName("a selection that only has elements of other forms sends nothing")
	void onlyForeign() throws Exception
	{
		Form unrelated = solution.createNewForm(VALIDATOR, null, "unrelated", null, false, new Dimension(300, 200));
		GraphicalComponent foreign = unrelated.createNewGraphicalComponent(new Point(0, 0));

		listener.selectionChanged(mock(IWorkbenchPart.class), new StructuredSelection(foreign));

		assertTrue(sent.isEmpty());
	}

	@Test
	@DisplayName("a group of this form is sent by its group id")
	void group() throws Exception
	{
		button.setGroupID("group_1");
		FormElementGroup group = new FormElementGroup("group_1", DesignerTestSolution.flattened(solution), form);

		listener.selectionChanged(mock(IWorkbenchPart.class), new StructuredSelection(group));

		assertEquals(List.of("group_1"), lastSent());
	}

	@Test
	@DisplayName("a selection that comes from the outline is also set on the selection provider of the editor")
	void fromOutline()
	{
		ISelection selection = new StructuredSelection(button);

		listener.selectionChanged(mock(ContentOutline.class), selection);

		verify(selectionProvider).setSelection(selection);
	}

	@Test
	@DisplayName("a selection that the editor set itself is remembered, so it is not sent back")
	void lastSelection()
	{
		StructuredSelection selection = new StructuredSelection(button);
		listener.setLastSelection(selection);

		listener.selectionChanged(mock(IWorkbenchPart.class), selection);

		assertTrue(sent.isEmpty());
	}
}
