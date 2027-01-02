/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2027 Servoy BV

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


package com.servoy.eclipse.ui.wizards;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.net.URL;
import java.util.List;
import java.util.Map;

import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.wizard.WizardDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Link;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.browser.IWebBrowser;
import org.eclipse.ui.browser.IWorkbenchBrowserSupport;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.ui.tests.utils.UiTestFixture;
import com.servoy.eclipse.ui.tests.utils.UiTestSolution;
import com.servoy.j2db.server.ngclient.StatelessLoginHandler;
import com.servoy.j2db.server.ngclient.auth.OAuthUtils.Provider;

/**
 * {@link NewOAuthConfigWizard} with its pages {@link NewOAuthApiPage} and {@link NewOAuthConfigJsonConfigPage}, opened for real (not
 * blocking) in a {@link WizardDialog} on the active solution of a {@link UiTestSolution}, and driven through the widgets of the pages.
 * Finish with a working configuration is not pressed: it saves the solution through EclipseRepository.updateNodesInWorkspace, which
 * schedules a workspace job and waits up to 15 seconds for it.
 */
class NewOAuthConfigWizardTest
{
	private static final String[] OAUTH = { StatelessLoginHandler.OAUTH_CUSTOM_PROPERTIES };

	private UiTestFixture ui;
	private UiTestSolution solution;
	private NewOAuthConfigWizard wizard;
	private WizardDialog dialog;

	@BeforeEach
	void open() throws Exception
	{
		ui = new UiTestFixture();
		solution = new UiTestSolution(ui, "oauth_sol");
	}

	@AfterEach
	void close()
	{
		solution.close();
		ui.close();
	}

	private void store(OAuthApiConfiguration config)
	{
		solution.solution().putCustomProperty(OAUTH, config.toJson());
	}

	private void openWizard()
	{
		wizard = new NewOAuthConfigWizard();
		wizard.init(ui.workbench(), StructuredSelection.EMPTY);
		dialog = new WizardDialog(ui.shell(), wizard);
		dialog.setBlockOnOpen(false);
		dialog.open();
		ui.pump();
	}

	private NewOAuthApiPage apiPage()
	{
		return (NewOAuthApiPage)wizard.getPage("OAuth Configuration");
	}

	private NewOAuthConfigJsonConfigPage jsonPage()
	{
		return (NewOAuthConfigJsonConfigPage)wizard.getPage("OAuth JSON");
	}

	/** client id, client secret, scope, authorization url, access token, refresh token, revoke token, jwks uri, login failed url */
	private Text field(int index)
	{
		return UiTestFixture.findAll((org.eclipse.swt.widgets.Composite)apiPage().getControl(), Text.class).get(index);
	}

	private Combo apiCombo()
	{
		return UiTestFixture.findAll((org.eclipse.swt.widgets.Composite)apiPage().getControl(), Combo.class).get(0);
	}

	private List<Button> refreshRadios()
	{
		return UiTestFixture.findAll((org.eclipse.swt.widgets.Composite)apiPage().getControl(), Button.class);
	}

	private void selectApi(Provider provider)
	{
		Combo combo = apiCombo();
		combo.select(combo.indexOf(provider.name()));
		// not every platform sends Modify for a programmatic select; a second Modify does not change the outcome
		combo.notifyListeners(SWT.Modify, new Event());
	}

	private OAuthApiConfiguration model()
	{
		return wizard.getModel().get();
	}

	private static OAuthApiConfiguration customConfig()
	{
		OAuthApiConfiguration config = new OAuthApiConfiguration();
		config.setClientId("cid");
		config.setClientSecret("csecret");
		config.setScope("openid");
		config.setJwksUri("https://idp.example.com/keys");
		config.setAuthorizationBaseUrl("https://idp.example.com/auth");
		config.setAccessTokenEndpoint("https://idp.example.com/token");
		config.setRefreshTokenEndpoint("https://idp.example.com/refresh");
		config.setRevokeTokenEndpoint("https://idp.example.com/revoke");
		config.setLoginFailedUrl("https://app.example.com/failed");
		return config;
	}

	private static OAuthApiConfiguration providerConfig(Provider provider)
	{
		OAuthApiConfiguration config = new OAuthApiConfiguration();
		config.setApi(provider.name());
		config.setClientId("cid");
		config.setClientSecret("csecret");
		config.setJwksUri(provider.getJwksUri());
		config.setScope(provider.getDefaultScope());
		return config;
	}

	@Test
	void withoutAStoredConfigurationGoogleIsPreselected()
	{
		openWizard();

		assertEquals("OAuth Configuration Wizard", dialog.getShell().getText());
		assertEquals("Google", apiCombo().getText());
		assertEquals("", field(0).getText());
		assertEquals("openid email", field(2).getText());
		assertEquals("https://www.googleapis.com/oauth2/v3/certs", field(7).getText());
		// the urls of a provider are fixed
		assertFalse(field(3).getEnabled());
		assertFalse(field(7).getEnabled());
		assertEquals("Google", model().getApi());
		assertFalse(wizard.canFinish());
	}

