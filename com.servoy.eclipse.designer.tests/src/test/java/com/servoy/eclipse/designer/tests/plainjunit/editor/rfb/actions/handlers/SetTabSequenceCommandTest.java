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

package com.servoy.eclipse.designer.tests.plainjunit.editor.rfb.actions.handlers;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.List;

import org.eclipse.core.runtime.IAdapterManager;
import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.views.properties.IPropertySource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.SetTabSequenceCommand;
import com.servoy.eclipse.designer.property.RestorerAdapterFactory;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.commands.Command;
import com.servoy.eclipse.ui.commands.CompoundCommand;
import com.servoy.eclipse.ui.property.IRestorer;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.eclipse.ui.property.PersistPropertySource;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link SetTabSequenceCommand}: the "set tab sequence" action of the form editor. For two or more selected elements it makes one compound command
 * that gives them the tab sequence 1, 2, 3 in the order of the selection; undo puts the old values back. For one element there is nothing to do.
 * The form and fields are real; the property sources are found through a mocked adapter manager (with the restorer of the designer for the undo)
 * and set the tab sequence on the field; the model is a mock.
 */
class SetTabSequenceCommandTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();
	private static final RestorerAdapterFactory RESTORER = new RestorerAdapterFactory();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private MockedStatic<Platform> platformStatic;
	private MockedStatic<PlatformUI> workbenchStatic;
	private Form form;
	private Field first;
	private Field second;
	private Field third;

	@BeforeEach
	void setUp() throws Exception
	{
		Solution solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		first = field("first", 5);
		second = field("second", 3);
		third = field("third", 0);
		ServoyProject project = mock(ServoyProject.class);
		com.servoy.j2db.FlattenedSolution flattened = DesignerTestSolution.flattened(solution);
		when(project.getEditingFlattenedSolution()).thenReturn(flattened);
		IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		when(model.getEditingFlattenedSolution(any(IPersist.class))).thenReturn(flattened);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		ServoyModelManager.setModelForTests(model);
		IAdapterManager adapters = mock(IAdapterManager.class);
		when(adapters.getAdapter(Mockito.any(), Mockito.<Class<Object>> any())).thenAnswer(i -> {
			Object adaptable = i.getArgument(0);
			if (i.getArgument(1) == IPropertySource.class && adaptable instanceof PersistContext context) return propertySource((Field)context.getPersist());
			if (i.getArgument(1) == IRestorer.class) return RESTORER.getAdapter(adaptable, IRestorer.class);
			return null;
		});
		platformStatic = Mockito.mockStatic(Platform.class);
		platformStatic.when(Platform::getAdapterManager).thenReturn(adapters);
		// the undo of a property change of an element looks for the active form editor; there is none
		workbenchStatic = Mockito.mockStatic(PlatformUI.class, Mockito.RETURNS_DEEP_STUBS);
	}

	/**
	 * The property source of the ui plugin needs the developer (descriptors of the property view), so this one sets the tab sequence on the field
	 * itself and gives the field as the model to save, as the real one does for a property of the field.
	 */
	private static PersistPropertySource propertySource(Field field)
	{
		PersistPropertySource source = mock(PersistPropertySource.class);
		when(source.getPersist()).thenReturn(field);
		when(source.getSaveModel()).thenReturn(field);
		Mockito.doAnswer(i -> {
			if ("tabSeq".equals(i.getArgument(0))) field.setTabSeq(((Integer)i.getArgument(1)).intValue());
			return null;
		}).when(source).setPropertyValue(Mockito.any(), Mockito.any());
		return source;
	}

	@AfterEach
	void tearDown()
	{
		workbenchStatic.close();
		platformStatic.close();
		ServoyModelManager.setModelForTests(null);
		finderStatic.close();
	}

	private Field field(String name, int tabSeq) throws Exception
	{
		Field field = form.createNewField(new Point(10, 10));
		field.setName(name);
		field.setTabSeq(tabSeq);
		return field;
	}

	private Command command(IPersist... selected)
	{
		ISelectionProvider selection = mock(ISelectionProvider.class);
		Object[] contexts = java.util.Arrays.stream(selected).map(p -> PersistContext.create(p, form)).toArray();
		when(selection.getSelection()).thenReturn(new StructuredSelection(contexts));
		return new SetTabSequenceCommand(null, selection)
		{
			@Override
			public Command createCommand()
			{
				return super.createCommand();
			}
		}.createCommand();
	}

	@Test
	@DisplayName("the selected elements get the tab sequence 1, 2, 3 in the order of the selection, and undo puts the old values back")
	void setsTabSequence()
	{
		Command command = command(third, first, second);

		command.execute();
		List<Integer> after = List.of(third.getTabSeq(), first.getTabSeq(), second.getTabSeq());
		command.undo();

		assertAll(() -> assertInstanceOf(CompoundCommand.class, command), () -> assertEquals(3, ((CompoundCommand)command).size()),
			() -> assertEquals(List.of(1, 2, 3), after), () -> assertEquals(List.of(0, 5, 3), List.of(third.getTabSeq(), first.getTabSeq(), second.getTabSeq())));
	}

	@Test
	@DisplayName("one selected element is not enough to set a tab sequence")
	void oneElement()
	{
		assertNull(command(first));
	}
}
