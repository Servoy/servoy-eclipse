package com.servoy.eclipse.cypress.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

public class FormSpecGeneratorTest
{
	/**
	 * Builds a FormSpecGenerator.FormMetadata with the given data source and element definitions, bypassing
	 * buildMetadata(Form) so these tests don't need a live Servoy model/Form persist.
	 *
	 * Each element definition is {name, typeName, isWebComponent, isButton, isLabel}.
	 */
	private FormSpecGenerator.FormMetadata buildMetadata(String formName, String dataSource, Object[][] elements)
	{
		FormSpecGenerator.FormMetadata metadata = new FormSpecGenerator.FormMetadata();
		metadata.formName = formName;
		metadata.dataSource = dataSource;
		for (Object[] def : elements)
		{
			FormSpecGenerator.ElementInfo elem = new FormSpecGenerator.ElementInfo();
			elem.name = (String)def[0];
			elem.typeName = (String)def[1];
			elem.isWebComponent = (Boolean)def[2];
			elem.isButton = (Boolean)def[3];
			elem.isLabel = (Boolean)def[4];
			metadata.namedElements.add(elem);
		}
		return metadata;
	}

	private FormSpecGenerator.FormMetadata buildMetadata(String formName, String dataSource)
	{
		return buildMetadata(formName, dataSource, new Object[0][]);
	}

	/** Invokes the legacy fallback content builder with the given (possibly empty) widths. */
	private String invokeGenerateCypressSpecContent(FormSpecGenerator.FormMetadata metadata, java.util.List<Integer> widths)
	{
		return new FormSpecGenerator().generateCypressSpecContent(metadata, widths);
	}

	@Test
	public void testFormSpecGenerator_hasNoArgConstructor() throws NoSuchMethodException
	{
		assertNotNull(FormSpecGenerator.class.getConstructor(), "FormSpecGenerator must have a no-arg constructor");
	}

	@Test
	public void testFormSpecGenerator_canBeInstantiated()
	{
		FormSpecGenerator gen = new FormSpecGenerator();
		assertNotNull(gen, "FormSpecGenerator must be instantiable");
	}

	@Test
	public void testFormSpecGenerator_generateSetupContent_containsSetUp() throws Exception
	{
		FormSpecGenerator.FormMetadata metadata = buildMetadata("testForm", "db:/test/t1");
		String setup = new FormSpecGenerator().generateSetupContent(metadata);

		assertTrue(setup.contains("function spec_setUp()"), "Generated setup must contain spec_setUp function");
	}

	@Test
	public void testFormSpecGenerator_generateSetupContent_containsTearDown() throws Exception
	{
		FormSpecGenerator.FormMetadata metadata = buildMetadata("testForm", "db:/test/t1");
		String setup = new FormSpecGenerator().generateSetupContent(metadata);

		assertTrue(setup.contains("function spec_tearDown()"), "Generated setup must contain spec_tearDown function");
	}

	@Test
	public void testFormSpecGenerator_generateSetupContent_containsUuid() throws Exception
	{
		FormSpecGenerator.FormMetadata metadata = buildMetadata("testForm", null);
		String setup = new FormSpecGenerator().generateSetupContent(metadata);

		assertTrue(setup.contains("@properties={typeid:24,uuid:\""),
			"Generated setup must contain @properties with uuid");
	}

	@Test
	public void testFormSpecGenerator_generateSetupContent_mentionsCypress() throws Exception
	{
		FormSpecGenerator.FormMetadata metadata = buildMetadata("testForm", null);
		String setup = new FormSpecGenerator().generateSetupContent(metadata);

		assertTrue(setup.contains("Cypress"), "Generated setup must mention Cypress");
	}

	// --- Cypress spec content generation tests ---

	@Test
	public void testFormSpecGenerator_generateCypressSpec_noPropertiesAnnotation() throws Exception
	{
		FormSpecGenerator.FormMetadata metadata = buildMetadata("myForm", null, new Object[][] { { "btn1", null, false, true, false } });
		String spec = invokeGenerateCypressSpecContent(metadata, java.util.List.of());

		assertTrue(!spec.contains("@properties"), "Generated spec must NOT contain @properties annotation");
	}

