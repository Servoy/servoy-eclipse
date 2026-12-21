package com.servoy.build.documentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.dom4j.DocumentHelper;
import org.dom4j.Element;
import org.junit.jupiter.api.Test;

import com.servoy.j2db.documentation.ClientSupport;
import com.servoy.j2db.documentation.IFunctionDocumentation;
import com.servoy.j2db.documentation.QualifiedDocumentationName;

/**
 * {@link FunctionDocumentation}: the model that the documentation generators
 * fill, and its XML form.
 */
class FunctionDocumentationModelTest {
	private static FunctionDocumentation function(String name, Class<?>... argTypes) {
		return new FunctionDocumentation(name, argTypes, IFunctionDocumentation.TYPE_FUNCTION, false, false,
				IFunctionDocumentation.STATE_DOCUMENTED);
	}

	@Test
	void constructor_rejectsAMissingName() {
		assertThrows(IllegalArgumentException.class, () -> new FunctionDocumentation(null, null,
				IFunctionDocumentation.TYPE_FUNCTION, false, false, IFunctionDocumentation.STATE_DOCUMENTED));
	}

	@Test
	void answersTo_matchesTheMainNameAndExtraNames() {
		FunctionDocumentation f = function("getName", String.class);
		f.addName("name");
		assertTrue(f.answersTo("getName"));
		assertTrue(f.answersTo("name"));
		assertFalse(f.answersTo("other"));
	}

	@Test
	void answersTo_withAnArgumentCount() {
		assertTrue(function("f", String.class, int.class).answersTo("f", 2));
		assertFalse(function("f", String.class).answersTo("f", 2));
		FunctionDocumentation noArgs = new FunctionDocumentation("f", null, IFunctionDocumentation.TYPE_FUNCTION, false,
				false, 0);
		assertTrue(noArgs.answersTo("f", 0));
		assertFalse(noArgs.answersTo("f", 1));
		assertFalse(noArgs.answersTo("g", 0));
	}

	@Test
	void answersTo_withArgumentClasses() {
		FunctionDocumentation f = function("f", String.class, int.class);
		assertTrue(f.answersTo("f", new Class<?>[] { String.class, int.class }));
		assertFalse(f.answersTo("f", new Class<?>[] { int.class, String.class }));
		assertFalse(f.answersTo("f", new Class<?>[] { String.class }));
		assertFalse(f.answersTo("f", (Class<?>[]) null));
		FunctionDocumentation noArgs = new FunctionDocumentation("f", null, IFunctionDocumentation.TYPE_FUNCTION, false,
				false, 0);
		assertTrue(noArgs.answersTo("f", (Class<?>[]) null));
		assertFalse(noArgs.answersTo("f", new Class<?>[] { String.class }));
	}

	@Test
	void answersTo_withArgumentTypeNames_acceptsCanonicalAndSimpleNames() {
		FunctionDocumentation f = function("f", String.class, int.class);
		assertTrue(f.answersTo("f", new String[] { "java.lang.String", "int" }));
		assertTrue(f.answersTo("f", new String[] { "String", "int" }));
		assertFalse(f.answersTo("f", new String[] { "Object", "int" }));
		assertFalse(f.answersTo("f", new String[] { "String" }));
		FunctionDocumentation noArgs = new FunctionDocumentation("f", null, IFunctionDocumentation.TYPE_FUNCTION, false,
				false, 0);
		assertTrue(noArgs.answersTo("f", QualifiedDocumentationName.NO_ARGUMENTS));
		assertTrue(noArgs.answersTo("f", (String[]) null));
	}

	@Test
	void addLink_splitsTheUrlFromItsAliasAndKeepsTheFirstOne() {
		FunctionDocumentation f = function("f");
		f.addLink("http://a.example  The A site ");
		f.addLink("http://b.example");
		f.addLink("http://a.example Other alias");
		assertEquals("The A site", f.getLinks().get("http://a.example"));
		assertEquals(FunctionDocumentation.NO_ALIAS, f.getLinks().get("http://b.example"));
		assertEquals(2, f.getLinks().size());
	}

	@Test
	void deprecatedText_blankBecomesNull() {
		FunctionDocumentation f = function("f");
		f.setDeprecatedText("use g()");
		assertEquals("use g()", f.getDeprecatedText());
		f.setDeprecatedText("   ");
		assertNull(f.getDeprecatedText());
	}

