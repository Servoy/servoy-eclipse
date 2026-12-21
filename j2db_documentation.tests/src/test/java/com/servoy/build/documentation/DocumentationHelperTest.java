package com.servoy.build.documentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.servoy.j2db.dataprocessing.FoundSet;
import com.servoy.j2db.dataprocessing.IFoundSetInternal;

/**
 * {@link DocumentationHelper}: the js_ method and field lookup, nested class
 * names and the returned-type mapping.
 */
class DocumentationHelperTest {
	@SuppressWarnings("unused")
	public static class Scriptable {
		public static final String PUBLIC_CONSTANT = "c";
		private int hidden;

		public String js_getName() {
			return "n";
		}

		public void jsFunction_run() {
		}

		private void js_secret() {
		}

		public static class Inner {
		}
	}

	@Test
	void findRealMethod_findsTheJsPrefixedPublicAndDeclaredMethods() {
		assertEquals("js_getName", DocumentationHelper.findRealMethod(Scriptable.class, "getName").getName());
		assertEquals("jsFunction_run", DocumentationHelper.findRealMethod(Scriptable.class, "run").getName());
		assertEquals("js_secret", DocumentationHelper.findRealMethod(Scriptable.class, "secret").getName(),
				"private methods are found too");
		assertNull(DocumentationHelper.findRealMethod(Scriptable.class, "missing"));
	}

	@Test
	void findRealField_findsPublicAndDeclaredFields() {
		assertEquals("PUBLIC_CONSTANT",
				DocumentationHelper.findRealField(Scriptable.class, "PUBLIC_CONSTANT").getName());
		assertEquals("hidden", DocumentationHelper.findRealField(Scriptable.class, "hidden").getName());
		assertNull(DocumentationHelper.findRealField(Scriptable.class, "missing"));
	}

	@Test
	void getCorrectedQualifiedName_usesDollarsForNestedClasses() {
		assertEquals("com.servoy.build.documentation.DocumentationHelperTest$Scriptable$Inner",
				DocumentationHelper.getCorrectedQualifiedName(Scriptable.Inner.class));
		assertEquals("java.lang.String", DocumentationHelper.getCorrectedQualifiedName(String.class));
	}

	@Test
	void removeArraySuffix_stripsEveryDimension() {
		assertEquals("String", DocumentationHelper.removeArraySuffix("String[][]"));
		assertEquals("String", DocumentationHelper.removeArraySuffix("String"));
		assertNull(DocumentationHelper.removeArraySuffix(null));
	}

	@Test
	void mapReturnedType_mapsKnownJavaTypesToTheirDocumentedTypes() {
		String docs = DocumentationHelper.DOCS_PACKAGE;
		assertEquals(docs + "String", DocumentationHelper.mapReturnedType(String.class.getCanonicalName(), false, "X"));
		assertEquals(docs + "Number", DocumentationHelper.mapReturnedType("int", false, "X"));
		assertEquals(FoundSet.class.getCanonicalName(),
				DocumentationHelper.mapReturnedType(IFoundSetInternal.class.getCanonicalName(), false, "X"));
		assertEquals("com.servoy.extensions.plugins.window.menu.MenuItem", DocumentationHelper
				.mapReturnedType("com.servoy.extensions.plugins.window.menu.JSMenuItem", false, "X"));
	}

	@Test
	void mapReturnedType_keepsAnnotatedUnknownTypesAndTheirArraySuffix() {
		assertEquals("com.acme.Thing", DocumentationHelper.mapReturnedType("com.acme.Thing", true, "X"));
		assertEquals("com.acme.Thing[][]", DocumentationHelper.mapReturnedType("com.acme.Thing[][]", true, "X"));
	}

	@Test
	void mapReturnedType_turnsUnannotatedUnknownTypesIntoObject() {
		String docs = DocumentationHelper.DOCS_PACKAGE;
		assertEquals(docs + "Object", DocumentationHelper.mapReturnedType("com.acme.Thing", false, "X"));
		assertEquals(docs + "Object[]", DocumentationHelper.mapReturnedType("com.acme.Thing[]", false, "X"));
		assertNull(DocumentationHelper.mapReturnedType(null, false, "X"));
	}

	@Test
	void fillReturnedTypesMapping_returnsAFreshMap() {
		Map<String, String> mapping = DocumentationHelper.fillReturnedTypesMapping();
		mapping.clear();
		assertEquals(DocumentationHelper.DOCS_PACKAGE + "Boolean",
				DocumentationHelper.mapReturnedType("boolean", false, "X"),
				"clearing the returned map does not change the helper's own mapping");
	}
}
