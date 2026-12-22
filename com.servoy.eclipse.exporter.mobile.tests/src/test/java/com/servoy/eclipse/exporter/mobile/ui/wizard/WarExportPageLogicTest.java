package com.servoy.eclipse.exporter.mobile.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.equinox.security.storage.ISecurePreferences;
import org.eclipse.equinox.security.storage.StorageException;
import org.eclipse.jface.dialogs.DialogSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InOrder;

import com.servoy.eclipse.exporter.mobile.ui.wizard.WarExportPageLogic.AccountFields;
import com.servoy.eclipse.model.mobile.exporter.MobileExporter;

class WarExportPageLogicTest
{
	private final DialogSettings settings = new DialogSettings("test");
	private final ISecurePreferences securePreferences = mock(ISecurePreferences.class);
	private final ISecurePreferences node = mock(ISecurePreferences.class);
	private final AccountFields fields = mock(AccountFields.class);
	private final MobileExporter exporter = mock(MobileExporter.class);

	@TempDir
	Path tempDir;

	private static final WarExportPageLogic.ProgressRunner DIRECT = runnable -> runnable.run(new NullProgressMonitor());

	@Test
	void initialOutputPathComesFromSettingsOrTheServerWebapps()
	{
		String fromServer = WarExportPageLogic.initialOutputPath(settings, () -> "/srv");
		settings.put(WarExportPage.OUTPUT_PATH_KEY, "/saved");
		assertAll(() -> assertEquals(new File("/srv", "server/webapps").getAbsolutePath(), fromServer),
			() -> assertEquals("/saved", WarExportPageLogic.initialOutputPath(settings, () -> "/srv")));
	}

	@Test
	void warExportIsTheDefaultExportType()
	{
		boolean unset = WarExportPageLogic.isWarExport(settings);
		settings.put(WarExportPage.WAR_EXPORT_TYPE_KEY, false);
		assertAll(() -> assertTrue(unset), () -> assertFalse(WarExportPageLogic.isWarExport(settings)));
	}

	@Test
	void withoutAccountNodeOnlyTheLastEmailIsFilledIn()
	{
		assertNull(WarExportPageLogic.loadPhoneGapAccounts(securePreferences, "me@x", fields));
		verify(fields).setAccountText("me@x");
	}

	@Test
	void withoutAccountNodeAndLastEmailNothingIsFilledIn()
	{
		assertNull(WarExportPageLogic.loadPhoneGapAccounts(securePreferences, null, fields));
		verifyNoInteractions(fields);
	}

	private void accounts(String... emails) throws StorageException
	{
		doReturn(Boolean.TRUE).when(securePreferences).nodeExists(WarExportPage.SECURE_STORAGE_ACCOUNTS_NODE);
		doReturn(node).when(securePreferences).node(WarExportPage.SECURE_STORAGE_ACCOUNTS_NODE);
		doReturn(emails).when(node).keys();
	}

	@Test
	void lastUsedStoredAccountIsSelectedWithItsPassword() throws StorageException
	{
		accounts("a@x", "b@x", "nopw@x");
		doReturn("pa").when(node).get("a@x", null);
		doReturn("pb").when(node).get("b@x", null);
		assertSame(node, WarExportPageLogic.loadPhoneGapAccounts(securePreferences, "b@x", fields));
		InOrder order = inOrder(fields);
		order.verify(fields).addAccount("a@x");
		order.verify(fields).addAccount("b@x");
		order.verify(fields).selectAccount("b@x");
		order.verify(fields).setPassword("pb");
		verify(fields, never()).addAccount("nopw@x");
		verify(fields, never()).setAccountText(anyString());
		verify(fields, never()).selectFirstAccount();
	}

	@Test
	void unknownLastEmailIsFilledInWithoutPassword() throws StorageException
	{
		accounts("a@x");
		doReturn("pa").when(node).get("a@x", null);
		WarExportPageLogic.loadPhoneGapAccounts(securePreferences, "other@x", fields);
		verify(fields).setAccountText("other@x");
		verify(fields, never()).setPassword(any());
		verify(fields, never()).selectFirstAccount();
	}

	@Test
	void withoutLastEmailTheFirstAccountIsSelected() throws StorageException
	{
		accounts("a@x");
		doReturn("pa").when(node).get("a@x", null);
		doReturn("a@x").when(fields).getAccountText();
		WarExportPageLogic.loadPhoneGapAccounts(securePreferences, null, fields);
		InOrder order = inOrder(fields);
		order.verify(fields).selectFirstAccount();
		order.verify(fields).setPassword("pa");
	}