	@Test
	void setDescriptions_derivesASummaryUpToTheFirstPeriod() {
		FunctionDocumentation f = function("f");
		f.setDescriptions(List.of(new DescriptionDocumentation(ClientSupport.ng, "First sentence. Second sentence."),
				new DescriptionDocumentation(ClientSupport.mc, "No period")));
		assertEquals("First sentence.", f.getSummary(ClientSupport.ng));
		assertEquals("No period", f.getSummary(ClientSupport.mc));
		assertEquals("First sentence. Second sentence.", f.getDescription(ClientSupport.ng));
	}

	@Test
	void textsByClientSupport_returnTheFirstMatchingEntryOrNull() {
		FunctionDocumentation f = function("f");
		f.addDescription(new DescriptionDocumentation(null, "skipped"));
		f.addDescription(ClientSupport.mc, "mobile");
		f.addDescription(ClientSupport.ng, "ng");
		f.addSample(new SampleDocumentation(null, "skipped"));
		f.addSample(new SampleDocumentation(ClientSupport.ng, "ngSample()"));
		f.addSummary(new DescriptionDocumentation(ClientSupport.ng, "summary"));
		assertEquals("ng", f.getDescription(ClientSupport.ng));
		assertEquals("mobile", f.getDescription(ClientSupport.mc));
		assertEquals("ngSample()", f.getSample(ClientSupport.ng));
		assertNull(f.getSample(ClientSupport.mc));
		assertEquals("summary", f.getSummary(ClientSupport.ng));
		assertNull(f.getSummary(ClientSupport.mc));
	}

	@Test
	void redirects_areNeededUntilMarkedSolved() {
		FunctionDocumentation f = function("f");
		assertFalse(f.needsRedirect());
		QualifiedDocumentationName target = QualifiedDocumentationName.fromString("com.acme.Other#g", null);
		f.setRedirect(target, FunctionDocumentation.REDIRECT_FULL);
		assertTrue(f.needsRedirect());
		assertEquals(target, f.getRedirect());
		assertEquals(FunctionDocumentation.REDIRECT_FULL, f.getRedirectType());
		f.markRedirectSolved();
		assertFalse(f.needsRedirect());

		assertFalse(f.needCloneDescRedirect());
		f.setCloneDescrRedirect(target);
		assertTrue(f.needCloneDescRedirect());
		assertEquals(target, f.getCloneDescRedirect());
		f.markCloneDescRedirectSolved();
		assertFalse(f.needCloneDescRedirect());
	}

	@Test
	void copyFrom_copiesTheDocumentationAndOptionallyTheDeprecation() {
		FunctionDocumentation source = function("source");
		source.setDescriptions(List.of(new DescriptionDocumentation(ClientSupport.ng, "Does it. Really.")));
		source.addSample(new SampleDocumentation(ClientSupport.ng, "source()"));
		source.addArgument(new ParameterDocumentation("p", String.class, null, "the p", false));
		source.setReturnDescription("the result");
		source.addLink("http://x.example X");
		source.setDeprecated(true);
		source.setDeprecatedText("old");

		FunctionDocumentation onlySample = function("target");
		onlySample.copyFrom(source, true, false);
		assertEquals("source()", onlySample.getSample(ClientSupport.ng));
		assertNull(onlySample.getDescription(ClientSupport.ng));
		assertFalse(onlySample.isDeprecated());

		FunctionDocumentation full = function("target");
		full.copyFrom(source, false, true);
		assertEquals("Does it. Really.", full.getDescription(ClientSupport.ng));
		assertEquals("Does it.", full.getSummary(ClientSupport.ng));
		assertEquals("the result", full.getReturnDescription());
		assertEquals(List.of("p"), List.copyOf(full.getArguments().keySet()));
		assertEquals("X", full.getLinks().get("http://x.example"));
		assertTrue(full.isDeprecated());
		assertEquals("old", full.getDeprecatedText());
	}

