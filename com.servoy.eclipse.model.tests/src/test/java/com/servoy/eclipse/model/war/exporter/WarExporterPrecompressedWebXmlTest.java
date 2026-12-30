/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2026 Servoy BV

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

package com.servoy.eclipse.model.war.exporter;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;


/**
 * SVY-21642 - tests the Tomcat precompressed DefaultServlet injection into the
 * generated web.xml ({@code WarExporter.injectPrecompressedServlet},
 * package-private, reached through {@link WarExporter}).
 */
class WarExporterPrecompressedWebXmlTest {
	private static final String CLOSE = "</web-app>";
	private static String snippet;
	private static String template;

	@BeforeAll
	static void init() throws Exception {
		snippet = WarExporter.PRECOMPRESSED_SERVLET_SNIPPET;
		try (InputStream is = WarExporter.class.getResourceAsStream("resources/web.xml")) {
			assertNotNull(is, "web.xml template resource must be reachable");
			template = new String(is.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	private static String inject(String s) {
		return WarExporter.injectPrecompressedServlet(s);
	}

	private static int count(String s, String what) {
		int c = 0;
		int i = -1;
		while ((i = s.indexOf(what, i + 1)) != -1)
			c++;
		return c;
	}

	private static Document parse(String xml) throws Exception {
		DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
		f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
		f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
		f.setFeature("http://xml.org/sax/features/external-general-entities", false);
		f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
		f.setXIncludeAware(false);
		f.setExpandEntityReferences(false);
		return f.newDocumentBuilder()
				.parse(new InputSource(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))));
	}

	@Test
	@DisplayName("snippet is inserted exactly once, right before the last closing web-app tag, rest is untouched")
	void insertsOnceBeforeLastClose() throws Exception {
		String result = inject(template);
		int last = template.lastIndexOf(CLOSE);
		assertAll( //
				() -> assertEquals(1, count(result, snippet), "snippet must occur exactly once"), //
				() -> assertEquals(template.substring(0, last) + snippet + template.substring(last), result,
						"only the snippet is added"), //
				() -> assertEquals(count(template, CLOSE), count(result, CLOSE), "no closing tag added or removed"));
	}

	@Test
	@DisplayName("result is well-formed XML and declares the default servlet with precompressed br=.br,gzip=.gz")
	void resultIsWellFormedWithDefaultServlet() throws Exception {
		Document doc = parse(inject(template));
		NodeList servlets = doc.getDocumentElement().getElementsByTagName("servlet");
		Element def = null;
		for (int i = 0; i < servlets.getLength(); i++) {
			Element s = (Element) servlets.item(i);
			if ("default".equals(s.getElementsByTagName("servlet-name").item(0).getTextContent().trim()))
				def = s;
		}
		assertNotNull(def, "servlet named default must be declared");
		assertEquals("org.apache.catalina.servlets.DefaultServlet",
				def.getElementsByTagName("servlet-class").item(0).getTextContent().trim());
		Map<String, String> params = new HashMap<>();
		NodeList ips = def.getElementsByTagName("init-param");
		for (int i = 0; i < ips.getLength(); i++) {
			Element ip = (Element) ips.item(i);
			params.put(ip.getElementsByTagName("param-name").item(0).getTextContent().trim(),
					ip.getElementsByTagName("param-value").item(0).getTextContent().trim());
		}
		assertAll( //
				() -> assertEquals("br=.br,gzip=.gz", params.get("precompressed")), //
				() -> assertEquals("0", params.get("debug")), //
				() -> assertEquals("false", params.get("listings")), //
				() -> assertEquals(3, params.size(), "exactly the three init-params"));
	}

	@Test
	@DisplayName("template version comment stays version:8 (checkWebXML is a strict equality check)")
	void versionCommentUnchanged() throws Exception {
		String result = inject(template);
		assertAll( //
				() -> assertTrue(template.contains("servoy web.xml version:8"), "template is version 8"), //
				() -> assertTrue(result.contains("servoy web.xml version:8"), "injection keeps version 8"), //
				() -> assertEquals(0, count(result, "servoy web.xml version:7")));
	}

	@Test
	@DisplayName("input without closing web-app tag is rejected with IllegalArgumentException")
	void missingClosingTagThrows() {
		Exception e = assertThrows(Exception.class, () -> inject("<web-app><display-name>x</display-name>"));
		assertInstanceOf(IllegalArgumentException.class, e, "missing </web-app> must be reported");
	}

	@Test
	@DisplayName("only the last closing tag is used when the text appears more than once")
	void usesLastClosingTag() throws Exception {
		String input = "<a><!-- </web-app> --></a>\n</web-app>";
		int last = input.lastIndexOf(CLOSE);
		assertEquals(input.substring(0, last) + snippet + CLOSE, inject(input));
	}

	/** name to class of the servlet or filter elements of the template */
	private static Map<String, String> declared(Document doc, String element, String nameTag, String classTag) {
		Map<String, String> result = new HashMap<>();
		NodeList nodes = doc.getDocumentElement().getElementsByTagName(element);
		for (int i = 0; i < nodes.getLength(); i++) {
			Element e = (Element) nodes.item(i);
			result.put(e.getElementsByTagName(nameTag).item(0).getTextContent().trim(),
					e.getElementsByTagName(classTag).item(0).getTextContent().trim());
		}
		return result;
	}

	/** url patterns and dispatchers per name, of the filter-mapping or servlet-mapping elements of the template */
	private static Map<String, List<String>> mapped(Document doc, String element, String nameTag, String childTag) {
		Map<String, List<String>> result = new HashMap<>();
		NodeList nodes = doc.getDocumentElement().getElementsByTagName(element);
		for (int i = 0; i < nodes.getLength(); i++) {
			Element e = (Element) nodes.item(i);
			List<String> values = result.computeIfAbsent(e.getElementsByTagName(nameTag).item(0).getTextContent().trim(),
					n -> new ArrayList<>());
			NodeList children = e.getElementsByTagName(childTag);
			for (int j = 0; j < children.getLength(); j++)
				values.add(children.item(j).getTextContent().trim());
		}
		return result;
	}

	@Test
	@DisplayName("SVY-22029: template keeps only the WAR-only registrations; the shared ones come from the web-fragment.xml files")
	void templateHasOnlyTheWarOnlyRegistrations() throws Exception {
		Document doc = parse(template);
		Map<String, String> filters = declared(doc, "filter", "filter-name", "filter-class");
		Map<String, String> servlets = declared(doc, "servlet", "servlet-name", "servlet-class");
		Map<String, List<String>> filterPatterns = mapped(doc, "filter-mapping", "filter-name", "url-pattern");
		Map<String, List<String>> filterDispatchers = mapped(doc, "filter-mapping", "filter-name", "dispatcher");
		Map<String, List<String>> servletPatterns = mapped(doc, "servlet-mapping", "servlet-name", "url-pattern");
		String angular = "com.servoy.j2db.server.ngclient.AngularIndexPageFilter";
		String locales = "com.servoy.j2db.server.ngclient.NGLocalesFilter";
		String caching = "com.servoy.j2db.server.ngclient.NGCachingFilter";
		String media = "com.servoy.j2db.server.ngclient.MediaResourcesServlet";
		assertAll( //
				() -> assertEquals(Map.of("SeparateSessionFilter", "org.sablo.filter.SeparateSessionFilter", angular, angular, locales,
						locales, caching, caching), filters), //
				() -> assertEquals(Map.of(media, media), servlets), //
				() -> assertEquals(List.of("/*"), filterPatterns.get("SeparateSessionFilter")), //
				() -> assertEquals(List.of("/solution/*"), filterPatterns.get(angular)), //
				() -> assertEquals(List.of("/locales/*"), filterPatterns.get(locales)), //
				() -> assertEquals(List.of("/wro/*"), filterPatterns.get(caching)), //
				() -> assertEquals(List.of("REQUEST", "FORWARD"), filterDispatchers.get(angular)), //
				() -> assertEquals(List.of("REQUEST", "FORWARD"), filterDispatchers.get(locales)), //
				() -> assertEquals(List.of("REQUEST", "FORWARD"), filterDispatchers.get(caching)), //
				() -> assertEquals(List.of("/resources/*"), servletPatterns.get(media)), //
				() -> assertEquals(Map.of(media, List.of("/resources/*")), servletPatterns, "no other servlet mapping"));
	}

	@Test
	@DisplayName("SVY-22029: SeparateSessionFilter keeps its paths init-param and is the first filter mapping")
	void separateSessionFilterKeepsItsPathsAndIsFirst() throws Exception {
		Document doc = parse(template);
		Element filter = (Element) doc.getDocumentElement().getElementsByTagName("filter").item(0);
		Element firstMapping = (Element) doc.getDocumentElement().getElementsByTagName("filter-mapping").item(0);
		assertAll( //
				() -> assertEquals("SeparateSessionFilter", filter.getElementsByTagName("filter-name").item(0).getTextContent().trim()), //
				() -> assertEquals("paths", filter.getElementsByTagName("param-name").item(0).getTextContent().trim()), //
				() -> assertEquals("/rfb/:/websocket/:/solutions/:/solution/:/spec/:/resources/",
						filter.getElementsByTagName("param-value").item(0).getTextContent().trim()), //
				() -> assertEquals("SeparateSessionFilter",
						firstMapping.getElementsByTagName("filter-name").item(0).getTextContent().trim()));
	}

	@Test
	@DisplayName("SVY-22029: template no longer declares servoy_web_services or RootIndexPageFilter, and is not metadata-complete")
	void templateHasNoSharedRegistrations_andScansAnnotations() throws Exception {
		Document doc = parse(template);
		assertAll( //
				() -> assertEquals(0, count(template, "servoy_web_services")), //
				() -> assertEquals(0, count(template, "RootIndexPageFilter")), //
				() -> assertEquals(0, count(template, "WebServicesServlet")), //
				// metadata-complete on the main web.xml would turn off the web-fragment.xml files as well
				() -> assertEquals("", doc.getDocumentElement().getAttribute("metadata-complete")), //
				() -> assertEquals(1, doc.getDocumentElement().getElementsByTagName("absolute-ordering").getLength()), //
				() -> assertEquals(1, doc.getDocumentElement().getElementsByTagName("listener").getLength()));
	}

	@Test
	@DisplayName("template itself has no DefaultServlet declaration")
	void templateHasNoDefaultServlet() {
		assertEquals(0, count(template, "org.apache.catalina.servlets.DefaultServlet"));
	}
}
