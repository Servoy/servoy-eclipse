package com.servoy.eclipse.exporter.ngdesktop.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.equinox.security.storage.ISecurePreferences;
import org.eclipse.equinox.security.storage.SecurePreferencesFactory;
import org.eclipse.equinox.security.storage.StorageException;
import org.eclipse.jface.dialogs.DialogSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.dialogs.ServoyLoginDialog;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

class ExportPageTest
{
	@TempDir
	Path tempDir;

	private final DialogSettings settings = new DialogSettings("NGDesktopExportWizard");
	private ExportPage page;

	@BeforeEach
	void setUp()
	{
		ExportNGDesktopWizard wizard = mock(ExportNGDesktopWizard.class);
		when(wizard.getDialogSettings()).thenReturn(settings);
		page = new ExportPage(wizard);
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
	}

	@Test
	void constructorSetsNameAndTitle()
	{
		assertAll(
			() -> assertEquals("page1", page.getName()),
			() -> assertEquals("Export Servoy application", page.getTitle()),
			() -> assertTrue(page.getSelectedPlatforms().isEmpty(), "no platform is selected before the controls exist"));
	}

	@Nested
	class AppName
	{
		@Test
		void storedNameIsReturned()
		{
			settings.put("application_name", "MyApp");

			assertEquals("MyApp", page.getAppName());
		}

		@ParameterizedTest
		@NullAndEmptySource
		@ValueSource(strings = { "  " })
		void missingNameGivesDefault(String name)
		{
			settings.put("application_name", name);

			assertEquals("ngdesktop", page.getAppName());
		}
	}

	@Nested
	class VersionIndex
	{
		@Test
		void storedVersionGivesItsIndex()
		{
			page.remoteVersions = List.of("2024.3", "2023.9", "2022.12");
			settings.put("ngdesktop_version", "2023.9");

			assertEquals(1, page.getVersionIndex());
		}

		@Test
		void unknownVersionGivesMinusOne()
		{
			page.remoteVersions = List.of("2024.3", "2023.9");
			settings.put("ngdesktop_version", "2019.3");

			assertEquals(-1, page.getVersionIndex());
		}

		@Test
		void noStoredVersionGivesMinusOne()
		{
			page.remoteVersions = new ArrayList<>(List.of("2024.3"));

			assertEquals(-1, page.getVersionIndex());
		}
	}

	@Nested
	class ApplicationUrl
	{
		@Test
		void storedUrlIsReturned()
		{
			settings.put("app_url", "https://apps.example.com/solution/crm/index.html");

			assertEquals("https://apps.example.com/solution/crm/index.html", page.getApplicationUrl());
		}

		@Test
		void withoutStoredUrlTheLocalSolutionUrlIsBuilt()
		{
			ServoyProject project = mock(ServoyProject.class);
			Solution solution = mock(Solution.class);
			doReturn("crm").when(solution).getName();
			doReturn(solution).when(project).getSolution();
			IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
			when(model.getActiveProject()).thenReturn(project);
			ServoyModelManager.setModelForTests(model);
			IApplicationServerSingleton server = mock(IApplicationServerSingleton.class);
			when(server.getWebServerPort()).thenReturn(8183);

			try (MockedStatic<ApplicationServerRegistry> registry = mockStatic(ApplicationServerRegistry.class))
			{
				registry.when(ApplicationServerRegistry::get).thenReturn(server);

				assertEquals("http://localhost:8183/solution/crm/index.html", page.getApplicationUrl());
			}
		}
	}

	@Nested
	class InitialImportPath
	{
		private String initialImportPathFor(String serverDirectory)
		{
			IApplicationServerSingleton server = mock(IApplicationServerSingleton.class);
			when(server.getServoyApplicationServerDirectory()).thenReturn(serverDirectory);
			try (MockedStatic<ApplicationServerRegistry> registry = mockStatic(ApplicationServerRegistry.class))
			{
				registry.when(ApplicationServerRegistry::get).thenReturn(server);
				return page.getInitialImportPath();
			}
		}

		@Test
		void parentOfTheApplicationServerDirectoryIsReturned()
		{
			Path serverDir = tempDir.resolve("servoy").resolve("application_server");

			assertEquals(tempDir.resolve("servoy").toString(), initialImportPathFor(serverDir.toString()));
		}

		@Test
		void trailingSeparatorGivesTheSameParent()
		{
			Path serverDir = tempDir.resolve("servoy").resolve("application_server");

			assertEquals(initialImportPathFor(serverDir.toString()), initialImportPathFor(serverDir.toString() + "/"));
		}
	}

	@Nested
	class DlgInitPath
	{
		@Test
		void existingPathIsReturned()
		{
			assertEquals(tempDir.toString(), page.getDlgInitPath(tempDir.toString()));
		}

		@ParameterizedTest
		@NullAndEmptySource
		@ValueSource(strings = { "  " })
		void emptyPathFallsBackToUserHome(String value)
		{
			assertEquals(System.getProperty("user.home"), page.getDlgInitPath(value));
		}

		@Test
		void missingPathFallsBackToUserHome()
		{
			assertEquals(System.getProperty("user.home"), page.getDlgInitPath(tempDir.resolve("missing").toString()));
		}
	}

	@Nested
	class LoginUsername
	{
		private ISecurePreferences loginNode;
		private MockedStatic<SecurePreferencesFactory> factory;

		@BeforeEach
		void setUp()
		{
			ISecurePreferences root = mock(ISecurePreferences.class);
			loginNode = mock(ISecurePreferences.class);
			when(root.node(ServoyLoginDialog.SERVOY_LOGIN_STORE_KEY)).thenReturn(loginNode);
			factory = mockStatic(SecurePreferencesFactory.class);
			factory.when(SecurePreferencesFactory::getDefault).thenReturn(root);
		}

		@AfterEach
		void tearDown()
		{
			factory.close();
		}

		@Test
		void storedUsernameIsReturned() throws StorageException
		{
			when(loginNode.get(ServoyLoginDialog.SERVOY_LOGIN_USERNAME, null)).thenReturn("dev@servoy.com");

			assertEquals("dev@servoy.com", page.getLoginUsername());
		}

		@Test
		void noStoredUsernameGivesNull() throws StorageException
		{
			when(loginNode.get(ServoyLoginDialog.SERVOY_LOGIN_USERNAME, null)).thenReturn(null);

			assertNull(page.getLoginUsername());
		}

		@Test
		void storageExceptionGivesNull() throws StorageException
		{
			when(loginNode.get(ServoyLoginDialog.SERVOY_LOGIN_USERNAME, null)).thenThrow(new StorageException(StorageException.DECRYPTION_ERROR, "locked"));

			assertNull(page.getLoginUsername());
		}
	}
}