	@Test
	void compareTo_ordersByNameThenByArgumentTypes() {
		FunctionDocumentation a = function("a", String.class);
		FunctionDocumentation b = function("b");
		FunctionDocumentation aInt = function("a", int.class);
		FunctionDocumentation aNoArgs = new FunctionDocumentation("a", null, IFunctionDocumentation.TYPE_FUNCTION,
				false, false, 0);
		assertTrue(a.compareTo(b) < 0);
		assertTrue(aInt.compareTo(a) < 0, "int sorts before java.lang.String");
		assertTrue(aNoArgs.compareTo(a) < 0, "no arguments sorts first");
		assertTrue(a.compareTo(aNoArgs) > 0);
		assertEquals(0, aNoArgs.compareTo(
				new FunctionDocumentation("a", null, IFunctionDocumentation.TYPE_FUNCTION, false, false, 0)));
	}

	@Test
	void signature_ofAStaticOrSimplifiedCall() {
		FunctionDocumentation f = function("run", String.class);
		f.addArgument(new ParameterDocumentation("arg", String.class, null, null, false));
		assertEquals("plugins.x.run(arg)", f.getSignature("plugins.x."));
		f.setStaticCall(true);
		assertTrue(f.isStaticCall());
		assertEquals("run(arg)", f.getSignature("plugins.x."), "a static call has no prefix");
		f.setStaticCall(false);
		f.setSimplifiedSignature(true);
		assertTrue(f.isSimplifiedSignature());
		assertEquals("run", f.getSignature("plugins.x."), "a simplified signature has neither prefix nor parentheses");
	}

	@Test
	void signature_ofAnIndexAccessDropsTheDotOfThePrefix() {
		FunctionDocumentation f = new FunctionDocumentation("[index]", null, IFunctionDocumentation.TYPE_PROPERTY,
				false, false, 0);
		assertEquals("foundset[index]", f.getSignature("foundset."));
	}

	@Test
	void fullSignature_putsTheReturnTypeInFrontOrBehind() {
		FunctionDocumentation f = function("count");
		f.setReturnedType(int.class);
		assertEquals("Number count()", f.getFullSignature());
		assertEquals("count() - Number", f.getFullSignature(false, true));
		assertEquals("Array<String> count()", f.getFullJSTranslatedSignature(true, false, String[].class));
		assertEquals(String[].class, f.getReturnedType(), "the given return type is remembered");
	}

	@Test
	void xml_roundTripsAFullyDocumentedFunction() {
		FunctionDocumentation f = function("find", String.class, int.class);
		f.setClientSupport(ClientSupport.ng);
		f.setReturnedType(String.class);
		f.setReturnDescription("the match");
		f.setDefaultValue("none");
		f.setSince("2024.3");
		f.setUntil("2027.3");
		f.setSpecial(true);
		f.setSimplifiedSignature(true);
		f.setStaticCall(true);
		f.setDeprecated(true);
		f.setDeprecatedText("use search()");
		f.setDescriptions(List.of(new DescriptionDocumentation(ClientSupport.ng, "Finds it. Fast.")));
		f.addSample(new SampleDocumentation(ClientSupport.ng, "find('x', 1)"));
		f.addArgument(new ParameterDocumentation("text", String.class, null, "what", false));
		f.addArgument(new ParameterDocumentation("max", int.class, null, null, true));
		f.addLink("http://docs.example The docs");
		f.addLink("http://plain.example");

		Element xml = f.toXML(false, false);
		assertEquals("function", xml.getName());
		assertEquals("2024.3", xml.attributeValue("since"));
		assertEquals("true", xml.attributeValue("staticCall"));

		FunctionDocumentation back = FunctionDocumentation.fromXML(xml, getClass().getClassLoader());
		assertEquals("find", back.getMainName());
		assertEquals(List.of(String.class, int.class), List.of(back.getArgumentsTypes()));
		assertEquals(IFunctionDocumentation.TYPE_FUNCTION, back.getType());
		assertEquals(String.class, back.getReturnedType());
		assertEquals("the match", back.getReturnDescription());
		assertEquals("none", back.getDefaultValue());
		assertEquals("2024.3", back.getSince());
		assertEquals("2027.3", back.getUntil());
		assertTrue(back.isSpecial());
		assertTrue(back.isSimplifiedSignature());
		assertTrue(back.isStaticCall());
		assertTrue(back.isDeprecated());
		assertEquals("use search()", back.getDeprecatedText());
		assertEquals(ClientSupport.ng, back.getClientSupport());
		assertEquals("Finds it. Fast.", back.getDescription(ClientSupport.ng));
		assertEquals("Finds it.", back.getSummary(ClientSupport.ng));
		assertEquals("find('x', 1)", back.getSample(ClientSupport.ng));
		assertEquals(List.of("text", "max"), List.copyOf(back.getArguments().keySet()));
		assertTrue(back.getArguments().get("max").isOptional());
		assertEquals("what", back.getArguments().get("text").getDescription());
		assertEquals("The docs", back.getLinks().get("http://docs.example"));
		assertEquals(FunctionDocumentation.NO_ALIAS, back.getLinks().get("http://plain.example"));
		assertEquals(IFunctionDocumentation.STATE_DOCUMENTED, back.getState());
	}

