package com.servoy.eclipse.exporter.mobile.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.core.runtime.IProgressMonitor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import com.servoy.eclipse.model.mobile.exporter.MobileExporter;
import com.sun.net.httpserver.HttpServer;

class PhoneGapConnectorTest
{
	private static final String REAL_BASE = "https://build.phonegap.com/api/v1";

	private record Reply(int status, String contentType, String body)
	{
	}

	private record Received(String method, String path, String query, String body)
	{
	}

	private HttpServer server;
	private final Map<String, Reply> replies = new ConcurrentHashMap<>();
	private final List<Received> received = new CopyOnWriteArrayList<>();
	private PhoneGapConnector connector;

	@TempDir
	File tmp;

	@BeforeEach
	void startServer() throws IOException
	{
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1);
			String path = exchange.getRequestURI().getPath();
			received.add(new Received(exchange.getRequestMethod(), path, exchange.getRequestURI().getQuery(), body));
			Reply reply = replies.getOrDefault(exchange.getRequestMethod() + " " + path, replies.get(path));
			if (reply == null) reply = new Reply(404, "text/plain", "missing");
			byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", reply.contentType());
			exchange.sendResponseHeaders(reply.status(), bytes.length == 0 ? -1 : bytes.length);
			if (bytes.length > 0) exchange.getResponseBody().write(bytes);
			exchange.close();
		});
		server.start();
		String base = "http://127.0.0.1:" + server.getAddress().getPort();
		connector = new PhoneGapConnector()
		{
			@Override
			protected URI getURL(String url)
			{
				return URI.create(super.getURL(url).toString().replace(REAL_BASE, base));
			}
		};
	}

	@AfterEach
	void stopServer()
	{
		server.stop(0);
	}

	private void json(String path, String body)
	{
		replies.put(path, new Reply(200, "application/json", body));
	}

	private void account()
	{
		json("/apps", "{\"apps\":[{\"id\":1,\"title\":\"A\",\"version\":\"1.5\",\"description\":\"desc A\",\"private\":false,"
			+ "\"icon\":{\"filename\":\"a.png\"}},{\"id\":2,\"title\":\"B\"}]}");
		json("/keys", "{\"keys\":{\"android\":{\"all\":[{\"title\":\"and1\"}]},\"ios\":{\"all\":[{\"title\":\"ios1\"}]},"
			+ "\"blackberry\":{\"all\":[{\"title\":\"bb1\"}]}}}");
		json("/apps/1", "{\"keys\":{\"android\":{\"title\":\"and1\"},\"ios\":{\"title\":\"ios1\"},\"blackberry\":{\"title\":\"bb1\"}}}");
		json("/apps/2", "{}");
	}

	@Test
	void usernameIsRequired()
	{
		assertAll(() -> assertEquals("Please provide your PhoneGap username", connector.loadPhoneGapAcount(null, "p")),
			() -> assertEquals("Please provide your PhoneGap username", connector.loadPhoneGapAcount("", "p")));
		assertTrue(received.isEmpty());
	}

	@Test
	void passwordIsRequired()
	{
		assertAll(() -> assertEquals("Please provide your PhoneGap account password", connector.loadPhoneGapAcount("u", null)),
			() -> assertEquals("Please provide your PhoneGap account password", connector.loadPhoneGapAcount("u", "")));
		assertTrue(received.isEmpty());
	}

	@Test
	void nothingIsKnownBeforeTheAccountIsLoaded()
	{
		assertAll(() -> assertEquals(0, connector.getExistingApps().length), () -> assertNull(connector.getApplication("A")),
			() -> assertEquals(0, connector.getCertificates().length));
	}

	@Test
	void loadingWithTokenSendsTokenAndExposesAppsAndCertificates()
	{
		account();
		assertNull(connector.loadPhoneGapAcount("tok123"));

		assertAll(() -> assertArrayEquals(new String[] { "A", "B" }, connector.getExistingApps()),
			() -> assertArrayEquals(new String[] { "ios1", "and1", "bb1" }, connector.getCertificates()),
			() -> assertTrue(received.stream().allMatch(r -> "auth_token=tok123".equals(r.query())), "every request carries the token"),
			() -> assertTrue(received.stream().anyMatch(r -> r.path().equals("/apps/1")), "per-app keys are requested"));
	}

	@Test
	void loadingWithCredentialsSucceeds()
	{
		account();
		assertNull(connector.loadPhoneGapAcount("user", "secret"));
		assertArrayEquals(new String[] { "A", "B" }, connector.getExistingApps());
	}

	@Test
	void applicationIsBuiltFromJsonIncludingCertificateTitles()
	{
		account();
		connector.loadPhoneGapAcount("tok");

		PhoneGapApplication a = connector.getApplication("A");
		PhoneGapApplication b = connector.getApplication("B");
		assertAll(() -> assertEquals(1, a.getId()), () -> assertEquals("1.5", a.getVersion()), () -> assertEquals("desc A", a.getDescription()),
			() -> assertTrue(a.isPublicApplication()), () -> assertEquals("a.png", a.getIconPath()),
			() -> assertArrayEquals(new String[] { "ios1", "and1", "bb1" }, a.getCertificates()), () -> assertEquals(2, b.getId()),
			() -> assertEquals("", b.getVersion()), () -> assertEquals("", b.getDescription()), () -> assertFalse(b.isPublicApplication()),
			() -> assertNull(b.getIconPath()), () -> assertEquals(0, b.getCertificates().length), () -> assertNull(connector.getApplication("zzz")));
	}

	@Test
	void jsonErrorMessageOfFailedRequestIsReported()
	{
		replies.put("/apps", new Reply(403, "application/json", "{\"error\":\"bad credentials\"}"));
		String result = connector.loadPhoneGapAcount("tok");
		assertTrue(result.startsWith("Cannot load Phonegap account."), result);
		assertTrue(result.contains("bad credentials Status code 403"), result);
	}

	@Test
	void failedRequestWithoutJsonErrorGivesGenericMessage()
	{
		replies.put("/apps", new Reply(503, "text/plain", "down"));
		String result = connector.loadPhoneGapAcount("tok");
		assertTrue(result.contains("Cannot connect to Phonegap. Please try again later Status code 503"), result);
	}

	@Test
	void errorEntryInKeysResponseIsReturned()
	{
		json("/apps", "{\"apps\":[]}");
		json("/keys", "{\"error\":\"keys unavailable\"}");
		assertEquals("keys unavailable", connector.loadPhoneGapAcount("tok"));
	}

	@Test
	void accountWithoutCertificatesDoesNotRequestPerAppKeys()
	{
		json("/apps", "{\"apps\":[{\"id\":1,\"title\":\"A\"}]}");
		json("/keys", "{}");
		assertNull(connector.loadPhoneGapAcount("tok"));
		assertAll(() -> assertEquals(0, connector.getCertificates().length), () -> assertFalse(received.stream().anyMatch(r -> r.path().equals("/apps/1"))));
	}

	private MobileExporter exporterProducing(File exported) throws IOException
	{
		MobileExporter exporter = mock(MobileExporter.class);
		when(exporter.doExport(anyBoolean(), any(IProgressMonitor.class))).thenReturn(exported);
		return exporter;
	}

	private File exportedZip() throws IOException
	{
		File f = new File(tmp, "export.zip");
		Files.writeString(f.toPath(), "ZIPDATA");
		return f;
	}

	@Test
	void newApplicationIsPostedWithFileAndIconIsUploaded() throws Exception
	{
		account();
		json("/apps/5", "{}");
		replies.put("POST /apps", new Reply(200, "application/json", "{\"id\":5}"));
		json("/apps/5/icon", "{}");
		File icon = new File(tmp, "icon.png");
		Files.writeString(icon.toPath(), "PNGDATA");
		File exported = exportedZip();
		File config = new File(tmp, "config.xml");
		Files.writeString(config.toPath(), "<widget/>");
		MobileExporter exporter = exporterProducing(exported);
		PhoneGapApplication app = new PhoneGapApplication("New app", "1", "d", true, icon.getAbsolutePath(), new String[] { "and1" });

		assertNull(connector.createOrUpdatePhoneGapApplication("u", "p", app, exporter, config));

		Received post = received.stream().filter(r -> r.method().equals("POST") && r.path().equals("/apps")).findFirst().orElseThrow();
		Received iconPost = received.stream().filter(r -> r.path().equals("/apps/5/icon")).findFirst().orElseThrow();
		verify(exporter).setConfigFile(config);
		assertAll(() -> assertTrue(post.body().contains("New app")), () -> assertTrue(post.body().contains("ZIPDATA")),
			() -> assertTrue(post.body().contains("and1"), "selected certificate is part of the data"), () -> assertTrue(iconPost.body().contains("PNGDATA")),
			() -> assertFalse(exported.exists(), "exported file is deleted"));
	}

	@Test
	void existingApplicationIsUpdatedWithPut() throws Exception
	{
		account();
		replies.put("PUT /apps/1", new Reply(200, "application/json", "{\"id\":1}"));
		File config = new File(tmp, "config.xml");
		Files.writeString(config.toPath(), "<widget/>");
		MobileExporter exporter = exporterProducing(exportedZip());
		PhoneGapApplication app = new PhoneGapApplication("A", "2", "d", false, null, null);

		assertNull(connector.createOrUpdatePhoneGapApplication("u", "p", app, exporter, config));

		assertTrue(received.stream().anyMatch(r -> r.method().equals("PUT") && r.path().equals("/apps/1")));
		assertFalse(received.stream().anyMatch(r -> r.method().equals("POST")));
	}

	@Test
	void missingConfigFileIsGeneratedFromTemplateAndRemoved() throws Exception
	{
		account();
		replies.put("POST /apps", new Reply(200, "application/json", "{\"id\":9}"));
		MobileExporter exporter = exporterProducing(exportedZip());
		List<String> content = new ArrayList<>();
		org.mockito.Mockito.doAnswer(inv -> {
			File f = inv.getArgument(0);
			content.add(f.getName());
			content.add(Files.readString(f.toPath()));
			return null;
		}).when(exporter).setConfigFile(any(File.class));
		PhoneGapApplication app = new PhoneGapApplication("My App", "3.1", "my desc", false, null, null);

		assertNull(connector.createOrUpdatePhoneGapApplication("u", "p", app, exporter, new File(tmp, "absent.xml")));

		ArgumentCaptor<File> captor = ArgumentCaptor.forClass(File.class);
		verify(exporter).setConfigFile(captor.capture());
		assertAll(() -> assertEquals("servoy_mobile_config.xml", content.get(0)), () -> assertTrue(content.get(1).contains("com.servoy.mobile.MyApp")),
			() -> assertTrue(content.get(1).contains("3.1")), () -> assertTrue(content.get(1).contains("my desc")),
			() -> assertFalse(captor.getValue().exists(), "generated config is deleted"));
	}

	@Test
	void accountLoadFailureStopsBeforeExport() throws Exception
	{
		replies.put("/apps", new Reply(403, "application/json", "{\"error\":\"nope\"}"));
		MobileExporter exporter = mock(MobileExporter.class);
		String result = connector.createOrUpdatePhoneGapApplication("u", "p", new PhoneGapApplication("A", "1", "d", false, null, null), exporter,
			new File(tmp, "c.xml"));
		assertNotNull(result);
		assertTrue(result.contains("nope"), result);
		verifyNoInteractions(exporter);
	}

	@Test
	void uploadFailureIsReportedAndExportedFileDeleted() throws Exception
	{
		account();
		replies.put("POST /apps", new Reply(500, "text/plain", "boom"));
		File exported = exportedZip();
		File config = new File(tmp, "config.xml");
		Files.writeString(config.toPath(), "<widget/>");
		String result = connector.createOrUpdatePhoneGapApplication("u", "p", new PhoneGapApplication("New", "1", "d", false, null, null),
			exporterProducing(exported), config);
		assertAll(() -> assertTrue(result.startsWith("Cannot connect to Phonegap. Please try again later, message: "), result),
			() -> assertFalse(exported.exists()));
	}
}
