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

package com.servoy.eclipse.designer.tests.plainjunit.property;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;

import org.eclipse.core.runtime.IAdapterManager;
import org.eclipse.core.runtime.Platform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.designer.property.RestorableSetValueCommand;
import com.servoy.eclipse.designer.property.RestorerAdapterFactory;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.ui.property.IModelSavePropertySource;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link RestorableSetValueCommand}: sets a property through a property source and undoes it by restoring the state of the model that the
 * source saves. With pre-execute the state is saved before (by preExecute) and the source sets the value directly; without it the command saves
 * the state itself around the set. The element is real, the property source sets its text, the restorer of the designer is found through a
 * mocked adapter manager and the model is a mock.
 */
class RestorableSetValueCommandTest
{
	private static final RestorerAdapterFactory RESTORER = new RestorerAdapterFactory();

	private MockedStatic<Platform> platformStatic;
	private IDeveloperServoyModel model;
	private GraphicalComponent element;
	private IModelSavePropertySource source;

	@BeforeEach
	void setUp() throws Exception
	{
		Solution solution = DesignerTestSolution.newSolution("sol");
		element = solution.createNewForm(new ScriptNameValidator(), null, "f1", null, false, new Dimension(300, 200)).createNewGraphicalComponent(new Point(1, 2));
		element.setText("before");
		model = mock(IDeveloperServoyModel.class);
		ServoyModelManager.setModelForTests(model);
		IAdapterManager adapters = mock(IAdapterManager.class);
		when(adapters.getAdapter(Mockito.any(), Mockito.<Class<Object>> any())).thenAnswer(i -> RESTORER.getAdapter(i.getArgument(0), i.getArgument(1)));
		platformStatic = Mockito.mockStatic(Platform.class);
		platformStatic.when(Platform::getAdapterManager).thenReturn(adapters);
		source = mock(IModelSavePropertySource.class);
		when(source.getSaveModel()).thenReturn(element);
		Mockito.doAnswer(i -> {
			element.setText((String)i.getArgument(1));
			return null;
		}).when(source).setPropertyValue(Mockito.eq("text"), Mockito.any());
	}

	@AfterEach
	void tearDown()
	{
		platformStatic.close();
		ServoyModelManager.setModelForTests(null);
	}

	@Test
	@DisplayName("without pre-execute the command saves the state around the set; undo puts the old value back and tells the model")
	void executeAndUndo()
	{
		RestorableSetValueCommand command = new RestorableSetValueCommand("set text", source, "text", "after", false);

		command.execute();
		String after = element.getText();
		command.undo();

		assertAll(() -> assertEquals("after", after), () -> assertEquals("before", element.getText()));
		verify(model, Mockito.atLeastOnce()).firePersistChanged(false, element, true);
	}

	@Test
	@DisplayName("with pre-execute the state is saved by preExecute and the source sets the value; undo puts the old value back")
	void preExecuteAndUndo()
	{
		RestorableSetValueCommand command = new RestorableSetValueCommand("set text", source, "text", "after", true);

		command.preExecute();
		command.execute();
		String after = element.getText();
		command.undo();

		assertAll(() -> assertEquals("after", after), () -> assertEquals("before", element.getText()));
	}

	@Test
	@DisplayName("a second undo does nothing, the saved state is gone")
	void undoTwice()
	{
		RestorableSetValueCommand command = new RestorableSetValueCommand("set text", source, "text", "after", false);
		command.execute();
		command.undo();
		element.setText("changed again");

		command.undo();

		assertEquals("changed again", element.getText());
	}
}