	@Test
	void xml_ofAnUndocumentedFunction_keepsOnlyTheSignature() {
		FunctionDocumentation f = new FunctionDocumentation("raw", new Class<?>[] { String.class },
				IFunctionDocumentation.TYPE_PROPERTY, false, true, IFunctionDocumentation.STATE_UNDOCUMENTED);
		f.setReturnDescription("hidden");
		f.setSince("1.0");
		Element xml = f.toXML(true, true);
		assertEquals("property", xml.getName());
		assertEquals("true", xml.attributeValue("undocumented"));
		assertEquals("true", xml.attributeValue("varargs"));
		assertNull(xml.attributeValue("since"), "an undocumented function writes no documentation");
		assertNull(xml.element("descriptions"));

		FunctionDocumentation back = FunctionDocumentation.fromXML(xml, null);
		assertEquals(IFunctionDocumentation.STATE_UNDOCUMENTED, back.getState());
		assertTrue(back.isVarargs());
		assertNull(back.getSince());
	}

	@Test
	void xml_hidesSamplesWhenAsked() {
		FunctionDocumentation f = function("f");
		f.addSample(new SampleDocumentation(ClientSupport.ng, "f()"));
		assertNull(f.toXML(true, true).element("samples"));
		assertEquals(1, f.toXML(false, true).element("samples").elements().size());
	}

	@Test
	void fromXML_readsTheOldSingleDescriptionSummaryAndSampleTags() {
		Element xml = DocumentHelper.createElement("constant");
		xml.addAttribute("name", "MAX");
		xml.addAttribute("clientSupport", "ng");
		xml.addElement("description").addText("The maximum.");
		xml.addElement("summary").addText("Max.");
		xml.addElement("sample").addText("MAX");
		FunctionDocumentation back = FunctionDocumentation.fromXML(xml, null);
		assertEquals(IFunctionDocumentation.TYPE_CONSTANT, back.getType());
		assertEquals("The maximum.", back.getDescription(ClientSupport.ng));
		assertEquals("Max.", back.getSummary(ClientSupport.ng));
		assertEquals("MAX", back.getSample(ClientSupport.ng));
	}

	@Test
	void fromXML_skipsTypesThatCannotBeLoaded() {
		Element xml = DocumentHelper.createElement("function");
		xml.addAttribute("name", "f");
		Element args = xml.addElement("argumentsTypes");
		args.addElement("argumentType").addAttribute("typecode", "java.lang.String");
		args.addElement("argumentType").addAttribute("typecode", "com.acme.Missing");
		xml.addElement("return").addAttribute("typecode", "java.util.List<java.lang.String>");
		FunctionDocumentation back = FunctionDocumentation.fromXML(xml, null);
		assertEquals(List.of(String.class), List.of(back.getArgumentsTypes()));
		assertEquals(java.util.List.class, back.getReturnedType(), "the generic part of a return type is dropped");

		Element missingReturn = DocumentHelper.createElement("function");
		missingReturn.addAttribute("name", "g");
		missingReturn.addElement("return").addAttribute("typecode", "com.acme.Missing");
		assertNull(FunctionDocumentation.fromXML(missingReturn, null).getReturnedType());
	}

	@Test
	void fromXML_ofAnUnknownTag_returnsNull() {
		assertNull(FunctionDocumentation.fromXML(DocumentHelper.createElement("banana"), null));
	}
}
