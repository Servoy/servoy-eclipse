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
package com.servoy.eclipse.jsunit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.jsunit.tests.utils.ActiveSolutionFixture;
import com.servoy.eclipse.model.test.TestTarget;
import com.servoy.eclipse.ui.node.SimpleUserNode;
import com.servoy.eclipse.ui.node.UserNodeType;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.util.Pair;

/**
 * {@link AdapterFactory} adapts the solution explorer nodes that can run JSUnit
 * tests to a {@link SolutionUnitTestTarget}.
 */
class AdapterFactoryTest {
	private ActiveSolutionFixture active;
	private final AdapterFactory factory = new AdapterFactory();

	@BeforeEach
	void setUp() {
		active = new ActiveSolutionFixture();
	}

	@AfterEach
	void tearDown() {
		active.close();
	}

	private static SimpleUserNode node(UserNodeType type, String name, Object realObject) {
		SimpleUserNode node = mock(SimpleUserNode.class);
		doReturn(type).when(node).getType();
		doReturn(name).when(node).getName();
		doReturn(realObject).when(node).getRealObject();
		return node;
	}

	private TestTarget targetOf(SimpleUserNode node) {
		SolutionUnitTestTarget adapted = assertInstanceOf(SolutionUnitTestTarget.class,
				factory.getAdapter(node, SolutionUnitTestTarget.class));
		return adapted.getTestTarget();
	}

	@Test
	void adaptsOnlyToSolutionUnitTestTarget() {
		assertArrayEquals(new Class<?>[] { SolutionUnitTestTarget.class }, factory.getAdapterList());
		assertNull(factory.getAdapter(node(UserNodeType.FORM, "f1", mock(Form.class)), String.class));
		assertNull(factory.getAdapter("not a node", SolutionUnitTestTarget.class));
	}

	@Test
	void activeSolutionNodeTestsTheWholeSolution() {
		doReturn(Boolean.TRUE).when(active.developerModel).isSolutionActive("sol");

		assertSame(active.solution,
				targetOf(node(UserNodeType.SOLUTION, "sol", active.activeProject)).getModuleToTest());
		assertSame(active.solution,
				targetOf(node(UserNodeType.SOLUTION_ITEM, "sol", active.activeProject)).getModuleToTest());
	}

	@Test
	void solutionThatIsNotActiveIsNotAdapted() {
		doReturn(Boolean.FALSE).when(active.developerModel).isSolutionActive("sol");
		assertNull(factory.getAdapter(node(UserNodeType.SOLUTION, "sol", active.activeProject),
				SolutionUnitTestTarget.class));
		assertNull(factory.getAdapter(node(UserNodeType.SOLUTION, "sol", null), SolutionUnitTestTarget.class));
	}

	@Test
	void testsNodesOfTheActiveSolutionTestThatSolution() {
		doReturn(Boolean.TRUE).when(active.developerModel).isSolutionActive("sol");

		for (UserNodeType type : new UserNodeType[] { UserNodeType.TESTS, UserNodeType.TEST_SCOPES,
				UserNodeType.TEST_FORMS }) {
			TestTarget target = targetOf(node(type, "Tests", active.solution));
			assertSame(active.solution, target.getModuleToTest(), type.name());
			assertNull(target.getFormToTest(), type.name());
			assertNull(target.getGlobalScopeToTest(), type.name());
		}
	}

	@Test
	void testsNodesOfAModuleTestThatModuleWhenItIsActive() {
		doReturn(Boolean.TRUE).when(active.developerModel).isSolutionActive("mod");

		assertSame(active.module, targetOf(node(UserNodeType.TESTS, "Tests", active.module)).getModuleToTest());
	}

	@Test
	void testsNodesOfASolutionThatIsNotActiveAreNotAdapted() {
		doReturn(Boolean.FALSE).when(active.developerModel).isSolutionActive("sol");

		for (UserNodeType type : new UserNodeType[] { UserNodeType.TESTS, UserNodeType.TEST_SCOPES,
				UserNodeType.TEST_FORMS }) {
			assertNull(factory.getAdapter(node(type, "Tests", active.solution), SolutionUnitTestTarget.class),
					type.name());
		}
		assertNull(factory.getAdapter(node(UserNodeType.TESTS, "Tests", null), SolutionUnitTestTarget.class));
	}

	@Test
	void formNodeTestsTheForm() {
		Form form = mock(Form.class);
		assertSame(form, targetOf(node(UserNodeType.FORM, "f1", form)).getFormToTest());
	}

	@Test
	void scopeNodeTestsTheScope() {
		Pair<com.servoy.j2db.persistence.Solution, String> scope = new Pair<>(active.solution, "globals");
		assertSame(scope, targetOf(node(UserNodeType.GLOBALS_ITEM, "globals", scope)).getGlobalScopeToTest());
	}

	@Test
	void testMethodNodesTestThatMethod() {
		Form form = mock(Form.class);
		ScriptMethod formMethod = mock(ScriptMethod.class);
		doReturn(form).when(formMethod).getParent();
		ScriptMethod scopeMethod = mock(ScriptMethod.class);
		doReturn("globals").when(scopeMethod).getScopeName();

		assertSame(formMethod, targetOf(node(UserNodeType.FORM_METHOD, "testB", formMethod)).getTestMethodToTest());
		assertSame(scopeMethod,
				targetOf(node(UserNodeType.GLOBAL_METHOD_ITEM, "testA", scopeMethod)).getTestMethodToTest());
	}

	@Test
	void methodsThatAreNoTestsAndOtherNodesAreNotAdapted() {
		assertNull(factory.getAdapter(node(UserNodeType.FORM_METHOD, "onShow", mock(ScriptMethod.class)),
				SolutionUnitTestTarget.class));
		assertNull(factory.getAdapter(node(UserNodeType.GLOBAL_METHOD_ITEM, "helper", mock(ScriptMethod.class)),
				SolutionUnitTestTarget.class));
		assertNull(factory.getAdapter(node(UserNodeType.SERVERS, "servers", null), SolutionUnitTestTarget.class));
	}

	@Test
	void nothingIsAdaptedWithoutActiveProject() {
		doReturn(null).when(active.finderModel).getActiveProject();
		assertNull(factory.getAdapter(node(UserNodeType.FORM, "f1", mock(Form.class)), SolutionUnitTestTarget.class));
	}

	@Test
	void targetOfAnUnsupportedNodeTypeIsNull() {
		SimpleUserNode node = node(UserNodeType.FORM, "f1", mock(Form.class));
		SolutionUnitTestTarget adapted = (SolutionUnitTestTarget) factory.getAdapter(node,
				SolutionUnitTestTarget.class);
		doReturn(UserNodeType.SERVERS).when(node).getType();
		assertNull(adapted.getTestTarget());
	}
}
