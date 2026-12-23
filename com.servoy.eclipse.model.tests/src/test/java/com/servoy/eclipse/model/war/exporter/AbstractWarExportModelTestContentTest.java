/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2026 Servoy BV

 This program is free software; you can redistribute it and/or modify it under
 the terms of the GNU Affero General Public License as published by the Free
 Software Foundation; either version 3 of the License, or (at your option) any
 later version.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License for more details.

 You should have received a copy of the GNU Affero General Public License along
 with this program; if not, see http://www.gnu.org/licenses or write to the Free
 Software Foundation,Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301
 */

package com.servoy.eclipse.model.war.exporter;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.sablo.specification.PackageSpecification;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebObjectSpecification;
import org.sablo.specification.WebServiceSpecProvider;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IRootObject;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.Pair;

/**
 * SVY-21490: the scan of {@link AbstractWarExportModel} for the components and
 * services a solution uses skips test forms and test scopes (test content is
 * not exported), and still scans the production forms and scopes. The flattened
 * solution, the workspace, the spec providers and the serializer paths are
 * mocks; which script files are read is recorded from the workspace root.
 */
class AbstractWarExportModelTestContentTest {
	private final List<MockedStatic<?>> statics = new ArrayList<>();
	private final List<String> readScripts = new ArrayList<>();
	private IServoyModel servoyModel;
	private FlattenedSolution flattened;
	private Solution solution;

	@BeforeEach
	void setUp() {
		servoyModel = ModelTestAccess.installMockServoyModel();
		ModelTestAccess.installMockApplicationServer();
		SpecProviderState componentsState = mock(SpecProviderState.class);
		SpecProviderState servicesState = mock(SpecProviderState.class);
		MockedStatic<WebComponentSpecProvider> components = Mockito.mockStatic(WebComponentSpecProvider.class);
		components.when(WebComponentSpecProvider::getSpecProviderState).thenReturn(componentsState);
		statics.add(components);
		MockedStatic<WebServiceSpecProvider> services = Mockito.mockStatic(WebServiceSpecProvider.class);
		services.when(WebServiceSpecProvider::getSpecProviderState).thenReturn(servicesState);
		statics.add(services);
		PackageSpecification<WebObjectSpecification> servoyServices = mock(PackageSpecification.class);
		when(servoyServices.getSpecifications()).thenReturn(Map.of());
		Map<String, PackageSpecification<WebObjectSpecification>> byPackage = new LinkedHashMap<>();
		byPackage.put("servoyservices", servoyServices);
		when(servicesState.getWebObjectSpecifications()).thenReturn(byPackage);

		flattened = mock(FlattenedSolution.class);
		when(servoyModel.getFlattenedSolution()).thenReturn(flattened);
		solution = mock(Solution.class);
		when(solution.getName()).thenReturn("sol");

		MockedStatic<SolutionSerializer> serializer = Mockito.mockStatic(SolutionSerializer.class);
		serializer.when(() -> SolutionSerializer.getRelativePath(any(), Mockito.anyBoolean()))
				.thenAnswer(invocation -> {
					IPersist persist = invocation.getArgument(0);
					return persist instanceof Form ? "sol/forms/" : "sol/";
				});
		statics.add(serializer);
		// the script files do not exist: only which ones are asked for is recorded
		IWorkspaceRoot root = mock(IWorkspaceRoot.class);
		when(root.getFile(any(IPath.class))).thenAnswer(invocation -> {
			readScripts.add(invocation.getArgument(0).toString());
			return mock(IFile.class);
		});
		IWorkspace workspace = mock(IWorkspace.class);
		when(workspace.getRoot()).thenReturn(root);
		MockedStatic<ResourcesPlugin> resources = Mockito.mockStatic(ResourcesPlugin.class);
		resources.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);
		statics.add(resources);
	}

	@AfterEach
	void tearDown() {
		for (MockedStatic<?> s : statics) {
			s.close();
		}
		ModelTestAccess.reset();
	}

	private static Form form(String name, String navigator, boolean test) {
		Form form = mock(Form.class);
		when(form.getName()).thenReturn(name);
		when(form.getNavigatorID()).thenReturn(navigator);
		when(form.getAllObjects()).thenReturn(Collections.emptyIterator());
		doReturn(test ? Boolean.TRUE : null).when(form).getRuntimeProperty(Form.TEST_FORM);
		return form;
	}

	private void scopes(String[] testScopes, String... names) {
		doReturn(testScopes).when(solution).getRuntimeProperty(Solution.TEST_SCOPE_NAMES);
		List<Pair<String, IRootObject>> all = new ArrayList<>();
		for (String name : names) {
			all.add(new Pair<String, IRootObject>(name, solution));
		}
		when(flattened.getAllScopes()).thenReturn(all);
	}

	@Test
	@DisplayName("test forms and test scopes are not scanned, production forms and scopes are")
	void testContentIsSkipped() {
		Form production = form("orders", Form.NAVIGATOR_NONE, false);
		Form test = form("tf", Form.NAVIGATOR_DEFAULT, true);
		when(flattened.getForms(false)).thenReturn(List.of(production, test).iterator());
		scopes(new String[] { "x" }, "globals", "x");
		TestWarExportModel model = new TestWarExportModel();

		model.searchComponentsAndServices();

		assertAll(() -> assertEquals(List.of("sol/forms/orders.js", "sol/globals.js"), readScripts),
				() -> assertFalse(model.abstractComponentsNeededUnderTheHood().contains("servoycore-navigator"),
						"only the test form has the default navigator, so the navigator is not needed"),
				() -> assertTrue(model.abstractComponentsNeededUnderTheHood().contains("servoycore-errorbean")));
	}

	@Test
	@DisplayName("without test markers every form and scope is scanned, as before")
	void withoutTestMarkers() {
		Form first = form("orders", Form.NAVIGATOR_NONE, false);
		Form second = form("tf", Form.NAVIGATOR_DEFAULT, false);
		when(flattened.getForms(false)).thenReturn(List.of(first, second).iterator());
		scopes(null, "globals", "x");
		TestWarExportModel model = new TestWarExportModel();

		model.searchComponentsAndServices();

		assertAll(
				() -> assertEquals(List.of("sol/forms/orders.js", "sol/forms/tf.js", "sol/globals.js", "sol/x.js"),
						readScripts),
				() -> assertTrue(model.abstractComponentsNeededUnderTheHood().contains("servoycore-navigator")));
	}
}
