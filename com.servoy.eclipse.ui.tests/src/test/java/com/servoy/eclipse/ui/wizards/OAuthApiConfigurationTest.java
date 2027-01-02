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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import com.servoy.j2db.server.ngclient.auth.OAuthUtils.Provider;

/**
 * {@link OAuthApiConfiguration}, the model of the OAuth configuration wizard: the JSON it is stored as (the "oauth" custom property of
 * the solution), the jwks uri placeholders of the providers, and the validity check.
 */
class OAuthApiConfigurationTest
{
	private static OAuthApiConfiguration google()
	{
		OAuthApiConfiguration config = new OAuthApiConfiguration();
		config.setApi(Provider.Google.name());
		config.setClientId("client");
		config.setClientSecret("secret");
		config.setJwksUri(Provider.Google.getJwksUri());
		config.setScope(Provider.Google.getDefaultScope());
		return config;
	}

	private static OAuthApiConfiguration custom()
	{
		OAuthApiConfiguration config = new OAuthApiConfiguration();
		config.setClientId("client");
		config.setClientSecret("secret");
		config.setJwksUri("https://idp.example.com/keys");
		config.setAuthorizationBaseUrl("https://idp.example.com/auth");
		config.setAccessTokenEndpoint("https://idp.example.com/token");
		return config;
	}

	@Test
	void theJsonUsesTheStoredParameterNames()
	{
		OAuthApiConfiguration config = google();
		config.setAdditionalParameter("access_type", "offline");
		config.setLoginFailedUrl("https://app.example.com/failed");

		JSONObject json = new JSONObject(config.toJson());

		assertEquals("Google", json.getString("api"));
		assertEquals("client", json.getString("clientId"));
		assertEquals("secret", json.getString("apiSecret"));
		assertEquals("https://www.googleapis.com/oauth2/v3/certs", json.getString("jwks_uri"));
		assertEquals("openid email", json.getString("defaultScope"));
		assertEquals("https://app.example.com/failed", json.getString("login_failed_url"));
		// additional parameters are flattened into the config
		assertEquals("offline", json.getString("access_type"));
		// unset values and the empty custom parameters are left out
		assertFalse(json.has("customParameters"));
		assertFalse(json.has("authorizationBaseUrl"));
		assertFalse(json.has("valid"));
		assertEquals(config.toJson(), config.toString());
	}

	@Test
	void theJsonRoundTrips()
	{
		OAuthApiConfiguration config = custom();
		config.setRefreshTokenEndpoint("https://idp.example.com/refresh");
		config.setRevokeTokenEndpoint("https://idp.example.com/revoke");
		config.setScope("openid");
		config.setCustomParameter("audience", "api");
		config.setAdditionalParameter("prompt", "login");

		OAuthApiConfiguration read = OAuthApiConfiguration.fromJson(config.toJson());

		assertNull(read.getApi());
		assertEquals("client", read.getClientId());
		assertEquals("secret", read.getClientSecret());
		assertEquals("https://idp.example.com/keys", read.getJwksUri());
		assertEquals("openid", read.getScope());
		assertEquals("https://idp.example.com/auth", read.getAuthorizationBaseUrl());
		assertEquals("https://idp.example.com/token", read.getAccessTokenEndpoint());
		assertEquals("https://idp.example.com/refresh", read.getRefreshTokenEndpoint());
		assertEquals("https://idp.example.com/revoke", read.getRevokeTokenEndpoint());
		assertEquals(Map.of("audience", "api"), read.getCustomParameters());
		assertEquals(Map.of("prompt", "login"), read.getAdditionalParameters());
	}

	@Test
	void invalidJsonIsRejected()
	{
		RuntimeException e = assertThrows(RuntimeException.class, () -> OAuthApiConfiguration.fromJson("{not json"));
		assertEquals("Failed to parse JSON", e.getMessage());
	}

	@Test
	void anUnknownApiIsTreatedAsCustom()
	{
		OAuthApiConfiguration config = new OAuthApiConfiguration();
		config.setApi("NoSuchProvider");
		config.setJwksUri("https://idp.example.com/keys");

		assertEquals("https://idp.example.com/keys", config.getJwksUri());
		assertEquals("NoSuchProvider", new JSONObject(config.toJson()).getString("api"));
	}

	@Test
	void noJwksUriIsNull()
	{
		assertNull(new OAuthApiConfiguration().getJwksUri());
	}

	@Test
	void theTenantIsFilledIntoTheMicrosoftJwksUri()
	{
		OAuthApiConfiguration config = new OAuthApiConfiguration();
		config.setApi(Provider.Microsoft.name());
		config.setJwksUri(Provider.Microsoft.getJwksUri());
		config.setCustomParameter("tenant", "common");

		assertEquals("https://login.microsoftonline.com/common/discovery/v2.0/keys", config.getJwksUri());
	}

	@Test
	void withoutCustomParametersThePlaceholderStays()
	{
		OAuthApiConfiguration config = new OAuthApiConfiguration();
		config.setApi(Provider.Microsoft.name());
		config.setJwksUri("anything");

		// the template of the provider is used, not the stored value
		assertEquals("https://login.microsoftonline.com/{tenant}/discovery/v2.0/keys", config.getJwksUri());
	}

	@Test
	void anEmptyCustomParameterDoesNotReplaceThePlaceholder()
	{
		OAuthApiConfiguration config = new OAuthApiConfiguration();
		config.setApi(Provider.Okta.name());
		config.setJwksUri(Provider.Okta.getJwksUri());
		config.setCustomParameter("domain", "");
		config.setCustomParameter("other", "x");

		assertEquals("https://{domain}/oauth2/default/v1/keys", config.getJwksUri());

		config.setCustomParameter("domain", "dev-1.okta.com");
		assertEquals("https://dev-1.okta.com/oauth2/default/v1/keys", config.getJwksUri());
	}

	@Test
	void customParametersDefaultToAnEmptyMap()
	{
		OAuthApiConfiguration config = new OAuthApiConfiguration();
		assertTrue(config.getCustomParameters().isEmpty());

		config.setCustomParameters(null);
		assertTrue(config.getCustomParameters().isEmpty());

		Map<String, String> parameters = new HashMap<>(Map.of("tenant", "t1"));
		config.setCustomParameters(parameters);
		assertEquals(Map.of("tenant", "t1"), config.getCustomParameters());
	}

	@Test
	void aCompleteProviderConfigIsValid()
	{
		assertTrue(google().isValid());
	}

	@Test
	void theClientIdSecretAndJwksUriAreRequired()
	{
		OAuthApiConfiguration config = google();
		config.setClientId(" ");
		assertFalse(config.isValid());

		config = google();
		config.setClientSecret(null);
		assertFalse(config.isValid());

		config = google();
		config.setJwksUri(null);
		assertFalse(config.isValid());
	}

	@Test
	void anUnfilledJwksPlaceholderIsInvalid()
	{
		OAuthApiConfiguration config = google();
		config.setApi(Provider.Okta.name());
		config.setJwksUri(Provider.Okta.getJwksUri());

		assertFalse(config.isValid());
	}

	@Test
	void aCustomApiNeedsTheAuthorizationAndTokenUrls()
	{
		assertTrue(custom().isValid());

		OAuthApiConfiguration config = custom();
		config.setAuthorizationBaseUrl("");
		assertFalse(config.isValid());

		config = custom();
		config.setAccessTokenEndpoint(null);
		assertFalse(config.isValid());
	}
}
