package com.servoy.eclipse.cypress.services;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.cypress.services.FormSpecModel.Element;
import com.servoy.eclipse.cypress.services.FormSpecModel.Kind;

class FormSpecGeneratorModelTest
{
	private static FormSpecModel modelFor(String formName)
	{
		return new FormSpecModel(formName, List.of(new Element("btn", "bootstrapcomponents-button", Kind.CONTROL, false, List.of())));
	}

	@Nested
	class ModelOverload
	{
		@Test
		@DisplayName("a model for another form is rejected before the workspace is touched")
		void modelNameMismatch_returnsErrorBeforeWorkspaceAccess()
		{
			assertEquals("Error: Model is for form 'b' but spec was requested for form 'a'", new FormSpecGenerator().generateSpec("a", modelFor("b")));
		}

		@Test
		@DisplayName("the mismatch check is case sensitive")
		void modelNameMismatch_isCaseSensitive()
		{
			assertEquals("Error: Model is for form 'Orders' but spec was requested for form 'orders'",
				new FormSpecGenerator().generateSpec("orders", modelFor("Orders")));
		}
	}

	/**
	 * Characterisation of the unchanged legacy path (spec 4, step 1, item 2): the exact output of {@code generateCypressSpecContent} for
	 * a fixed {@code FormMetadata}. The model path must not alter it. The metadata is built directly (FormSpecGenerator.FormMetadata is package-private) because since SVY-21514
	 * it is read from the {@code Form} persist by {@code buildMetadata(Form)}, which needs a live Servoy model.
	 */
	@Nested
	class LegacyCharacterisation
	{
		/** {name, typeName, isWebComponent, isButton, isLabel} */
		private final Object[][] ELEMENTS = { { "btn_save", null, false, true, false }, { "lbl_title", null, false, false, true },
			{ "txt_name", "bootstrapcomponents-textbox", true, false, false } };

		private String legacyContent(Object[][] elements, String formName, String solutionName)
		{
			FormSpecGenerator.FormMetadata metadata = new FormSpecGenerator.FormMetadata();
			metadata.formName = formName;
			metadata.solutionName = solutionName;
			metadata.dataSource = "db:/servoy_test/orders";
			for (Object[] def : elements)
			{
				FormSpecGenerator.ElementInfo element = new FormSpecGenerator.ElementInfo();
				element.name = (String)def[0];
				element.typeName = (String)def[1];
				element.isWebComponent = (Boolean)def[2];
				element.isButton = (Boolean)def[3];
				element.isLabel = (Boolean)def[4];
				metadata.namedElements.add(element);
			}
			// SVY-21619: generateCypressSpecContent takes the parsed viewport widths as a second argument.
			return new FormSpecGenerator().generateCypressSpecContent(metadata, java.util.List.of());
		}

		@Test
		@DisplayName("the legacy generator output for fixed form metadata is byte for byte the visibility-only spec")
		void legacyOutput_isUnchanged() throws Exception
		{
			String expected = String.join("\n", "describe('orderForm', () => {", "", "  beforeEach(() => {",
				"    cy.visit('solution/mySolution/index.html?formpreview=orderForm&svy_testmode=true');",
				"    cy.get('[data-cy^=\"orderForm.\"]', { timeout: 30000 }).should('exist');", "  });", "",
				"  it('loads without errors and all elements are visible', () => {",
				"    cy.get('.svy-error, .error-overlay').should('not.exist');",
				"    cy.get('[data-cy=\"orderForm.btn_save\"]').should('be.visible');",
				"    cy.get('[data-cy=\"orderForm.lbl_title\"]').should('be.visible');",
				"    cy.get('[data-cy=\"orderForm.txt_name\"]').should('be.visible');", "    cy.measureContainer('.svy-form');", "  });", "",
				"  it('buttons are clickable', () => {",
				"    cy.get('[data-cy=\"orderForm.btn_save\"]').should('be.visible').and('be.enabled');", "  });", "", "});") + "\n";

			assertEquals(expected, legacyContent(ELEMENTS, "orderForm", "mySolution"));
		}

		@Test
		@DisplayName("the legacy generator output for a form without elements waits on .svy-form")
		void legacyOutput_emptyForm() throws Exception
		{
			String expected = String.join("\n", "describe('emptyForm', () => {", "", "  beforeEach(() => {",
				"    cy.visit('solution/mySolution/index.html?formpreview=emptyForm&svy_testmode=true');",
				"    cy.get('.svy-form', { timeout: 30000 }).should('exist');", "  });", "",
				"  it('loads without errors and all elements are visible', () => {",
				"    cy.get('.svy-error, .error-overlay').should('not.exist');", "    cy.measureContainer('.svy-form');", "  });", "", "});") + "\n";

			assertAll(() -> assertEquals(expected, legacyContent(new Object[0][], "emptyForm", "mySolution")));
		}
	}
}
