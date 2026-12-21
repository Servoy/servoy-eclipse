package com.servoy.eclipse.cypress.views;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.eclipse.jface.action.ActionContributionItem;
import org.eclipse.jface.action.IAction;
import org.eclipse.jface.action.IContributionItem;
import org.eclipse.jface.action.IToolBarManager;
import org.eclipse.jface.action.ToolBarManager;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.ISharedImages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.cypress.actions.CypressTestResult;
import com.servoy.eclipse.cypress.actions.CypressTestResult.TestStatus;
import com.servoy.eclipse.cypress.actions.CypressTestResult.TestType;
import com.servoy.eclipse.cypress.actions.CypressTestSessionManager;

/**
 * {@link CypressTestResultsView} on a real SWT display, with its own session manager and with the toolbar and shared images of the workbench replaced
 * through the test seams.
 */
class CypressTestResultsViewTest
{
	@TempDir
	Path tempDir;

	private Display display;
	private Shell shell;
	private final CypressTestSessionManager session = CypressTestSessionManager.createForTesting();
	private final ToolBarManager toolbar = new ToolBarManager();
	private CypressTestResultsView view;

	@BeforeEach
	void createView()
	{
		display = Display.getDefault();
		shell = new Shell(display);
		ISharedImages images = (ISharedImages)Proxy.newProxyInstance(ISharedImages.class.getClassLoader(), new Class< ? >[] { ISharedImages.class },
			(proxy, method, args) -> null);
		view = new CypressTestResultsView(session)
		{
			@Override
			IToolBarManager getToolBarManager()
			{
				return toolbar;
			}

			@Override
			ISharedImages getSharedImages()
			{
				return images;
			}
		};
		view.createPartControl(shell);
	}

	@AfterEach
	void disposeView()
	{
		view.dispose();
		shell.dispose();
		pump();
	}

	private void pump()
	{
		while (display.readAndDispatch())
		{
			// run the queued asyncExec refreshes
		}
	}

	private IAction action(String text)
	{
		for (IContributionItem item : toolbar.getItems())
		{
			if (item instanceof ActionContributionItem actionItem && text.equals(actionItem.getAction().getText()))
			{
				return actionItem.getAction();
			}
		}
		throw new AssertionError("no toolbar action " + text);
	}

	private Table table()
	{
		return view.tableViewer.getTable();
	}

	private List<String> rowNames()
	{
		return Arrays.stream(table().getItems()).map(item -> item.getText(1)).toList();
	}

	private static <T extends Control> T find(Composite parent, Class<T> type)
	{
		for (Control child : parent.getChildren())
		{
			if (type.isInstance(child)) return type.cast(child);
			if (child instanceof Composite composite)
			{
				T found = find(composite, type);
				if (found != null) return found;
			}
		}
		return null;
	}

	private void startWith(CypressTestResult... results)
	{
		session.startSession(Arrays.stream(results).map(CypressTestResult::testName).toList(), results[0].testType());
		for (CypressTestResult result : results)
		{
			session.updateResult(result.testName(), result);
		}
		pump();
	}

	private static CypressTestResult result(String name, TestStatus status, long durationMs)
	{
		return new CypressTestResult(name, TestType.FORM, status, status == TestStatus.PASSED ? null : name + " broke", name + " output", durationMs);
	}

	@Test
	void emptyView_showsNoRunsAndNoDescription()
	{
		assertEquals("Runs: 0/0, Failures: 0, Errors: 0", view.countersLabel.getText());
		assertEquals(0, table().getItemCount());
		assertEquals("", view.getContentDescription());
		assertFalse(action("Re-run Last").isEnabled(), "nothing to re-run yet");
	}

	@Test
	void runningSession_showsPendingTestsAndProgress()
	{
		session.startSession(List.of("a", "b"), TestType.E2E);
		pump();
		assertEquals("Runs: 0/2, Failures: 0, Errors: 0", view.countersLabel.getText());
		assertEquals("(0/2)", view.getContentDescription());
		assertEquals(List.of("a", "b"), rowNames());
		TableItem first = table().getItem(0);
		assertEquals("\u25CB", first.getText(0), "pending symbol");
		assertEquals("E2E", first.getText(2));
		assertEquals("\u2014", first.getText(3), "no duration yet");
		assertTrue(action("Re-run Last").isEnabled());
	}

