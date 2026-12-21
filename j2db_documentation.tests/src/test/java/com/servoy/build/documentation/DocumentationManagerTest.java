package com.servoy.build.documentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.dom4j.Element;
import org.junit.jupiter.api.Test;

import com.servoy.j2db.documentation.ClientSupport;
import com.servoy.j2db.documentation.IFunctionDocumentation;
import com.servoy.j2db.documentation.IObjectDocumentation;
import com.servoy.j2db.documentation.QualifiedDocumentationName;
import com.servoy.j2db.documentation.ServoyDocumented;

/**
 * {@link ObjectDocumentation} and {@link DocumentationManager}: function
 * lookup, inheriting undocumented functions from parent classes, redirects, and
 * the servoydoc XML round trip.
 */
class DocumentationManagerTest {
	private static FunctionDocumentation documented(String name, String description, Class<?>... args) {
		FunctionDocumentation f = new FunctionDocumentation(name, args, IFunctionDocumentation.TYPE_FUNCTION, false,
				false, IFunctionDocumentation.STATE_DOCUMENTED);
		// setDescriptions also adds the summaries, which toXML needs (one per
		// description)
		f.setDescriptions(List.of(new DescriptionDocumentation(ClientSupport.ng, description)));
		f.addSample(new SampleDocumentation(ClientSupport.ng, name + "()"));
		return f;
	}

	private static FunctionDocumentation undocumented(String name, Class<?>... args) {
		return new FunctionDocumentation(name, args, IFunctionDocumentation.TYPE_FUNCTION, false, false,
				IFunctionDocumentation.STATE_UNDOCUMENTED);
	}

	private static ObjectDocumentation object(String qualifiedName, String publicName, String... parents) {
		return new ObjectDocumentation(ServoyDocumented.RUNTIME, qualifiedName, publicName, publicName.toLowerCase(),
				null, null, parents.length == 0 ? null : parents);
	}

	@Test
	void objectDocumentation_rejectsAMissingCategoryOrName() {
		assertThrows(IllegalArgumentException.class,
				() -> new ObjectDocumentation(null, "q", "p", "s", null, null, null));
		assertThrows(IllegalArgumentException.class,
				() -> new ObjectDocumentation("runtime", null, "p", "s", null, null, null));
	}

	@Test
	void objectDocumentation_findsFunctionsByNameCountOrTypes() {
		ObjectDocumentation obj = object("com.acme.Thing", "Thing");
		FunctionDocumentation oneArgUndocumented = undocumented("f", String.class);
		FunctionDocumentation twoArgs = documented("f", "two", String.class, int.class);
		obj.addFunction(oneArgUndocumented);
		obj.addFunction(twoArgs);
		obj.addFunction(null);
		assertSame(twoArgs, obj.getFunction("f"), "the documented one wins when only the name is given");
		assertSame(oneArgUndocumented, obj.getFunction("f", 1));
		assertSame(twoArgs, obj.getFunction("f", new Class<?>[] { String.class, int.class }));
		assertSame(twoArgs, obj.getFunction("f", (Class<?>[]) null), "no types means a lookup by name");
		assertSame(oneArgUndocumented, obj.getFunction("f", new String[] { "String" }));
		assertNull(obj.getFunction("g"));
		assertNull(obj.getFunction("f", 3));
		assertEquals(2, obj.getFunctions().size());
	}

	@Test
	void objectDocumentation_keepsItsNamesAndFlags() {
		ObjectDocumentation obj = new ObjectDocumentation(ServoyDocumented.PLUGINS, "com.acme.Plugin", "Acme", "acme",
				"com.acme.Real", "Base", new String[] { "com.acme.Parent" }, ClientSupport.ng);
		assertEquals(ServoyDocumented.PLUGINS, obj.getCategory());
		assertEquals("com.acme.Plugin", obj.getQualifiedName());
		assertEquals("Acme", obj.getPublicName());
		assertEquals("acme", obj.getScriptingName());
		assertEquals("com.acme.Real", obj.getRealClass());
		assertEquals("Base", obj.getExtendsClass());
		assertEquals(List.of("com.acme.Parent"), List.of(obj.getParentClasses()));
		assertEquals(ClientSupport.ng, obj.getClientSupport());
		obj.addReturnedType("com.acme.Result");
		obj.addReturnedType("com.acme.Plugin");
		obj.addReturnedType(null);
		assertEquals(List.of("com.acme.Result"), List.copyOf(obj.getReturnedTypes()),
				"the object itself and null are not returned types");

		assertTrue(obj.goesToXML(true));
		obj.setDeprecated(true);
		assertTrue(obj.isDeprecated());
		assertFalse(obj.goesToXML(true));
		assertTrue(obj.goesToXML(false));
		obj.setHide(true);
		assertTrue(obj.isHide());
		assertFalse(obj.goesToXML(false));
	}

	@Test
	void objectDocumentation_comparesByPublicName() {
		assertTrue(object("z.A", "Alpha").compareTo(object("a.B", "Beta")) < 0);
	}