	@Test
	void theClientCredentialsMakeAProviderConfigurationComplete()
	{
		openWizard();

		field(0).setText("my-client");
		field(1).setText("my-secret");

		assertEquals("my-client", model().getClientId());
		assertEquals("my-secret", model().getClientSecret());
		assertTrue(wizard.canFinish());
		assertTrue(dialog.getShell().isVisible());
	}

	@Test
	void theStoredConfigurationIsShown()
	{
		store(customConfig());

		openWizard();

		assertEquals("Custom", apiCombo().getText());
		assertEquals("cid", field(0).getText());
		assertEquals("csecret", field(1).getText());
		assertEquals("openid", field(2).getText());
		assertEquals("https://idp.example.com/auth", field(3).getText());
		assertEquals("https://idp.example.com/token", field(4).getText());
		assertEquals("https://idp.example.com/refresh", field(5).getText());
		assertEquals("https://idp.example.com/revoke", field(6).getText());
		assertEquals("https://idp.example.com/keys", field(7).getText());
		assertEquals("https://app.example.com/failed", field(8).getText());
		// a custom api has editable urls
		assertTrue(field(3).getEnabled());
		assertTrue(field(7).getEnabled());
		assertTrue(wizard.canFinish());
	}

	@Test
	void switchingToMicrosoftKeepsTheCredentialsAndSetsTheCommonTenant()
	{
		openWizard();
		field(0).setText("my-client");
		field(1).setText("my-secret");

		selectApi(Provider.Microsoft);

		assertEquals("Microsoft", model().getApi());
		assertEquals("my-client", model().getClientId());
		assertEquals("my-secret", model().getClientSecret());
		assertEquals(Map.of("tenant", "common"), model().getCustomParameters());
		assertEquals("https://login.microsoftonline.com/common/discovery/v2.0/keys", model().getJwksUri());
		assertEquals("https://login.microsoftonline.com/common/discovery/v2.0/keys", field(7).getText());
		assertEquals("openid email", field(2).getText());
		assertTrue(wizard.canFinish());
	}

	@Test
	void appleUsesTheFormPostResponseMode()
	{
		openWizard();

		selectApi(Provider.Apple);

		assertEquals("Apple", model().getApi());
		assertEquals(Map.of("response_mode", "form_post"), model().getAdditionalParameters());
		assertEquals("name email", field(2).getText());
	}

	@Test
	void oktaCannotFinishUntilItsDomainIsKnown()
	{
		openWizard();
		field(0).setText("my-client");
		field(1).setText("my-secret");

		selectApi(Provider.Okta);

		assertEquals(Map.of("domain", ""), model().getCustomParameters());
		assertEquals("https://{domain}/oauth2/default/v1/keys", field(7).getText());
		assertFalse(wizard.canFinish());

		model().setCustomParameter("domain", "dev-1.okta.com");
		assertTrue(wizard.canFinish());
	}

	@Test
	void aCustomApiNeedsItsUrls()
	{
		openWizard();
		field(0).setText("my-client");
		field(1).setText("my-secret");

		selectApi(Provider.Custom);

		assertNull(model().getApi());
		assertEquals("", field(7).getText());
		assertTrue(field(3).getEnabled());
		assertFalse(wizard.canFinish());

		field(3).setText("https://idp.example.com/auth");
		field(4).setText("https://idp.example.com/token");
		field(5).setText("https://idp.example.com/refresh");
		field(6).setText("https://idp.example.com/revoke");
		field(7).setText("https://idp.example.com/keys");
		field(8).setText("https://app.example.com/failed");

		assertTrue(wizard.canFinish());
		JSONObject json = wizard.getJSON();
		assertEquals("https://idp.example.com/auth", json.getString("authorizationBaseUrl"));
		assertEquals("https://idp.example.com/token", json.getString("accessTokenEndpoint"));
		assertEquals("https://idp.example.com/refresh", json.getString("refreshTokenEndpoint"));
		assertEquals("https://idp.example.com/revoke", json.getString("revokeTokenEndpoint"));
		assertEquals("https://idp.example.com/keys", json.getString("jwks_uri"));
		assertEquals("https://app.example.com/failed", json.getString("login_failed_url"));
		assertFalse(json.has("api"));
	}

	@Test
	void leavingACustomApiClearsItsUrls()
	{
		store(customConfig());
		openWizard();

		selectApi(Provider.Google);

		assertEquals("", field(3).getText());
		assertEquals("", field(4).getText());
		assertEquals("", field(5).getText());
		assertEquals("", field(6).getText());
		assertEquals("", field(8).getText());
		assertFalse(field(3).getEnabled());
		assertEquals("https://www.googleapis.com/oauth2/v3/certs", field(7).getText());
		assertEquals("Google", model().getApi());
		assertEquals("cid", model().getClientId());
		assertNull(model().getAuthorizationBaseUrl());
	}

