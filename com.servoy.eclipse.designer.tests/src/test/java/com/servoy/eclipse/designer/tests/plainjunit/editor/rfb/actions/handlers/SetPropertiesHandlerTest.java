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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.runtime.IAdapterManager;
import org.eclipse.core.runtime.Platform;
import org.eclipse.ui.views.properties.IPropertySource;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.SetPropertiesHandler;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.SetPropertyCommand;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.eclipse.ui.property.PersistPropertySource;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.Part;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.util.PersistIdentifier;
import com.servoy.j2db.util.UUID;

/**
 * {@link SetPropertiesHandler}: what the form editor sends after the user moved, resized or changed something, and which property changes the
 * handler asks for. The persists and specs are real; the model lookup and the editor are mocks. The property sources need the UI plugin, so the
 * commands that would set the properties are recorded (label, property, value) and not executed; all of them run in one compound command on the
 * command stack of the editor.
 */
class SetPropertiesHandlerTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private MockedStatic<Platform> platformStatic;
	private Form form;
	private WebComponent button;
	private CommandStack stack;
	private SetPropertiesHandler handler;
	private final List<String> commands = new ArrayList<>();

	@BeforeAll
	static void setUpAll()
	{
		DesignerTestSolution.loadComponentSpecs();
	}

	@AfterAll
	static void tearDownAll()
	{
		DesignerTestSolution.unloadComponentSpecs();
	}

	@BeforeEach
	void setUp() throws Exception
	{
		Solution solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		button = form.createNewWebComponent("b1", DesignerTestSolution.BUTTON);
		button.setLocation(new Point(10, 10));
		button.setSize(new Dimension(80, 20));
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		IAdapterManager adapters = mock(IAdapterManager.class);
		when(adapters.getAdapter(Mockito.any(), Mockito.<Class<Object>> any())).thenAnswer(
			i -> i.getArgument(0) instanceof PersistContext context && i.getArgument(1) == IPropertySource.class ? new PersistPropertySource(context, false)
				: null);
		platformStatic = Mockito.mockStatic(Platform.class);
		platformStatic.when(Platform::getAdapterManager).thenReturn(adapters);
		stack = new CommandStack();
		BaseVisualFormEditor editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		when(editor.getCommandStack()).thenReturn(stack);
		handler = new SetPropertiesHandler(editor)
		{
			@Override
			protected SetPropertyCommand createSetPropertyCommand(String label, PersistPropertySource source, String propertyName, Object value)
			{
				return new SetPropertyCommand(label, source, propertyName, value)
				{
					@Override
					public void execute()
					{
						commands.add(source.getPersist().getUUID() + " " + label + " " + propertyName + "=" + value);
					}
				};
			}

			@Override
			protected void runInUIThread(Runnable runnable)
			{
				runnable.run();
			}
		};
	}

	@AfterEach
	void tearDown()
	{
		platformStatic.close();
		finderStatic.close();
	}

	private JSONObject change(IPersist persist, JSONObject properties)
	{
		return new JSONObject().put(PersistIdentifier.fromPersist(persist).toJSONString(), properties);
	}

	private String of(IPersist persist, String label, String property, Object value)
	{
		return persist.getUUID() + " " + label + " " + property + "=" + value;
	}

	@Test
	@DisplayName("a component with x, y, width and height is moved and resized: the location and the size are set, in one command on the stack")
	void moveAndResize()
	{
		handler.executeMethod("setProperties", change(button, new JSONObject().put("x", 50).put("y", 60).put("width", 120).put("height", 30)));

		assertEquals(List.of(of(button, "move", "location", new Point(50, 60)), of(button, "resize", "size", new Dimension(120, 30))), commands);
		assertTrue(stack.canUndo());
		assertEquals(1, stack.getCommands().length);
	}

	@Test
	@DisplayName("only an x without a y does not move the component, and a width without a height does not resize it; nothing goes on the stack")
	void incompletePairs()
	{
		handler.executeMethod("setProperties", change(button, new JSONObject().put("x", 50).put("width", 120)));

		assertEquals(List.of(), commands);
		assertEquals(false, stack.canUndo());
	}

	@Test
	@DisplayName("another property is set as it is, before the location")
	void otherProperty()
	{
		handler.executeMethod("setProperties", change(button, new JSONObject().put("text", "Hello").put("x", 5).put("y", 6)));

		assertEquals(List.of(of(button, "propertyName", "text", "Hello"), of(button, "move", "location", new Point(5, 6))), commands);
	}

	@Test
	@DisplayName("the y of a part is its height and the x its width; the width of the form is set")
	void partAndForm() throws Exception
	{
		Part body = form.createNewPart(Part.BODY, 150);

		handler.executeMethod("setProperties", change(body, new JSONObject().put("y", 220).put("x", 5)));
		handler.executeMethod("setProperties", change(form, new JSONObject().put("width", 410)));

		assertEquals(List.of(of(body, "resize", "height", 220), of(body, "resize", "width", 5), of(form, "formwidth", "width", 410)), commands);
	}

	@Test
	@DisplayName("an identifier that matches no persist changes nothing")
	void unknownPersist()
	{
		JSONObject args = new JSONObject().put(PersistIdentifier.fromSimpleUUID(UUID.randomUUID()).toJSONString(), new JSONObject().put("x", 1).put("y", 1));

		assertNull(handler.executeMethod("setProperties", args));
		assertEquals(List.of(), commands);
		assertEquals(false, stack.canUndo());
	}
}
