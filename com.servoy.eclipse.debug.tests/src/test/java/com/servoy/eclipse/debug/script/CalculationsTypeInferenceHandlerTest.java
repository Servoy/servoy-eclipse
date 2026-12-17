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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

import org.eclipse.dltk.internal.javascript.ti.ITypeInferenceContext;
import org.eclipse.dltk.javascript.ast.ASTVisitor;
import org.eclipse.dltk.javascript.ast.FunctionStatement;
import org.eclipse.dltk.javascript.ast.Identifier;
import org.eclipse.dltk.javascript.ast.ReturnStatement;
import org.eclipse.dltk.javascript.ast.Script;
import org.eclipse.dltk.javascript.typeinference.IValueCollection;
import org.eclipse.dltk.javascript.typeinference.IValueReference;
import org.eclipse.dltk.javascript.typeinference.ValueCollectionFactory;
import org.eclipse.dltk.javascript.typeinfo.ITypeInferenceHandler;
import org.eclipse.dltk.javascript.typeinfo.ITypeInferencerVisitor;
import org.eclipse.dltk.javascript.typeinfo.JSTypeSet;
import org.eclipse.dltk.javascript.typeinfo.RTypes;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.servoy.eclipse.debug.tests.utils.DltkTypeInfoFixture;

@SuppressWarnings("restriction")
class CalculationsTypeInferenceHandlerTest
{
	private ITypeInferencerVisitor visitor;
	private ITypeInferenceContext context;

	@BeforeAll
	static void loadTypeInfo()
	{
		DltkTypeInfoFixture.ensureLoaded();
	}

	@BeforeEach
	void setUp()
	{
		visitor = (ITypeInferencerVisitor)mock(ASTVisitor.class, withSettings().extraInterfaces(ITypeInferencerVisitor.class));
		context = mock(ITypeInferenceContext.class);
		doReturn(context).when(visitor).getContext();
	}

	private static FunctionStatement function(org.eclipse.dltk.javascript.ast.JSNode parent, String name)
	{
		FunctionStatement function = new FunctionStatement(parent, true);
		Identifier identifier = new Identifier(function);
		identifier.setName(name);
		function.setName(identifier);
		return function;
	}

	@Test
	@DisplayName("a calculation's body is inferred in its own context and the returned types are stored on the calculation")
	void calculationReturnTypes()
	{
		IValueCollection top = ValueCollectionFactory.createScopeValueCollection();
		top.createChild("total");
		doReturn(top).when(visitor).peekContext();
		JSTypeSet types = JSTypeSet.create(RTypes.NUMBER);
		doReturn(types).when(context).getValue("returnTypes");
		FunctionStatement calculation = function(new Script(), "total");

		IValueReference result = new CalculationsTypeInferenceHandler(visitor).handle(calculation);

		ArgumentCaptor<IValueCollection> entered = ArgumentCaptor.forClass(IValueCollection.class);
		verify(visitor).enterContext(entered.capture());
		verify(visitor).visitFunctionBody(calculation);
		verify(visitor).leaveContext();
		assertAll(() -> assertSame(top, entered.getValue().getParent()), () -> assertEquals("total", result.getName()),
			() -> assertSame(types, top.getChild("total").getAttribute("returnTypes")));
	}

	@Test
	@DisplayName("without returned types the calculation gets no return types attribute")
	void calculationWithoutReturn()
	{
		IValueCollection top = ValueCollectionFactory.createScopeValueCollection();
		top.createChild("total");
		doReturn(top).when(visitor).peekContext();

		new CalculationsTypeInferenceHandler(visitor).handle(function(new Script(), "total"));

		assertNull(top.getChild("total").getAttribute("returnTypes"));
	}

	@Test
	@DisplayName("a return statement stores its declared type, or else its inferred types, as the return types")
	void returnStatement()
	{
		ReturnStatement statement = new ReturnStatement(new Script());
		IValueReference declared = mock(IValueReference.class);
		doReturn(RTypes.STRING).when(declared).getDeclaredType();
		IValueReference inferred = mock(IValueReference.class);
		JSTypeSet inferredTypes = JSTypeSet.create(RTypes.NUMBER);
		doReturn(inferredTypes).when(inferred).getTypes();
		CalculationsTypeInferenceHandler handler = new CalculationsTypeInferenceHandler(visitor);

		doReturn(declared).when((ASTVisitor< ? >)visitor).visitReturnStatement(statement);
		Object first = handler.handle(statement);
		ArgumentCaptor<JSTypeSet> stored = ArgumentCaptor.forClass(JSTypeSet.class);
		verify(context).setValue(eq("returnTypes"), stored.capture());
		doReturn(inferred).when((ASTVisitor< ? >)visitor).visitReturnStatement(statement);
		handler.handle(statement);

		verify(context).setValue("returnTypes", inferredTypes);
		assertAll(() -> assertSame(ITypeInferenceHandler.CONTINUE, first), () -> assertEquals(RTypes.STRING, stored.getValue().iterator().next()));
	}

	@Test
	@DisplayName("a returned function without a top level collection, nothing returned, nested functions and other nodes store nothing")
	void nothingStored()
	{
		ReturnStatement statement = new ReturnStatement(new Script());
		IValueReference function = mock(IValueReference.class);
		doReturn(RTypes.FUNCTION).when(function).getDeclaredType();
		doReturn(function).when((ASTVisitor< ? >)visitor).visitReturnStatement(statement);
		CalculationsTypeInferenceHandler handler = new CalculationsTypeInferenceHandler(visitor);

		handler.handle(statement);
		doReturn(null).when((ASTVisitor< ? >)visitor).visitReturnStatement(statement);
		handler.handle(statement);

		assertAll(() -> assertSame(ITypeInferenceHandler.CONTINUE, handler.handle(function(function(new Script(), "outer"), "inner"))),
			() -> assertSame(ITypeInferenceHandler.CONTINUE, handler.handle(new Script())));
		verify(context, never()).setValue(any(), any());
		verify(visitor, never()).visitFunctionBody(any());
	}
}
