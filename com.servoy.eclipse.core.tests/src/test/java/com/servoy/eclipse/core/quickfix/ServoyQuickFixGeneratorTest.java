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
package com.servoy.eclipse.core.quickfix;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IMarker;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Status;
import org.eclipse.ui.IMarkerResolution;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.mockito.stubbing.Answer;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.core.quickfix.dbi.DBIQuickFixCreateColumnInDB;
import com.servoy.eclipse.core.quickfix.dbi.DBIQuickFixDeleteInfoForColumn;
import com.servoy.eclipse.core.quickfix.security.DiscardExistingSecurityInfo;
import com.servoy.eclipse.core.quickfix.security.RemoveSomeOfDuplicateUsers;
import com.servoy.eclipse.core.quickfix.security.RenameSomeDuplicateUsers;
import com.servoy.eclipse.core.tests.utils.CoreTestSolution;
import com.servoy.eclipse.model.builder.ServoyBuilder;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.eclipse.model.repository.DataModelManager.TableDifference;
import com.servoy.eclipse.model.repository.WorkspaceUserManager;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IValidateName;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.Portal;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.SolutionMetaData;
import com.servoy.j2db.persistence.TableNode;
import com.servoy.j2db.util.PersistIdentifier;
import com.servoy.j2db.util.UUID;

/**
 * Which quick fixes ServoyQuickFixGenerator offers for each Servoy marker type, read from the attributes of a mocked marker
 * on a real in-memory solution, and what the simple fixes do to that solution.
 */
class ServoyQuickFixGeneratorTest
{
	private static final String SOLUTION = "main";
	private static final IValidateName NO_CHECK = (name, skip, context, sqlRelated) -> {
	};

	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
	private final ServoyProject project = mock(ServoyProject.class);
	private final ServoyQuickFixGenerator generator = new ServoyQuickFixGenerator();
	private Solution solution;
	private Form form;

	@BeforeEach
	void setUp() throws Exception
	{
		solution = CoreTestSolution.newSolution(SOLUTION);
		form = solution.createNewForm(NO_CHECK, null, "orders", null, false, new Dimension(300, 200));
		ServoyModelManager.setModelForTests(model);
		when(model.getServoyProject(SOLUTION)).thenReturn(project);
		when(project.getSolution()).thenReturn(solution);
		when(project.getEditingSolution()).thenReturn(solution);
		when(Boolean.valueOf(project.isSolutionLoaded())).thenReturn(Boolean.TRUE);
		when(project.getEditingFlattenedSolution()).thenReturn(CoreTestSolution.flattened(solution));
		doCallRealMethod().when(project).getEditingPersist(any(UUID.class));
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
	}

	/** a marker of the given type whose attributes come from the map (the default value of the call otherwise) */
	private static IMarker marker(String type, Map<String, Object> attributes)
	{
		Answer<Object> answer = invocation -> {
			switch (invocation.getMethod().getName())
			{
				case "getType" :
					return type;
				case "exists" :
					return Boolean.TRUE;
				case "getAttribute" :
					Object value = attributes.get(invocation.getArgument(0));
					if (invocation.getArguments().length == 2 && value == null) return invocation.getArgument(1);
					return value;
				default :
					return Mockito.RETURNS_DEFAULTS.answer(invocation);
			}
		};
		return mock(IMarker.class, answer);
	}

	private static Map<String, Object> attributes(Object... keysAndValues)
	{
		Map<String, Object> map = new HashMap<>();
		for (int i = 0; i < keysAndValues.length; i += 2)
		{
			map.put((String)keysAndValues[i], keysAndValues[i + 1]);
		}
		return map;
	}

	private IMarkerResolution[] fixes(String type, Object... keysAndValues)
	{
		return generator.getResolutions(marker(type, attributes(keysAndValues)));
	}

	private static List<Class< ? >> classes(IMarkerResolution[] fixes)
	{
		return Arrays.stream(fixes).<Class< ? >> map(Object::getClass).toList();
	}

	private static List<String> labels(IMarkerResolution[] fixes)
	{
		return Arrays.stream(fixes).map(IMarkerResolution::getLabel).toList();
	}

