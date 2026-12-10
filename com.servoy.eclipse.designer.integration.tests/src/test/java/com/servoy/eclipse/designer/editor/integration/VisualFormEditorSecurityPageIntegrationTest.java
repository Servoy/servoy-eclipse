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

package com.servoy.eclipse.designer.editor.integration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Point;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Table;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.core.repository.EclipseUserManager;
import com.servoy.eclipse.designer.editor.VisualFormEditor;
import com.servoy.eclipse.designer.editor.VisualFormEditorSecurityPage;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.SecurityInfo;

/**
 * The security page of {@link VisualFormEditor} on a real form, with a permission of the resources project of the test solution, used as a user does:
 * the permissions are in the first table, the named elements of the form (the form first) in the second; the toggle and clear buttons change the
 * rights of the selected permission and make the editor dirty, and saving the editor writes the rights to the user manager; the "no rights" check box
 * changes the implicit security of the form.
 */
@DisplayName("security page of the form editor")
public class VisualFormEditorSecurityPageIntegrationTest extends AbstractFormEditorIntegrationTest
{
	private static final String TEST_SOLUTION = "test_svy21831_security";
	private static final String PERMISSION = "svy21831_permission";

	private VisualFormEditor editor;
	private Form form;
	private Field field;
	private VisualFormEditorSecurityPage page;

	public VisualFormEditorSecurityPageIntegrationTest()
	{
		super(TEST_SOLUTION);
	}

	@BeforeAll
	public static void deleteProjectsBeforeClass() throws Exception
	{
		deleteTestProjects(TEST_SOLUTION);
	}

	private static EclipseUserManager userManager()
	{
		return ServoyModelManager.getServoyModelManager().getServoyModel().getUserManager();
	}

	private static String clientId()
	{
		return ApplicationServerRegistry.get().getClientId();
	}

	@BeforeEach
	public void setUp() throws Throwable
	{
		activateTestSolution();
		if (userManager().getGroupId(clientId(), PERMISSION) == -1) userManager().createGroup(clientId(), PERMISSION);
		Form saved = newForm("svy21831_security");
		Field f = saved.createNewField(new Point(20, 20));
		f.setName("secured_field");
		save(saved);
		editor = openFormEditor(saved);
		form = editor.getForm();
		field = (Field)form.getChild(f.getUUID());
		runOnDisplayThread(() -> {
			page = (VisualFormEditorSecurityPage)showPage(editor, "Security");
			page.doRefresh();
			select(permissions(), indexOfPermission());
		});
	}

	@AfterEach
	public void tearDown() throws Throwable
	{
		closeWithoutSaving(editor);
		editor = null;
	}

	private Table permissions()
	{
		return widgets(page, Table.class).get(0);
	}

	private Table elements()
	{
		return widgets(page, Table.class).get(1);
	}

	private int indexOfPermission()
	{
		for (int i = 0; i < permissions().getItemCount(); i++)
			if (PERMISSION.equals(permissions().getItem(i).getText())) return i;
		throw new AssertionError("the permission is not in the table of the page");
	}

	/** the access of the field for the permission as the user manager has it after saving, or null when it has none */
	private Integer savedAccessOfTheField()
	{
		List<SecurityInfo> infos = userManager().getSecurityInfos(PERMISSION, form);
		if (infos == null) return null;
		return infos.stream().filter(info -> info.element_uid.contains(field.getUUID().toString())).map(info -> Integer.valueOf(info.access)).findFirst()
			.orElse(null);
	}

	@Test
	@DisplayName("the permission of the resources project is shown, with the form and its named field as elements")
	public void tablesOfThePage() throws Throwable
	{
		String[] texts = new String[2];
		int[] count = new int[1];
		runOnDisplayThread(() -> {
			count[0] = elements().getItemCount();
			texts[0] = elements().getItem(0).getText();
			texts[1] = elements().getItem(1).getText();
		});

		assertAll(() -> assertEquals(2, count[0]), () -> assertTrue(texts[0].endsWith(form.getName()) && texts[0].contains("this form"), texts[0]),
			() -> assertTrue(texts[1].startsWith("secured_field"), texts[1]));
	}

	@Test
	@DisplayName("toggle viewable takes the right from every element, makes the editor dirty, and saving writes it to the user manager")
	public void toggleViewableAndSave() throws Throwable
	{
		runOnDisplayThread(() -> click(button(page, "Toggle Viewable")));
		boolean dirty = editor.isDirty();
		runOnDisplayThread(() -> editor.doSave(null));
		waitForWorkspaceBuildJobs();
		Integer access = savedAccessOfTheField();

		assertAll(() -> assertTrue(dirty), () -> assertFalse(editor.isDirty()), () -> assertNotNull(access, "the field should have a saved access"),
			() -> assertEquals(0, access.intValue() & IRepository.VIEWABLE, "not viewable"),
			() -> assertEquals(IRepository.ACCESSIBLE, access.intValue() & IRepository.ACCESSIBLE, "still accessible"));
	}

