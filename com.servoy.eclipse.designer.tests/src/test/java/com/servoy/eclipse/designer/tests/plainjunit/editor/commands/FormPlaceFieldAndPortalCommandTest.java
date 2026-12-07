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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.graphics.Point;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.core.Activator;
import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.core.elements.IPlaceDataProviderConfiguration;
import com.servoy.eclipse.designer.editor.VisualFormEditor;
import com.servoy.eclipse.designer.editor.commands.FormPlaceFieldCommand;
import com.servoy.eclipse.designer.editor.commands.FormPlacePortalCommand;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.IApplication;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.IDataProvider;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.ISupportChilds;
import com.servoy.j2db.persistence.Portal;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.ScriptVariable;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.Pair;

/**
 * {@link FormPlaceFieldCommand} and {@link FormPlacePortalCommand}: placing fields for data providers and a portal on a form. The fields get
 * the data provider, the name and size of the configuration, and each one a label when the configuration asks for it; fields placed on a portal
 * are not given a relation by the command itself when the data providers carry no relation. The portal is created only on a form. The form and
 * the form variables are real; the configuration is a mock, the design client of the plugin is a mock and the editor and property source calls
 * are overrides.
 */
class FormPlaceFieldAndPortalCommandTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private MockedStatic<Activator> activatorStatic;
	private IDeveloperServoyModel model;
	private Form form;
	private ScriptVariable first;
	private ScriptVariable second;
	private int ghostRenders;

	@BeforeEach
	void setUp() throws Exception
	{
		Solution solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(400, 300));
		first = form.createNewScriptVariable(VALIDATOR, "first_name", IColumnTypes.TEXT);
		second = form.createNewScriptVariable(VALIDATOR, "last_name", IColumnTypes.TEXT);
		ServoyProject project = mock(ServoyProject.class);
		com.servoy.j2db.FlattenedSolution flattened = DesignerTestSolution.flattened(solution);
		when(project.getEditingFlattenedSolution()).thenReturn(flattened);
		model = mock(IDeveloperServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		when(model.getNameValidator()).thenReturn(VALIDATOR);
		when(model.getEditingFlattenedSolution(Mockito.any(IPersist.class))).thenReturn(flattened);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		ServoyModelManager.setModelForTests(model);
		Activator activator = mock(Activator.class);
		when(activator.getDesignClient()).thenReturn(mock(IApplication.class));
		activatorStatic = Mockito.mockStatic(Activator.class);
		activatorStatic.when(Activator::getDefault).thenReturn(activator);
		ghostRenders = 0;
	}

	@AfterEach
	void tearDown()
	{
		activatorStatic.close();
		ServoyModelManager.setModelForTests(null);
		finderStatic.close();
	}

	private IPlaceDataProviderConfiguration config(boolean withLabels, boolean fillName, boolean fillText, IDataProvider... providers)
	{
		IPlaceDataProviderConfiguration config = mock(IPlaceDataProviderConfiguration.class);
		List<Pair<IDataProvider, Object>> list = new ArrayList<>();
		for (IDataProvider provider : providers)
			list.add(new Pair<>(provider, null));
		when(config.getDataProvidersConfig()).thenReturn(list);
		when(config.isPlaceWithLabels()).thenReturn(withLabels);
		when(config.isFillName()).thenReturn(fillName);
		when(config.isFillText()).thenReturn(fillText);
		when(config.getFieldSpacing()).thenReturn(10);
		when(config.getLabelSpacing()).thenReturn(5);
		when(config.getFieldSize()).thenReturn(new Dimension(0, 0));
		when(config.getLabelSize()).thenReturn(new Dimension(0, 0));
		when(config.isPlaceHorizontally()).thenReturn(false);
		return config;
	}

	private FormPlaceFieldCommand placeFields(ISupportChilds parent, IPlaceDataProviderConfiguration config)
	{
		return new FormPlaceFieldCommand(null, parent, VisualFormEditor.REQ_PLACE_FIELD, null, form, null, new Point(10, 20), null, form, config)
		{
			@Override
			protected void renderGhosts()
			{
				ghostRenders++;
			}
		};
	}

	@Test
	@DisplayName("a field is placed for each data provider below the other, with the data provider and the name; the ghosts are rendered again")
	void placesFieldsPerDataProvider()
	{
		FormPlaceFieldCommand command = placeFields(form, config(false, true, false, first, second));

		command.execute();

		Field firstField = (Field)command.getModels()[0];
		Field secondField = (Field)command.getModels()[1];
		assertAll(() -> assertEquals(2, command.getModels().length), () -> assertEquals("first_name", firstField.getDataProviderID()),
			() -> assertEquals("first_name", firstField.getName()), () -> assertEquals("last_name", secondField.getDataProviderID()),
			() -> assertEquals(new java.awt.Point(10, 20), firstField.getLocation()), () -> assertTrue(secondField.getLocation().y > firstField.getLocation().y),
			() -> assertEquals("place field(s)", command.getLabel()), () -> assertEquals(1, ghostRenders));
	}

	@Test
	@DisplayName("with labels each field is preceded by a label that is for the field, so there are twice as many elements")
	void placesFieldsWithLabels()
	{
		FormPlaceFieldCommand command = placeFields(form, config(true, true, true, first));

		command.execute();

		assertAll(() -> assertEquals(2, command.getModels().length), () -> assertTrue(command.getModels()[0] instanceof com.servoy.j2db.persistence.GraphicalComponent),
			() -> assertEquals("first_name_label", ((com.servoy.j2db.persistence.GraphicalComponent)command.getModels()[0]).getName()),
			() -> assertEquals("first_name", ((com.servoy.j2db.persistence.GraphicalComponent)command.getModels()[0]).getLabelFor()),
			() -> assertTrue(command.getModels()[1] instanceof Field));
	}

	@Test
	@DisplayName("a field command with a parent that holds no form elements places nothing")
	void noFormElementsParent()
	{
		ISupportChilds tab = mock(ISupportChilds.class);
		FormPlaceFieldCommand command = placeFields(tab, config(false, false, false, first));

		command.execute();

		assertNull(command.getModels());
	}

	@Test
	@DisplayName("a portal without data providers is placed on a form at the location, with the name portal and the label of the command")
	void placesPortal()
	{
		FormPlacePortalCommand command = new FormPlacePortalCommand(null, form, new Object[0], VisualFormEditor.REQ_PLACE_PORTAL, null, null,
			new Point(30, 40), null, false, false, false, false, form);

		command.execute();

		Portal portal = (Portal)command.getModels()[0];
		assertAll(() -> assertEquals(1, command.getModels().length), () -> assertEquals("place portal", command.getLabel()),
			() -> assertEquals("portal", portal.getName()), () -> assertEquals(new java.awt.Point(30, 40), portal.getLocation()),
			() -> assertTrue(command.canUndo()));
	}

	@Test
	@DisplayName("a portal is not placed on something that is not a form")
	void portalNeedsForm()
	{
		FormPlacePortalCommand command = new FormPlacePortalCommand(null, mock(com.servoy.j2db.persistence.ISupportFormElements.class), new Object[0],
			VisualFormEditor.REQ_PLACE_PORTAL, null, null, new Point(0, 0), null, false, false, false, false, form);

		command.execute();

		assertNull(command.getModels());
	}
}
