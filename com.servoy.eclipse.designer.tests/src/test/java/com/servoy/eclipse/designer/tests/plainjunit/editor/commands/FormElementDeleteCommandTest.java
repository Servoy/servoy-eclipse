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

package com.servoy.eclipse.designer.tests.plainjunit.editor.commands;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.repository.EclipseUserManager;
import com.servoy.eclipse.designer.editor.commands.FormElementDeleteCommand;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.ISupportChilds;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;

/**
 * {@link FormElementDeleteCommand}: deletes elements from a form and puts them back on undo. An element that subforms override is deleted from
 * those subforms too when the user confirms, and the changed subforms are saved; an element with security info is only deleted when the user
 * confirms; a declined element stays. The label names the deleted elements. The form, its subforms and the elements are real; the developer model
 * and the user manager are mocks, the dialogs are answers given by the test, and the repository delete is a remove from the parent.
 */
class FormElementDeleteCommandTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private Solution solution;
	private Form form;
	private Form subform;
	private WebComponent button;
	private WebComponent other;
	private IDeveloperServoyModel model;
	private ServoyProject project;
	private EclipseUserManager users;
	private boolean confirmOverriding = true;
	private boolean confirmSecurity = true;
	private final List<String> asked = new ArrayList<>();
	private int selectionCleared;

	@BeforeAll
	static void loadSpecs()
	{
		DesignerTestSolution.loadComponentSpecs();
	}

	@AfterAll
	static void unloadSpecs()
	{
		DesignerTestSolution.unloadComponentSpecs();
	}

	@BeforeEach
	void setUp() throws Exception
	{
		solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		button = form.createNewWebComponent("b1", DesignerTestSolution.BUTTON);
		other = form.createNewWebComponent("b2", DesignerTestSolution.BUTTON);
		subform = solution.createNewForm(VALIDATOR, null, "sub", null, false, new Dimension(300, 200));
		subform.setExtendsID(form.getUUID().toString());
		model = mock(IDeveloperServoyModel.class);
		users = mock(EclipseUserManager.class);
		when(model.getUserManager()).thenReturn(users);
		project = mock(ServoyProject.class);
		when(model.getActiveProject()).thenReturn(project);
		when(model.getEditingFlattenedSolution(any(IPersist.class))).thenReturn(DesignerTestSolution.flattened(solution));
	}

	private FormElementDeleteCommand delete(IPersist... persists)
	{
		return new FormElementDeleteCommand(persists)
		{
			@Override
			protected IDeveloperServoyModel getServoyModel()
			{
				return model;
			}

			@Override
			protected boolean confirmDeleteOverriding(String name, List<IPersist> overriding)
			{
				asked.add("overriding " + name + " in " + overriding.size());
				return confirmOverriding;
			}

			@Override
			protected boolean confirmDeleteWithSecurityInfo(String name)
			{
				asked.add("security " + name);
				return confirmSecurity;
			}

			@Override
			protected void clearSelection()
			{
				selectionCleared++;
			}

			@Override
			protected void deleteObject(IPersist persist) throws RepositoryException
			{
				persist.getParent().removeChild(persist);
			}

			@Override
			protected void undeleteObject(ISupportChilds parent, IPersist persist, int index) throws RepositoryException
			{
				parent.addChild(persist);
			}
		};
	}

	private static boolean contains(Form form, IPersist persist)
	{
		return form.getAllObjectsAsList().contains(persist);
	}

	@Test
	@DisplayName("a command without elements or with an element without a parent is refused")
	void refused()
	{
		assertAll(() -> assertThrows(IllegalArgumentException.class, () -> new FormElementDeleteCommand((IPersist[])null)),
			() -> assertThrows(IllegalArgumentException.class, () -> new FormElementDeleteCommand(solution)));
	}

	@Test
	@DisplayName("deleting removes the element from the form, tells the model, empties the selection and names the element; undo puts it back")
	void deleteAndUndo()
	{
		FormElementDeleteCommand command = delete(button);

		command.execute();
		boolean gone = !contains(form, button);
		String label = command.getLabel();
		command.undo();

		assertAll(() -> assertTrue(gone), () -> assertEquals("delete element b1", label), () -> assertEquals(1, selectionCleared),
			() -> assertTrue(contains(form, button)), () -> assertTrue(contains(form, other)), () -> assertEquals(List.of(), asked),
			() -> assertEquals(1, command.getPersists().length));
		verify(model, times(2)).firePersistsChanged(anyBoolean(), any());
	}

	@Test
	@DisplayName("several elements are deleted in one command and the label lists them")
	void deleteSeveral()
	{
		FormElementDeleteCommand command = delete(button, other);

		command.execute();

		assertAll(() -> assertEquals("delete elements b1 b2", command.getLabel()), () -> assertFalse(contains(form, button)),
			() -> assertFalse(contains(form, other)));
	}

	@Test
	@DisplayName("an element with security info is deleted when confirmed and stays when declined")
	void securityInfo()
	{
		when(users.hasSecurityInfo(button)).thenReturn(true);
		FormElementDeleteCommand confirmed = delete(button);
		confirmed.execute();
		boolean deleted = !contains(form, button);
		confirmed.undo();

		confirmSecurity = false;
		FormElementDeleteCommand declined = delete(button, other);
		declined.execute();

		assertAll(() -> assertTrue(deleted), () -> assertEquals(List.of("security b1", "security b1"), asked), () -> assertTrue(contains(form, button)),
			() -> assertFalse(contains(form, other)), () -> assertEquals("delete element b2", declined.getLabel()));
	}

	@Test
	@DisplayName("an element that a subform overrides is deleted from the subform too when confirmed, and the subform is saved")
	void overriddenInSubform() throws Exception
	{
		WebComponent override = subform.createNewWebComponent("b1", DesignerTestSolution.BUTTON);
		override.setExtendsID(button.getUUID().toString());
		subform.clearChanged();
		FormElementDeleteCommand command = delete(button);

		command.execute();

		assertAll(() -> assertEquals(List.of("overriding b1 in 1"), asked), () -> assertFalse(contains(form, button)),
			() -> assertFalse(contains(subform, override)), () -> assertEquals("delete elements b1 b1", command.getLabel()));
		verify(project).saveEditingSolutionNodes(any(IPersist[].class), org.mockito.ArgumentMatchers.eq(false));
	}

	@Test
	@DisplayName("when the delete from the subforms is declined the element is not deleted at all")
	void overriddenDeclined() throws Exception
	{
		WebComponent override = subform.createNewWebComponent("b1", DesignerTestSolution.BUTTON);
		override.setExtendsID(button.getUUID().toString());
		confirmOverriding = false;
		FormElementDeleteCommand command = delete(button, other);

		command.execute();

		assertAll(() -> assertTrue(contains(subform, override)), () -> assertEquals(List.of("overriding b1 in 1"), asked),
			() -> assertEquals("delete element b2", command.getLabel()), () -> assertFalse(contains(form, other)));
	}
}
