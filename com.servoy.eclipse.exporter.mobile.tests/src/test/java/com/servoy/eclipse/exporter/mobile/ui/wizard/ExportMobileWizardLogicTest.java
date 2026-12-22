package com.servoy.eclipse.exporter.mobile.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.io.File;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.jface.wizard.IWizardPage;
import org.eclipse.jface.wizard.WizardPage;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.exporter.mobile.Activator;
import com.servoy.eclipse.model.mobile.exporter.MobileExporter;

class ExportMobileWizardLogicTest
{
	private final PhoneGapConnector connector = mock(PhoneGapConnector.class);
	private final MobileExporter exporter = mock(MobileExporter.class);
	private final PhoneGapApplication app = new PhoneGapApplication("App", null, null, false, null, new String[0]);
	private final File config = new File("config.xml");
	private final AtomicInteger opened = new AtomicInteger();

	private static IWizardPage page(String error, boolean complete)
	{
		IWizardPage page = mock(IWizardPage.class);
		doReturn(error).when(page).getErrorMessage();
		doReturn(Boolean.valueOf(complete)).when(page).isPageComplete();
		return page;
	}

	abstract static class PropertiesPage extends WizardPage implements ExportMobileWizard.IMobileExportPropertiesPage
	{
		PropertiesPage()
		{
			super("properties");
		}
	}

	private static PropertiesPage propertiesPage(boolean saves)
	{
		PropertiesPage page = mock(PropertiesPage.class);
		doReturn(Boolean.valueOf(saves)).when(page).saveProperties();
		return page;
	}

	@Test
	void canFinishKeyIsPerSolution()
	{
		assertEquals("canFinish_sol", ExportMobileWizardLogic.canFinishKey("sol"));
	}

	@Test
	void allPropertiesPagesSaveUntilTheFirstFailure()
	{
		PropertiesPage first = propertiesPage(true);
		PropertiesPage failing = propertiesPage(false);
		PropertiesPage after = propertiesPage(true);
		IWizardPage plain = mock(IWizardPage.class);
		assertFalse(ExportMobileWizardLogic.saveProperties(new IWizardPage[] { first, plain, failing, after }));
		verify(first).saveProperties();
		verify(failing).saveProperties();
		verify(after, never()).saveProperties();
	}

	@Test
	void savingSucceedsWhenAllPagesSave()
	{
		assertTrue(ExportMobileWizardLogic.saveProperties(new IWizardPage[] { propertiesPage(true), mock(IWizardPage.class) }));
	}

	@Test
	void canFinishNeedsAnEarlierFinishOrTheLastPages()
	{
		IWizardPage[] ok = { page(null, true) };
		assertAll(() -> assertFalse(ExportMobileWizardLogic.canFinish(false, () -> false, ok)),
			() -> assertTrue(ExportMobileWizardLogic.canFinish(false, () -> true, ok)),
			() -> assertTrue(ExportMobileWizardLogic.canFinish(true, () -> {
				throw new AssertionError("current page must not be asked");
			}, ok)));
	}

	@Test
	void canFinishNeedsAllPagesCompleteWithoutError()
	{
		assertAll(() -> assertFalse(ExportMobileWizardLogic.canFinish(true, () -> true, new IWizardPage[] { page(null, true), page("err", true) })),
			() -> assertFalse(ExportMobileWizardLogic.canFinish(true, () -> true, new IWizardPage[] { page(null, false) })));
	}

	@Test
	void uploadErrorGivesAnErrorStatusAndOpensNothing()
	{
		doReturn("upload failed").when(connector).createOrUpdatePhoneGapApplication("u", "p", app, exporter, config);
		IStatus status = ExportMobileWizardLogic.uploadToPhoneGap(connector, "u", "p", app, exporter, config, true, opened::incrementAndGet);
		assertAll(() -> assertEquals(IStatus.ERROR, status.getSeverity()), () -> assertEquals(Activator.PLUGIN_ID, status.getPlugin()),
			() -> assertEquals("upload failed", status.getMessage()), () -> assertEquals(0, opened.get()));
	}

	@Test
	void successfulUploadOpensTheBuildPageOnlyWhenAsked()
	{
		IStatus open = ExportMobileWizardLogic.uploadToPhoneGap(connector, "u", "p", app, exporter, config, true, opened::incrementAndGet);
		int afterOpen = opened.get();
		IStatus closed = ExportMobileWizardLogic.uploadToPhoneGap(connector, "u", "p", app, exporter, config, false, opened::incrementAndGet);
		assertAll(() -> assertSame(Status.OK_STATUS, open), () -> assertSame(Status.OK_STATUS, closed), () -> assertEquals(1, afterOpen),
			() -> assertEquals(1, opened.get()));
	}
}
