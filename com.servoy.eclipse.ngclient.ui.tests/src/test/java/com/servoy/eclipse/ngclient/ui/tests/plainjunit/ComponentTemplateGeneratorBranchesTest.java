package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.sablo.InMemPackageReader;
import org.sablo.specification.Package.IPackageReader;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebObjectSpecification;

import com.servoy.eclipse.model.war.exporter.ITiNGExportModel;
import com.servoy.eclipse.ngclient.ui.ComponentTemplateGenerator;
import com.servoy.j2db.server.ngclient.DefaultComponentPropertiesProvider;
import com.servoy.j2db.server.ngclient.property.types.Types;
import com.servoy.j2db.util.Pair;

class ComponentTemplateGeneratorBranchesTest {
	private static final String NPM_MANIFEST = "Manifest-Version: 1.0\nBundle-Name: Pkg\nNPM-PackageName: @test/pkg\n";

	private static String spec(String name, String model, String handlers, String types) {
		return "{\n  \"name\": \"" + name + "\",\n  \"displayName\": \"" + name + "\",\n  \"version\": 1,\n"
				+ "  \"definition\": \"x.js\",\n  \"libraries\": [],\n"
				+ (types == null ? "" : "  \"types\": " + types + ",\n") + "  \"model\": " + model
				+ ",\n  \"handlers\": " + handlers + ",\n  \"api\": {}\n}";
	}

	private static IPackageReader reader(String packageName, String manifestHeaders, String... nameAndSpec) {
		StringBuilder manifest = new StringBuilder(manifestHeaders);
		Map<String, String> files = new HashMap<>();
		for (int i = 0; i < nameAndSpec.length; i += 2) {
			String file = nameAndSpec[i] + "/" + nameAndSpec[i] + ".spec";
			manifest.append("\nName: ").append(file).append("\nWeb-Component: True\n");
			files.put(file, nameAndSpec[i + 1]);
		}
		return new InMemPackageReader(manifest.toString(), files) {
			@Override
			public String getName() {
				return packageName;
			}

			@Override
			public String getPackageName() {
				return packageName;
			}
		};
	}

	@BeforeAll
	static void setUp() {
		Types.getTypesInstance().registerTypes();

		IPackageReader defaults = reader("servoydefault", NPM_MANIFEST, "tabpanel",
				spec("servoydefault-tabpanel",
						"{ \"plain\": { \"type\": \"string\", \"pushToServer\": \"allow\" },"
								+ " \"fs\": { \"type\": \"foundset\", \"pushToServer\": \"allow\" },"
								+ " \"vl\": { \"type\": \"valuelist\", \"pushToServer\": \"allow\" },"
								+ " \"attributes\": { \"type\": \"object\" } }",
						"{ \"onPublic\": {}, \"onAnother\": {}, \"onPrivate\": { \"private\": true } }", null),
				"formholder", spec("servoydefault-formholder", "{ \"myForm\": \"form\" }", "{}", null), "customholder",
				spec("servoydefault-customholder", "{ \"items\": \"cust[]\" }", "{}",
						"{ \"cust\": { \"frm\": \"form\", \"label\": \"string\" } }"));
		IPackageReader legacy = reader("legacypkg", "Manifest-Version: 1.0\nBundle-Name: Legacy\n", "old",
				spec("legacypkg-old", "{ \"text\": \"string\" }", "{}", null));
		IPackageReader entry = reader("entrypkg",
				"Manifest-Version: 1.0\nBundle-Name: Entry\nEntry-Point: projects/entry\n", "comp",
				spec("entrypkg-comp", "{ \"text\": \"string\" }", "{}", null));
		IPackageReader module = reader("ng2pkg", "Manifest-Version: 1.0\nBundle-Name: Module\nNG2-Module: Ng2Module\n",
				"comp", spec("ng2pkg-comp", "{ \"text\": \"string\" }", "{}", null));

		WebComponentSpecProvider.init(new IPackageReader[] { defaults, legacy, entry, module },
				DefaultComponentPropertiesProvider.instance);
	}

	@AfterAll
	static void tearDown() {
		WebComponentSpecProvider.disposeInstance();
	}

	private static String templateOf(String template, String specName) {
		int start = template.indexOf("<" + specName + " ");
		int end = template.indexOf("</" + specName + ">");
		assertTrue(start >= 0 && end > start, "template of " + specName + " not generated: " + template);
		return template.substring(start, end);
	}

	@Test
	void tablessPanelAndAccordionAreGeneratedNextToTheTabPanel() {
		String template = new ComponentTemplateGenerator().generateHTMLTemplate(null).getLeft().toString();

		assertAll(() -> assertTrue(template.contains("<ng-template #servoydefaultTabpanel")),
				() -> assertTrue(template.contains("<ng-template #servoydefaultTablesspanel")),
				() -> assertTrue(template.contains("<ng-template #servoydefaultAccordion")),
				() -> assertTrue(template.contains("<servoydefault-tablesspanel ")),
				() -> assertTrue(template.contains("<servoydefault-accordion ")));
	}