	@Test
	@DisplayName("toggle accessible and then clear the selected permission saves no access for the field")
	public void toggleAndClear() throws Throwable
	{
		runOnDisplayThread(() -> {
			click(button(page, "Toggle Accessible"));
			click(button(page, "Clear Selected Permission"));
			editor.doSave(null);
		});
		waitForWorkspaceBuildJobs();

		assertEquals(null, savedAccessOfTheField());
	}

	@Test
	@DisplayName("clear all permissions after a toggle saves no access for the field")
	public void clearAll() throws Throwable
	{
		runOnDisplayThread(() -> {
			click(button(page, "Toggle Viewable"));
			click(button(page, "Clear All Permissions"));
			editor.doSave(null);
		});
		waitForWorkspaceBuildJobs();

		assertEquals(null, savedAccessOfTheField());
	}

	@Test
	@DisplayName("the no rights check box sets the implicit security of the form and makes the editor dirty")
	public void noRights() throws Throwable
	{
		boolean before = form.getImplicitSecurityNoRights();
		runOnDisplayThread(() -> click(button(page, "No rights unless explicitly specified")));

		assertAll(() -> assertFalse(before), () -> assertTrue(form.getImplicitSecurityNoRights()), () -> assertTrue(editor.isDirty()));
	}

	/**
	 * Clicks in the cell of the column (1 viewable, 2 accessible) of the row of the elements table, as a user does: the click selects the row, then
	 * the table viewer starts its cell editor on the mouse down in the cell (only with one selected row), and the check box cell editor flips the
	 * value at once.
	 */
	private void clickCell(int row, int column)
	{
		Rectangle bounds = elements().getItem(row).getBounds(column);
		if (bounds.width == 0 || bounds.height == 0)
		{
			throw new AssertionError("the cell " + row + "," + column + " has no size: " + bounds + ", table " + elements().getBounds() + " visible " +
				elements().isVisible() + ", page " + page.getBounds());
		}
		select(elements(), row);
		Event down = new Event();
		down.x = bounds.x + bounds.width / 2;
		down.y = bounds.y + bounds.height / 2;
		down.button = 1;
		down.count = 1;
		elements().notifyListeners(SWT.MouseDown, down);
		Event up = new Event();
		up.x = down.x;
		up.y = down.y;
		up.button = 1;
		up.count = 1;
		elements().notifyListeners(SWT.MouseUp, up);
	}

	@Test
	@DisplayName("unchecking viewable of the field in the table also takes its access, makes the editor dirty, and saving writes no rights for it")
	public void uncheckViewableCell() throws Throwable
	{
		runOnDisplayThread(() -> clickCell(1, VisualFormEditorSecurityPage.CI_VIEWABLE));
		boolean dirty = editor.isDirty();
		runOnDisplayThread(() -> editor.doSave(null));
		waitForWorkspaceBuildJobs();
		Integer access = savedAccessOfTheField();

		assertAll(() -> assertTrue(dirty), () -> assertNotNull(access, "the field should have a saved access"),
			() -> assertEquals(0, access.intValue(), "neither viewable nor accessible"));
	}

	@Test
	@DisplayName("unchecking only accessible of the field keeps it viewable")
	public void uncheckAccessibleCell() throws Throwable
	{
		runOnDisplayThread(() -> clickCell(1, VisualFormEditorSecurityPage.CI_ACCESSABLE));
		runOnDisplayThread(() -> editor.doSave(null));
		waitForWorkspaceBuildJobs();
		Integer access = savedAccessOfTheField();

		assertAll(() -> assertNotNull(access, "the field should have a saved access"), () -> assertEquals(IRepository.VIEWABLE, access.intValue()));
	}

	@Test
	@DisplayName("when the form is not viewable the cells of its elements cannot be edited")
	public void formNotViewableDisablesElements() throws Throwable
	{
		runOnDisplayThread(() -> {
			clickCell(0, VisualFormEditorSecurityPage.CI_VIEWABLE);
			clickCell(1, VisualFormEditorSecurityPage.CI_ACCESSABLE);
			editor.doSave(null);
		});
		waitForWorkspaceBuildJobs();

		assertEquals(null, savedAccessOfTheField(), "the click on the field cell changed nothing");
	}
}
