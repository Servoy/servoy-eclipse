package com.jamesmurty.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import javax.xml.transform.OutputKeys;
import javax.xml.xpath.XPathConstants;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/**
 * {@link XMLBuilder2}: building, navigating, querying and serializing an XML
 * document; checked exceptions arrive wrapped in an XMLBuilderRuntimeException.
 */
class XMLBuilder2Test {
	@TempDir
	Path tempDir;

	@Test
	void buildsElementsAttributesAndText() throws Exception {
		XMLBuilder2 root = XMLBuilder2.create("projects");
		root.element("project").attribute("name", "a").text("first").up().elem("project").attr("name", "b").t("second")
				.up().e("note").a("x", "1").text("old").text("new", true);
		assertEquals(
				"<projects><project name=\"a\">first</project><project name=\"b\">second</project><note x=\"1\">new</note></projects>",
				root.asString());
	}

	@Test
	void appendsTextUnlessAskedToReplaceIt() throws Exception {
		XMLBuilder2 root = XMLBuilder2.create("r").text("a").text("b").text("c", false);
		assertEquals("<r>abc</r>", root.asString());
		assertThrows(IllegalArgumentException.class, () -> root.text(null));
	}

	@Test
	void addsCdataCommentsInstructionsAndReferences() throws Exception {
		XMLBuilder2 root = XMLBuilder2.create("r");
		root.cdata("<raw>").data("d").d("e").cdata("hi".getBytes(StandardCharsets.US_ASCII)).data(new byte[] { 1 })
				.d(new byte[] { 2 });
		root.comment("c1").cmnt("c2").c("c3");
		root.instruction("pi", "one").inst("pi", "two").i("pi", "three");
		root.reference("amp").ref("lt").r("gt");
		String xml = root.asString();
		assertTrue(xml.startsWith(
				"<r><![CDATA[<raw>]]><![CDATA[d]]><![CDATA[e]]><![CDATA[aGk=]]><![CDATA[AQ==]]><![CDATA[Ag==]]>"), xml);
		assertTrue(xml.contains("<!--c1--><!--c2--><!--c3--><?pi one?><?pi two?><?pi three?>"), xml);
		// entity references without a DTD are kept in the DOM but left out when the
		// document is written
		java.util.List<String> references = new java.util.ArrayList<>();
		for (org.w3c.dom.Node node = root.getElement().getFirstChild(); node != null; node = node.getNextSibling()) {
			if (node.getNodeType() == org.w3c.dom.Node.ENTITY_REFERENCE_NODE)
				references.add(node.getNodeName());
		}
		assertEquals(java.util.List.of("amp", "lt", "gt"), references);
	}

	@Test
	void insertInstruction_putsItBeforeTheRootElement() throws Exception {
		XMLBuilder2 root = XMLBuilder2.create("r").insertInstruction("xml-stylesheet", "href=\"s.xsl\"");
		assertEquals("<?xml-stylesheet href=\"s.xsl\"?><r/>", root.asString());
	}

	@Test
	void elementBefore_insertsASiblingInFront() throws Exception {
		XMLBuilder2 root = XMLBuilder2.create("r");
		XMLBuilder2 b = root.e("b");
		b.elementBefore("a");
		b.elementBefore("z", "urn:z");
		assertEquals("<r><a/><z xmlns=\"urn:z\"/><b/></r>", root.asString());
	}

	@Test
	void namespaces_areInheritedByChildElementsWithTheirPrefix() throws Exception {
		XMLBuilder2 root = XMLBuilder2.create("root", "urn:default").namespace("x", "urn:x").ns("y", "urn:y")
				.namespace("urn:default").ns("urn:default");
		XMLBuilder2 child = root.element("child");
		XMLBuilder2 prefixed = root.element("x:item");
		XMLBuilder2 explicit = root.element("other", "urn:other");
		assertEquals("urn:default", child.getElement().getNamespaceURI());
		assertEquals("urn:x", prefixed.getElement().getNamespaceURI());
		assertEquals("urn:other", explicit.getElement().getNamespaceURI());
		assertEquals("root", root.getDocument().getDocumentElement().getLocalName());
	}

	@Test
	void up_navigatesToAncestorsAndStopsAtTheDocument() throws Exception {
		XMLBuilder2 root = XMLBuilder2.create("a");
		XMLBuilder2 c = root.e("b").e("c");
		assertEquals("b", c.up().getElement().getNodeName());
		assertEquals("a", c.up(2).getElement().getNodeName());
		assertEquals("a", c.up(10).getElement().getNodeName(), "going past the root stops at the root element");
		assertEquals(root.getDocument(), c.document().getDocument());
		assertNull(c.document().getElement());
		assertEquals("a", c.root().getDocument().getDocumentElement().getNodeName());
	}

	@Test
	void xpathFind_returnsTheFirstMatchingElementAndRejectsOtherResults() throws Exception {
		XMLBuilder2 root = XMLBuilder2.parse("<r><item id=\"1\"/><item id=\"2\"><sub/></item></r>");
		assertEquals("2", root.xpathFind("//item[@id='2']").getElement().getAttribute("id"));
		assertEquals("sub", root.xpathFind("//item[@id='2']").xpathFind("sub").getElement().getNodeName());
		XMLBuilderRuntimeException missing = assertThrows(XMLBuilderRuntimeException.class,
				() -> root.xpathFind("//missing"));
		assertTrue(missing.getCause() instanceof javax.xml.xpath.XPathExpressionException,
				String.valueOf(missing.getCause()));
		assertThrows(XMLBuilderRuntimeException.class, () -> root.xpathFind("//item/@id"));
	}