	@Test
	void finishedSessionWithAFailure_showsTheResultsInTheColumnsAndColours() throws IOException
	{
		Path video = Files.writeString(tempDir.resolve("v.mp4"), "v");
		Path shot = Files.writeString(tempDir.resolve("s.png"), "s");
		CypressTestResult failed = new CypressTestResult("b", TestType.FORM, TestStatus.FAILED, "b broke", "b output", 1500, video.toString(),
			shot.toString());
		startWith(result("a", TestStatus.PASSED, 250), failed);

		assertEquals("Runs: 2/2, Failures: 1, Errors: 0", view.countersLabel.getText());
		assertEquals("(1 failed)", view.getContentDescription());
		assertEquals(display.getSystemColor(SWT.COLOR_BLUE), view.progressColor);
		TableItem passedRow = table().getItem(0);
		assertEquals("\u2713", passedRow.getText(0));
		assertEquals(String.format("%.1fs", Double.valueOf(0.25)), passedRow.getText(3), "seconds with one decimal in the default locale");
		assertEquals("", passedRow.getText(4), "no video");
		assertEquals("", passedRow.getText(6), "no error");
		assertEquals(new RGB(232, 255, 232), passedRow.getBackground(1).getRGB());
		TableItem failedRow = table().getItem(1);
		assertEquals("\u2717", failedRow.getText(0));
		assertEquals(String.format("%.1fs", Double.valueOf(1.5)), failedRow.getText(3));
		assertEquals("\u25B6 play", failedRow.getText(4));
		assertEquals("\u25A6 view", failedRow.getText(5));
		assertEquals("b broke", failedRow.getText(6));
		assertEquals(new RGB(232, 240, 255), failedRow.getBackground(1).getRGB());
	}

	@Test
	void errorsColourTheProgressRedAndAllPassedGreen()
	{
		startWith(result("a", TestStatus.ERROR, 10));
		assertEquals(display.getSystemColor(SWT.COLOR_RED), view.progressColor);
		assertEquals(new RGB(255, 232, 232), table().getItem(0).getBackground(1).getRGB());
		startWith(result("a", TestStatus.PASSED, 10));
		assertEquals(display.getSystemColor(SWT.COLOR_DARK_GREEN), view.progressColor);
		assertEquals("(all passed)", view.getContentDescription());
	}

	@Test
	void selectingARow_showsItsOutputAndAnEmptySelectionClearsIt()
	{
		startWith(result("a", TestStatus.FAILED, 10));
		view.tableViewer.setSelection(new StructuredSelection(session.getResults().get(0)));
		assertEquals("a output", view.detailText.getText());
		view.tableViewer.setSelection(StructuredSelection.EMPTY);
		assertEquals("", view.detailText.getText());
	}

	@Test
	void failuresOnlyFilter_hidesPassedTestsUntilSwitchedOff()
	{
		startWith(result("a", TestStatus.PASSED, 10), result("b", TestStatus.FAILED, 10), result("c", TestStatus.ERROR, 10));
		IAction filter = action("Show Failures Only");
		filter.setChecked(true);
		filter.run();
		assertEquals(List.of("b", "c"), rowNames());
		filter.setChecked(false);
		filter.run();
		assertEquals(List.of("a", "b", "c"), rowNames());
	}

	@Test
	void nameFilter_keepsTheMatchingTestsCaseInsensitively()
	{
		startWith(result("orderList", TestStatus.PASSED, 10), result("customers", TestStatus.PASSED, 10));
		Text filter = find(shell, Text.class);
		filter.setText(" ORDER ");
		assertEquals(List.of("orderList"), rowNames());
		filter.setText("");
		assertEquals(List.of("orderList", "customers"), rowNames());
	}

	@Test
	void clickingAColumnHeader_sortsUpThenDown()
	{
		startWith(result("b", TestStatus.PASSED, 300), result("a", TestStatus.FAILED, 100), result("c", TestStatus.ERROR, 200));
		table().getColumn(1).notifyListeners(SWT.Selection, new Event());
		assertEquals(List.of("a", "b", "c"), rowNames());
		table().getColumn(1).notifyListeners(SWT.Selection, new Event());
		assertEquals(List.of("c", "b", "a"), rowNames());
		table().getColumn(3).notifyListeners(SWT.Selection, new Event());
		assertEquals(List.of("a", "c", "b"), rowNames(), "by duration");
		table().getColumn(0).notifyListeners(SWT.Selection, new Event());
		assertEquals(List.of("b", "a", "c"), rowNames(), "by status: passed, failed, error");
		table().getColumn(2).notifyListeners(SWT.Selection, new Event());
		assertEquals(3, rowNames().size(), "all tests have the same type");
	}

