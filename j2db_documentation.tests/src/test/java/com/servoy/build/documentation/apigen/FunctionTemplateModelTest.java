package com.servoy.build.documentation.apigen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

import com.servoy.build.documentation.DescriptionDocumentation;
import com.servoy.build.documentation.FunctionDocumentation;
import com.servoy.build.documentation.ParameterDocumentation;
import com.servoy.build.documentation.SampleDocumentation;
import com.servoy.j2db.documentation.ClientSupport;
import com.servoy.j2db.documentation.IFunctionDocumentation;

/**
 * {@link FunctionTemplateModel}: what the Markdown templates read from a
 * documented function.
 */
class FunctionTemplateModelTest {
	/**
	 * Maps a class to its simple name, and no class (void) to "void", as the
	 * generators' type converters do.
	 */
	private static final Function<Class, String> TYPE_NAMES = c -> c == null || c == void.class ? "void"
			: c.getSimpleName();

	private static FunctionDocumentation function(String name, int type, Class<?>... args) {
		FunctionDocumentation f = new FunctionDocumentation(name, args, type, false, false,
				IFunctionDocumentation.STATE_DOCUMENTED);
		f.setClientSupport(ClientSupport.ng);
		return f;
	}

	private static FunctionTemplateModel model(IFunctionDocumentation f, Function<String, String> converter) {
		return new FunctionTemplateModel(f, TYPE_NAMES, Object.class, false, converter);
	}

	@Test
	void summary_comesFromTheSummaryOrTheDescriptionWithoutNewLines() {
		FunctionDocumentation withSummary = function("f", IFunctionDocumentation.TYPE_FUNCTION);
		withSummary.addSummary(new DescriptionDocumentation(ClientSupport.Default, "Line one\n\n  line two"));
		// whitespace before each line break is folded into one space; indentation after
		// the last break stays
		assertEquals("Line one   line two", model(withSummary, null).getSummary());

		FunctionDocumentation descriptionOnly = function("g", IFunctionDocumentation.TYPE_FUNCTION);
		descriptionOnly.addDescription(ClientSupport.Default, "Only a\ndescription");
		assertEquals("Only a description", model(descriptionOnly, null).getSummary());
		assertEquals("Only a\ndescription", model(descriptionOnly, null).getDescription());
	}

	@Test
	void textsGoThroughTheConverter() {
		FunctionDocumentation f = function("f", IFunctionDocumentation.TYPE_FUNCTION);
		f.addSummary(new DescriptionDocumentation(ClientSupport.Default, "sum"));
		f.addDescription(ClientSupport.Default, "desc");
		f.setReturnDescription("ret");
		FunctionTemplateModel model = model(f, s -> s == null ? null : "<" + s + ">");
		assertEquals("<sum>", model.getSummary());
		assertEquals("<desc>", model.getDescription());
		assertEquals("<ret>", model.getReturnTypeDescription());
		assertEquals("ret", model(f, null).getReturnTypeDescription());
	}

	@Test
	void description_isEmptyWhenMissing() {
		assertEquals("", model(function("f", IFunctionDocumentation.TYPE_FUNCTION), null).getDescription());
	}

	@Test
	void returnType_isVoidWithoutAReturnedType() {
		FunctionDocumentation f = function("f", IFunctionDocumentation.TYPE_FUNCTION);
		assertEquals("void", model(f, null).getReturnType());
		f.setReturnedType(String.class);
		assertEquals("String", model(f, null).getReturnType());
		FunctionTemplateModel nullNames = new FunctionTemplateModel(f, c -> null, Object.class, false, null);
		assertEquals("void", nullNames.getReturnType());
	}

	@Test
	void parameters_fromTheDocumentedArguments() {
		FunctionDocumentation f = new FunctionDocumentation("join",
				new Class<?>[] { String.class, Object.class, String[].class }, IFunctionDocumentation.TYPE_FUNCTION,
				false, true, IFunctionDocumentation.STATE_DOCUMENTED);
		f.addArgument(new ParameterDocumentation("separator", String.class, null, "between the parts", false));
		f.addArgument(new ParameterDocumentation("options", null, "{trim: Boolean}", null, true));
		f.addArgument(new ParameterDocumentation("parts", String[].class, null, "the parts", false));
		List<Parameter> parameters = model(f, null).getParameters();
		assertEquals(List.of("separator", "options", "parts"), parameters.stream().map(Parameter::getName).toList());
		assertEquals(List.of("String", "{trim: Boolean}", "String..."),
				parameters.stream().map(Parameter::getParamType).toList(),
				"an untyped parameter uses its JS type, and the last parameter of a varargs function gets ...");
		assertEquals("between the parts", parameters.get(0).getDescription());
	}

