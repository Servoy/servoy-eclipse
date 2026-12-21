package com.jamesmurty.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * {@link NamespaceContextImpl}: added mappings first, then the namespaces
 * declared on the element.
 */
class NamespaceContextImplTest {
	private static Element element() throws Exception {
		DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		factory.setNamespaceAware(true);
		Document document = factory.newDocumentBuilder().newDocument();
		Element root = document.createElementNS("urn:default", "root");
		root.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns", "urn:default");
		root.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:e", "urn:element");
		document.appendChild(root);
		return root;
	}

	@Test
	void emptyContext_knowsNothing() {
		NamespaceContextImpl context = new NamespaceContextImpl();
		assertNull(context.getNamespaceURI("p"));
		assertNull(context.getPrefix("urn:p"));
		assertFalse(context.getPrefixes("urn:p").hasNext());
	}

	@Test
	void addedNamespaces_areFoundBothWays() {
		NamespaceContextImpl context = new NamespaceContextImpl();
		context.addNamespace("p", "urn:p");
		context.addNamespace("q", "urn:p");
		assertEquals("urn:p", context.getNamespaceURI("p"));
		assertEquals("urn:p", context.getNamespaceURI("q"));
		String prefix = context.getPrefix("urn:p");
		assertEquals(true, "p".equals(prefix) || "q".equals(prefix), "one of the two prefixes of urn:p, got " + prefix);
	}

	@Test
	void elementNamespaces_areTheFallback() throws Exception {
		NamespaceContextImpl context = new NamespaceContextImpl(element());
		assertEquals("urn:element", context.getNamespaceURI("e"));
		assertEquals("urn:default", context.getNamespaceURI(""), "an empty prefix means the default namespace");
		assertEquals("e", context.getPrefix("urn:element"));
		assertNull(context.getNamespaceURI("unknown"));
	}

	@Test
	void addedNamespaces_overrideTheElement() throws Exception {
		NamespaceContextImpl context = new NamespaceContextImpl(element());
		context.addNamespace("e", "urn:override");
		assertEquals("urn:override", context.getNamespaceURI("e"));
		assertEquals("e", context.getPrefix("urn:override"));
	}
}
