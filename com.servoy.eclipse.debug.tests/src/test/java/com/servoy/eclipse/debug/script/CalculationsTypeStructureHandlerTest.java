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
package com.servoy.eclipse.debug.script;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.eclipse.dltk.javascript.ast.Expression;
import org.eclipse.dltk.javascript.ast.FunctionStatement;
import org.eclipse.dltk.javascript.ast.Identifier;
import org.eclipse.dltk.javascript.ast.Script;
import org.eclipse.dltk.javascript.ast.StatementBlock;
import org.eclipse.dltk.javascript.ast.VariableDeclaration;
import org.eclipse.dltk.javascript.ast.VariableStatement;
import org.eclipse.dltk.javascript.structure.IParentNode;
import org.eclipse.dltk.javascript.structure.IStructureHandler;
import org.eclipse.dltk.javascript.structure.IStructureVisitor;
import org.eclipse.dltk.javascript.structure.VariableNode;
import org.eclipse.dltk.javascript.typeinfo.ReferenceSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CalculationsTypeStructureHandlerTest
{
	private IStructureVisitor visitor;
	private ReferenceSource source;
	private CalculationsTypeStructureHandler handler;

	@BeforeEach
	void setUp()
	{
		visitor = mock(IStructureVisitor.class);
		source = mock(ReferenceSource.class);
		handler = new CalculationsTypeStructureHandler(source, visitor);
	}

	private static FunctionStatement function(org.eclipse.dltk.javascript.ast.JSNode parent, String name)
	{
		FunctionStatement function = new FunctionStatement(parent, true);
		Identifier identifier = new Identifier(function);
		identifier.setName(name);
		identifier.setStart(9);
		identifier.setEnd(9 + name.length());
		function.setName(identifier);
		function.setBody(new StatementBlock(function));
		return function;
	}

	@Test
	@DisplayName("a top level function (a calculation) is reported as a public variable, and its body is still visited")
	void calculationIsAVariable()
	{
		IParentNode parent = mock(IParentNode.class);
		doReturn(parent).when(visitor).peek();
		FunctionStatement calculation = function(new Script(), "total");

		VariableNode node = assertInstanceOf(VariableNode.class, handler.handle(calculation));

		verify(visitor).visit(calculation.getBody());
		assertAll(() -> assertEquals("total", node.getName()), () -> assertSame(source, node.getLocation().getSource()),
			() -> assertEquals(9, node.getLocation().getNameStart()), () -> assertEquals(14, node.getLocation().getNameEnd()),
			() -> assertNull(node.getType()));
	}

	@Test
	@DisplayName("a nested function is handled as usual")
	void nestedFunction()
	{
		FunctionStatement outer = function(new Script(), "outer");
		assertSame(IStructureHandler.CONTINUE, handler.handle(function(outer, "inner")));
		verify(visitor, never()).peek();
	}

	@Test
	@DisplayName("the variables inside a calculation only have their initializers visited, they are not reported")
	void variablesInsideCalculation()
	{
		VariableStatement statement = new VariableStatement(new Script());
		VariableDeclaration a = new VariableDeclaration(statement);
		Expression initializer = mock(Expression.class);
		a.setInitializer(initializer);
		statement.addBinding(a);

		assertNull(handler.handle(statement));
		verify(visitor).visit(initializer);
	}

	@Test
	@DisplayName("other nodes are handled as usual")
	void otherNodes()
	{
		assertSame(IStructureHandler.CONTINUE, handler.handle(new Script()));
	}
}
