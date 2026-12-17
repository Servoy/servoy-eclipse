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
import static org.mockito.Mockito.mock;

import org.eclipse.dltk.core.CompletionProposal;
import org.eclipse.dltk.javascript.typeinfo.TypeUtil;
import org.eclipse.dltk.javascript.typeinfo.model.Method;
import org.eclipse.dltk.javascript.typeinfo.model.Parameter;
import org.eclipse.dltk.javascript.typeinfo.model.ParameterKind;
import org.eclipse.dltk.javascript.typeinfo.model.Property;
import org.eclipse.dltk.javascript.typeinfo.model.Type;
import org.eclipse.dltk.javascript.typeinfo.model.TypeInfoModelFactory;
import org.eclipse.dltk.javascript.ui.typeinfo.IElementLabelProvider.Mode;
import org.eclipse.dltk.ui.text.completion.ScriptCompletionProposalCollector;
import org.eclipse.jface.resource.ImageDescriptor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.servoy.eclipse.debug.tests.utils.DltkTypeInfoFixture;

class ElementLabelProviderTest
{
	private final ElementLabelProvider provider = new ElementLabelProvider();

	@BeforeAll
	static void loadTypeInfo()
	{
		DltkTypeInfoFixture.ensureLoaded();
	}

	private static Property property(String name, String typeName)
	{
		Property property = TypeInfoModelFactory.eINSTANCE.createProperty();
		property.setName(name);
		if (typeName != null) property.setType(TypeUtil.ref(typeName));
		return property;
	}

	private static Parameter parameter(String name, ParameterKind kind)
	{
		Parameter parameter = TypeInfoModelFactory.eINSTANCE.createParameter();
		parameter.setName(name);
		parameter.setKind(kind);
		return parameter;
	}

	private static Method method(String typeName)
	{
		Method method = TypeInfoModelFactory.eINSTANCE.createMethod();
		method.setName("find");
		method.getParameters().add(parameter("query", ParameterKind.NORMAL));
		method.getParameters().add(parameter("max", ParameterKind.OPTIONAL));
		method.getParameters().add(parameter("args", ParameterKind.VARARGS));
		if (typeName != null) method.setType(TypeUtil.ref(typeName));
		return method;
	}

	private static Type type(String name)
	{
		Type type = TypeInfoModelFactory.eINSTANCE.createType();
		type.setName(name);
		return type;
	}

	@Nested
	class Properties
	{
		@Test
		@DisplayName("a property is labeled with its name and type")
		void withType()
		{
			assertEquals("count: Number", provider.getLabel(property("count", "Number"), Mode.PROPOSAL));
		}

		@ParameterizedTest
		@ValueSource(strings = { "controller", "currentcontroller", "application", "elements", "scopes", "servoyDeveloper", "developerBridge" })
		@DisplayName("the well known top level names are labeled with their name only")
		void topLevelNames(String name)
		{
			assertEquals(name, provider.getLabel(property(name, "Number"), Mode.PROPOSAL));
		}

		@Test
		@DisplayName("a property without type has no own label")
		void withoutType()
		{
			assertNull(provider.getLabel(property("count", null), Mode.PROPOSAL));
		}
	}

	@Nested
	class Methods
	{
		@Test
		@DisplayName("all parameters are shown, optional ones in brackets and varargs with dots, followed by the return type")
		void allParameters()
		{
			assertAll(() -> assertEquals("find(query, [max], args...): String", provider.getLabel(method("String"), Mode.PROPOSAL)),
				() -> assertEquals("find(query, [max], args...)", provider.getLabel(method(null), Mode.TITLE, "not a proposal")));
		}

		@Test
		@DisplayName("a proposal with a parameter limit shows only that many parameters, without brackets")
		void parameterLimit()
		{
			CompletionProposal two = CompletionProposal.create(CompletionProposal.METHOD_REF, 0);
			two.setAttribute(ScriptCompletionProposalCollector.ATTR_PARAM_LIMIT, Integer.valueOf(3));
			CompletionProposal one = CompletionProposal.create(CompletionProposal.METHOD_REF, 0);
			one.setAttribute(ScriptCompletionProposalCollector.ATTR_PARAM_LIMIT, Integer.valueOf(1));
			CompletionProposal noLimit = CompletionProposal.create(CompletionProposal.METHOD_REF, 0);

			assertAll(() -> assertEquals("find(query, max, args...): String", provider.getLabel(method("String"), Mode.PROPOSAL, two)),
				() -> assertEquals("find(query): String", provider.getLabel(method("String"), Mode.PROPOSAL, one)),
				() -> assertEquals("find(query, [max], args...): String", provider.getLabel(method("String"), Mode.PROPOSAL, noLimit)));
		}
	}

	@Nested
	class Types
	{
		@Test
		@DisplayName("a qualified type is labeled with its simple name followed by its package")
		void qualified()
		{
			assertEquals("Response - plugins.http", provider.getLabel(type("plugins.http.Response"), Mode.PROPOSAL));
		}

		@Test
		@DisplayName("an unqualified type and a custom type keep the default label")
		void unqualifiedAndCustom()
		{
			assertAll(() -> assertNull(provider.getLabel(type("JSRecord"), Mode.PROPOSAL)),
				() -> assertNull(provider.getLabel(type("CustomType<pkg.comp.item>"), Mode.PROPOSAL)));
		}
	}

	@Test
	@DisplayName("the image is the image descriptor attribute of the element")
	void imageDescriptor()
	{
		ImageDescriptor image = mock(ImageDescriptor.class);
		Property withImage = property("x", null);
		withImage.setAttribute(TypeCreator.IMAGE_DESCRIPTOR, image);
		assertAll(() -> assertSame(image, provider.getImageDescriptor(withImage)), () -> assertNull(provider.getImageDescriptor(property("y", null))));
	}
}