	@Test
	void manager_keepsObjectsByQualifiedName() {
		DocumentationManager manager = new DocumentationManager(null);
		ObjectDocumentation thing = object("com.acme.Thing", "Thing");
		manager.addObject(thing);
		manager.addObject(null);
		assertSame(thing, manager.getObjectByQualifiedName("com.acme.Thing"));
		assertNull(manager.getObjectByQualifiedName("com.acme.Other"));
		assertEquals(List.of("com.acme.Thing"), List.copyOf(manager.getObjects().keySet()));
		IFunctionDocumentation created = manager.createFunctionDocumentation("f", null,
				IFunctionDocumentation.TYPE_FUNCTION, false, false, 0);
		assertEquals("f", created.getMainName());
		IObjectDocumentation createdObject = manager.createObjectDocumentation("runtime", "q", "p", "s", null, null,
				null);
		assertEquals("q", createdObject.getQualifiedName());
	}

	@Test
	void manager_gatherFrom_addsOnlyTheMissingObjects() {
		DocumentationManager manager = new DocumentationManager(null);
		ObjectDocumentation own = object("com.acme.A", "A");
		manager.addObject(own);
		DocumentationManager other = new DocumentationManager(null);
		other.addObject(object("com.acme.A", "OtherA"));
		other.addObject(object("com.acme.B", "B"));
		manager.gatherFrom(other);
		manager.gatherFrom(null);
		assertSame(own, manager.getObjectByQualifiedName("com.acme.A"));
		assertEquals("B", manager.getObjectByQualifiedName("com.acme.B").getPublicName());
	}

