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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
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
import com.servoy.eclipse.core.util.TemplateElementHolder;
import com.servoy.eclipse.designer.editor.ApplyTemplatePropertiesCommand;
import com.servoy.eclipse.designer.property.RestorerAdapterFactory;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.AbstractRepository;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.Template;
import com.servoy.j2db.util.UUID;

/**
 * {@link ApplyTemplatePropertiesCommand}: the "apply template" action of the form editor. It copies the properties of an element of a template
 * (but not its location) onto the selected element, tells the model, and undo puts the element back as it was. Without elements in the template it
 * cannot be executed. The solution, form, element and template are real; the model is a mock and the restorer of the designer is found through a
 * mocked adapter manager.
 */
class ApplyTemplatePropertiesCommandTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();
	private static final RestorerAdapterFactory RESTORER = new RestorerAdapterFactory();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private MockedStatic<Platform> platformStatic;
	private IDeveloperServoyModel model;
	private Solution solution;
	private Form form;
	private GraphicalComponent label;

	@BeforeEach
	void setUp() throws Exception
	{
		solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		label = form.createNewGraphicalComponent(new Point(40, 50));
		label.setName("label");
		label.setText("before");
		ServoyProject project = mock(ServoyProject.class);
		com.servoy.j2db.FlattenedSolution flattened = DesignerTestSolution.flattened(solution);
		when(project.getEditingFlattenedSolution()).thenReturn(flattened);
		model = mock(IDeveloperServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		when(model.getEditingFlattenedSolution(any(IPersist.class))).thenReturn(flattened);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		ServoyModelManager.setModelForTests(model);
		IAdapterManager adapters = mock(IAdapterManager.class);
		when(adapters.getAdapter(Mockito.any(), Mockito.<Class<Object>> any())).thenAnswer(i -> RESTORER.getAdapter(i.getArgument(0), i.getArgument(1)));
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

	/** a template of the repository of the solution with the given content */
	private Template template(String content) throws Exception
	{
		AbstractRepository repository = (AbstractRepository)solution.getRepository();
		Template template = (Template)repository.createRootObject(repository.createRootObjectMetaData(UUID.randomUUID(), "tpl", IRepository.TEMPLATES, 1, 1));
		template.setContent(content);
		return template;
	}

	private static final String LABEL_TEMPLATE = "{\"elements\":[{\"typeid\":7,\"text\":\"From template\",\"styleClass\":\"tpl\",\"location\":\"200,300\"}]}";

	@Test
	@DisplayName("the properties of the template element are copied onto the element, its location stays, the model is told, and undo puts it back")
	void applyAndUndo() throws Exception
	{
		ApplyTemplatePropertiesCommand command = new ApplyTemplatePropertiesCommand(new TemplateElementHolder(template(LABEL_TEMPLATE), 0),
			PersistContext.create(label, form));

		boolean canExecute = command.canExecute();
		command.execute();
		String text = label.getText();
		String styleClass = label.getStyleClass();
		Point location = label.getLocation();
		command.undo();

		assertAll(() -> assertTrue(canExecute), () -> assertEquals("From template", text), () -> assertEquals("tpl", styleClass),
			() -> assertEquals(new Point(40, 50), location, "the location of the template is not applied"), () -> assertEquals("before", label.getText()),
			() -> assertNull(label.getStyleClass()));
		verify(model, Mockito.atLeastOnce()).firePersistChanged(false, label, false);
	}

	@Test
	@DisplayName("a template without elements, or an element index that is not in it, cannot be applied")
	void nothingToApply() throws Exception
	{
		ApplyTemplatePropertiesCommand empty = new ApplyTemplatePropertiesCommand(new TemplateElementHolder(template("{\"elements\":[]}"), 0),
			PersistContext.create(label, form));
		ApplyTemplatePropertiesCommand outOfRange = new ApplyTemplatePropertiesCommand(new TemplateElementHolder(template(LABEL_TEMPLATE), 3),
			PersistContext.create(label, form));
		ApplyTemplatePropertiesCommand noElements = new ApplyTemplatePropertiesCommand(new TemplateElementHolder(template("{}"), 0),
			PersistContext.create(label, form));

		empty.execute();

		assertAll(() -> assertFalse(empty.canExecute()), () -> assertFalse(outOfRange.canExecute()), () -> assertFalse(noElements.canExecute()),
			() -> assertEquals("before", label.getText()));
	}
}