	@Test
	void anUnknownMarkerTypeHasNoFixes()
	{
		assertEquals(0, fixes("org.eclipse.core.resources.problemmarker").length);
	}

	@Test
	void aMarkerWhoseTypeCannotBeReadHasNoFixes() throws CoreException
	{
		IMarker marker = mock(IMarker.class);
		when(marker.getType()).thenThrow(new CoreException(Status.CANCEL_STATUS));

		assertEquals(0, generator.getResolutions(marker).length);
	}

	@Test
	void moreThanOneResourcesProjectOffersTheThreeResourcesProjectFixes()
	{
		assertEquals(List.of(MultipleResourcesMarkerQuickFix.class, NoResourcesMarkerQuickFix.class, ChangeResourcesProjectQuickFix.class),
			classes(fixes(ServoyBuilder.MULTIPLE_RESOURCES_PROJECTS_MARKER_TYPE)));
	}

	@Test
	void aSecurityMarkerOffersTheTextEditorAndTheFixesForItsProblemType()
	{
		IMarkerResolution[] fixes = fixes(ServoyBuilder.USER_SECURITY_MARKER_TYPE, WorkspaceUserManager.MARKER_ATTRIBUTE_TYPE,
			Integer.valueOf(WorkspaceUserManager.SecurityReadException.DUPLICATE_USER_NAME));

		assertEquals(List.of(OpenUsingEditor.class, RenameSomeDuplicateUsers.class, RemoveSomeOfDuplicateUsers.class, DiscardExistingSecurityInfo.class),
			classes(fixes));
		assertEquals("Open file in text editor in order to manually fix the problem.", fixes[0].getLabel());
		assertSame(RenameSomeDuplicateUsers.getInstance(), fixes[1]);
	}

	@Test
	void aDatabaseInformationMarkerOffersTheFixesForItsDifference()
	{
		DataModelManager dmm = mock(DataModelManager.class);
		when(model.getDataModelManager()).thenReturn(dmm);
		TableDifference difference = mock(TableDifference.class);
		when(Integer.valueOf(difference.getType())).thenReturn(Integer.valueOf(TableDifference.COLUMN_MISSING_FROM_DB));
		when(dmm.getColumnDifference("example_data", "orders", "gone")).thenReturn(difference);

		IMarkerResolution[] fixes = fixes(ServoyBuilder.DATABASE_INFORMATION_MARKER_TYPE, TableDifference.ATTRIBUTE_SERVERNAME, "example_data",
			TableDifference.ATTRIBUTE_TABLENAME, "orders", TableDifference.ATTRIBUTE_COLUMNNAME, "gone");

		assertEquals(List.of(DBIQuickFixCreateColumnInDB.getInstance(), DBIQuickFixDeleteInfoForColumn.getInstance()), Arrays.asList(fixes));
	}

	@Test
	void aValuelistMarkerWithoutAPersistOpensTheValuelistEditorWithTheDefaultLabel()
	{
		IMarkerResolution[] fixes = fixes(ServoyBuilder.PROJECT_VALUELIST_MARKER_TYPE);

		assertInstanceOf(OpenUsingEditor.class, fixes[0]);
		assertEquals("Open file in editor in order to manually fix the problem.", fixes[0].getLabel());
	}

	@Test
	void anOrphanOrBadStructureElementCanBeDeleted()
	{
		String uuid = UUID.randomUUID().toString();

		assertEquals(List.of("Delete orders."),
			labels(fixes(ServoyBuilder.INVALID_TABLE_NODE_PROBLEM, "Name", "orders", "SolutionName", SOLUTION, "Uuid", uuid)));
		assertEquals(List.of("Delete orders."),
			labels(fixes(ServoyBuilder.ELEMENT_EXTENDS_DELETED_ELEMENT_TYPE, "Name", "orders", "SolutionName", SOLUTION, "Uuid", uuid)));
		assertEquals(List.of("Delete invalid element: " + uuid + "."),
			labels(fixes(ServoyBuilder.BAD_STRUCTURE_MARKER_TYPE, "SolutionName", SOLUTION, "Uuid", uuid)));
		assertEquals(0, fixes(ServoyBuilder.INVALID_TABLE_NODE_PROBLEM, "Name", "orders").length);
		assertEquals(0, fixes(ServoyBuilder.BAD_STRUCTURE_MARKER_TYPE, "SolutionName", SOLUTION).length);
	}