	@Test
	void clearAction_emptiesTheView()
	{
		startWith(result("a", TestStatus.PASSED, 10));
		action("Clear").run();
		pump();
		assertEquals(0, table().getItemCount());
		assertEquals("Runs: 0/0, Failures: 0, Errors: 0", view.countersLabel.getText());
		assertEquals("", view.getContentDescription());
	}

	@Test
	void stopAction_stopsTheSession()
	{
		session.startSession(List.of("a"), TestType.FORM);
		action("Stop").run();
		assertFalse(session.isRunning());
	}

	private List<String> contextMenuFor(CypressTestResult result)
	{
		view.tableViewer.setSelection(new StructuredSelection(result));
		Menu menu = table().getMenu();
		menu.notifyListeners(SWT.Show, new Event());
		List<String> texts = new ArrayList<>();
		for (MenuItem item : menu.getItems())
		{
			if ((item.getStyle() & SWT.SEPARATOR) == 0) texts.add(item.getText());
		}
		return texts;
	}

	@Test
	void contextMenu_offersTheCopyAndMediaEntriesOnlyWhenThereIsSomethingToCopyOrOpen() throws IOException
	{
		Path video = Files.writeString(tempDir.resolve("v.mp4"), "v");
		CypressTestResult failed = new CypressTestResult("b", TestType.FORM, TestStatus.FAILED, "b broke", "b output", 10, video.toString(), null);
		startWith(result("a", TestStatus.PASSED, 10), failed);

		assertEquals(List.of("Re-run Test", "Open Test File", "Copy Full Output to Clipboard"), contextMenuFor(session.getResults().get(0)));
		assertEquals(List.of("Re-run Test", "Open Test File", "Copy Error to Clipboard", "Copy Full Output to Clipboard", "Open Video"),
			contextMenuFor(session.getResults().get(1)));
	}

	@Test
	void contextMenu_copyErrorPutsTheErrorOnTheClipboard()
	{
		startWith(result("a", TestStatus.FAILED, 10));
		contextMenuFor(session.getResults().get(0));
		MenuItem copy = Arrays.stream(table().getMenu().getItems()).filter(i -> "Copy Error to Clipboard".equals(i.getText())).findFirst().orElseThrow();
		copy.notifyListeners(SWT.Selection, new Event());
		Clipboard clipboard = new Clipboard(display);
		try
		{
			assertEquals("a broke", clipboard.getContents(TextTransfer.getInstance()));
		}
		finally
		{
			clipboard.dispose();
		}
	}

	@Test
	void dispose_stopsListeningToTheSession()
	{
		view.dispose();
		session.startSession(List.of("a"), TestType.FORM);
		pump();
		assertEquals(0, table().getItemCount(), "a disposed view is not refreshed any more");
	}

	private Path cypressDir() throws IOException
	{
		return Files.createDirectories(tempDir.resolve("jenkins-custom").resolve("e2e-test-scripts").resolve("cypress"));
	}

	@Test
	void resolveTestFile_findsTheFormSpecInEitherLanguageOrDefaultsToJs() throws IOException
	{
		Path formDir = Files.createDirectories(cypressDir().resolve("cy-form"));
		CypressTestResult form = new CypressTestResult("sol.orders", TestType.FORM, TestStatus.PASSED, null, null, 0);
		assertEquals(formDir.resolve("sol.orders.spec.cy.js"), view.resolveTestFile(tempDir, form));
		Path ts = Files.writeString(formDir.resolve("sol.orders.spec.cy.ts"), "//");
		assertEquals(ts, view.resolveTestFile(tempDir, form));
	}

	@Test
	void resolveTestFile_findsTheE2ESpecDirectlyOrInASubfolder() throws IOException
	{
		Path e2eDir = Files.createDirectories(cypressDir().resolve("e2e"));
		CypressTestResult login = new CypressTestResult("login", TestType.E2E, TestStatus.PASSED, null, null, 0);
		assertNull(view.resolveTestFile(tempDir, login));
		Path nested = Files.writeString(Files.createDirectories(e2eDir.resolve("app")).resolve("login.cy.ts"), "//");
		assertEquals(nested, view.resolveTestFile(tempDir, login));
		Path directTs = Files.writeString(e2eDir.resolve("login.cy.ts"), "//");
		assertEquals(directTs, view.resolveTestFile(tempDir, login));
		Path directJs = Files.writeString(e2eDir.resolve("login.cy.js"), "//");
		assertEquals(directJs, view.resolveTestFile(tempDir, login));
	}

	@Test
	void resolveTestFile_withoutAnE2EFolder_returnsNull()
	{
		assertNull(view.resolveTestFile(tempDir, new CypressTestResult("login", TestType.E2E, TestStatus.PASSED, null, null, 0)));
	}
}
