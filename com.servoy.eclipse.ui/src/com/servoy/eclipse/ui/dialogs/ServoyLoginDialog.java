/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2020 Servoy BV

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

package com.servoy.eclipse.ui.dialogs;

import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.Charset;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import org.apache.commons.codec.binary.Base64;
import org.eclipse.equinox.security.storage.ISecurePreferences;
import org.eclipse.equinox.security.storage.SecurePreferencesFactory;
import org.eclipse.equinox.security.storage.StorageException;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.dialogs.TitleAreaDialog;
import org.eclipse.jface.resource.FontDescriptor;
import org.eclipse.jface.util.Util;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.ModifyEvent;
import org.eclipse.swt.events.ModifyListener;
import org.eclipse.swt.events.MouseAdapter;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.graphics.Cursor;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.json.JSONObject;

import com.servoy.eclipse.core.util.ServoyMessageDialog;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.eclipse.ui.Activator;
import com.servoy.eclipse.ui.IServoyLoginListener;
import com.servoy.j2db.ClientVersion;
import com.servoy.j2db.util.Utils;

/**
 * @author gboros
 */
public class ServoyLoginDialog extends TitleAreaDialog
{
	public static final String SERVOY_LOGIN_STORE_KEY = "SERVOY_LOGIN_INFO";
	public static final String SERVOY_LOGIN_USERNAME = "USERNAME";
	public static final String SERVOY_LOGIN_PASSWORD = "PASSWORD";
	public static final String SERVOY_LOGIN_TOKEN = "TOKEN";
	/** Secure-store key, under SERVOY_LOGIN_STORE_KEY, holding the svyAI provider key (svy_ai_key / GENAI_API_KEY). */
	public static final String SVY_AI_KEY = "SVY_AI_KEY"; //$NON-NLS-1$
	/** Base URL for all Servoy Cloud REST API endpoints. */
	public static final String SERVOY_API_BASE = System.getProperty("servoy.api.url",
		"https://middleware-prod.unifiedui.servoy-cloud.eu") + "/servoy-service/rest_ws/api/"; //$NON-NLS-1$ //$NON-NLS-2$

	//	public static final String CROWD_URL = "https://middleware-dev.unifiedui.servoy-cloud.eu/servoy-service/rest_ws/api/developer_auth/getAuthToken";
	public static final String CROWD_URL = SERVOY_API_BASE + "developer_auth/getAuthToken"; //$NON-NLS-1$

	private static final String SECURE_STORAGE_HINT = "The secure storage could not be read or written. If this repeats, you can clear it and start over in Window > Preferences > General > Security > Secure Storage"; //$NON-NLS-1$

	private String dlgUsername = "";
	private String dlgPassword = "";
	private String errorMessage = null;
	private LoginTokenResponse.Status lastStatus = LoginTokenResponse.Status.LOGIN_ERROR;

	public ServoyLoginDialog(Shell parentShell)
	{
		super(parentShell);
	}

	public void doLogin(Consumer<String> onLogin)
	{
		String username = null;
		String password = null;

		ISecurePreferences preferences = SecurePreferencesFactory.getDefault();

		ISecurePreferences node = preferences.node(SERVOY_LOGIN_STORE_KEY);
		StoredCredentials stored = readStoredCredentials(node);
		username = stored.username();
		password = stored.password();

		boolean firstLogin = false;
		if (username == null || password == null)
		{
			if (open() == OK)
			{
				firstLogin = true;
				username = dlgUsername;
				password = dlgPassword;
			}
		}

		if (username != null && password != null)
		{
			String finalUsername = username;
			String finalPassword = password;
			boolean finalFirstLogin = firstLogin;

			CompletableFuture<LoginTokenResponse> future = getLoginToken(username, password);
			future.thenAccept(loginTokenResponse -> handleLoginTokenResponse(loginTokenResponse, finalUsername, finalPassword, finalFirstLogin, onLogin, node));
		}
		else
		{
			notifyLoginListener(null);
			if (onLogin != null) onLogin.accept(null);
		}
	}