	@Test
	public void testFormSpecGenerator_generateCypressSpec_usesCyVisit() throws Exception
	{
		FormSpecGenerator.FormMetadata metadata = buildMetadata("myForm", null);
		String spec = invokeGenerateCypressSpecContent(metadata, java.util.List.of());

		assertTrue(spec.contains("cy.visit("), "Generated spec must use cy.visit()");
	}

	// SVY-21514: an element with visible=false is not rendered, so the scaffold asserts it is not in the DOM
	@Test
	public void testFormSpecGenerator_generateCypressSpec_hiddenElementIsAssertedNotToExist() throws Exception
	{
		FormSpecGenerator.FormMetadata metadata = buildMetadata("myForm", null,
			new Object[][] { { "shownBtn", null, false, true, false }, { "hiddenBtn", null, false, true, false } });
		metadata.namedElements.get(1).hidden = true;

		String spec = invokeGenerateCypressSpecContent(metadata, java.util.List.of());

		assertTrue(spec.contains("cy.get('[data-cy=\"myForm.shownBtn\"]').should('be.visible');"), spec);
		assertTrue(spec.contains("cy.get('[data-cy=\"myForm.hiddenBtn\"]').should('not.exist');"), spec);
		assertTrue(!spec.contains("myForm.hiddenBtn\"]').should('be.visible')"), "a hidden element must not be asserted visible: " + spec);
		assertTrue(!spec.contains("myForm.hiddenBtn\"]').should('be.visible').and('be.enabled')"),
			"a hidden button must not be in the clickable block: " + spec);
	}

	@Test
	public void testFormSpecGenerator_generateCypressSpec_usesCyGet() throws Exception
	{
		FormSpecGenerator.FormMetadata metadata = buildMetadata("myForm", null, new Object[][] { { "btn1", null, false, true, false } });
		String spec = invokeGenerateCypressSpecContent(metadata, java.util.List.of());

		assertTrue(spec.contains("cy.get('[data-cy=\"myForm.btn1\"]')"),
			"Generated spec must use cy.get() with data-cy selectors");
	}

	@Test
	public void testFormSpecGenerator_generateCypressSpec_beforeEachWaitSelectorIsClosed() throws Exception
	{
		// SVY-21516: the beforeEach wait gate for a form with named elements must emit a
		// valid, correctly-closed CSS attribute selector [data-cy^="<formName>."] (with the
		// closing ]). A missing ] made querySelectorAll throw a SyntaxError, aborting the
		// whole spec before any it() block ran.
		FormSpecGenerator.FormMetadata metadata = buildMetadata("myForm", null, new Object[][] { { "elem1", null, false, false, true } });
		String spec = invokeGenerateCypressSpecContent(metadata, java.util.List.of());

		assertTrue(spec.contains("cy.get('[data-cy^=\"myForm.\"]'"),
			"beforeEach wait selector must be the correctly-closed [data-cy^=\"myForm.\"] attribute selector");
		assertTrue(!spec.contains("cy.get('[data-cy^=\"myForm.\"'"),
			"beforeEach wait selector must NOT contain the malformed selector missing the closing ]");
	}

	@Test
	public void testFormSpecGenerator_generateCypressSpec_usesDescribeAndIt() throws Exception
	{
		FormSpecGenerator.FormMetadata metadata = buildMetadata("myForm", null, new Object[][] { { "lbl1", null, false, false, true } });
		String spec = invokeGenerateCypressSpecContent(metadata, java.util.List.of());

		assertTrue(spec.contains("describe('myForm"), "Generated spec must use describe()");
		assertTrue(spec.contains("it('"), "Generated spec must use it()");
	}

