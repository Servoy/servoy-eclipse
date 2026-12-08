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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.Map;

import org.eclipse.core.runtime.IAdapterManager;
import org.eclipse.core.runtime.Platform;
import org.eclipse.swt.graphics.Point;
import org.eclipse.ui.views.properties.IPropertySource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.core.elements.IFieldPositioner;
import com.servoy.eclipse.designer.editor.VisualFormEditor;
import com.servoy.eclipse.designer.editor.commands.FormPlaceElementCommand;
import com.servoy.eclipse.designer.property.DesignerPropertyAdapterFactory;
import com.servoy.eclipse.designer.property.SetValueCommand;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.dnd.FormElementDragData.PersistDragData;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.persistence.CSSPositionUtils;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;

/**
 * {@link com.servoy.eclipse.designer.editor.commands.BaseFormPlaceElementCommand} through {@link FormPlaceElementCommand}, the parts that the basic
 * placing test does not cover: the field positioner of the editor (it gets the default location and gives the next location), the size of the
 * command (the pasted elements are scaled to it as a group: they keep their place relative to each other, and an element at the right or bottom
 * edge stays there), and the properties of the request that are set on each placed element. The solution, form and elements are real; the model
 * is a mock and the property sources come from the adapter factory of the designer.
 */
class BaseFormPlaceElementCommandSizeTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private MockedStatic<Platform> platformStatic;
	private final java.util.List<String> propertySets = new java.util.ArrayList<>();
	private Solution solution;
	private Form form;
	private WebComponent first;
	private WebComponent second;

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
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(600, 400));
		first = form.createNewWebComponent("b1", DesignerTestSolution.BUTTON);
		first.setLocation(new java.awt.Point(20, 30));
		first.setSize(new Dimension(80, 20));
		second = form.createNewWebComponent("b2", DesignerTestSolution.BUTTON);
		second.setLocation(new java.awt.Point(120, 60));
		second.setSize(new Dimension(80, 20));
		ServoyProject project = mock(ServoyProject.class);
		com.servoy.j2db.FlattenedSolution editing = DesignerTestSolution.flattened(solution);
		when(project.getEditingFlattenedSolution()).thenReturn(editing);
		when(project.getEditingSolution()).thenReturn(solution);
		IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		when(model.getNameValidator()).thenReturn(VALIDATOR);
		when(model.getEditingFlattenedSolution(any(IPersist.class))).thenReturn(editing);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		ServoyModelManager.setModelForTests(model);
		DesignerPropertyAdapterFactory factory = new DesignerPropertyAdapterFactory()
		{
			@Override
			protected IDeveloperServoyModel getServoyModel()
			{
				return model;
			}
		};
		IAdapterManager adapters = mock(IAdapterManager.class);
		when(adapters.getAdapter(any(), Mockito.<Class<Object>> any())).thenAnswer(i -> {
			if (i.getArgument(1) == IPropertySource.class)
			{
				// the property source of a placed element: a recorder (the real one needs the developer repository)
				IPropertySource recorder = mock(IPropertySource.class);
				Mockito.doAnswer(set -> propertySets.add(set.getArgument(0) + "=" + set.getArgument(1)))
					.when(recorder).setPropertyValue(any(), any());
				return recorder;
			}
			return factory.getAdapter(i.getArgument(0), i.getArgument(1));
		});
		platformStatic = Mockito.mockStatic(Platform.class);
		platformStatic.when(Platform::getAdapterManager).thenReturn(adapters);
	}

	@AfterEach
	void tearDown()
	{
		platformStatic.close();
		ServoyModelManager.setModelForTests(null);
		finderStatic.close();
	}

	private PersistDragData dragged(WebComponent component)
	{
		return new PersistDragData("sol", component.getUUID(), IRepository.ELEMENTS, 80, 20, 0);
	}

	@Test
	@DisplayName("the field positioner gets the default location, and the next location it gives is where the label is placed")
	void fieldPositioner()
	{
		IFieldPositioner positioner = mock(IFieldPositioner.class);
		when(positioner.getNextLocation(null)).thenReturn(new Point(7, 8));
		FormPlaceElementCommand command = new FormPlaceElementCommand(null, form, "Name:", VisualFormEditor.REQ_PLACE_LABEL, null, positioner, new Point(1, 2), null,
			form);

		command.execute();

		GraphicalComponent label = (GraphicalComponent)command.getModels()[0];
		verify(positioner).setDefaultLocation(new Point(1, 2));
		assertEquals(new java.awt.Point(7, 8), label.getLocation());
	}

	@Test
	@DisplayName("pasted elements are scaled to the size of the command as a group; the right and bottom element stays at the edge")
	void scaledToSize()
	{
		Object dragged = new Object[] { dragged(first), dragged(second) };
		FormPlaceElementCommand command = new FormPlaceElementCommand(null, form, dragged, "paste", null, null, new Point(100, 100), new Dimension(360, 100), form);

		command.execute();

		WebComponent firstCopy = (WebComponent)command.getModels()[0];
		WebComponent secondCopy = (WebComponent)command.getModels()[1];
		assertAll(() -> assertEquals(new Dimension(160, 40), CSSPositionUtils.getSize(firstCopy)), () -> assertEquals(new Dimension(160, 40), CSSPositionUtils.getSize(secondCopy)),
			() -> assertEquals(new java.awt.Point(100, 100), CSSPositionUtils.getLocation(firstCopy)),
			() -> assertEquals(new java.awt.Point(300, 160), CSSPositionUtils.getLocation(secondCopy)));
	}

	@Test
	@DisplayName("the same size as the pasted elements, or a size for one element of no size, changes nothing")
	void sameSize()
	{
		Object dragged = new Object[] { dragged(first), dragged(second) };
		FormPlaceElementCommand command = new FormPlaceElementCommand(null, form, dragged, "paste", null, null, new Point(100, 100), new Dimension(180, 50), form);

		command.execute();

		WebComponent firstCopy = (WebComponent)command.getModels()[0];
		assertAll(() -> assertEquals(new Dimension(80, 20), CSSPositionUtils.getSize(firstCopy)),
			() -> assertEquals(new java.awt.Point(100, 100), CSSPositionUtils.getLocation(firstCopy)));
	}

	@Test
	@DisplayName("the properties of the request (the ones with the request prefix) are set through the property source of every placed element; the others are ignored")
	void objectProperties()
	{
		Map<Object, Object> properties = Map.of(SetValueCommand.REQUEST_PROPERTY_PREFIX + "text", "named", "other", "ignored");
		FormPlaceElementCommand command = new FormPlaceElementCommand(null, form, "Name:", VisualFormEditor.REQ_PLACE_LABEL, properties, null, new Point(5, 6), null,
			form);

		command.execute();

		assertEquals(java.util.List.of("text=named"), propertySets);
	}
}