	public void handleLoginTokenResponse(LoginTokenResponse loginTokenResponse, String finalUsername, String finalPassword, boolean finalFirstLogin,
		Consumer<String> onLogin, ISecurePreferences node)
	{
		if (loginTokenResponse.status == LoginTokenResponse.Status.OK)
		{
			cloudReachable = true;
			String loginToken = loginTokenResponse.response;
			try
			{
				node.put(SERVOY_LOGIN_USERNAME, finalUsername, true);
				node.put(SERVOY_LOGIN_PASSWORD, finalPassword, true);
				node.put(SERVOY_LOGIN_TOKEN, loginToken, true);
				flushSecureStore(node);
			}
			catch (Exception ex)
			{
				ServoyLog.logError(ex);
			}
			if (onLogin != null) onLogin.accept(loginToken);
		}
		else if (loginTokenResponse.status == LoginTokenResponse.Status.LOGIN_ERROR)
		{
			// the login store node of this login, the same one clearSavedInfo() clears
			clearSecureStore(node);
			this.errorMessage = "Login failed, invalid credentials";
			this.lastStatus = loginTokenResponse.status;

			runOnUiThread(() -> doLogin(onLogin));
		}
		else
		{
			cloudReachable = false;
			scheduleCloudRetry();
			if (finalFirstLogin)
			{
				try
				{
					node.put(SERVOY_LOGIN_USERNAME, finalUsername, true);
					node.put(SERVOY_LOGIN_PASSWORD, finalPassword, true);
					flushSecureStore(node);
				}
				catch (Exception ex)
				{
					ServoyLog.logError(ex);
				}
				showCloudUnavailableDialog();
			}
			else
			{
				ServoyLog.logInfo("Servoy Cloud unreachable during background refresh, continuing in degraded mode."); //$NON-NLS-1$
			}
			if (onLogin != null) onLogin.accept(null);
		}
		notifyLoginListener(finalUsername);
	}

	/**
	 * @param finalUsername
	 */
	public void notifyLoginListener(String finalUsername)
	{
		notifyLoginListeners(finalUsername);
	}

	private static void notifyLoginListeners(String username)
	{
		ServoyLog.logInfo("ServoyLoginDialog.notifyLoginListeners: login complete, notifying " + //$NON-NLS-1$
			loginListeners.size() + " listener(s)."); //$NON-NLS-1$
		loginComplete = true;
		for (IServoyLoginListener listener : loginListeners)
		{
			try
			{
				Display.getDefault().asyncExec(() -> listener.onLogin(username));
			}
			catch (Exception ex)
			{
				ServoyLog.logError(ex);
			}
		}
		loginListeners.clear();
	}

	protected void showCloudUnavailableDialog()
	{
		Display.getDefault().asyncExec(() -> {
			MessageDialog.openInformation(
				Display.getDefault().getActiveShell(),
				"Servoy Cloud is currently unreachable",
				"You can continue working, but the following features require a cloud connection and are temporarily unavailable:\n\n" +
					"\u2022 AI Assistant (Servoy Pilot)\n" +
					"\u2022 Cloud-based printing\n" +
					"\u2022 Start page / tutorials\n" +
					"\u2022 NG Desktop export (cloud build)\n" +
					"\u2022 Pipeline setup\n\n" +
					"Your credentials have been saved. The connection will be retried automatically.");
		});
	}

	static String getCrowdUrl()
	{
		String override = System.getProperty("servoy.test.crowd.url"); //$NON-NLS-1$
		return override != null ? override : CROWD_URL;
	}

