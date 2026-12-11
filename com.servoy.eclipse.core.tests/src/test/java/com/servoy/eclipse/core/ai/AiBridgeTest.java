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
package com.servoy.eclipse.core.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.awt.Dimension;
import java.util.function.Function;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import com.servoy.eclipse.core.tests.utils.CoreTestSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IValidateName;
import com.servoy.j2db.persistence.Solution;

/**
 * The form changes the AI assistant makes through AiBridge, on a real form.
 */
class AiBridgeTest
{
	private static final IValidateName NO_CHECK = (name, skip, context, sqlRelated) -> {
	};

	private Solution solution;
	private Form form;

	@BeforeEach
	void setUp() throws Exception
	{
		solution = CoreTestSolution.newSolution("crm");
		form = solution.createNewForm(NO_CHECK, null, "orders", null, false, new Dimension(300, 200));
	}

	static Object[][] events()
	{
		return new Object[][] { { "onLoad", (Function<Form, String>)Form::getOnLoadMethodID }, { "onUnLoad", (Function<Form, String>)Form::getOnUnLoadMethodID }, { "onShow", (Function<Form, String>)Form::getOnShowMethodID }, { "onHide", (Function<Form, String>)Form::getOnHideMethodID }, { "onBeforeHide", (Function<Form, String>)Form::getOnBeforeHideMethodID }, { "onRecordSelection", (Function<Form, String>)Form::getOnRecordSelectionMethodID }, { "onBeforeRecordSelection", (Function<Form, String>)Form::getOnBeforeRecordSelectionMethodID }, { "onRecordEditStart", (Function<Form, String>)Form::getOnRecordEditStartMethodID }, { "onRecordEditStop", (Function<Form, String>)Form::getOnRecordEditStopMethodID }, { "onElementDataChange", (Function<Form, String>)Form::getOnElementDataChangeMethodID }, { "onElementFocusGained", (Function<Form, String>)Form::getOnElementFocusGainedMethodID }, { "onElementFocusLost", (Function<Form, String>)Form::getOnElementFocusLostMethodID }, { "onResize", (Function<Form, String>)Form::getOnResizeMethodID }, { "onSort", (Function<Form, String>)Form::getOnSortCmdMethodID } };
	}

	@ParameterizedTest
	@MethodSource("events")
	void eachEventSetsItsOwnMethodProperty(String eventName, Function<Form, String> property)
	{
		String method = "11111111-2222-3333-4444-555555555555";

		AiBridge.applyEventMethod(form, eventName, method);

		assertEquals(method, property.apply(form));
	}

	@Test
	void anUnknownEventChangesNoMethodProperty()
	{
		AiBridge.applyEventMethod(form, "onSomethingElse", "11111111-2222-3333-4444-555555555555");

		for (Object[] event : events())
		{
			@SuppressWarnings("unchecked")
			Function<Form, String> property = (Function<Form, String>)event[1];
			assertNull(property.apply(form), (String)event[0]);
		}
	}

	@Test
	void theParentFormIsSetAsTheFormAndItsUuid() throws Exception
	{
		Form parent = solution.createNewForm(NO_CHECK, null, "base", null, false, new Dimension(300, 200));

		AiBridge.setFormExtendsID(form, parent);

		assertSame(parent, form.getExtendsForm());
		assertEquals(parent.getUUID().toString(), form.getExtendsID());
	}
}
