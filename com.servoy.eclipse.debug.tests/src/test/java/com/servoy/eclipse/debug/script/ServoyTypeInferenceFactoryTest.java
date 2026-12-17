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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.runtime.IAdaptable;
import org.eclipse.core.runtime.Path;
import org.eclipse.dltk.core.IModelElement;
import org.eclipse.dltk.javascript.structure.IStructureHandler;
import org.eclipse.dltk.javascript.structure.IStructureVisitor;
import org.eclipse.dltk.javascript.typeinfo.ITypeInferencerVisitor;
import org.eclipse.dltk.javascript.typeinfo.ITypeInfoContext;
import org.eclipse.dltk.javascript.typeinfo.ReferenceSource;
import org.eclipse.dltk.javascript.validation.IValidatorExtension;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ServoyTypeInferenceFactoryTest
{
	private final ServoyTypeInferenceFactory factory = new ServoyTypeInferenceFactory();

	private static IModelElement element(String projectRelativePath)
	{
		IFile file = mock(IFile.class);
		doReturn(Path.fromPortableString(projectRelativePath)).when(file).getProjectRelativePath();
		IModelElement element = mock(IModelElement.class);
		doReturn(file).when(element).getResource();
		return element;
	}

	private static ITypeInfoContext context(String projectRelativePath)
	{
		ITypeInfoContext context = mock(ITypeInfoContext.class);
		doReturn(element(projectRelativePath)).when(context).getModelElement();
		return context;
	}

	private static IAdaptable adaptable(String projectRelativePath)
	{
		ReferenceSource source = mock(ReferenceSource.class);
		IModelElement element = element(projectRelativePath);
		doReturn(element).when(source).getModelElement();
		IAdaptable adaptable = mock(IAdaptable.class);
		doReturn(source).when(adaptable).getAdapter(ReferenceSource.class);
		return adaptable;
	}

	@Test
	@DisplayName("only calculation files get the calculations type inference handler")
	void inferenceHandler()
	{
		ITypeInferencerVisitor visitor = mock(ITypeInferencerVisitor.class);
		assertAll(() -> assertInstanceOf(CalculationsTypeInferenceHandler.class, factory.create(context("datasources/db/orders_calculations.js"), visitor)),
			() -> assertNull(factory.create(context("globals.js"), visitor)), () -> assertNull(factory.create(null, visitor)),
			() -> assertNull(factory.create(mock(ITypeInfoContext.class), visitor)));
	}

	@Test
	@DisplayName("the validator extension is the Servoy script validator, other extensions are not provided")
	void validatorFromInferencer()
	{
		ITypeInfoContext context = context("globals.js");
		assertAll(() -> assertInstanceOf(ServoyScriptValidator.class, factory.createExtension(context, null, IValidatorExtension.class)),
			() -> assertNull(factory.createExtension(context, null, IStructureHandler.class)));
	}

	@Test
	@DisplayName("for the structure, calculation files get the calculations structure handler and every file the validator")
	void structureExtensions()
	{
		IStructureVisitor visitor = mock(IStructureVisitor.class);
		assertAll(
			() -> assertInstanceOf(CalculationsTypeStructureHandler.class,
				factory.createExtension(adaptable("datasources/db/orders_calculations.js"), IStructureHandler.class, visitor)),
			() -> assertNull(factory.createExtension(adaptable("globals.js"), IStructureHandler.class, visitor)),
			() -> assertInstanceOf(ServoyScriptValidator.class, factory.createExtension(adaptable("globals.js"), IValidatorExtension.class, visitor)),
			() -> assertNull(factory.createExtension(adaptable("globals.js"), String.class, visitor)),
			() -> assertNull(factory.createExtension(mock(IAdaptable.class), IValidatorExtension.class, visitor)));
	}
}