	@Test
	void withoutLastEmailAndNoAccountTextNoPasswordIsSet() throws StorageException
	{
		accounts();
		WarExportPageLogic.loadPhoneGapAccounts(securePreferences, null, fields);
		verify(fields).selectFirstAccount();
		verify(fields, never()).setPassword(any());
	}

	@Test
	void storageErrorStillReturnsTheNode() throws StorageException
	{
		accounts("a@x");
		doThrow(new StorageException(StorageException.INTERNAL_ERROR, "broken")).when(node).get("a@x", null);
		assertSame(node, WarExportPageLogic.loadPhoneGapAccounts(securePreferences, "a@x", fields));
		verifyNoInteractions(fields);
	}

	@Test
	void phoneGapAccountIsLoadedWithTheGivenCredentials()
	{
		PhoneGapConnector connector = mock(PhoneGapConnector.class);
		doReturn("bad login").when(connector).loadPhoneGapAcount("u", "p");
		assertEquals("bad login", WarExportPageLogic.loadPhoneGapAccount(DIRECT, connector, "u", "p"));
	}

	@Test
	void failingProgressRunnerGivesItsMessage()
	{
		PhoneGapConnector connector = mock(PhoneGapConnector.class);
		assertEquals("interrupted", WarExportPageLogic.loadPhoneGapAccount(runnable -> {
			throw new InterruptedException("interrupted");
		}, connector, "u", "p"));
		verifyNoInteractions(connector);
	}

	@Test
	void localDeployIsTheServerWebappsFolderIgnoringCase()
	{
		String server = "srv";
		String webapps = server + File.separator + "server" + File.separator + "webapps";
		assertAll(() -> assertTrue(WarExportPageLogic.isLocalDeploy(server, webapps)),
			() -> assertTrue(WarExportPageLogic.isLocalDeploy(server + File.separator, webapps.toUpperCase())),
			() -> assertFalse(WarExportPageLogic.isLocalDeploy(server, "elsewhere")));
	}

	@Test
	void outputFolderWithTrailingSeparatorIsNotSeenAsLocalDeploy()
	{
		String webapps = "srv" + File.separator + "server" + File.separator + "webapps" + File.separator;
		assertFalse(WarExportPageLogic.isLocalDeploy("srv", webapps));
	}

	@Test
	void outputFolderEndingWithThePathSeparatorGetsNoFileSeparator()
	{
		String webapps = "srv" + File.separator + "server" + File.separator + "webapps" + File.separator;
		assertAll(() -> assertFalse(WarExportPageLogic.isLocalDeploy("srv", webapps + File.pathSeparator)),
			() -> assertTrue(WarExportPageLogic.isLocalDeploy("srv", webapps.substring(0, webapps.length() - 1))));
	}

	@Test
	void exportWaitsOnlyForALocalDeployThatOpensTheUrl()
	{
		assertAll(() -> assertEquals(3000, WarExportPageLogic.exportDelay(true, true)),
			() -> assertEquals(0, WarExportPageLogic.exportDelay(true, false)), () -> assertEquals(0, WarExportPageLogic.exportDelay(false, true)));
	}

	@Test
	void localApplicationUrl()
	{
		assertEquals("http://localhost:8183/sol/index.html", WarExportPageLogic.localApplicationUrl(8183, "sol"));
	}

	@Test
	void exportResultMessages()
	{
		doReturn(tempDir.toFile()).when(exporter).getOutputFolder();
		doReturn("sol").when(exporter).getSolutionName();
		assertAll(
			() -> assertEquals("War file was successfully exported to: " + new File(tempDir.toFile().getAbsolutePath(), "sol.war").getAbsolutePath(),
				WarExportPageLogic.exportResultMessage(null, exporter)),
			() -> assertEquals("Unexpected exception while exporting war file: boom", WarExportPageLogic.exportResultMessage("boom", exporter)));
	}

	@Test
	void successfulExportHasNoErrorAndExportsAsWar() throws Exception
	{
		IProgressMonitor monitor = new NullProgressMonitor();
		assertNull(WarExportPageLogic.export(exporter, 0, runnable -> runnable.run(monitor)));
		verify(exporter).doExport(false, monitor);
	}

	@Test
	void failingExportGivesTheExceptionMessage() throws Exception
	{
		doThrow(new java.io.IOException("disk full")).when(exporter).doExport(false, null);
		assertEquals("disk full", WarExportPageLogic.export(exporter, 1, runnable -> runnable.run(null)));
	}