	CompletableFuture<LoginTokenResponse> getLoginToken(String username, String password)
	{
		String auth = username + ":" + password;
		byte[] encodedAuth = Base64.encodeBase64(auth.getBytes(Charset.forName("ISO-8859-1")));
		String authHeader = "Basic " + new String(encodedAuth);


		HttpClient httpClient = HttpClient.newHttpClient();

		HttpRequest httpRequest = HttpRequest.newBuilder(URI.create(getCrowdUrl()))
			.header("Authorization", authHeader)
			.header("Accept", "application/json")
			.header("servoyVersion", ClientVersion.getBundleVersion())
			.header("os", Utils.getPlatformAsString()).build();

		CompletableFuture<HttpResponse<String>> stringResponse = httpClient.sendAsync(httpRequest, BodyHandlers.ofString());
		return stringResponse.handleAsync((response, error) -> {

			if (error != null)
			{
				return new LoginTokenResponse(LoginTokenResponse.Status.ERROR, error.toString());
			}
			String responseString = response.body();
			if (response.statusCode() == 200)
			{
				JSONObject loginTokenJSON = new JSONObject(responseString);
				String loginToken = loginTokenJSON.getString("token");
				String skillEndpoint = loginTokenJSON.optString("skill_endpoint", null);
				String svyAiKey = loginTokenJSON.optString("svy_ai_key", null);

				if (svyAiKey != null && !svyAiKey.isBlank())
				{
					saveSvyAiKey(SecurePreferencesFactory.getDefault().node(SERVOY_LOGIN_STORE_KEY), svyAiKey);
				}
				String existingSkillsZip = System.getProperty("SERVOY_SKILLS_ZIP"); //$NON-NLS-1$
				if (skillEndpoint != null && !skillEndpoint.isBlank() &&
					(existingSkillsZip == null || existingSkillsZip.isBlank()))
				{
					System.setProperty("SERVOY_SKILLS_ZIP",
						SERVOY_API_BASE + skillEndpoint + "?loginToken=" + loginToken); //$NON-NLS-1$
				}
				return new LoginTokenResponse(LoginTokenResponse.Status.OK, loginToken);
			}
			else if (response.statusCode() >= 500)
			{
				// if this is a server error (so no 200 or 40x code) then it is not a login error
				StringBuilder sb = new StringBuilder();
				sb.append("HTTP ERROR : ").append(response.statusCode()).append(' ').append(responseString);
				return new LoginTokenResponse(LoginTokenResponse.Status.ERROR, sb.toString());
			}
			else
			{
				StringBuilder sb = new StringBuilder();
				sb.append("HTTP ERROR : ").append(response.statusCode()).append(' ').append(responseString);
				return new LoginTokenResponse(LoginTokenResponse.Status.LOGIN_ERROR, sb.toString());
			}
		});
	}

	@Override
	protected Control createContents(Composite parent)
	{
		Control contents = super.createContents(parent);
		setTitle("Servoy login");
		getShell().setText("Servoy");
		setMessage("Welcome, please login to Servoy");
		setTitleImage(Activator.getDefault().loadImageFromBundle("solution_wizard_description.png"));
		setErrorMessage(null);
		if (this.errorMessage != null)
		{
			setErrorMessage(this.errorMessage);
		}
		return contents;
	}

