package com.servoy.eclipse.exporter.mobile.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.jface.dialogs.DialogSettings;
import org.eclipse.jface.dialogs.IDialogSettings;
import org.eclipse.jface.resource.ImageRegistry;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.jface.wizard.IWizardContainer;
import org.eclipse.jface.wizard.IWizardPage;
import org.eclipse.jface.wizard.WizardPage;
import org.eclipse.swt.widgets.Composite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.core.util.BuilderUtils;
import com.servoy.eclipse.exporter.mobile.ui.wizard.ExportMobileWizard.CustomizedFinishPage;
import com.servoy.eclipse.exporter.mobile.ui.wizard.ExportMobileWizard.IMobileExportPropertiesPage;
import com.servoy.eclipse.model.mobile.exporter.MobileExporter;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.Activator;
import com.servoy.j2db.persistence.Solution;

/**
 * The mobile export wizard built with a mocked {@link MobileExporter}, the dialog settings of a mocked UI plugin and mocked
 * instance preferences. The JFace image registry, which the wizard constructor reads and which needs a display, is a mock. No page control
 * is created, so only the wizard logic that does not read a widget is exercised.
 */
class ExportMobileWizardTest
{
	private MockedStatic<Activator> activator;
	private MockedStatic<BuilderUtils> builderUtils;
	private MockedStatic<JFaceResources> jfaceResources;
	private final DialogSettings workbenchSettings = new DialogSettings("workbench");
	private final MobileExporter exporter = mock(MobileExporter.class);
	private final IEclipsePreferences preferences = mock(IEclipsePreferences.class);
	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);

	@BeforeEach
	void setUp()
	{
		ImageRegistry images = mock(ImageRegistry.class);
		jfaceResources = mockStatic(JFaceResources.class,
			invocation -> "getImageRegistry".equals(invocation.getMethod().getName()) ? images : invocation.callRealMethod());
		activator = mockStatic(Activator.class);
		Activator plugin = mock(Activator.class);
		activator.when(Activator::getDefault).thenReturn(plugin);
		doReturn(workbenchSettings).when(plugin).getDialogSettings();
		builderUtils = mockStatic(BuilderUtils.class);
		ServoyModelManager.setModelForTests(model);
		doReturn(Collections.emptyList()).when(exporter).getMediaOrder();
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
		builderUtils.close();
		activator.close();
		jfaceResources.close();
	}

	private class TestWizard extends ExportMobileWizard
	{
		TestWizard()
		{
			super(exporter);
		}

		@Override
		IEclipsePreferences getPreferences()
		{
			return preferences;
		}
	}

	private TestWizard wizardWithContainer(IWizardPage currentPage)
	{
		TestWizard wizard = new TestWizard();
		IWizardContainer container = mock(IWizardContainer.class);
		doReturn(currentPage).when(container).getCurrentPage();
		wizard.setContainer(container);
		return wizard;
	}

	private ServoyProject activeProject(String solutionName)
	{
		ServoyProject project = mock(ServoyProject.class);
		Solution solution = mock(Solution.class);
		doReturn(solutionName).when(solution).getName();
		doReturn(solution).when(project).getSolution();
		doReturn(project).when(model).getActiveProject();
		return project;
	}

	private static List<String> pageNames(ExportMobileWizard wizard)
	{
		return Arrays.stream(wizard.getPages()).map(IWizardPage::getName).toList();
	}

	@Nested
	class Constructor
	{
		@Test
		void createsTheDialogSectionWhenMissing()
		{
			TestWizard wizard = new TestWizard();

			IDialogSettings section = workbenchSettings.getSection("MobileExportWizard");
			assertAll(() -> assertSame(section, wizard.getDialogSettings()), () -> assertEquals("Mobile Export", wizard.getWindowTitle()));
		}

		@Test
		void reusesAnExistingDialogSection()
		{
			IDialogSettings existing = workbenchSettings.addNewSection("MobileExportWizard");
			existing.put("canFinish_sol", true);

			TestWizard wizard = new TestWizard();

			assertAll(() -> assertSame(existing, wizard.getDialogSettings()),
				() -> assertTrue(wizard.getDialogSettings().getBoolean("canFinish_sol")),
				() -> assertEquals(1, workbenchSettings.getSections().length));
		}
	}

	@Nested
	class InitAndPages
	{
		@Test
		void withoutActiveProjectOnlyTheErrorPageIsShown()
		{
			TestWizard wizard = new TestWizard();

			wizard.init(null, null);
			wizard.addPages();

			IWizardPage page = wizard.getPages()[0];
			assertAll(() -> assertEquals(1, wizard.getPageCount()), () -> assertEquals("No active Servoy solution project found", page.getName()),
				() -> assertEquals("No active Servoy solution project found", page.getTitle()),
				() -> assertEquals("Please activate a Servoy solution project before trying to export", page.getErrorMessage()),
				() -> assertFalse(page.isPageComplete()));
			verify(exporter, never()).setSolutionName(anyString());
		}

		@Test
		void solutionWithErrorMarkersOnlyShowsTheErrorPage()
		{
			ServoyProject project = activeProject("sol");
			builderUtils.when(() -> BuilderUtils.getMarkers(project)).thenReturn(Integer.valueOf(BuilderUtils.HAS_ERROR_MARKERS));
			TestWizard wizard = new TestWizard();

			wizard.init(null, null);
			wizard.addPages();

			IWizardPage page = wizard.getPages()[0];
			assertAll(() -> assertEquals(1, wizard.getPageCount()), () -> assertEquals("Solution with errors", page.getTitle()),
				() -> assertEquals("Cannot export solution with errors, please fix them first", page.getErrorMessage()),
				() -> assertFalse(page.isPageComplete()));
			verify(exporter, never()).setSolutionName(anyString());
		}

		@Test
		void validActiveSolutionIsGivenToTheExporterAndAllPagesAreAdded()
		{
			ServoyProject project = activeProject("sol");
			builderUtils.when(() -> BuilderUtils.getMarkers(project)).thenReturn(Integer.valueOf(BuilderUtils.HAS_WARNING_MARKERS));
			TestWizard wizard = new TestWizard();

			wizard.init(null, null);
			wizard.addPages();

			verify(exporter).setSolutionName("sol");
			assertEquals(List.of("optionsPage", "licensePage", "outputPage", "PhoneGap Application", "lastPage"), pageNames(wizard));
		}

		@Test
		void mediaOrderPageFollowsTheOptionsPageWhenThereIsMediaToOrder()
		{
			doReturn(List.of("a.css", "b.js")).when(exporter).getMediaOrder();
			TestWizard wizard = new TestWizard();

			wizard.addPages();

			assertEquals(List.of("optionsPage", "mediaOrderPage", "licensePage", "outputPage", "PhoneGap Application", "lastPage"), pageNames(wizard));
		}

		@Test
		void pagesHaveTheirTitles()
		{
			doReturn(List.of("a.css")).when(exporter).getMediaOrder();
			TestWizard wizard = new TestWizard();

			wizard.addPages();

			assertAll(() -> assertEquals("Export Options", wizard.getPage("optionsPage").getTitle()),
				() -> assertEquals("Order the media how they must be loaded in the browser", wizard.getPage("mediaOrderPage").getTitle()),
				() -> assertEquals("Servoy Mobile License", wizard.getPage("licensePage").getTitle()),
				() -> assertEquals("Choose output", wizard.getPage("outputPage").getTitle()),
				() -> assertEquals("PhoneGap Application", wizard.getPage("PhoneGap Application").getTitle()),
				() -> assertEquals("Export finished", wizard.getPage("lastPage").getTitle()),
				() -> assertInstanceOf(CustomizedFinishPage.class, wizard.getPage("lastPage")));
		}
	}

	@Nested
	class CanFinish
	{
		private IWizardPage page(String errorMessage, boolean complete)
		{
			IWizardPage page = mock(IWizardPage.class);
			doReturn(errorMessage).when(page).getErrorMessage();
			doReturn(Boolean.valueOf(complete)).when(page).isPageComplete();
			return page;
		}

		@Test
		void cannotFinishBeforeAnExportOfTheSolutionFinishedAndOnAnotherPage()
		{
			doReturn("sol").when(exporter).getSolutionName();
			IWizardPage other = page(null, true);
			TestWizard wizard = wizardWithContainer(other);
			wizard.addPage(other);

			assertFalse(wizard.canFinish());
		}

		@Test
		void canFinishWhenAnEarlierExportFinishedAndAllPagesAreComplete()
		{
			doReturn("sol").when(exporter).getSolutionName();
			IWizardPage first = page(null, true);
			TestWizard wizard = wizardWithContainer(first);
			wizard.getDialogSettings().put("canFinish_sol", true);
			wizard.addPage(first);
			wizard.addPage(page(null, true));

			assertTrue(wizard.canFinish());
		}

		@Test
		void cannotFinishWhenAPageHasAnError()
		{
			doReturn("sol").when(exporter).getSolutionName();
			IWizardPage first = page(null, true);
			TestWizard wizard = wizardWithContainer(first);
			wizard.getDialogSettings().put("canFinish_sol", true);
			wizard.addPage(first);
			wizard.addPage(page("wrong", true));

			assertFalse(wizard.canFinish());
		}

		@Test
		void cannotFinishWhenAPageIsIncomplete()
		{
			doReturn("sol").when(exporter).getSolutionName();
			IWizardPage first = page(null, true);
			TestWizard wizard = wizardWithContainer(first);
			wizard.getDialogSettings().put("canFinish_sol", true);
			wizard.addPage(first);
			wizard.addPage(page(null, false));

			assertFalse(wizard.canFinish());
		}

		@Test
		void finishFlagOfAnotherSolutionDoesNotCount()
		{
			doReturn("sol").when(exporter).getSolutionName();
			IWizardPage first = page(null, true);
			TestWizard wizard = wizardWithContainer(first);
			wizard.getDialogSettings().put("canFinish_other", true);
			wizard.addPage(first);

			assertFalse(wizard.canFinish());
		}
	}

	private static class PropertiesPage extends WizardPage implements IMobileExportPropertiesPage
	{
		private final boolean saveResult;
		int saveCalls;

		PropertiesPage(String name, boolean saveResult)
		{
			super(name);
			this.saveResult = saveResult;
		}

		@Override
		public void createControl(Composite parent)
		{
		}

		@Override
		public boolean saveProperties()
		{
			saveCalls++;
			return saveResult;
		}
	}

	@Test
	void performFinishStopsWhenAPageCannotSaveItsProperties()
	{
		doReturn("sol").when(exporter).getSolutionName();
		PropertiesPage failing = new PropertiesPage("failing", false);
		TestWizard wizard = wizardWithContainer(failing);
		wizard.addPage(failing);

		assertFalse(wizard.performFinish());
		assertAll(() -> assertEquals(1, failing.saveCalls), () -> assertNull(wizard.getDialogSettings().get("canFinish_sol")));
	}

	@Nested
	class FinishPage
	{
		@Test
		void finishPageReadsTheOpenUrlPreferenceWithTheGivenDefault()
		{
			CustomizedFinishPage page = new TestWizard().new CustomizedFinishPage("finish");

			page.setApplicationURL("http://localhost:8183/sol/index.html", "Open the application", true);

			verify(preferences).getBoolean("isOpenURL", true);
		}

		@Test
		void finishPageWithoutControlOpensNoUrlAndCannotFlip()
		{
			CustomizedFinishPage page = new TestWizard().new CustomizedFinishPage("finish");
			page.setApplicationURL("http://localhost:8183/sol/index.html", "Open the application", false);

			assertAll(() -> assertFalse(page.isOpenUrl()), () -> assertNull(page.getOpenUrl()), () -> assertFalse(page.canFlipToNextPage()),
				() -> assertEquals("finish", page.getTitle()));
		}
	}
}