	@Test
	void xpathQuery_returnsTypedResultsOrNullForAWrongType() throws Exception {
		XMLBuilder2 root = XMLBuilder2.parse("<r><item>a</item><item>b</item></r>");
		assertEquals(2, ((NodeList) root.xpathQuery("//item", XPathConstants.NODESET)).getLength());
		assertEquals("a", root.xpathQuery("//item[1]", XPathConstants.STRING));
		assertEquals(Double.valueOf(2), root.xpathQuery("count(//item)", XPathConstants.NUMBER));
		// the JDK's XPath rejects a result of the wrong type with an exception, so the
		// builder's null branch is not reached
		XMLBuilderRuntimeException wrongType = assertThrows(XMLBuilderRuntimeException.class,
				() -> root.xpathQuery("count(//item)", XPathConstants.NODESET));
		assertTrue(wrongType.getCause() instanceof javax.xml.xpath.XPathExpressionException,
				String.valueOf(wrongType.getCause()));
	}

	@Test
	void namespacedXpath_usesTheGivenContext() throws Exception {
		XMLBuilder2 root = XMLBuilder2.parse("<r xmlns:p=\"urn:p\"><p:item>x</p:item></r>");
		NamespaceContextImpl context = new NamespaceContextImpl();
		context.addNamespace("q", "urn:p");
		assertEquals("item", root.xpathFind("//q:item", context).getElement().getLocalName());
		assertEquals("x", root.xpathQuery("//q:item", XPathConstants.STRING, context));
	}

	@Test
	void stripWhitespaceOnlyTextNodes_removesTheIndentation() throws Exception {
		XMLBuilder2 root = XMLBuilder2.parse("<r>\n  <a> keep </a>\n  <b/>\n</r>").stripWhitespaceOnlyTextNodes();
		assertEquals("<r><a> keep </a><b/></r>", root.asString());
	}

	@Test
	void importXMLBuilder_copiesTheOtherDocumentAtTheCurrentPosition() throws Exception {
		XMLBuilder2 target = XMLBuilder2.create("target");
		XMLBuilder2 source = XMLBuilder2.create("source").e("leaf").t("x").root();
		target.e("slot").importXMLBuilder(source);
		assertEquals("<target><slot><source><leaf>x</leaf></source></slot></target>", target.asString());
		assertEquals("<source><leaf>x</leaf></source>", source.asString(), "the source stays unchanged");
	}

	@Test
	void parse_readsStringsInputSourcesAndFiles() throws Exception {
		Path file = Files.writeString(tempDir.resolve("doc.xml"), "<doc><x/></doc>");
		assertEquals("<doc><x/></doc>", XMLBuilder2.parse(file.toFile()).asString());
		assertEquals("<doc><y/></doc>",
				XMLBuilder2.parse(new InputSource(new StringReader("<doc><y/></doc>"))).asString());
		XMLBuilderRuntimeException notFound = assertThrows(XMLBuilderRuntimeException.class,
				() -> XMLBuilder2.parse(new File(tempDir.toFile(), "missing.xml")));
		assertTrue(notFound.getCause() instanceof java.io.FileNotFoundException, String.valueOf(notFound.getCause()));
		XMLBuilderRuntimeException broken = assertThrows(XMLBuilderRuntimeException.class,
				() -> XMLBuilder2.parse("<broken>"));
		assertTrue(broken.getCause() instanceof org.xml.sax.SAXException, String.valueOf(broken.getCause()));
	}

	@Test
	void serializes_theWholeDocumentOrOneElementWithOutputProperties() throws Exception {
		XMLBuilder2 root = XMLBuilder2.create("r");
		XMLBuilder2 child = root.e("child").t("v");
		assertEquals("<child>v</child>", child.elementAsString());
		assertEquals("<r><child>v</child></r>", child.asString(), "asString always writes the whole document");

		Properties withDeclaration = new Properties();
		withDeclaration.put(OutputKeys.ENCODING, "UTF-8");
		assertTrue(root.asString(withDeclaration).startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\""),
				root.asString(withDeclaration));
		Properties noDeclaration = new Properties();
		noDeclaration.put(OutputKeys.OMIT_XML_DECLARATION, "yes");
		assertEquals("<child>v</child>", child.elementAsString(noDeclaration));

		StringWriter whole = new StringWriter();
		child.toWriter(whole, noDeclaration);
		assertEquals("<r><child>v</child></r>", whole.toString());
		StringWriter element = new StringWriter();
		child.toWriter(false, element, noDeclaration);
		assertEquals("<child>v</child>", element.toString());
		StringWriter defaults = new StringWriter();
		child.toWriter(true, defaults, null);
		assertTrue(defaults.toString().endsWith("<r><child>v</child></r>"), defaults.toString());
	}

	@Test
	void attributesAndNamespaces_needAnElement() {
		XMLBuilder2 document = XMLBuilder2.create("r").document();
		assertThrows(RuntimeException.class, () -> document.attribute("a", "b"));
		assertThrows(RuntimeException.class, () -> document.namespace("p", "urn:p"));
	}

	@Test
	void equals_comparesTheWrappedDocumentAndElement() throws Exception {
		XMLBuilder2 root = XMLBuilder2.create("r");
		XMLBuilder2 child = root.e("c");
		assertEquals(child, child.up().xpathFind("c"));
		assertNotEquals(root, child);
		assertNotEquals(root, XMLBuilder2.create("r"));
		assertFalse(root.equals("r"));
		Element element = child.getElement();
		assertEquals("c", element.getNodeName());
	}
}
