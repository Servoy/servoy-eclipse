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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.core.repository.EclipseUserManager;
import com.servoy.eclipse.designer.editor.ElementSettingsModel;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.dataprocessing.BufferedDataSet;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.server.shared.SecurityInfo;

/**
 * {@link ElementSettingsModel}: the security page of the form editor. Per group it reads which rights (view, access) each element has, starting
 * from what the user manager has stored and else the form's implicit right, keeps the changes the user made in memory, and on save writes them
 * for the elements that are still on the form, resets the groups whose permissions were cleared, and drops stored rights of elements that are
 * gone. The form and its elements are real; the user manager is a mock.
 */
class ElementSettingsModelTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private Solution solution;
	private Form form;
	private GraphicalComponent label;
	private EclipseUserManager users;
	private final List<IPersist> fired = new ArrayList<>();

	@BeforeEach
	void setUp() throws Exception
	{
		solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		label = form.createNewGraphicalComponent(new Point(10, 10));
		label.setName("label1");
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		users = mock(EclipseUserManager.class);
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
	}

	private ElementSettingsModel settings()
	{
		return new ElementSettingsModel(form)
		{
			@Override
			protected EclipseUserManager getUserManager()
			{
				return users;
			}

			@Override
			protected String getClientId()
			{
				return "client";
			}

			@Override
			protected void firePersistChanged(IPersist changedForm)
			{
				fired.add(changedForm);
			}
		};
	}

	private void groups(String... names) throws Exception
	{
		List<Object[]> rows = new ArrayList<>();
		for (int i = 0; i < names.length; i++)
		{
			rows.add(new Object[] { Integer.valueOf(i), names[i] });
		}
		when(users.getGroups("client")).thenReturn(new BufferedDataSet(new String[] { "id", "name" }, rows));
	}

	@Test
	@DisplayName("without stored rights an element has the implicit rights of the form: all, or none when the form says no rights")
	void implicitRights()
	{
		ElementSettingsModel model = settings();
		model.setCurrentGroup("staff");
		boolean viewable = model.hasRight(label, IRepository.VIEWABLE);
		boolean accessible = model.hasRight(label, IRepository.ACCESSIBLE);
		form.setImplicitSecurityNoRights(true);

		assertAll(() -> assertTrue(viewable), () -> assertTrue(accessible), () -> assertFalse(settings().hasRight(label, IRepository.VIEWABLE)));
	}

	@Test
	@DisplayName("the rights stored for the group are used, found by the element id; a change is kept in memory for that group only")
	void storedAndChangedRights()
	{
		when(users.getSecurityInfos("staff", form)).thenReturn(List.of(new SecurityInfo(label.getUUID().toString(), IRepository.VIEWABLE)));
		ElementSettingsModel model = settings();
		model.setCurrentGroup("staff");

		boolean storedView = model.hasRight(label, IRepository.VIEWABLE);
		boolean storedAccess = model.hasRight(label, IRepository.ACCESSIBLE);
		IPersist changed = model.setAccessRight(true, label, IRepository.ACCESSIBLE);
		boolean nowAccess = model.hasRight(label, IRepository.ACCESSIBLE);
		model.setCurrentGroup("guests");
		boolean otherGroup = model.hasRight(label, IRepository.ACCESSIBLE);

		assertAll(() -> assertTrue(storedView), () -> assertFalse(storedAccess), () -> assertSame(label, changed), () -> assertTrue(nowAccess),
			() -> assertTrue(otherGroup), () -> assertTrue(fired.isEmpty()));
	}

	@Test
	@DisplayName("saving writes the changed rights of elements that are on the form and drops stored rights of elements that are gone")
	void save() throws Exception
	{
		groups("staff");
		List<SecurityInfo> stored = new ArrayList<>(List.of(new SecurityInfo("gone-element", IRepository.VIEWABLE),
			new SecurityInfo(label.getUUID().toString(), IRepository.VIEWABLE)));
		when(users.getSecurityInfos("staff", form)).thenReturn(stored);
		ElementSettingsModel model = settings();
		model.setCurrentGroup("staff");
		model.setAccessRight(false, label, IRepository.VIEWABLE);

		model.saveSecurityElements();

		assertAll(() -> verify(users).setFormSecurityAccess("client", "staff", Integer.valueOf(0), form.getUUID(), label.getUUID().toString(), "sol"),
			() -> assertEquals(1, stored.size()), () -> assertEquals(label.getUUID().toString(), stored.get(0).element_uid),
			() -> verify(users).writeSecurityInfoIfNeeded(form, false),
			() -> verify(users, never()).resetFormSecurityAccess(anyString(), anyString(), eq(form.getUUID())));
	}

	@Test
	@DisplayName("clearing the permissions of a group, or of all groups, resets them on save and ignores what was stored")
	void clearPermissions() throws Exception
	{
		groups("staff", "guests");
		when(users.getSecurityInfos("staff", form)).thenReturn(List.of(new SecurityInfo(label.getUUID().toString(), IRepository.IMPLICIT_FORM_NO_ACCESS)));
		ElementSettingsModel model = settings();
		model.setCurrentGroup("staff");
		boolean before = model.hasRight(label, IRepository.VIEWABLE);
		model.clearPermissionsForCurrentGroup();
		boolean afterClear = model.hasRight(label, IRepository.VIEWABLE);
		model.saveSecurityElements();
		ElementSettingsModel all = settings();
		all.clearAllPermissions();
		all.saveSecurityElements();

		assertAll(() -> assertFalse(before), () -> assertTrue(afterClear),
			() -> verify(users, Mockito.times(2)).resetFormSecurityAccess("client", "staff", form.getUUID()),
			() -> verify(users).resetFormSecurityAccess("client", "guests", form.getUUID()), () -> verify(users, never()).writeSecurityInfoIfNeeded(form, false));
	}

	@Test
	@DisplayName("the form elements of the security page are the form first and then its named elements")
	void formElements() throws Exception
	{
		form.createNewGraphicalComponent(new Point(50, 50));
		GraphicalComponent second = form.createNewGraphicalComponent(new Point(90, 90));
		second.setName("another");

		List<IPersist> elements = settings().getFormElements();

		assertAll(() -> assertEquals(3, elements.size()), () -> assertSame(form, elements.get(0)), () -> assertTrue(elements.contains(label)),
			() -> assertTrue(elements.contains(second)), () -> assertSame(form, settings().getForm()));
	}
}