	@Test
	void theFixesThatOnlyNeedTheMarkerAttributesHaveTheirLabel()
	{
		String uuid = UUID.randomUUID().toString();

		assertEquals(List.of("Remove 'mod' as module of 'main'."),
			labels(fixes(ServoyBuilder.MISSING_MODULES_MARKER_TYPE, "moduleName", "mod", "solutionName", SOLUTION)));
		assertEquals(List.of("Apply event template to javascript method."),
			labels(fixes(ServoyBuilder.EVENT_METHOD_MARKER_TYPE, "SolutionName", SOLUTION, "Uuid", uuid, "EventName", "onAction")));
		assertEquals(List.of("Apply element dataprovider relation(s) to portal relationName.", "Apply portal relation name to element."),
			labels(fixes(ServoyBuilder.PORTAL_DIFFERENT_RELATION_NAME_MARKER_TYPE, "SolutionName", SOLUTION, "Uuid", uuid)));
		assertEquals(List.of("The quick fix will hide the table: orders"),
			labels(fixes(ServoyBuilder.INVALID_TABLE_NO_PRIMARY_KEY_TYPE, "serverName", "example_data", "tableName", "orders")));
		assertEquals(List.of(DeleteObsoletePartitionDbiQuickFix.class), classes(fixes(ServoyBuilder.OBSOLETE_PARTITION_DBI_TYPE)));
		assertEquals(List.of(OpenMissingProjectReferenceQuickFix.class, DeleteMissingProjectReferenceQuickFix.class),
			classes(fixes(ServoyBuilder.MISSING_PROJECT_REFERENCE)));
	}

	@Test
	void fixesThatNeedAttributesAreNotOfferedWithoutThem()
	{
		assertEquals(0, fixes(ServoyBuilder.EVENT_METHOD_MARKER_TYPE, "SolutionName", SOLUTION).length);
		assertEquals(0, fixes(ServoyBuilder.PORTAL_DIFFERENT_RELATION_NAME_MARKER_TYPE).length);
		assertEquals(0, fixes(ServoyBuilder.INVALID_TABLE_NO_PRIMARY_KEY_TYPE, "serverName", "example_data").length);
		assertEquals(0, fixes(ServoyBuilder.DUPLICATE_NAME_MARKER_TYPE, "Uuid", UUID.randomUUID().toString()).length);
		assertEquals(0, fixes(ServoyBuilder.MISPLACED_MODULES_MARKER_TYPE).length);
		assertEquals(0, fixes(ServoyBuilder.LABEL_FOR_ELEMENT_NOT_FOUND_MARKER_TYPE, "SolutionName", SOLUTION).length);
		assertEquals(0, fixes(ServoyBuilder.DUPLICATE_UUID, "Uuid", UUID.randomUUID().toString()).length);
	}

	@Test
	void aDuplicateNameCanBeRenamed()
	{
		IMarkerResolution[] fixes = fixes(ServoyBuilder.DUPLICATE_NAME_MARKER_TYPE, "SolutionName", SOLUTION, "Uuid", form.getUUID().toString());

		assertEquals(List.of("Rename element 'orders' from solution 'main'."), labels(fixes));
	}

	@Test
	void aMissingServerCanBeAddedOrTheElementUsingItDeleted()
	{
		IMarkerResolution[] fixes = fixes(ServoyBuilder.MISSING_SERVER, "missingServer", "example_data", "SolutionName", SOLUTION, "Uuid",
			form.getUUID().toString());

		assertEquals(List.of("Add/edit server 'example_data'.", "Delete persist 'orders'."), labels(fixes));
		when(Boolean.valueOf(project.isSolutionLoaded())).thenReturn(Boolean.FALSE);
		assertEquals(0, fixes(ServoyBuilder.MISSING_SERVER, "missingServer", "example_data", "SolutionName", SOLUTION, "Uuid",
			form.getUUID().toString()).length);
	}

