package com.servoy.eclipse.cypress.actions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.expressions.EvaluationContext;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.ISources;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.core.resource.PersistEditorInput;
import com.servoy.eclipse.cypress.services.CypressTestDiscoveryService;
import com.servoy.eclipse.cypress.services.FormSpecRunner;

/** How {@link RunCypressFormTestHandler} finds the form from the active editor, and which runner method it picks. */
class RunCypressFormTestHandlerFormNameTest
{
	private static class FakeDiscovery extends CypressTestDiscoveryService
	{
		final Set<String> formTests;
		final Set<String> e2eTests;

		FakeDiscovery(Set<String> formTests, Set<String> e2eTests)
		{
			this.formTests = formTests;
			this.e2eTests = e2eTests;
		}

		@Override
		public boolean hasFormTest(String formName)
		{
			return formTests.contains(formName);
		}

		@Override
		public boolean hasE2ETest(String formName)
		{
			return e2eTests.contains(formName);
		}
	}

	private static IEditorPart editorWith(IEditorInput input)
	{
		return (IEditorPart)Proxy.newProxyInstance(IEditorPart.class.getClassLoader(), new Class< ? >[] { IEditorPart.class },
			(proxy, method, args) -> "getEditorInput".equals(method.getName()) ? input : null);
	}

	private static ExecutionEvent eventWithEditor(IEditorPart editor)
	{
		EvaluationContext context = new EvaluationContext(null, new Object());
		if (editor != null)
		{
			context.addVariable(ISources.ACTIVE_EDITOR_NAME, editor);
		}
		Map<String, String> parameters = new HashMap<>();
		return new ExecutionEvent(null, parameters, null, context);
	}

	private static ExecutionEvent eventWithSelection(Object selection)
	{
		EvaluationContext context = new EvaluationContext(null, new Object());
		context.addVariable(ISources.ACTIVE_CURRENT_SELECTION_NAME, selection);
		return new ExecutionEvent(null, new HashMap<>(), null, context);
	}

	@Test
	void activeEditor_returnsTheFormNameWhenTheFormHasATest()
	{
		RunCypressFormTestHandler handler = new RunCypressFormTestHandler(new FakeDiscovery(Set.of("orders"), Set.of()));
		ExecutionEvent event = eventWithEditor(editorWith(new PersistEditorInput("orders", "sol", null)));
		assertEquals("orders", handler.getFormNameFromActiveEditor(event));
	}

	@Test
	void activeEditor_returnsNullWhenTheFormHasNoTest()
	{
		RunCypressFormTestHandler handler = new RunCypressFormTestHandler(new FakeDiscovery(Set.of(), Set.of()));
		ExecutionEvent event = eventWithEditor(editorWith(new PersistEditorInput("orders", "sol", null)));
		assertNull(handler.getFormNameFromActiveEditor(event));
	}

	@Test
	void activeEditor_returnsNullForAnInputThatIsNoPersistInput()
	{
		RunCypressFormTestHandler handler = new RunCypressFormTestHandler(new FakeDiscovery(Set.of("orders"), Set.of()));
		IEditorInput other = (IEditorInput)Proxy.newProxyInstance(IEditorInput.class.getClassLoader(), new Class< ? >[] { IEditorInput.class },
			(proxy, method, args) -> "getName".equals(method.getName()) ? "orders" : null);
		assertNull(handler.getFormNameFromActiveEditor(eventWithEditor(editorWith(other))));
	}

	@Test
	void selection_emptySelectionGivesNoFormName()
	{
		RunCypressFormTestHandler handler = new RunCypressFormTestHandler(new FakeDiscovery(Set.of(), Set.of()));
		assertNull(handler.getFormNameFromSelection(eventWithSelection(StructuredSelection.EMPTY)));
	}

	@Test
	void runFormTestCore_runsAnE2ETestHeadedWhenOnlyAnE2ESpecExists()
	{
		RunCypressFormTestHandler handler = new RunCypressFormTestHandler(new FakeDiscovery(Set.of(), Set.of("login")));
		FormSpecRunner runner = new FormSpecRunner()
		{
			@Override
			public String runE2ECypressTests(String targetForm, boolean headless)
			{
				return "e2e " + targetForm + " headless=" + headless;
			}

			@Override
			public String runFormCypressTests(String formName, boolean headless)
			{
				return "form " + formName;
			}
		};
		assertEquals("e2e login headless=false", handler.runFormTestCore("login", runner));
	}
}