	@Test
	void parameters_withoutADescriptionOrAnyType() {
		FunctionDocumentation f = function("f", IFunctionDocumentation.TYPE_FUNCTION, Object.class);
		f.addArgument(new ParameterDocumentation("value", null, null, null, false));
		Parameter parameter = model(f, s -> s + "!").getParameters().get(0);
		assertEquals("Object", parameter.getParamType(), "an untyped parameter without a JS type is an Object");
		assertEquals(" ;!", parameter.getDescription(),
				"a missing description is a placeholder that is still converted");
	}

	@Test
	void parameters_fromTheArgumentTypesWhenNoneAreDocumented() {
		FunctionDocumentation f = function("f", IFunctionDocumentation.TYPE_FUNCTION, String.class, void.class);
		List<Parameter> parameters = model(f, null).getParameters();
		assertEquals(List.of("String", "Object"), parameters.stream().map(Parameter::getParamType).toList());
		assertNull(parameters.get(0).getName());
		assertNull(model(function("g", IFunctionDocumentation.TYPE_FUNCTION), null).getParameters(),
				"no parameters gives null");
	}

	@Test
	void fullFunctionName_listsTheParameterNamesOrTypes() {
		FunctionDocumentation named = function("find", IFunctionDocumentation.TYPE_FUNCTION, String.class, int.class);
		named.addArgument(new ParameterDocumentation("text", String.class, null, null, false));
		named.addArgument(new ParameterDocumentation("max", int.class, null, null, false));
		assertEquals("find(text, max)", model(named, null).getFullFunctionName());
		assertEquals("find-text-max", model(named, null).getAnchoredName());
		assertEquals("find", model(named, null).getFunctionNameOnly());

		FunctionDocumentation typesOnly = function("onShow", IFunctionDocumentation.TYPE_EVENT, String.class,
				int.class);
		assertEquals("onShow(String, int)", model(typesOnly, null).getFullFunctionName());

		FunctionDocumentation none = function("run", IFunctionDocumentation.TYPE_FUNCTION);
		assertEquals("run()", model(none, null).getFullFunctionName());
		assertEquals("run", model(none, null).getAnchoredName());
	}

	@Test
	void fullFunctionName_ofAPropertyIsJustTheName() {
		FunctionDocumentation index = function("[index]", IFunctionDocumentation.TYPE_PROPERTY);
		assertEquals("[index]", model(index, null).getFullFunctionName());
		assertEquals("index", model(index, null).getAnchoredName(), "the brackets are left out of the anchor");
	}

	@Test
	void supportedClients_areListedUnlessTheDocsAreNgOnly() {
		FunctionDocumentation f = function("f", IFunctionDocumentation.TYPE_FUNCTION);
		f.setClientSupport(ClientSupport.mc_wc_sc);
		assertEquals("SmartClient,WebClient,MobileClient", model(f, null).getSupportedClients());
		assertNull(new FunctionTemplateModel(f, TYPE_NAMES, Object.class, true, null).getSupportedClients());
	}

	@Test
	void sampleCode_dropsThePrefixOrIsWrappedInPreForTheConverter() {
		FunctionDocumentation f = function("f", IFunctionDocumentation.TYPE_FUNCTION);
		assertNull(model(f, null).getSampleCode());
		f.addSample(new SampleDocumentation(ClientSupport.Default, "%%prefix%%f()"));
		assertEquals("f()", model(f, null).getSampleCode());
		assertEquals("[<pre>%%prefix%%f()</pre>]", model(f, s -> "[" + s + "]").getSampleCode());

		FunctionDocumentation pre = function("g", IFunctionDocumentation.TYPE_FUNCTION);
		pre.addSample(new SampleDocumentation(ClientSupport.Default, " <pre>g()</pre>"));
		assertEquals("[ <pre>g()</pre>]", model(pre, s -> "[" + s + "]").getSampleCode(),
				"a sample that already has pre is not wrapped again");
	}

	@Test
	void markdownGenerator_listsTheSupportedClients() {
		assertEquals(List.of("SmartClient", "WebClient", "NGClient"),
				MarkdownGenerator.getSupportedClientsList(ClientSupport.ng_wc_sc));
		assertEquals(List.of(), MarkdownGenerator.getSupportedClientsList(null));
	}
}
