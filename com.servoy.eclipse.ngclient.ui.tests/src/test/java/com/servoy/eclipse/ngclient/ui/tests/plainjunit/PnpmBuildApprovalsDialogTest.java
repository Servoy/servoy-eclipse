package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.ngclient.ui.PnpmBuildApprovals;
import com.servoy.eclipse.ngclient.ui.PnpmBuildApprovalsDialog;
import com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils.SwtMocks;

class PnpmBuildApprovalsDialogTest {
	private static class TestDialog extends PnpmBuildApprovalsDialog {
		final Composite container = mock(Composite.class);
		final List<String> buttonCalls = new ArrayList<>();

		TestDialog(Shell shell, PnpmBuildApprovals approvals) {
			super(shell, approvals);
		}

		@Override
		protected Composite createContainer(Composite parent) {
			return container;
		}

		@Override
		protected Button createButton(Composite parent, int id, String label, boolean defaultButton) {
			buttonCalls.add(id + ":" + label + ":" + defaultButton);
			return mock(Button.class);
		}

		Control build() {
			return createDialogArea(mock(Composite.class));
		}

		void configure(Shell shell) {
			configureShell(shell);
		}

		void ok() {
			okPressed();
		}

		void buttons() {
			createButtonsForButtonBar(mock(Composite.class));
		}

		boolean resizable() {
			return isResizable();
		}
	}

	private SwtMocks swt;
	private PnpmBuildApprovals approvals;
	private TestDialog dialog;

	@BeforeEach
	void setUp() {
		swt = new SwtMocks();
		approvals = new PnpmBuildApprovals();
		approvals.allow("a@1");
		approvals.allow("b@1");
		approvals.deny("c@1");
		dialog = new TestDialog(mock(Shell.class), approvals);
	}

	@AfterEach
	void tearDown() {
		swt.close();
	}

	private org.eclipse.swt.widgets.List allowedList() {
		return swt.lists.constructed().get(0);
	}

	private org.eclipse.swt.widgets.List deniedList() {
		return swt.lists.constructed().get(1);
	}

	private void click(int buttonIndex) {
		SwtMocks.selectionListener(swt.buttons.constructed().get(buttonIndex)).handleEvent(new Event());
	}

	@Test
	void shellGetsTheDialogTitle() {
		Shell shell = mock(Shell.class);
		dialog.configure(shell);
		verify(shell).setText("pnpm dependency build-script approvals");
	}

	@Test
	void dialogAreaShowsTheCommittedListsAndLabelsTheColumns() {
		Control area = dialog.build();

		assertSame(dialog.container, area);
		verify(swt.labels.constructed().get(1)).setText("Allowed (name@version)");
		verify(swt.labels.constructed().get(3)).setText("Denied (name@version)");
		verify(allowedList()).setItems(new String[] { "a@1", "b@1" });
		verify(deniedList()).setItems(new String[] { "c@1" });
		verify(swt.buttons.constructed().get(0)).setText("Deny >>");
		verify(swt.buttons.constructed().get(1)).setText("<< Allow");
		verify(swt.buttons.constructed().get(2)).setText("Remove");
	}

	@Test
	void denyMovesTheSelectedAllowedEntryToTheDeniedList() {
		dialog.build();
		doReturn(new String[] { "a@1" }).when(allowedList()).getSelection();

		click(0);

		verify(allowedList()).setItems(new String[] { "b@1" });
		verify(deniedList()).setItems(new String[] { "c@1", "a@1" });
	}

	@Test
	void allowMovesTheSelectedDeniedEntryToTheAllowedList() {
		dialog.build();
		doReturn(new String[] { "c@1" }).when(deniedList()).getSelection();

		click(1);

		verify(allowedList()).setItems(new String[] { "a@1", "b@1", "c@1" });
		verify(deniedList()).setItems(new String[0]);
	}

	@Test
	void denyingAnEntryThatIsAlreadyDeniedDoesNotDuplicateIt()
	{
		dialog.build();
		doReturn(new String[] { "c@1" }).when(allowedList()).getSelection();

		click(0);

		verify(deniedList(), org.mockito.Mockito.times(2)).setItems(new String[] { "c@1" });
	}

	@Test
	void allowingAnEntryThatIsAlreadyAllowedDoesNotDuplicateIt()
	{
		dialog.build();
		doReturn(new String[] { "a@1" }).when(deniedList()).getSelection();

		click(1);

		verify(allowedList(), org.mockito.Mockito.times(2)).setItems(new String[] { "a@1", "b@1" });
	}

	@Test
	void removeDropsTheSelectedEntriesFromBothLists() {
		dialog.build();
		doReturn(new String[] { "b@1" }).when(allowedList()).getSelection();
		doReturn(new String[] { "c@1" }).when(deniedList()).getSelection();

		click(2);

		verify(allowedList()).setItems(new String[] { "a@1" });
		verify(deniedList()).setItems(new String[0]);
	}

	@Test
	void okWritesTheEditedListsBackIntoTheApprovals() {
		dialog.build();
		doReturn(new String[] { "a@1" }).when(allowedList()).getSelection();
		click(0);
		doReturn(new String[] { "b@1" }).when(allowedList()).getSelection();
		doReturn(new String[] { "c@1" }).when(deniedList()).getSelection();
		click(2);

		dialog.ok();

		assertEquals(Set.of(), approvals.getAllowed());
		assertEquals(Set.of("a@1"), approvals.getDenied());
		assertEquals(IDialogConstants.OK_ID, dialog.getReturnCode());
	}

	@Test
	void okWithoutEditsKeepsTheApprovals() {
		dialog.build();

		dialog.ok();

		assertEquals(Set.of("a@1", "b@1"), approvals.getAllowed());
		assertEquals(Set.of("c@1"), approvals.getDenied());
	}

	@Test
	void buttonBarHasOkAsDefaultAndCancel() {
		dialog.buttons();

		assertEquals(
				List.of(IDialogConstants.OK_ID + ":" + IDialogConstants.OK_LABEL + ":true",
						IDialogConstants.CANCEL_ID + ":" + IDialogConstants.CANCEL_LABEL + ":false"),
				dialog.buttonCalls);
	}

	@Test
	void dialogIsResizable() {
		assertTrue(dialog.resizable());
	}
}
