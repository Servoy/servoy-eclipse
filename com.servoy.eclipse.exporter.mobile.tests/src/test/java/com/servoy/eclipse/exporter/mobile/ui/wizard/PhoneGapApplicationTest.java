package com.servoy.eclipse.exporter.mobile.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class PhoneGapApplicationTest
{
	@Test
	void shortConstructorLeavesIdUnset()
	{
		String[] certs = { "c1" };
		PhoneGapApplication app = new PhoneGapApplication("t", "1.0", "d", true, "icon.png", certs);
		assertAll(() -> assertEquals("t", app.getTitle()), () -> assertEquals("1.0", app.getVersion()), () -> assertEquals("d", app.getDescription()),
			() -> assertTrue(app.isPublicApplication()), () -> assertEquals("icon.png", app.getIconPath()), () -> assertEquals(-1, app.getId()),
			() -> assertArrayEquals(certs, app.getCertificates()));
	}

	@Test
	void fullConstructorKeepsId()
	{
		assertEquals(42, new PhoneGapApplication("t", "1", "d", false, null, null, 42).getId());
	}

	@Test
	void settersChangeValues()
	{
		PhoneGapApplication app = new PhoneGapApplication("t", "1", "d", false, null, null);
		app.setTitle("t2");
		app.setVersion("2");
		app.setDescription("d2");
		app.setPublicApplcation(true);
		assertAll(() -> assertEquals("t2", app.getTitle()), () -> assertEquals("2", app.getVersion()), () -> assertEquals("d2", app.getDescription()),
			() -> assertTrue(app.isPublicApplication()), () -> assertNull(app.getIconPath()));
	}

	@Test
	void jsonDescribesApplicationWithEmptyKeysByDefault()
	{
		JSONObject json = new JSONObject(new PhoneGapApplication("My app", "1.2", "desc", false, null, null).getJSON());
		assertAll(() -> assertEquals("My app", json.getString("title")), () -> assertEquals("file", json.getString("create_method")),
			() -> assertEquals("true", json.getString("private")), () -> assertEquals("1.2", json.getString("version")),
			() -> assertEquals("desc", json.getString("description")), () -> assertEquals(0, json.getJSONObject("keys").length()));
	}

	@Test
	void jsonIsPublicWhenApplicationIsPublicAndCarriesSelectedCertificates()
	{
		PhoneGapApplication app = new PhoneGapApplication("a", "1", "d", true, null, null);
		app.setSelectedCertificates(new JSONObject().put("ios", new JSONObject().put("title", "k")));
		JSONObject json = new JSONObject(app.getJSON());
		assertAll(() -> assertEquals("false", json.getString("private")), () -> assertEquals("k", json.getJSONObject("keys").getJSONObject("ios").getString("title")));
		assertEquals(1, json.getJSONObject("keys").length());
	}
}