	@Test
	void failingContainerRunIsLoggedWithoutError()
	{
		assertNull(WarExportPageLogic.export(exporter, 0, runnable -> {
			throw new InvocationTargetException(new RuntimeException("x"));
		}));
		verifyNoInteractions(exporter);
	}

	@Test
	void warErrorMessagesInOrder() throws Exception
	{
		File file = tempDir.resolve("f.txt").toFile();
		file.createNewFile();
		assertAll(() -> assertEquals("No output directory specified", WarExportPageLogic.errorMessage(true, null, "u", "p")),
			() -> assertEquals("No output directory specified", WarExportPageLogic.errorMessage(true, "", "u", "p")),
			() -> assertEquals("Output folder doesn't exist.", WarExportPageLogic.errorMessage(true, tempDir.resolve("none").toString(), null, null)),
			() -> assertEquals("Output path is not a folder.", WarExportPageLogic.errorMessage(true, file.getPath(), null, null)),
			() -> assertNull(WarExportPageLogic.errorMessage(true, tempDir.toString(), null, null)));
	}

	@Test
	void phoneGapErrorMessagesInOrder()
	{
		assertAll(() -> assertEquals("No PhoneGap username specified.", WarExportPageLogic.errorMessage(false, "", null, null)),
			() -> assertEquals("No PhoneGap username specified.", WarExportPageLogic.errorMessage(false, "", "", "p")),
			() -> assertEquals("No PhoneGap password specified.", WarExportPageLogic.errorMessage(false, "", "u", null)),
			() -> assertEquals("No PhoneGap password specified.", WarExportPageLogic.errorMessage(false, "", "u", "")),
			() -> assertNull(WarExportPageLogic.errorMessage(false, null, "u", "p")));
	}

	@Test
	void warExportSavesOnlyTheOutputPath()
	{
		assertNull(WarExportPageLogic.saveProperties(settings, () -> securePreferences, true, "/out", null, null, false));
		assertAll(() -> assertEquals("/out", settings.get(WarExportPage.OUTPUT_PATH_KEY)), () -> assertNull(settings.get(WarExportPage.PHONEGAP_EMAIL)),
			() -> assertNull(settings.get(WarExportPage.IN_SECURE_STORE)));
		verifyNoInteractions(securePreferences);
	}

	@Test
	void phoneGapExportWithoutSecureStoreSavesEmailOnly()
	{
		assertNull(WarExportPageLogic.saveProperties(settings, () -> securePreferences, false, null, "u@x", "p", false));
		assertAll(() -> assertEquals("u@x", settings.get(WarExportPage.PHONEGAP_EMAIL)),
			() -> assertEquals("false", settings.get(WarExportPage.IN_SECURE_STORE)), () -> assertNull(settings.get(WarExportPage.OUTPUT_PATH_KEY)));
		verifyNoInteractions(securePreferences);
	}

	@Test
	void newPasswordIsStoredEncrypted() throws StorageException
	{
		doReturn(node).when(securePreferences).node(WarExportPage.SECURE_STORAGE_ACCOUNTS_NODE);
		doReturn("old").when(node).get("u@x", null);
		assertNull(WarExportPageLogic.saveProperties(settings, () -> securePreferences, false, null, "u@x", "p", true));
		assertEquals("true", settings.get(WarExportPage.IN_SECURE_STORE));
		verify(node).put("u@x", "p", true);
	}

	@Test
	void unchangedPasswordIsNotStoredAgain() throws StorageException
	{
		doReturn(node).when(securePreferences).node(WarExportPage.SECURE_STORAGE_ACCOUNTS_NODE);
		doReturn("p").when(node).get("u@x", null);
		assertNull(WarExportPageLogic.saveProperties(settings, () -> securePreferences, false, null, "u@x", "p", true));
		verify(node, never()).put(anyString(), anyString(), org.mockito.ArgumentMatchers.anyBoolean());
	}

	@Test
	void secureStorageFailureGivesTheMessage() throws StorageException
	{
		doReturn(node).when(securePreferences).node(WarExportPage.SECURE_STORAGE_ACCOUNTS_NODE);
		doThrow(new StorageException(StorageException.INTERNAL_ERROR, "locked")).when(node).get("u@x", null);
		assertEquals("Cannot save the password to Secure Storage: locked Please check your Secure Storage settings.",
			WarExportPageLogic.saveProperties(settings, () -> securePreferences, false, null, "u@x", "p", true));
	}
}