	@Test
	void theRefreshTokenChoiceOfGoogleComesFromTheAccessType()
	{
		OAuthApiConfiguration config = providerConfig(Provider.Google);
		config.setAdditionalParameter("access_type", "offline");
		store(config);

		openWizard();

		assertTrue(refreshRadios().get(0).getSelection());
		assertFalse(refreshRadios().get(1).getSelection());
	}

	private void choose(Button radio)
	{
		for (Button other : refreshRadios())
		{
			if ((other.getStyle() & SWT.RADIO) != 0) other.setSelection(other == radio);
		}
		radio.notifyListeners(SWT.Selection, new Event());
	}

	@Test
	void choosingNoRefreshTokenForGoogleAsksForOnlineAccess()
	{
		OAuthApiConfiguration config = providerConfig(Provider.Google);
		config.setAdditionalParameter("access_type", "offline");
		store(config);
		openWizard();

		choose(refreshRadios().get(1));

		assertEquals("online", model().getAdditionalParameters().get("access_type"));
	}

	@Test
	void choosingARefreshTokenForMicrosoftAsksForOfflineAccess()
	{
		store(providerConfig(Provider.Microsoft));
		openWizard();

		choose(refreshRadios().get(0));

		assertEquals("offline", model().getAdditionalParameters().get("access_type"));
	}

	@Test
	void anUnknownStoredApiIsShownAsCustom()
	{
		OAuthApiConfiguration config = customConfig();
		config.setApi("NoSuchProvider");
		store(config);

		openWizard();

		assertEquals("Custom", apiCombo().getText());
		assertTrue(dialog.getShell().isVisible());
	}

	@Test
	void googleWithoutOfflineAccessHasNoRefreshToken()
	{
		store(providerConfig(Provider.Google));

		openWizard();

		assertFalse(refreshRadios().get(0).getSelection());
		assertTrue(refreshRadios().get(1).getSelection());
	}

	@Test
	void appleAlwaysReturnsARefreshToken()
	{
		store(providerConfig(Provider.Apple));

		openWizard();

		assertTrue(refreshRadios().get(0).getSelection());
	}

	@Test
	void aCustomApiHasARefreshTokenWhenItHasARefreshEndpoint()
	{
		store(customConfig());
		openWizard();
		assertTrue(refreshRadios().get(0).getSelection());
	}

	@Test
	void aCustomApiWithoutRefreshEndpointHasNoRefreshToken()
	{
		OAuthApiConfiguration config = customConfig();
		config.setRefreshTokenEndpoint(null);
		store(config);

		openWizard();

		assertTrue(refreshRadios().get(1).getSelection());
	}

	@Test
	void linkedInHasNoRefreshToken()
	{
		store(providerConfig(Provider.LinkedIn));

		openWizard();

		assertTrue(refreshRadios().get(1).getSelection());
	}

	@Test
	void showingTheApiPageAgainShowsTheCurrentModel()
	{
		openWizard();
		OAuthApiConfiguration config = customConfig();
		wizard.setModel(config);

		apiPage().setVisible(true);

		assertEquals("cid", field(0).getText());
		assertEquals("csecret", field(1).getText());
		assertEquals("Custom", apiCombo().getText());
		assertEquals("https://idp.example.com/auth", field(3).getText());
		assertEquals("https://idp.example.com/revoke", field(6).getText());
		assertEquals("https://app.example.com/failed", field(8).getText());
	}

	@Test
	void showingTheApiPageWithoutModelSelectsTheFirstApi()
	{
		store(customConfig());
		openWizard();
		wizard.setModel(null);

		apiPage().setVisible(true);

		assertEquals("Google", apiCombo().getText());
	}

	@Test
	void theJsonPageShowsTheConfiguration()
	{
		store(providerConfig(Provider.Google));
		openWizard();

		dialog.showPage(jsonPage());

		// the page shows the model as json; the key order of the two JSONObjects may differ
		assertTrue(new JSONObject(jsonPage().getOAuthJson()).similar(wizard.getJSON()));
		assertEquals("cid", new JSONObject(jsonPage().getOAuthJson()).getString("clientId"));
		Link link = UiTestFixture.findAll((org.eclipse.swt.widgets.Composite)jsonPage().getControl(), Link.class).get(0);
		assertEquals("New parameters and adjustments to the configuration must be made according to the <a href=\"" + Provider.Google.getDocs() +
			"\">Google documentation</a>", link.getText());
	}

