package com.servoy.build.documentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.j2db.documentation.ClientSupport;
import com.servoy.j2db.documentation.IFunctionDocumentation;
import com.servoy.j2db.documentation.ServoyDocumented;

/**
 * The documentation checks of {@link DocumentationManager},
 * {@link ObjectDocumentation} and {@link FunctionDocumentation}, and reading a
 * doc file.
 */
class DocumentationCheckTest {
	@TempDir
	Path tempDir;

	private static FunctionDocumentation function(String name, int type) {
		return new FunctionDocumentation(name, null, type, false, false, IFunctionDocumentation.STATE_DOCUMENTED);
	}

	private static String check(FunctionDocumentation fdoc, boolean needsSample, boolean dontCheckSyntax,
			boolean dontCheckParameters, boolean dontCheckReturnStuff) {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (PrintStream out = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
			fdoc.check(out, needsSample, dontCheckSyntax, dontCheckParameters, dontCheckReturnStuff, null);
		}
		return bytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
	}

	private static String check(DocumentationManager manager, boolean dontCheckSyntax) {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (PrintStream out = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
			manager.check(out, dontCheckSyntax);
		}
		return bytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
	}

	@Test
	void aDeprecatedFunctionWithoutDeprecationText_isReportedAndNotCheckedFurther() {
		FunctionDocumentation old = new FunctionDocumentation("old", null, IFunctionDocumentation.TYPE_FUNCTION, true,
				false, IFunctionDocumentation.STATE_UNDOCUMENTED);
		assertEquals("\t'old' is deprecated and has no @deprecated tag text.\n", check(old, true, false, false, false));
		old.setDeprecatedText("use new");
		assertEquals("", check(old, true, false, false, false));
	}

	@Test
	void anUndocumentedFunction_reportsItsRecordedErrorsAndThatItIsNotDocumented() {
		FunctionDocumentation fdoc = new FunctionDocumentation("f", null, IFunctionDocumentation.TYPE_FUNCTION, false,
				false, IFunctionDocumentation.STATE_UNDOCUMENTED);
		fdoc.addError("bad tag");
		assertEquals("\t'f': bad tag\n\t'f' is not documented.\n", check(fdoc, true, false, false, false));
	}

	@Test
	void eventsAndCommands_mustNotHaveAReturnTypeOrDescription() {
		FunctionDocumentation event = function("onX", IFunctionDocumentation.TYPE_EVENT);
		event.setReturnedType(String.class);
		event.setReturnDescription("a text");
		assertEquals(
				"\t'onX' should not have a return type because it is an event or a command.\n"
						+ "\t'onX' should not have a return description because it is an event or a command.\n",
				check(event, false, false, false, false));
		assertEquals("", check(event, false, false, false, true), "return checks are off");
	}

	@Test
	void propertiesNeedAReturnTypeButNoReturnDescription() {
		FunctionDocumentation property = function("p", IFunctionDocumentation.TYPE_PROPERTY);
		property.setReturnDescription("the value");
		assertEquals(
				"\t'p' should have a return type because it is a property.\n"
						+ "\t'p' should not have a return description because it is a property.\n",
				check(property, false, false, false, false));
	}

	@Test
	void functionsNeedAReturnTypeAndDescription_parametersADescription_andASample() {
		FunctionDocumentation fn = function("run", IFunctionDocumentation.TYPE_FUNCTION);
		fn.addArgument(new ParameterDocumentation("name", String.class, null, " ", false));
		assertEquals("\t'run' should have a return type.\n\t'run' should have a return description.\n",
				check(fn, true, false, true, false),
				"without samples there is nothing to check for samples, and parameters are not checked");
		assertEquals("\t'run'.'name' parameter has an empty description.\n", check(fn, true, false, false, true));
	}

	@Test
	void aDescriptionWithoutAPeriod_isItsOwnSummaryAndIsReported() {
		FunctionDocumentation fn = function("run", IFunctionDocumentation.TYPE_FUNCTION);
		fn.setDescriptions(List.of(new DescriptionDocumentation(ClientSupport.Default, "Runs it")));
		assertEquals("\t'run' should have a summary (first sentence) which ends in a dot.\n",
				check(fn, false, false, false, true));
		fn.setDescriptions(List.of(new DescriptionDocumentation(ClientSupport.Default, "  ")));
		assertEquals("\t'run' has empty description.\n", check(fn, false, false, false, true));
	}