	@Override
	protected Control createDialogArea(Composite parent)
	{
		parent.setBackground(Display.getDefault().getSystemColor(SWT.COLOR_LIST_BACKGROUND));

		GridLayout gridLayout = new GridLayout(2, false);
		gridLayout.marginRight = 20;
		gridLayout.marginLeft = 20;
		gridLayout.marginTop = 20;
		Composite composite = new Composite(parent, SWT.NONE);
		composite.setLayout(gridLayout);
		composite.setLayoutData(new GridData(SWT.FILL, SWT.BEGINNING, true, false));
		composite.setBackground(Display.getDefault().getSystemColor(SWT.COLOR_LIST_BACKGROUND));

		Label lbl = new Label(composite, SWT.NONE);
		lbl.setText("Email");
		lbl.setBackground(Display.getDefault().getSystemColor(SWT.COLOR_LIST_BACKGROUND));
		final FontDescriptor labelFontDescriptor = FontDescriptor.createFrom(lbl.getFont()).setStyle(SWT.BOLD);
		final Font labelFont = labelFontDescriptor.createFont(getShell().getDisplay());
		lbl.setFont(labelFont);
		lbl.addDisposeListener((e) -> labelFontDescriptor.destroyFont(labelFont));

		Text usernameTxt = new Text(composite, SWT.BORDER);
		usernameTxt.setText(dlgUsername);
		usernameTxt.selectAll();
		GridData gd = new GridData(SWT.FILL, SWT.BEGINNING, true, false);
		gd.horizontalIndent = 10;
		usernameTxt.setLayoutData(gd);
		usernameTxt.addModifyListener(new ModifyListener()
		{
			public void modifyText(ModifyEvent e)
			{
				dlgUsername = usernameTxt.getText();
			}
		});

		lbl = new Label(composite, SWT.NONE);
		lbl.setText("Password");
		lbl.setBackground(Display.getDefault().getSystemColor(SWT.COLOR_LIST_BACKGROUND));
		lbl.setFont(labelFont);
		// On MacOS, SWT 3.5 does not send events to listeners on password fields.
		// See: http://www.eclipse.org/forums/index.php?t=msg&goto=508058&
		int style = SWT.BORDER;
		if (!Utils.isAppleMacOS()) style |= SWT.PASSWORD;
		Text passwordTxt = new Text(composite, style);
		gd = new GridData(SWT.FILL, SWT.BEGINNING, true, false);
		gd.verticalIndent = 10;
		gd.horizontalIndent = 10;
		passwordTxt.setLayoutData(gd);
		passwordTxt.addModifyListener(new ModifyListener()
		{
			public void modifyText(ModifyEvent e)
			{
				dlgPassword = passwordTxt.getText();
			}
		});
		if (Utils.isAppleMacOS()) passwordTxt.setEchoChar('\u2022');

		return composite;
	}

	@Override
	protected void createButtonsForButtonBar(Composite parent)
	{
		parent.setBackground(Display.getDefault().getSystemColor(SWT.COLOR_LIST_BACKGROUND));
		org.eclipse.swt.widgets.Button okBtn = createButton(parent, IDialogConstants.OK_ID, IDialogConstants.OK_LABEL, true);
		if (!Utils.isAppleMacOS() && !Utils.isLinuxOS()) okBtn.setBackground(Display.getDefault().getSystemColor(SWT.COLOR_LIST_BACKGROUND));
	}