	@Test
	void pushToServerPropertiesGetAChangeEmitterExceptTheSelfHandlingTypes() {
		String tabpanel = templateOf(new ComponentTemplateGenerator().generateHTMLTemplate(null).getLeft().toString(),
				"servoydefault-tabpanel");

		assertAll(
				() -> assertTrue(tabpanel.contains("(plainChange)=\"callback.datachange(state,'plain',$event)\""),
						tabpanel),
				() -> assertTrue(tabpanel.contains("[fs]=\"state.model.fs\""), tabpanel),
				() -> assertFalse(tabpanel.contains("(fsChange)"), tabpanel),
				() -> assertTrue(tabpanel.contains("[vl]=\"state.model.vl\""), tabpanel),
				() -> assertFalse(tabpanel.contains("(vlChange)"), tabpanel));
	}

	@Test
	void attributesPropertyIsBoundAsServoyAttributes() {
		String tabpanel = templateOf(new ComponentTemplateGenerator().generateHTMLTemplate(null).getLeft().toString(),
				"servoydefault-tabpanel");
		assertTrue(tabpanel.contains("[servoyAttributes]=\"state.model.servoyAttributes\""), tabpanel);
	}

	@Test
	void publicHandlersAreBoundAndPrivateOnesAreNot() {
		String tabpanel = templateOf(new ComponentTemplateGenerator().generateHTMLTemplate(null).getLeft().toString(),
				"servoydefault-tabpanel");

		assertAll(() -> assertTrue(tabpanel.contains("[onPublic]=\"callback.getHandler(state,'onPublic')\""), tabpanel),
				() -> assertTrue(tabpanel.contains("[onAnother]=\"callback.getHandler(state,'onAnother')\""), tabpanel),
				() -> assertFalse(tabpanel.contains("onPrivate"), tabpanel));
	}

	@Test
	void onlyPackagesWithAnNgMarkerAreGenerated() {
		String template = new ComponentTemplateGenerator().generateHTMLTemplate(null).getLeft().toString();

		assertAll(() -> assertTrue(template.contains("<ng-template #entrypkgComp")),
				() -> assertTrue(template.contains("<ng-template #ng2pkgComp")),
				() -> assertFalse(template.contains("legacypkg"), "a package without NPM name, module or entry point"));
	}

	@Test
	void exportModelRestrictsTheGeneratedComponents() {
		ITiNGExportModel model = mock(ITiNGExportModel.class);
		when(model.getAllExportedComponents()).thenReturn(Set.of("servoydefault-formholder"));

		String template = new ComponentTemplateGenerator().generateHTMLTemplate(model).getLeft().toString();

		assertAll(() -> assertTrue(template.contains("<ng-template #servoydefaultFormholder")),
				() -> assertFalse(template.contains("servoydefaultTabpanel")),
				() -> assertFalse(template.contains("entrypkgComp")));
	}

	@Test
	void specsOfAnUnknownPackageAreGenerated() {
		WebObjectSpecification[] specs = WebComponentSpecProvider.getSpecProviderState()
				.getAllWebObjectSpecifications();

		Pair<StringBuilder, StringBuilder> result = new ComponentTemplateGenerator().generateHTMLTemplate(specs,
				Map.of(), null);

		assertTrue(result.getLeft().toString().contains("<ng-template #legacypkgOld"), result.getLeft().toString());
	}

	@Test
	void formPropertyEmbedsASvyFormTemplateForTheRuntimeAndASvyFormtemplateForTheFormTemplateCopy() {
		ComponentTemplateGenerator generator = new ComponentTemplateGenerator();
		String runtime = templateOf(generator.generateHTMLTemplate(null, false).getLeft().toString(),
				"servoydefault-formholder");
		String formTemplate = templateOf(generator.generateHTMLTemplate(null, true).getLeft().toString(),
				"servoydefault-formholder");

		assertAll(
				() -> assertTrue(
						runtime.contains("<svy-form *ngIf=\"isFormAvailable(name)\" [name]=\"name\">"), runtime),
				() -> assertFalse(runtime.contains("svy-formtemplate"), runtime),
				() -> assertTrue(
						formTemplate.contains("<svy-formtemplate *ngIf=\"isFormAvailable(name)\" [name]=\"name\">"),
						formTemplate),
				() -> assertFalse(formTemplate.contains("<svy-form "), formTemplate));
	}

	@Test
	void formPropertyOfACustomTypeEmbedsTheFormTemplateToo() {
		ComponentTemplateGenerator generator = new ComponentTemplateGenerator();
		String runtime = templateOf(generator.generateHTMLTemplate(null, false).getLeft().toString(),
				"servoydefault-customholder");
		String formTemplate = templateOf(generator.generateHTMLTemplate(null, true).getLeft().toString(),
				"servoydefault-customholder");

		assertAll(() -> assertTrue(runtime.contains("<svy-form *ngIf"), runtime),
				() -> assertTrue(formTemplate.contains("<svy-formtemplate *ngIf"), formTemplate));
	}

	@Test
	void componentWithoutFormPropertiesEmbedsNoFormTemplate() {
		String comp = templateOf(new ComponentTemplateGenerator().generateHTMLTemplate(null).getLeft().toString(),
				"entrypkg-comp");
		assertFalse(comp.contains("svy-form"), comp);
	}
}