	@Test
	public void testFormSpecGenerator_generateCypressSpec_usesRelativeUrl() throws Exception
	{
		FormSpecGenerator.FormMetadata metadata = buildMetadata("myForm", null);
		String spec = invokeGenerateCypressSpecContent(metadata, java.util.List.of());

		assertTrue(spec.contains("?formpreview=myForm&svy_testmode=true"),
			"Generated spec must use relative URL with formpreview param");
		assertTrue(!spec.contains("http://localhost"), "Generated spec must NOT contain hardcoded localhost URL");
	}

	@Test
	public void testFormSpecGenerator_generateCypressSpec_checksErrorOverlay() throws Exception
	{
		FormSpecGenerator.FormMetadata metadata = buildMetadata("myForm", null, new Object[][] { { "lbl1", null, false, false, true } });
		String spec = invokeGenerateCypressSpecContent(metadata, java.util.List.of());

		assertTrue(spec.contains(".svy-error, .error-overlay"), "Generated spec must check for error overlay");
	}

	@Test
	public void testFormSpecGenerator_generateCypressSpec_buttonsUseBeEnabled() throws Exception
	{
		FormSpecGenerator.FormMetadata metadata = buildMetadata("myForm", null,
			new Object[][] { { "btn_save", null, false, true, false } });
		String spec = invokeGenerateCypressSpecContent(metadata, java.util.List.of());

		assertTrue(spec.contains("buttons are clickable"), "Generated spec must have buttons are clickable test");
		assertTrue(spec.contains("'be.enabled'"), "Generated spec must check button is enabled");
	}

	// --- SVY-21619: legacy fallback measurement reporting ---

	@Test
	public void testFormSpecGenerator_legacyFallback_hasAlwaysOnMeasureContainer() throws Exception
	{
		// The legacy (model == null) content builder must emit exactly one always-on default-viewport
		// measureContainer call and no responsive block when no widths are supplied.
		FormSpecGenerator.FormMetadata metadata = buildMetadata("myForm", null, new Object[][] { { "lbl1", null, false, false, true } });
		String spec = invokeGenerateCypressSpecContent(metadata, java.util.List.of());

		assertEquals(1, spec.lines().filter(l -> l.equals("    cy.measureContainer('.svy-form');")).count(),
			"legacy fallback must emit exactly one always-on measureContainer: " + spec);
		assertTrue(!spec.contains("cy.measureAtViewport"), "no responsive block without widths");
		assertTrue(!spec.contains("responds at"), "no responsive it(...) without widths");
	}

	@Test
	public void testFormSpecGenerator_legacyFallback_emitsOneBlockPerWidthInOrder() throws Exception
	{
		FormSpecGenerator.FormMetadata metadata = buildMetadata("myForm", null, new Object[][] { { "lbl1", null, false, false, true } });
		String spec = invokeGenerateCypressSpecContent(metadata, java.util.List.of(375, 1024));

		assertTrue(spec.contains("  it('responds at 375px', () => {"), "375 responsive block present");
		assertTrue(spec.contains("    cy.measureAtViewport('.svy-form', 375, 1080);"), "375 measureAtViewport call present");
		assertTrue(spec.contains("  it('responds at 1024px', () => {"), "1024 responsive block present");
		assertTrue(spec.contains("    cy.measureAtViewport('.svy-form', 1024, 1080);"), "1024 measureAtViewport call present");
		assertTrue(spec.indexOf("375, 1080") < spec.indexOf("1024, 1080"), "375 must be emitted before 1024");
		assertEquals(1, spec.lines().filter(l -> l.equals("    cy.measureContainer('.svy-form');")).count(),
			"the always-on measureContainer is still emitted alongside the responsive blocks");
	}

	@Test
	public void testFormSpecGenerator_legacyFallback_nullWidthsBehaveLikeNoWidths() throws Exception
	{
		FormSpecGenerator.FormMetadata metadata = buildMetadata("myForm", null, new Object[][] { { "btn1", null, false, true, false } });

		String withNull = invokeGenerateCypressSpecContent(metadata, null);

		assertEquals(invokeGenerateCypressSpecContent(metadata, java.util.List.of()), withNull,
			"a null widths list must be treated as empty, not throw");
		assertTrue(!withNull.contains("cy.measureAtViewport"), "no responsive block for null widths");
	}

}