	@Test
	void anObsoleteElementOrADuplicatePartCanBeDeleted()
	{
		String uuid = form.getUUID().toString();

		assertEquals(List.of("Delete persist 'orders'."), labels(fixes(ServoyBuilder.OBSOLETE_ELEMENT, "SolutionName", SOLUTION, "Uuid", uuid)));
		assertEquals(List.of(DeletePersistQuickFix.class),
			classes(fixes(ServoyBuilder.FORM_DUPLICATE_PART_MARKER_TYPE, "SolutionName", SOLUTION, "Uuid", uuid)));
	}

	@Test
	void anOverrideInTheWrongParentCanBeMoved() throws Exception
	{
		LayoutContainer container = form.createNewLayoutContainer();
		GraphicalComponent label = container.createNewGraphicalComponent(new java.awt.Point(0, 0));
		label.setName("lbl");

		IMarkerResolution[] fixes = fixes(ServoyBuilder.WRONG_OVERRIDE_PARENT, "SolutionName", SOLUTION, "Uuid", label.getUUID().toString());

		assertEquals(List.of("Move overriden element: 'lbl' to correct parent."), labels(fixes));
	}

	@Test
	void movingAnOverridePutsItDirectlyInTheForm() throws Exception
	{
		LayoutContainer container = form.createNewLayoutContainer();
		GraphicalComponent override = container.createNewGraphicalComponent(new java.awt.Point(0, 0));
		override.setExtendsID(UUID.randomUUID().toString());
		GraphicalComponent notAnOverride = container.createNewGraphicalComponent(new java.awt.Point(0, 0));

		new MoveElementOverride(override, project).run(null);
		new MoveElementOverride(notAnOverride, project).run(null);

		assertSame(form, override.getParent());
		assertSame(container, notAnOverride.getParent());
		verify(project).saveEditingSolutionNodes(new IPersist[] { form }, true);
	}

	@Test
	void aMobileSolutionAmongTheModulesCanChangeItsType()
	{
		IMarkerResolution[] mobile = fixes(ServoyBuilder.MISPLACED_MODULES_MARKER_TYPE, "SolutionName", SOLUTION, "SolutionType",
			Integer.valueOf(SolutionMetaData.MOBILE));
		IMarkerResolution[] other = fixes(ServoyBuilder.MISPLACED_MODULES_MARKER_TYPE, "SolutionName", SOLUTION);

		assertEquals(3, mobile.length);
		assertEquals("Change solution type of 'main' to 'Mobile shared module'.", mobile[0].getLabel());
		assertEquals("Change solution type of 'main' to 'Module'.", mobile[2].getLabel());
		assertEquals(List.of("Change solution type of 'main' to 'Mobile'.", "Change solution type of 'main' to 'Mobile shared module'."), labels(other));
	}

	@Test
	void changingTheSolutionTypeSavesTheEditingSolution() throws Exception
	{
		new ChangeSolutionTypeQuickFix(SOLUTION, SolutionMetaData.MOBILE_MODULE).run(null);

		assertEquals(SolutionMetaData.MOBILE_MODULE, solution.getSolutionType());
		verify(project).saveEditingSolutionNodes(new IPersist[] { solution }, false);
	}

	@Test
	void removingAMissingModuleKeepsTheOtherModules() throws Exception
	{
		solution.setModulesNames("a,mod,b");

		new MissingModuleQuickFix(SOLUTION, "mod").run(null);
		new MissingModuleQuickFix(SOLUTION, "unknown").run(null);

		assertEquals("a,b", solution.getModulesNames());
		verify(project).saveEditingSolutionNodes(new IPersist[] { solution }, false);
	}