	@Override
	protected Control createButtonBar(Composite parent)
	{
		Control control = super.createButtonBar(parent);
		GridLayout layout = new GridLayout();
		layout.marginWidth = 0;
		layout.marginHeight = 0;
		layout.horizontalSpacing = 0;
		layout.verticalSpacing = 2;
		layout.marginLeft = 20;
		layout.marginRight = 20;
		((Composite)control).setLayout(layout);
		Label lbl = new Label(parent, SWT.NONE);
		lbl.setText("Forgot password?");
		lbl.setForeground(Display.getDefault().getSystemColor(SWT.COLOR_BLUE));
		lbl.setBackground(Display.getDefault().getSystemColor(SWT.COLOR_LIST_BACKGROUND));
		lbl.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseUp(MouseEvent e)
			{
				try
				{
					PlatformUI.getWorkbench().getBrowserSupport().getExternalBrowser()
						.openURL(new URL("https://admin.servoy-cloud.eu/solution/svyCloud/index.html?a=forgotpassword"));
				}
				catch (PartInitException | MalformedURLException e1)
				{
					ServoyLog.logError(e1);
				}
			}
		});
		GridData gd = new GridData(SWT.BEGINNING, SWT.BEGINNING, true, false);
		gd.horizontalIndent = 10;
		lbl.setLayoutData(gd);
		Cursor handCursor = parent.getDisplay().getSystemCursor(SWT.CURSOR_HAND);
		lbl.setCursor(handCursor);

		Label create = new Label(parent, SWT.NONE);
		create.setText("Create an account");
		create.setForeground(Display.getDefault().getSystemColor(SWT.COLOR_BLUE));
		create.setBackground(Display.getDefault().getSystemColor(SWT.COLOR_LIST_BACKGROUND));
		create.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseUp(MouseEvent e)
			{
				try
				{
					PlatformUI.getWorkbench().getBrowserSupport().getExternalBrowser()
						.openURL(new URL("https://admin.servoy-cloud.eu/solution/svyCloud/index.html?a=registration"));
				}
				catch (PartInitException | MalformedURLException e1)
				{
					ServoyLog.logError(e1);
				}
			}
		});
		gd = new GridData(SWT.BEGINNING, SWT.BEGINNING, true, false);
		gd.horizontalIndent = 10;
		create.setLayoutData(gd);
		create.setCursor(handCursor);
		if (Util.isMac())
		{
			Label lbl2 = new Label(parent, SWT.NONE);
			lbl2.setText("Having issues storing credentials?");
			lbl2.setForeground(Display.getDefault().getSystemColor(SWT.COLOR_BLUE));
			lbl2.setBackground(Display.getDefault().getSystemColor(SWT.COLOR_LIST_BACKGROUND));
			lbl2.addMouseListener(new MouseAdapter()
			{
				@Override
				public void mouseUp(MouseEvent e)
				{
					SecureStorageInfoDialog infoDialog = new SecureStorageInfoDialog(parent.getShell());
					infoDialog.open();
				}
			});
			GridData gd2 = new GridData(SWT.BEGINNING, SWT.END, true, false);
			gd2.horizontalIndent = 10;
			lbl2.setLayoutData(gd2);
			lbl2.setCursor(handCursor);
		}

		control.setBackground(Display.getDefault().getSystemColor(SWT.COLOR_LIST_BACKGROUND));
		return control;
	}

	@Override
	protected void cancelPressed()
	{
	}

	@Override
	protected void handleShellCloseEvent()
	{
		if (lastStatus == LoginTokenResponse.Status.ERROR)
		{
			// if it is really an error then this is a network problem (offline or something else)
			// the user should be able to just cancel this.
			super.handleShellCloseEvent();
		}
		else if (ServoyMessageDialog.openQuestion(getShell(), "Login required", "Do you want to exit the Developer?"))
		{
			// clean any listeners because nothing should be called anymore
			loginListeners.clear();
			// close this dialog
			super.handleShellCloseEvent();
			// exit the application
			PlatformUI.getWorkbench().close();
		}
	}

	public static void clearSavedInfo()
	{
		ISecurePreferences preferences = SecurePreferencesFactory.getDefault();
		clearSavedInfo(preferences.node(SERVOY_LOGIN_STORE_KEY));
	}

	static void clearSavedInfo(ISecurePreferences node)
	{
		clearSecureStore(node);
	}

	/**
	 * Writes the in-memory secure store to disk. Equinox only writes the file on {@link ISecurePreferences#flush()} or on a clean shutdown, so
	 * without this the login info is lost if the Developer hangs, crashes or is killed. A failure is logged and never breaks the login flow.
	 */
	static void flushSecureStore(ISecurePreferences node)
	{
		try
		{
			node.flush();
		}
		catch (IOException | RuntimeException ex)
		{
			ServoyLog.logError("Could not save the Servoy login info to the secure storage", ex); //$NON-NLS-1$
		}
	}

	static void clearSecureStore(ISecurePreferences node)
	{
		try
		{
			node.clear();
		}
		catch (RuntimeException ex)
		{
			ServoyLog.logError(SECURE_STORAGE_HINT, ex);
		}
		flushSecureStore(node);
	}

	static void saveSvyAiKey(ISecurePreferences node, String svyAiKey)
	{
		try
		{
			node.put(SVY_AI_KEY, svyAiKey, true);
		}
		catch (StorageException | RuntimeException ex)
		{
			ServoyLog.logError(SECURE_STORAGE_HINT, ex);
		}
		flushSecureStore(node);
	}

	record StoredCredentials(String username, String password)
	{
	}

	/** Reads the stored login; both values are {@code null} when nothing is stored or the secure store cannot be read. */
	static StoredCredentials readStoredCredentials(ISecurePreferences node)
	{
		try
		{
			String username = node.get(SERVOY_LOGIN_USERNAME, null);
			String password = node.get(SERVOY_LOGIN_PASSWORD, null);
			return new StoredCredentials(username, password);
		}
		catch (StorageException | RuntimeException ex)
		{
			ServoyLog.logError(SECURE_STORAGE_HINT, ex);
			return new StoredCredentials(null, null);
		}
	}

	/** Reads the stored login token; {@code null} when nothing is stored or the secure store cannot be read. */
	static String readStoredToken(ISecurePreferences node)
	{
		try
		{
			return node.get(SERVOY_LOGIN_TOKEN, null);
		}
		catch (StorageException | RuntimeException ex)
		{
			ServoyLog.logError(SECURE_STORAGE_HINT, ex);
			return null;
		}
	}

	@Override
	public boolean isHelpAvailable()
	{
		return false;
	}

	private static final java.util.concurrent.CopyOnWriteArrayList<IServoyLoginListener> loginListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

	/** Set to {@code true} once the first login attempt (success or failure) has completed. */
	private static volatile boolean loginComplete = false;

	static volatile boolean cloudReachable = true;

	static volatile java.util.concurrent.ScheduledExecutorService retryExecutor;

	static final java.util.concurrent.CopyOnWriteArrayList<Runnable> cloudRestoredListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

	/**
	 * Seam: runs the new login prompt after invalid credentials on the UI thread, so that a test runs it directly instead of needing an SWT event loop.
	 */
	void runOnUiThread(Runnable runnable)
	{
		Display.getDefault().asyncExec(runnable);
	}

	public static boolean isCloudReachable()
	{
		return cloudReachable;
	}

	public static void addCloudRestoredListener(Runnable listener)
	{
		if (listener != null) cloudRestoredListeners.add(listener);
	}

	static void notifyCloudRestored()
	{
		notifyCloudRestored(runnable -> Display.getDefault().asyncExec(runnable));
	}

	/**
	 * Seam: the same as {@link #notifyCloudRestored()} with the executor that runs the listeners passed in (the UI thread in the product), so that a test
	 * runs them directly instead of needing an SWT event loop.
	 */
	static void notifyCloudRestored(java.util.concurrent.Executor uiExecutor)
	{
		for (Runnable listener : cloudRestoredListeners)
		{
			try
			{
				uiExecutor.execute(listener);
			}
			catch (Exception ex)
			{
				ServoyLog.logError(ex);
			}
		}
	}

	static void scheduleCloudRetry()
	{
		if (retryExecutor != null) return;
		retryExecutor = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
			Thread t = new Thread(r, "ServoyCloudRetry"); //$NON-NLS-1$
			t.setDaemon(true);
			return t;
		});
		retryExecutor.scheduleWithFixedDelay(() -> {
			if (cloudReachable)
			{
				java.util.concurrent.ScheduledExecutorService exec = retryExecutor;
				retryExecutor = null;
				if (exec != null) exec.shutdown();
				return;
			}
			ISecurePreferences preferences = SecurePreferencesFactory.getDefault();
			ISecurePreferences node = preferences.node(SERVOY_LOGIN_STORE_KEY);
			try
			{
				String username = node.get(SERVOY_LOGIN_USERNAME, null);
				String password = node.get(SERVOY_LOGIN_PASSWORD, null);
				if (username != null && password != null)
				{
					String auth = username + ":" + password;
					byte[] encodedAuth = Base64.encodeBase64(auth.getBytes(Charset.forName("ISO-8859-1")));
					String authHeader = "Basic " + new String(encodedAuth);
					HttpClient httpClient = HttpClient.newHttpClient();
					HttpRequest httpRequest = HttpRequest.newBuilder(URI.create(CROWD_URL))
						.header("Authorization", authHeader)
						.header("Accept", "application/json")
						.header("servoyVersion", ClientVersion.getBundleVersion())
						.header("os", Utils.getPlatformAsString()).build();
					HttpResponse<String> response = httpClient.send(httpRequest, BodyHandlers.ofString());
					if (response.statusCode() == 200)
					{
						cloudReachable = true;
						JSONObject loginTokenJSON = new JSONObject(response.body());
						String loginToken = loginTokenJSON.getString("token");
						node.put(SERVOY_LOGIN_TOKEN, loginToken, true);
						String svyAiKey = loginTokenJSON.optString("svy_ai_key", null);
						if (svyAiKey != null && !svyAiKey.isBlank())
						{
							node.put(SVY_AI_KEY, svyAiKey, true);
						}
						flushSecureStore(node);
						ServoyLog.logInfo("Servoy Cloud connection restored."); //$NON-NLS-1$
						notifyCloudRestored();
					}
				}
			}
			catch (Exception ex)
			{
				ServoyLog.logInfo("Servoy Cloud retry failed: " + ex.getMessage()); //$NON-NLS-1$
			}
		}, 5, 5, java.util.concurrent.TimeUnit.MINUTES);
	}

	/** Returns {@code true} once the login flow has completed at least once this session. */
	public static boolean isLoginComplete()
	{
		return loginComplete;
	}

	/**
	 * Adds a listener that will be notified once when login completes.
	 * All listeners are cleared automatically after {@link #notifyLoginListener}
	 * fires, so there is no need to deregister manually.
	 */
	public static void addLoginListener(IServoyLoginListener loginListener)
	{
		if (loginListener != null) loginListeners.add(loginListener);
	}

	public static String getLoginToken(Consumer<String> onLogin)
	{
		String loginToken = null;

		ISecurePreferences preferences = SecurePreferencesFactory.getDefault();

		ISecurePreferences node = preferences.node(SERVOY_LOGIN_STORE_KEY);
		loginToken = readStoredToken(node);
		if (onLogin != null)
		{
			if (loginToken == null)
			{
				ServoyLog.logInfo("ServoyLoginDialog.getLoginToken: no stored token, opening login dialog."); //$NON-NLS-1$
				new ServoyLoginDialog(PlatformUI.getWorkbench().getDisplay().getActiveShell()).doLogin(onLogin);
			}
			else
			{
				ServoyLog.logInfo("ServoyLoginDialog.getLoginToken: stored token found, notifying listeners directly."); //$NON-NLS-1$
				onLogin.accept(loginToken);
				// Notify login listeners — same as doLogin() does after a fresh login.
				// Without this, listeners registered before this call would never fire.
				notifyLoginListeners(null);
			}
		}
		return loginToken;
	}

	private class SecureStorageInfoDialog extends Dialog
	{

		public SecureStorageInfoDialog(Shell parentShell)
		{
			super(parentShell);
		}

		@Override
		protected Control createDialogArea(Composite parent)
		{
			Composite container = (Composite)super.createDialogArea(parent);
			Label text = new Label(container, SWT.BEGINNING);
			text.setLayoutData(new GridData(SWT.BEGINNING, SWT.CENTER, false,
				false));
			text.setText("Please follow these steps so that the login credentials can be stored." +
				"   \n\n" +
				"	1st Step: Go to Preferences -> General -> Security -> Secure Storage" +
				"   \n\n" +
				"	2nd Step: Within \"Master password providers\" section select \"OS X Keystore Integration\" option." +
				"   \n\n" +
				"	3rd Step: Select \"Change Password...\" and provide a password hint." +
				"   \n\n" +
				"   Try to log in, your credentials should be stored now.");
			return container;
		}

		@Override
		protected void configureShell(Shell newShell)
		{
			super.configureShell(newShell);
			newShell.setText("Login credentials storing issue");
		}

		@Override
		protected Point getInitialSize()
		{
			return new Point(600, 250);
		}

	}

	public static class LoginTokenResponse
	{
		public enum Status
		{
			OK, LOGIN_ERROR, ERROR
		}

		public Status status;
		public String response;

		public LoginTokenResponse(Status status, String response)
		{
			this.status = status;
			this.response = response;
		}
	}

}