	@Test
	void aCustomApiPointsToTheDocumentationOfTheProvider()
	{
		store(customConfig());
		openWizard();

		dialog.showPage(jsonPage());

		Link link = UiTestFixture.findAll((org.eclipse.swt.widgets.Composite)jsonPage().getControl(), Link.class).get(0);
		assertEquals("New parameters and adjustments to the configuration must be made according to the documentation of the selected provider.\n",
			link.getText());
	}

	@Test
	void editingTheJsonChangesTheConfiguration()
	{
		openWizard();
		dialog.showPage(jsonPage());
		Text json = UiTestFixture.findAll((org.eclipse.swt.widgets.Composite)jsonPage().getControl(), Text.class).get(0);

		json.setText(customConfig().toJson());

		assertEquals("cid", model().getClientId());
		assertEquals("https://idp.example.com/auth", model().getAuthorizationBaseUrl());
		assertTrue(wizard.canFinish());
	}

	@Test
	void textThatIsNoJsonObjectIsIgnored()
	{
		openWizard();
		dialog.showPage(jsonPage());
		OAuthApiConfiguration before = model();
		Text json = UiTestFixture.findAll((org.eclipse.swt.widgets.Composite)jsonPage().getControl(), Text.class).get(0);

		json.setText("not json");

		assertSame(before, model());
	}

	@Test
	void aConfigurationThatDoesNotMapIsIgnored()
	{
		openWizard();
		OAuthApiConfiguration before = model();

		wizard.updateConfig(new JSONObject().put("customParameters", "not a map"));

		assertSame(before, model());
	}

	@Test
	void theDocumentationLinkOpensTheExternalBrowser() throws Exception
	{
		IWorkbenchBrowserSupport browserSupport = mock(IWorkbenchBrowserSupport.class);
		IWebBrowser browser = mock(IWebBrowser.class);
		doReturn(browser).when(browserSupport).getExternalBrowser();
		doReturn(browserSupport).when(ui.workbench()).getBrowserSupport();
		store(providerConfig(Provider.Microsoft));
		openWizard();
		Link link = UiTestFixture.findAll((org.eclipse.swt.widgets.Composite)jsonPage().getControl(), Link.class).get(0);

		link.notifyListeners(SWT.Selection, new Event());

		verify(browser).openURL(new URL(Provider.Microsoft.getDocs()));
	}

	@Test
	void aCustomApiHasNoDocumentationToOpen() throws Exception
	{
		IWorkbenchBrowserSupport browserSupport = mock(IWorkbenchBrowserSupport.class);
		doReturn(browserSupport).when(ui.workbench()).getBrowserSupport();
		store(customConfig());
		openWizard();
		Link link = UiTestFixture.findAll((org.eclipse.swt.widgets.Composite)jsonPage().getControl(), Link.class).get(0);

		link.notifyListeners(SWT.Selection, new Event());

		verify(browserSupport, never()).getExternalBrowser();
	}

	@Test
	void anUnreadableStoredConfigurationIsReported()
	{
		openWizard();
		solution.solution().putCustomProperty(OAUTH, "{not json");

		wizard.init(ui.workbench(), StructuredSelection.EMPTY);

		assertEquals("Could not load the configuration.", apiPage().getErrorMessage());
	}

	@Test
	void aConfigurationThatGivesNoOAuthServiceIsNotSaved()
	{
		openWizard();
		// Okta without its domain parameter cannot create the OAuth api
		OAuthApiConfiguration config = providerConfig(Provider.Okta);
		wizard.setModel(config);

		assertFalse(wizard.performFinish());

		assertEquals("The configuration is wrong. Please check if it follows the documentation.", apiPage().getErrorMessage());
		assertNull(solution.solution().getCustomProperty(OAUTH));
	}

	@Test
	void aWizardWithoutConfigurationCannotFinish()
	{
		NewOAuthConfigWizard empty = new NewOAuthConfigWizard();

		assertFalse(empty.canFinish());
		assertTrue(empty.getModel().isEmpty());
		assertEquals(0, empty.getJSON().length());
	}

	@Test
	void theClientIdAndSecretMustNotBeBlank()
	{
		NewOAuthConfigWizard w = new NewOAuthConfigWizard();
		OAuthApiConfiguration config = providerConfig(Provider.Google);
		config.setClientId(" ");
		w.setModel(config);
		assertFalse(w.canFinish());

		config.setClientId("cid");
		config.setClientSecret("");
		assertFalse(w.canFinish());

		config.setClientSecret("s");
		assertTrue(w.canFinish());
	}

	@Test
	void withoutActiveProjectNothingIsLoaded()
	{
		doReturn(null).when(ui.model()).getActiveProject();
		NewOAuthConfigWizard w = new NewOAuthConfigWizard();

		w.init(ui.workbench(), StructuredSelection.EMPTY);

		assertTrue(w.getModel().isEmpty());
	}
}
