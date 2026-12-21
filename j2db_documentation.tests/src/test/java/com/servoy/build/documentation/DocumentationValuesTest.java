package com.servoy.build.documentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import com.servoy.build.documentation.apigen.Parameter;
import com.servoy.j2db.documentation.ClientSupport;

/** The small value classes of the documentation model. */
class DocumentationValuesTest {
	@Test
	void descriptionDocumentation_keepsItsTextAndClientSupport() {
		DescriptionDocumentation description = new DescriptionDocumentation(ClientSupport.ng, "text");
		assertEquals(ClientSupport.ng, description.getClientSupport());
		assertEquals("text", description.getText());
		description.setText("other");
		description.setClientSupport(ClientSupport.mc);
		assertEquals("other", description.getText());
		assertEquals(ClientSupport.mc, description.getClientSupport());
	}

	@Test
	void sampleDocumentation_keepsItsCodeAndClientSupport() {
		SampleDocumentation sample = new SampleDocumentation(ClientSupport.ng, "code()");
		assertEquals(ClientSupport.ng, sample.getClientSupport());
		assertEquals("code()", sample.getSampleCode());
		sample.setSampleCode("other()");
		sample.setClientSupport(ClientSupport.mc);
		assertEquals("other()", sample.getSampleCode());
		assertEquals(ClientSupport.mc, sample.getClientSupport());
	}

	@Test
	void parameter_keepsItsNameTypeAndDescription() {
		Parameter full = new Parameter("count", "Number", "how many");
		assertEquals("count", full.getName());
		assertEquals("Number", full.getParamType());
		assertEquals("how many", full.getDescription());
		Parameter typeOnly = new Parameter("String");
		assertEquals("String", typeOnly.getParamType());
		assertNull(typeOnly.getName());
		assertNull(typeOnly.getDescription());
	}

	@Test
	void parameterDocumentation_keepsItsValuesAndDescribesThemInToString() {
		ParameterDocumentation parameter = new ParameterDocumentation("name", String.class, "String", "the name", true);
		assertEquals("name", parameter.getName());
		assertEquals(String.class, parameter.getType());
		assertEquals("String", parameter.getJSType());
		assertEquals("the name", parameter.getDescription());
		assertEquals(true, parameter.isOptional());
		assertEquals("[pardoc:name=name,type=java.lang.String,desc=the name,opt=true]", parameter.toString());
		assertEquals("[pardoc:name=x,type=N/A,desc=null,opt=false]",
				new ParameterDocumentation("x", null, null, null, false).toString());
	}
}
