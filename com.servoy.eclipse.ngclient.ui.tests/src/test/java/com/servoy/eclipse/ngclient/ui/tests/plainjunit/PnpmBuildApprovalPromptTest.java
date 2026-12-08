package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.ngclient.ui.PnpmBuildApprovalPrompt;
import com.servoy.eclipse.ngclient.ui.PnpmBuildApprovals;
import com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils.SwtMocks;

class PnpmBuildApprovalPromptTest {
	private static class TestPrompt extends PnpmBuildApprovalPrompt {
		final Composite container = mock(Composite.class);
		final List<String> buttonCalls = new ArrayList<>();
		Runnable userActions = () -> {
		};
		int result = IDialogConstants.OK_ID;
		Shell shell;

		TestPrompt(Shell shell, Set<String> pending) {
			super(shell, pending);
			this.shell = shell;
		}

		@Override
		protected Composite createContainer(Composite parent) {
			return container;
		}

		@Override
		public int open() {
			createDialogArea(mock(Composite.class));
			userActions.run();
			return result;
		}

		@Override
		protected Button createButton(Composite parent, int id, String label, boolean defaultButton) {
			buttonCalls.add(id + ":" + label + ":" + defaultButton);
			return mock(Button.class);
		}

		void configure(Shell s) {
			configureShell(s);
		}

		void buttons() {
			createButtonsForButtonBar(mock(Composite.class));
		}

		boolean resizable() {
			return isResizable();
		}
	}

	private SwtMocks swt;
	private MockedStatic<JFaceResources> jface;
	private Font bannerFont;
	private PnpmBuildApprovals approvals;
	private TestPrompt prompt;
	private Runnable userActions;
	private Shell parent;
	private Shell shellSeenByFactory;
	private int result;
	private java.util.function.BiFunction<Shell, Set<String>, PnpmBuildApprovalPrompt> originalFactory;

	@BeforeEach
	void setUp() {
		swt = new SwtMocks();
		jface = mockStatic(JFaceResources.class);
		bannerFont = mock(Font.class);
		jface.when(JFaceResources::getBannerFont).thenReturn(bannerFont);
		approvals = new PnpmBuildApprovals();
		parent = mock(Shell.class);
		userActions = () -> {
		};
		result = IDialogConstants.OK_ID;
		originalFactory = PnpmBuildApprovalPrompt.dialogFactory;
		PnpmBuildApprovalPrompt.dialogFactory = (shell, pending) -> {
			shellSeenByFactory = shell;
			prompt = new TestPrompt(shell, pending);
			prompt.userActions = userActions;
			prompt.result = result;
			return prompt;
		};
	}

	@AfterEach
	void tearDown() {
		PnpmBuildApprovalPrompt.dialogFactory = originalFactory;
		jface.close();
		swt.close();
	}

	private static Set<String> pending(String... names) {
		return new LinkedHashSet<>(List.of(names));
	}

	private Button button(int index) {
		return swt.buttons.constructed().get(index);
	}

	private void select(int buttonIndex) {
		doReturn(true).when(button(buttonIndex)).getSelection();
		SwtMocks.selectionListener(button(buttonIndex)).handleEvent(new Event());
	}

	@Test
	void nullAndEmptyPendingOpenNothingAndChangeNothing() {
		assertFalse(PnpmBuildApprovalPrompt.promptForPending(parent, null, approvals));
		assertFalse(PnpmBuildApprovalPrompt.promptForPending(parent, Set.of(), approvals));
		assertEquals(null, prompt, "no dialog may be created when nothing is pending");
	}

	@Test
	void okWithoutChangesAllowsEveryPendingEntry() {
		assertTrue(PnpmBuildApprovalPrompt.promptForPending(parent, pending("a@1", "b@2"), approvals));

		assertEquals(Set.of("a@1", "b@2"), approvals.getAllowed());
		assertEquals(Set.of(), approvals.getDenied());
		assertEquals(parent, shellSeenByFactory);
	}

	@Test
	void denyingOneEntryDeniesOnlyThatEntry() {
		userActions = () -> select(3);

		assertTrue(PnpmBuildApprovalPrompt.promptForPending(parent, pending("a@1", "b@2"), approvals));

		assertEquals(Set.of("a@1"), approvals.getAllowed());
		assertEquals(Set.of("b@2"), approvals.getDenied());
	}

	@Test
	void switchingBackToAllowAllowsTheEntryAgain() {
		userActions = () -> {
			select(1);
			select(0);
		};

		assertTrue(PnpmBuildApprovalPrompt.promptForPending(parent, pending("a@1"), approvals));

		assertEquals(Set.of("a@1"), approvals.getAllowed());
		assertEquals(Set.of(), approvals.getDenied());
	}

	@Test
	void aListenerFiringForADeselectedRadioChangesNothing() {
		userActions = () -> SwtMocks.selectionListener(button(1)).handleEvent(new Event());

		assertTrue(PnpmBuildApprovalPrompt.promptForPending(parent, pending("a@1"), approvals));

		assertEquals(Set.of("a@1"), approvals.getAllowed());
		assertEquals(Set.of(), approvals.getDenied());
	}

	@Test
	void anAllowListenerFiringForADeselectedRadioChangesNothing()
	{
		userActions = () -> {
			select(1);
			SwtMocks.selectionListener(button(0)).handleEvent(new Event());
		};

		assertTrue(PnpmBuildApprovalPrompt.promptForPending(parent, pending("a@1"), approvals));

		assertEquals(Set.of("a@1"), approvals.getDenied());
		assertEquals(Set.of(), approvals.getAllowed());
	}

	@Test
	void cancelLeavesTheApprovalsUntouched() {
		result = IDialogConstants.CANCEL_ID;
		approvals.allow("old@1");

		assertFalse(PnpmBuildApprovalPrompt.promptForPending(parent, pending("a@1"), approvals));

		assertEquals(Set.of("old@1"), approvals.getAllowed());
		assertEquals(Set.of(), approvals.getDenied());
	}

	@Test
	void dialogAreaListsEveryPendingEntryWithAllowPreselected() {
		PnpmBuildApprovalPrompt.promptForPending(parent, pending("a@1", "b@2"), approvals);

		verify(swt.labels.constructed().get(0)).setFont(bannerFont);
		verify(swt.labels.constructed().get(0)).setText("Approve dependency build scripts");
		verify(swt.labels.constructed().get(2)).setText("a@1");
		verify(swt.labels.constructed().get(3)).setText("b@2");
		verify(button(0)).setText("Allow");
		verify(button(1)).setText("Deny");
		verify(button(2)).setText("Allow");
		verify(button(3)).setText("Deny");
		verify(button(0)).setSelection(true);
		verify(button(2)).setSelection(true);
	}

	@Test
	void shellGetsTheDialogTitle() {
		TestPrompt p = new TestPrompt(parent, pending("a@1"));
		Shell shell = mock(Shell.class);
		p.configure(shell);
		verify(shell).setText("Approve pnpm dependency build scripts");
	}

	@Test
	void buttonBarHasSaveDecisionsAsDefaultAndCancel() {
		TestPrompt p = new TestPrompt(parent, pending("a@1"));
		p.buttons();
		assertEquals(List.of(IDialogConstants.OK_ID + ":Save decisions:true",
				IDialogConstants.CANCEL_ID + ":" + IDialogConstants.CANCEL_LABEL + ":false"), p.buttonCalls);
	}

	@Test
	void dialogIsResizable() {
		assertTrue(new TestPrompt(parent, pending("a@1")).resizable());
	}
}