	@Test
	void aLabelForAMissingElementCanBeCleared() throws Exception
	{
		GraphicalComponent label = form.createNewGraphicalComponent(new java.awt.Point(0, 0));
		label.setName("lbl");
		label.setLabelFor("gone");
		String identifier = PersistIdentifier.fromSimpleUUID(label.getUUID()).toJSONString();

		IMarkerResolution[] fixes = fixes(ServoyBuilder.LABEL_FOR_ELEMENT_NOT_FOUND_MARKER_TYPE, "persistIdentifier", identifier, "SolutionName",
			SOLUTION);
		assertEquals(List.of("Clear 'labelFor' property of element 'lbl'"), labels(fixes));
		fixes[0].run(null);

		assertNull(label.getLabelFor());
		verify(project).saveEditingSolutionNodes(new IPersist[] { label }, true);
	}

	@Test
	void aPortalAndItsElementCanBeGivenTheSameRelation() throws Exception
	{
		Portal portal = form.createNewPortal("portal", new java.awt.Point(0, 0));
		portal.setRelationName("orders_to_lines");
		Field field = portal.createNewField(new java.awt.Point(0, 0));
		field.setDataProviderID("orders_to_items.amount");
		String uuid = field.getUUID().toString();

		new ModifyRelationNameQuickfix(uuid, SOLUTION, false).run(null);
		assertEquals("orders_to_lines.amount", field.getDataProviderID());
		verify(project).saveEditingSolutionNodes(new IPersist[] { field }, true);

		field.setDataProviderID("orders_to_items.amount");
		new ModifyRelationNameQuickfix(uuid, SOLUTION, true).run(null);
		assertEquals("orders_to_items", portal.getRelationName());
		verify(project).saveEditingSolutionNodes(new IPersist[] { portal }, true);
	}

	@Test
	void aPortalElementWithTheSameRelationIsLeftAlone() throws Exception
	{
		Portal portal = form.createNewPortal("portal", new java.awt.Point(0, 0));
		portal.setRelationName("orders_to_lines");
		Field field = portal.createNewField(new java.awt.Point(0, 0));
		field.setDataProviderID("orders_to_lines.amount");

		new ModifyRelationNameQuickfix(field.getUUID().toString(), SOLUTION, true).run(null);

		assertEquals("orders_to_lines.amount", field.getDataProviderID());
		verify(project, never()).saveEditingSolutionNodes(any(IPersist[].class), anyBoolean());
	}

	@Test
	void theCssPositionFlagOfAFormCanBeCleared() throws Exception
	{
		form.setUseCssPosition(Boolean.TRUE);

		IMarkerResolution[] fixes = fixes(ServoyBuilder.PROJECT_FORM_MARKER_TYPE, "Uuid", form.getUUID().toString(), "SolutionName", SOLUTION,
			ServoyBuilder.FORM_CSS_POSITION_NO_BODY_PART_ATTRIBUTE, Boolean.TRUE);
		assertEquals(List.of("Clear CSS position layout flag of form 'orders'"), labels(fixes));
		fixes[0].run(null);

		assertEquals(Boolean.FALSE, form.getUseCssPosition());
		verify(project).saveEditingSolutionNodes(new IPersist[] { form }, true);
		// the form marker type is shared by other form checks: without the attribute there is no fix
		assertEquals(0, fixes(ServoyBuilder.PROJECT_FORM_MARKER_TYPE, "Uuid", form.getUUID().toString(), "SolutionName", SOLUTION).length);
	}

	@Test
	void lingeringFilesOfATableCanBeDeleted() throws Exception
	{
		TableNode tableNode = solution.createNewTableNode("db:/example_data/orders");

		IMarkerResolution[] fixes = fixes(ServoyBuilder.LINGERING_TABLE_FILES_TYPE, "SolutionName", SOLUTION, "Uuid", tableNode.getUUID().toString());

		assertEquals(List.of("Delete lingering files for table orders"), labels(fixes));
	}

	@Test
	void aDuplicateUuidOffersANewUuidForEachPersistThatHasIt()
	{
		IMarkerResolution[] fixes = fixes(ServoyBuilder.DUPLICATE_UUID, "Uuid", form.getUUID().toString(), "SolutionName", SOLUTION);

		assertEquals(List.of(DuplicateUuidQuickFix.class), classes(fixes));
		assertTrue(fixes[0].getLabel().startsWith("Generate new uuid for '"), fixes[0].getLabel());
		assertTrue(fixes[0].getLabel().contains("orders"), fixes[0].getLabel());
	}
}
