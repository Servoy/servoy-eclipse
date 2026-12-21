package com.servoy.eclipse.cypress.actions;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.console.MessageConsole;
import org.eclipse.ui.console.MessageConsoleStream;
import org.eclipse.ui.handlers.HandlerUtil;

import com.servoy.eclipse.core.resource.PersistEditorInput;
import com.servoy.eclipse.cypress.actions.CypressTestResult.TestStatus;
import com.servoy.eclipse.cypress.actions.CypressTestResult.TestType;
import com.servoy.eclipse.cypress.services.CypressOutputParser;
import com.servoy.eclipse.cypress.services.CypressTestDiscoveryService;
import com.servoy.eclipse.cypress.services.FormSpecRunner;
import com.servoy.eclipse.cypress.views.CypressTestResultsView;

public class RunCypressFormTestHandler extends AbstractHandler
{
	private final CypressTestDiscoveryService discoveryService;

	public RunCypressFormTestHandler()
	{
		this(new CypressTestDiscoveryService());
	}

	RunCypressFormTestHandler(CypressTestDiscoveryService discoveryService)
	{
		this.discoveryService = discoveryService;
	}

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException
	{
		String formName = getFormNameFromSelection(event);
		if (formName == null)
		{
			formName = getFormNameFromActiveEditor(event);
		}
		if (formName == null)
		{
			Display.getDefault()
				.asyncExec(() -> MessageDialog.openError(null, "Cypress Form Test", "No active Servoy project"));
			return null;
		}

		String targetFormName = formName;
		com.servoy.eclipse.cypress.services.CypressTestDiscoveryService.TestType discoveredType = discoveryService
			.getTestType(targetFormName);
		TestType sessionType = (discoveredType == com.servoy.eclipse.cypress.services.CypressTestDiscoveryService.TestType.E2E)
			? TestType.E2E
			: TestType.FORM;

		CypressTestSessionManager sessionManager = CypressTestSessionManager.getInstance();
		sessionManager.startSession(java.util.List.of(targetFormName), sessionType);
		CypressTestResultsView.reveal();

		Job job = new Job("Running Cypress Form Test: " + targetFormName)
		{
			@Override
			protected IStatus run(IProgressMonitor monitor)
			{
				monitor.beginTask("Running Cypress test for " + targetFormName, IProgressMonitor.UNKNOWN);
				try
				{
					MessageConsole console = CypressConsoleUtil.findOrCreateConsole();
					console.clearConsole();
					CypressConsoleUtil.showConsole(console);

					String result = runAndRecord(targetFormName, sessionType, sessionManager, new FormSpecRunner());

					try (MessageConsoleStream stream = console.newMessageStream())
					{
						stream.println(result);
					}
				}
				catch (Exception e)
				{
					Display.getDefault().asyncExec(() -> MessageDialog.openError(null, "Cypress Form Test",
						"Error running test: " + e.getMessage()));
				}
				finally
				{
					monitor.done();
				}
				return Status.OK_STATUS;
			}
		};
		job.setUser(true);
		job.schedule();

		return null;
	}

	/**
	 * Marks the test as running, runs it through {@link #runFormTestCore} and records the result in the session.
	 *
	 * @return the output of the run
	 */
	String runAndRecord(String formName, TestType sessionType, CypressTestSessionManager sessionManager, FormSpecRunner runner)
	{
		sessionManager.markRunning(formName, sessionType);

		long startTime = System.currentTimeMillis();
		String result = runFormTestCore(formName, runner);
		long durationMs = System.currentTimeMillis() - startTime;

		TestStatus status = CypressOutputParser.determineStatus(result);
		String errorSummary = CypressOutputParser.extractErrorSummary(result, status);
		sessionManager.updateResult(formName, new CypressTestResult(formName, sessionType, status, errorSummary, result, durationMs));
		return result;
	}

	public String runFormTestCore(String formName, FormSpecRunner runner)
	{
		if (formName == null || formName.isBlank())
		{
			return "Error: No form name specified.";
		}
		com.servoy.eclipse.cypress.services.CypressTestDiscoveryService.TestType testType = discoveryService
			.getTestType(formName);
		if (testType == com.servoy.eclipse.cypress.services.CypressTestDiscoveryService.TestType.E2E)
		{
			return runner.runE2ECypressTests(formName, false);
		}
		return runner.runFormCypressTests(formName, false);
	}

	public CypressTestDiscoveryService getDiscoveryService()
	{
		return discoveryService;
	}

	String getFormNameFromSelection(ExecutionEvent event)
	{
		ISelection selection = HandlerUtil.getCurrentSelection(event);
		if (!(selection instanceof IStructuredSelection structuredSelection) || structuredSelection.isEmpty())
		{
			return null;
		}

		Object element = structuredSelection.getFirstElement();
		Object adapted = Platform.getAdapterManager().getAdapter(element, CypressFormTestTarget.class);
		if (adapted instanceof CypressFormTestTarget target && target.getFormName() != null)
		{
			return target.getFormName();
		}
		return null;
	}

	String getFormNameFromActiveEditor(ExecutionEvent event)
	{
		IEditorPart editor = HandlerUtil.getActiveEditor(event);
		if (editor == null)
		{
			return null;
		}
		IEditorInput input = editor.getEditorInput();
		if (input instanceof PersistEditorInput persistInput)
		{
			String name = persistInput.getName();
			if (name != null && discoveryService.hasTest(name))
			{
				return name;
			}
		}
		return null;
	}
}