	@Test
	void samples_areRequiredWhenNeededAndForbiddenOtherwise() {
		FunctionDocumentation fn = function("run", IFunctionDocumentation.TYPE_FUNCTION);
		fn.addSample(new SampleDocumentation(ClientSupport.Default, "  "));
		assertEquals("\t'run' should have sample code.\n", check(fn, true, false, false, true));
		fn.setSamples(List.of(new SampleDocumentation(ClientSupport.Default, "run();")));
		assertEquals("\t'run' should not have sample code.\n", check(fn, false, false, false, true));
		assertEquals("", check(fn, true, false, false, true), "a valid sample passes the syntax check");
	}

	@Test
	void aSampleWithASyntaxError_isReportedWithTheBadCode() {
		FunctionDocumentation fn = function("run", IFunctionDocumentation.TYPE_FUNCTION);
		fn.setSamples(List.of(new SampleDocumentation(ClientSupport.Default, "var x = ;")));
		String out = check(fn, true, false, false, true);
		assertTrue(out.contains("---[start of code]---\nfunction dummy() {\nvar x = ;\n}\n---[ end of code ]---\n"),
				out);
		assertEquals("", check(fn, true, true, false, true), "the syntax check is off");
	}

	@Test
	void theManagerChecksEveryVisibleObjectExceptJslibHiddenAndDeprecatedOnes() {
		DocumentationManager manager = new DocumentationManager(null);
		ObjectDocumentation shown = new ObjectDocumentation(ServoyDocumented.RUNTIME, "q.Shown", "Shown", null, null,
				null, null);
		shown.addFunction(new FunctionDocumentation("f", null, IFunctionDocumentation.TYPE_FUNCTION, false, false,
				IFunctionDocumentation.STATE_UNDOCUMENTED));
		ObjectDocumentation hidden = new ObjectDocumentation(ServoyDocumented.RUNTIME, "q.Hidden", "Hidden", null, null,
				null, null);
		hidden.setHide(true);
		ObjectDocumentation old = new ObjectDocumentation(ServoyDocumented.RUNTIME, "q.Old", "Old", null, null, null,
				null);
		old.setDeprecated(true);
		ObjectDocumentation jslib = new ObjectDocumentation(ServoyDocumented.JSLIB, "q.Lib", "Lib", null, null, null,
				null);
		manager.addObject(shown);
		manager.addObject(hidden);
		manager.addObject(old);
		manager.addObject(jslib);

		assertEquals("Checking object 'q.Shown'.\n\t'f' is not documented.\n", check(manager, false));
	}

	@Test
	void designTimeObjects_needNoSamples() {
		DocumentationManager manager = new DocumentationManager(null);
		ObjectDocumentation design = new ObjectDocumentation(ServoyDocumented.DESIGNTIME, "q.Design", "Design", null,
				null, null, null);
		FunctionDocumentation fn = function("p", IFunctionDocumentation.TYPE_PROPERTY);
		fn.setReturnedType(String.class);
		fn.setSamples(List.of(new SampleDocumentation(ClientSupport.Default, "x();")));
		design.addFunction(fn);
		manager.addObject(design);

		assertEquals("Checking object 'q.Design'.\n\t'p' should not have sample code.\n", check(manager, false));
	}

	@Test
	void toString_namesTheFunctionItsArgumentsAndState() {
		FunctionDocumentation fn = new FunctionDocumentation("run", new Class<?>[] { String.class },
				IFunctionDocumentation.TYPE_FUNCTION, false, false, IFunctionDocumentation.STATE_DOCUMENTED);
		String text = fn.toString();
		assertTrue(text.startsWith("[fdoc:run,alt names:"), text);
		assertTrue(text.endsWith(",type=" + IFunctionDocumentation.TYPE_FUNCTION + ",deprecated=false,state="
				+ IFunctionDocumentation.STATE_DOCUMENTED + ",redirectType=0,redirect=N/A]"), text);
	}

	@Test
	void fromXML_readsAFileByPathAndByUrl() throws IOException {
		Path file = Files.writeString(tempDir.resolve("doc.xml"),
				"<servoydoc><runtime><object qualifiedName=\"q.A\" publicName=\"A\"/></runtime></servoydoc>",
				StandardCharsets.UTF_8);

		DocumentationManager byPath = DocumentationManager.fromXML(file.toString(), null);
		DocumentationManager byUrl = DocumentationManager.fromXML(file.toUri().toURL(), null);

		assertNotNull(byPath.getObjectByQualifiedName("q.A"));
		assertNotNull(byUrl.getObjectByQualifiedName("q.A"));
		assertEquals(null, DocumentationManager.fromXML(tempDir.resolve("missing.xml").toString(), null),
				"an unreadable file gives no manager");
		assertEquals(null, DocumentationManager.fromXML(tempDir.resolve("missing.xml").toUri().toURL(), null));
	}
}