	private static DocumentationManager roundTrip(DocumentationManager manager) {
		String xml = manager.getAggregatedElement(false).asXML();
		return DocumentationManager.fromXML(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)),
				DocumentationManagerTest.class.getClassLoader());
	}

	@Test
	void solveDependencies_copiesTheDocumentationOfTheNearestDocumentedParent() {
		DocumentationManager manager = new DocumentationManager(null);
		ObjectDocumentation base = object("com.acme.Base", "Base");
		base.addFunction(documented("run", "Base run. More.", String.class));
		ObjectDocumentation parent = object("com.acme.Parent", "Parent", "com.acme.Base");
		parent.addFunction(undocumented("run", String.class));
		ObjectDocumentation child = object("com.acme.Child", "Child", "com.acme.Missing", "com.acme.Parent");
		FunctionDocumentation inherited = undocumented("run", String.class);
		child.addFunction(inherited);
		FunctionDocumentation otherArgs = undocumented("run", int.class);
		child.addFunction(otherArgs);
		manager.addObject(base);
		manager.addObject(parent);
		manager.addObject(child);

		manager.solveDependencies();

		assertEquals("Base run. More.", inherited.getDescription(ClientSupport.ng),
				"found two levels up, past the undocumented parent");
		assertEquals("run()", inherited.getSample(ClientSupport.ng));
		assertNull(otherArgs.getDescription(ClientSupport.ng), "a function with other argument types is not matched");
	}

	@Test
	void solveDependencies_followsSampleRedirectsAndDescriptionClones() {
		DocumentationManager manager = new DocumentationManager(null);
		ObjectDocumentation other = object("com.acme.Other", "Other");
		other.addFunction(documented("target", "Target text. More."));
		ObjectDocumentation obj = object("com.acme.Obj", "Obj");
		FunctionDocumentation sampleOnly = documented("alias", "own text");
		sampleOnly.setRedirect(QualifiedDocumentationName.fromString("com.acme.Other#target", null),
				FunctionDocumentation.REDIRECT_SAMPLE);
		obj.addFunction(sampleOnly);
		FunctionDocumentation full = documented("full", "own");
		full.setRedirect(QualifiedDocumentationName.fromString("com.acme.Other#target", null),
				FunctionDocumentation.REDIRECT_FULL);
		obj.addFunction(full);
		FunctionDocumentation cloned = documented("clone", "own");
		cloned.setCloneDescrRedirect(QualifiedDocumentationName.fromString("com.acme.Other#target", null));
		obj.addFunction(cloned);
		FunctionDocumentation dangling = documented("dangling", "kept");
		dangling.setRedirect(QualifiedDocumentationName.fromString("com.acme.Missing#x", null),
				FunctionDocumentation.REDIRECT_FULL);
		obj.addFunction(dangling);
		manager.addObject(other);
		manager.addObject(obj);

		manager.solveDependencies();

		assertEquals("own text", sampleOnly.getDescription(ClientSupport.ng),
				"a sample redirect keeps the own description");
		assertEquals("target()", sampleOnly.getSample(ClientSupport.ng));
		assertEquals("Target text. More.", full.getDescription(ClientSupport.ng),
				"a full redirect copies the description");
		assertFalse(full.needsRedirect());
		assertTrue(cloned.getDescriptions().stream().anyMatch(d -> "Target text. More.".equals(d.getText())),
				"the description is cloned");
		assertEquals("kept", dangling.getDescription(ClientSupport.ng),
				"a redirect to an unknown object changes nothing");
	}

	@Test
	void categoryFilter_writesOnlyThatCategory() {
		DocumentationManager manager = new DocumentationManager(ServoyDocumented.PLUGINS);
		manager.addObject(object("com.acme.Runtime", "Runtime"));
		manager.addObject(new ObjectDocumentation(ServoyDocumented.PLUGINS, "com.acme.Plugin", "Plugin", "plugin", null,
				null, null));
		Element root = manager.getAggregatedElement(true);
		assertNull(root.element(ServoyDocumented.RUNTIME));
		assertEquals(1, root.element(ServoyDocumented.PLUGINS).elements().size());
	}

	@Test
	void xmlRoundTrip_keepsObjectAttributesReturnedTypesAndServerProperties() {
		DocumentationManager manager = new DocumentationManager(null);
		ObjectDocumentation result = new ObjectDocumentation(ServoyDocumented.PLUGINS, "com.acme.Result", "Result",
				"result", null, null, null, ClientSupport.ng);
		ObjectDocumentation plugin = new ObjectDocumentation(ServoyDocumented.PLUGINS, "com.acme.Plugin", "Acme",
				"acme", null, "com.acme.Result", null, ClientSupport.ng);
		plugin.setDeprecated(true);
		plugin.addReturnedType("com.acme.Result");
		plugin.addReturnedType("com.acme.Unknown");
		plugin.addServerProperty("acme.url", "Where to connect.");
		plugin.addFunction(new FunctionDocumentation("MAX", null, IFunctionDocumentation.TYPE_CONSTANT, false, false,
				IFunctionDocumentation.STATE_DOCUMENTED));
		plugin.addFunction(new FunctionDocumentation("size", null, IFunctionDocumentation.TYPE_PROPERTY, false, false,
				IFunctionDocumentation.STATE_DOCUMENTED));
		plugin.addFunction(new FunctionDocumentation("Acme", null, IFunctionDocumentation.TYPE_CONSTRUCTOR, false,
				false, IFunctionDocumentation.STATE_DOCUMENTED));
		plugin.addFunction(new FunctionDocumentation("onEvent", null, IFunctionDocumentation.TYPE_EVENT, false, false,
				IFunctionDocumentation.STATE_DOCUMENTED));
		plugin.addFunction(new FunctionDocumentation("cmd", null, IFunctionDocumentation.TYPE_COMMAND, false, false,
				IFunctionDocumentation.STATE_DOCUMENTED));
		plugin.addFunction(new FunctionDocumentation("odd", null, IFunctionDocumentation.TYPE_UNKNOWN, false, false,
				IFunctionDocumentation.STATE_DOCUMENTED));
		manager.addObject(result);
		manager.addObject(plugin);

		Element pluginXml = manager.getAggregatedElement(true).element(ServoyDocumented.PLUGINS).elements("object")
				.stream().filter(e -> "com.acme.Plugin".equals(e.attributeValue("qualifiedName"))).findFirst()
				.orElseThrow();
		assertEquals(1, pluginXml.element("returnTypes").elements().size(),
				"only documented returned types are written");

		IObjectDocumentation back = roundTrip(manager).getObjectByQualifiedName("com.acme.Plugin");
		assertEquals("Acme", back.getPublicName());
		assertEquals("acme", back.getScriptingName());
		assertEquals("com.acme.Result", back.getExtendsClass());
		assertTrue(back.isDeprecated());
		assertEquals(ClientSupport.ng, back.getClientSupport());
		assertEquals(List.of("com.acme.Result"), List.copyOf(back.getReturnedTypes()));
		assertEquals(6, back.getFunctions().size());
		assertEquals(IFunctionDocumentation.TYPE_CONSTANT, back.getFunction("MAX").getType());
		assertEquals(IFunctionDocumentation.TYPE_EVENT, back.getFunction("onEvent").getType());
	}

	@Test
	void fromXML_findsTheServoydocElementBelowOtherElementsAndRejectsBrokenXml() {
		String xml = "<wrapper><other/><servoydoc><runtime><object qualifiedName=\"q.A\" publicName=\"A\" servoyMobile=\"true\">"
				+ "<description>The A.</description></object><notAnObject/></runtime></servoydoc></wrapper>";
		DocumentationManager read = DocumentationManager
				.fromXML(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), null);
		IObjectDocumentation a = read.getObjectByQualifiedName("q.A");
		assertEquals(ClientSupport.mc_wc_sc, a.getClientSupport(),
				"the legacy servoyMobile flag means mobile, web and smart client");
		assertEquals("The A.", a.getDescription(ClientSupport.mc));
		assertEquals(1, read.getObjects().size());

		assertNull(DocumentationManager.fromXML(new ByteArrayInputStream("<broken".getBytes(StandardCharsets.UTF_8)),
				null));
		assertNull(DocumentationManager.fromXML(new ByteArrayInputStream("<nothing/>".getBytes(StandardCharsets.UTF_8)),
				null));
	}

	@Test
	void getInternedText_returnsTheSameInstanceForEqualText() {
		String first = DocumentationManager.getInternedText(new String("same text"));
		assertSame(first, DocumentationManager.getInternedText(new String("same text")));
	}
}
