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
package com.servoy.eclipse.core.quickfix;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.awt.Dimension;

import org.eclipse.core.resources.IMarker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.core.tests.utils.CoreTestSolution;
import com.servoy.eclipse.core.tests.utils.ScriptParserPreferences;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.EclipseRepository;
import com.servoy.j2db.persistence.ArgumentType;
import com.servoy.j2db.persistence.DummyValidator;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.MethodArgument;
import com.servoy.j2db.persistence.MethodTemplate;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.UUID;

/**
 * The quick fix for an event method that still uses 'arguments': it marks the line that uses them and rewrites the method with the
 * parameters of the event template. The method is a real persist; the model, the project and the repository are mocks.
 */
class AddTemplateArgumentsQuickFixTest
{
	private static final String DECLARATION = "/**\n * Shows the orders.\n */\nfunction onShow() {\n\tvar first = arguments[0];\n\treturn first;\n}";

	private static final String EVENT = "addTemplateArgumentsTestOnShow";

	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
	private final ServoyProject project = mock(ServoyProject.class);
	private MockedStatic<ServoyModelFinder> finder;
	private ScriptParserPreferences preferences;
	private ScriptMethod method;

	@BeforeEach
	void setUp() throws Exception
	{
		Solution solution = CoreTestSolution.newSolution("crm");
		Form form = solution.createNewForm(DummyValidator.INSTANCE, null, "orders", null, false, new Dimension(300, 200));
		method = form.createNewScriptMethod(DummyValidator.INSTANCE, "onShow");
		method.setDeclaration(DECLARATION);
		// the method starts at line 4 of the form's .js file (its comment is above it), so the marker of line 5 is the line after 'function'
		method.setLineNumberOffset(4);
		ServoyModelManager.setModelForTests(model);
		when(model.getServoyProject("crm")).thenReturn(project);
		when(project.getEditingPersist(method.getUUID())).thenReturn(method);
		IServoyModel servoyModel = mock(IServoyModel.class);
		when(servoyModel.getServoyProject("crm")).thenReturn(project);
		finder = mockStatic(ServoyModelFinder.class);
		finder.when(ServoyModelFinder::getServoyModel).thenReturn(servoyModel);
		preferences = new ScriptParserPreferences();
		// the event templates come from the component specs in the developer; register the one of this event as they do
		MethodTemplate.COMMON_TEMPLATES.put(EVENT, new MethodTemplate("Callback method for when form is shown.",
			new MethodArgument("onShow", ArgumentType.Boolean, "whether the form may be shown"),
			new MethodArgument[] { new MethodArgument("firstShow", ArgumentType.Boolean, "form is shown first time after load"), new MethodArgument("event",
				ArgumentType.JSEvent, "the event that triggered the action") },
			null, false));
		IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
		when(appServer.getDeveloperRepository()).thenReturn(mock(EclipseRepository.class, withSettings().defaultAnswer(CALLS_REAL_METHODS)));
		ApplicationServerRegistry.destroy();
		ApplicationServerRegistry.setApplicationServerSingleton(appServer);
	}

	@AfterEach
	void tearDown()
	{
		MethodTemplate.COMMON_TEMPLATES.remove(EVENT);
		ApplicationServerRegistry.destroy();
		preferences.close();
		finder.close();
		ServoyModelManager.setModelForTests(null);
	}

	@Test
	void theLineThatUsesArgumentsIsMarkedAndTheMethodGetsTheTemplate() throws Exception
	{
		AddTemplateArgumentsQuickFix fix = new AddTemplateArgumentsQuickFix(method.getUUID().toString(), "crm", 5, EVENT);

		fix.run(mock(IMarker.class));

		String declaration = method.getDeclaration();
		assertTrue(declaration.contains("//TODO WARNING: do rewrite your code to not depend on 'arguments', append them to the parameter list."),
			declaration);
		assertTrue(declaration.contains("var first = arguments[0];"), declaration);
		assertTrue(declaration.contains("function onShow(firstShow, event)"), declaration);
		assertTrue(declaration.contains("@param {Boolean} firstShow form is shown first time after load"), declaration);
		assertTrue(declaration.contains("@param {JSEvent} event the event that triggered the action"), declaration);
		assertTrue(declaration.indexOf("//TODO WARNING") < declaration.indexOf("var first = arguments[0];"), "the warning is above the line");
		assertEquals("Apply event template to javascript method.", fix.getLabel());
		verify(project).saveEditingSolutionNodes(new IPersist[] { method }, true);
	}

	@Test
	void nothingHappensWithoutAUuidALineOrAMethod() throws Exception
	{
		new AddTemplateArgumentsQuickFix(null, "crm", 5, EVENT).run(mock(IMarker.class));
		new AddTemplateArgumentsQuickFix(method.getUUID().toString(), "crm", 0, EVENT).run(mock(IMarker.class));
		new AddTemplateArgumentsQuickFix(method.getUUID().toString(), "unknown", 5, EVENT).run(mock(IMarker.class));
		new AddTemplateArgumentsQuickFix(UUID.randomUUID().toString(), "crm", 5, EVENT).run(mock(IMarker.class));

		assertEquals(DECLARATION, method.getDeclaration());
		verify(project, never()).saveEditingSolutionNodes(any(), anyBoolean());
	}
}
