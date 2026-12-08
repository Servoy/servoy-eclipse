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

package com.servoy.eclipse.designer.tests.plainjunit.util;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IViewReference;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.views.contentoutline.ContentOutline;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.sablo.specification.PackageSpecification;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebLayoutSpecification;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.core.resource.PersistEditorInput;
import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.outline.FormOutlineContentProvider;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.designer.util.DesignerUtil;
import com.servoy.eclipse.dnd.FormElementDragData.PersistDragData;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.IRootObject;
import com.servoy.j2db.persistence.Part;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.Template;
import com.servoy.j2db.util.UUID;

/**
 * {@link DesignerUtil}: the workbench lookups (the outline view, the active form editor, the element that the outline has selected: a persist context, or for
 * the elements node the form of the active editor), the part above a part, whether a form may be dropped on another form, the layout templates that can be
 * dropped in a container, and the allowed children as json for the browser editor. The forms are real; the workbench, the spec provider and the model are
 * mocks.
 */
class DesignerUtilWorkbenchTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<PlatformUI> platformStatic;
	private MockedStatic<ServoyModelFinder> finderStatic;
	private MockedStatic<WebComponentSpecProvider> specsStatic;
	private IDeveloperServoyModel model;
	private IWorkbenchPage page;
	private Solution solution;
	private Form form;
	private final Map<String, PackageSpecification<WebLayoutSpecification>> packages = new LinkedHashMap<>();

	@BeforeEach
	void setUp() throws Exception
	{
		solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 400));
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		when(project.getEditingPersist(form.getUUID())).thenReturn(form);
		model = mock(IDeveloperServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		when(model.getEditingFlattenedSolution(Mockito.any())).thenAnswer(i -> DesignerTestSolution.flattened(solution));
		doReturn(List.of()).when(model).getActiveRootObjects(IRepository.TEMPLATES);
		ServoyModelManager.setModelForTests(model);
		IServoyModel finderModel = mock(IServoyModel.class);
		when(finderModel.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(finderModel);
		platformStatic = Mockito.mockStatic(PlatformUI.class, Mockito.RETURNS_DEEP_STUBS);
		IWorkbenchWindow window = mock(IWorkbenchWindow.class);
		page = mock(IWorkbenchPage.class);
		when(window.getActivePage()).thenReturn(page);
		platformStatic.when(() -> PlatformUI.getWorkbench().getActiveWorkbenchWindow()).thenReturn(window);
		SpecProviderState specs = mock(SpecProviderState.class);
		doReturn(packages).when(specs).getLayoutSpecifications();
		specsStatic = Mockito.mockStatic(WebComponentSpecProvider.class, Mockito.CALLS_REAL_METHODS);
		specsStatic.when(WebComponentSpecProvider::getSpecProviderState).thenReturn(specs);
	}

	@AfterEach
	void tearDown()
	{
		specsStatic.close();
		platformStatic.close();
		finderStatic.close();
		ServoyModelManager.setModelForTests(null);
	}

	@SuppressWarnings("unchecked")
	private void rowSpec()
	{
		WebLayoutSpecification row = mock(WebLayoutSpecification.class);
		doReturn("row").when(row).getName();
		doReturn("row").when(row).getDisplayName();
		doReturn("p").when(row).getPackageName();
		doReturn(true).when(row).isTopContainer();
		doReturn(false).when(row).isDeprecated();
		doReturn(List.of("*")).when(row).getAllowedChildren();
		doReturn(null).when(row).getExcludedChildren();
		PackageSpecification<WebLayoutSpecification> pack = mock(PackageSpecification.class);
		doReturn("p").when(pack).getPackageName();
		doReturn(Map.of("row", row)).when(pack).getSpecifications();
		doReturn(row).when(pack).getSpecification("row");
		packages.put("p", pack);
	}

	private Template template(String content)
	{
		Template template = mock(Template.class);
		when(template.getContent()).thenReturn(content);
		return template;
	}

	@Test
	@DisplayName("the outline is the content outline view of the active page, and none without a window, a page or such a view")
	void contentOutline()
	{
		ContentOutline outline = mock(ContentOutline.class);
		IViewReference reference = mock(IViewReference.class);
		when(reference.getId()).thenReturn("org.eclipse.ui.views.ContentOutline");
		when(reference.getView(false)).thenReturn(outline);
		IViewReference other = mock(IViewReference.class);
		when(other.getId()).thenReturn("other.view");
		when(page.getViewReferences()).thenReturn(new IViewReference[] { other, reference });
		ContentOutline found = DesignerUtil.getContentOutline();
		when(reference.getView(false)).thenReturn(null);
		ContentOutline notCreated = DesignerUtil.getContentOutline();
		when(page.getViewReferences()).thenReturn(new IViewReference[] { other });

		assertAll(() -> assertSame(outline, found), () -> assertNull(notCreated), () -> assertNull(DesignerUtil.getContentOutline()));
	}

	@Test
	@DisplayName("the active editor is the active editor of the page when it is a form editor")
	void activeEditor()
	{
		BaseVisualFormEditor editor = mock(BaseVisualFormEditor.class);
		when(page.getActiveEditor()).thenReturn(editor);
		BaseVisualFormEditor found = DesignerUtil.getActiveEditor();
		when(page.getActiveEditor()).thenReturn(mock(IEditorPart.class));

		assertAll(() -> assertSame(editor, found), () -> assertNull(DesignerUtil.getActiveEditor()));
	}

	@Test
	@DisplayName("the selected outline element is its persist context; for the elements node it is the form of the active editor; for anything else none")
	void contentOutlineSelection() throws Exception
	{
		ContentOutline outline = mock(ContentOutline.class);
		IViewReference reference = mock(IViewReference.class);
		when(reference.getId()).thenReturn("org.eclipse.ui.views.ContentOutline");
		when(reference.getView(false)).thenReturn(outline);
		when(page.getViewReferences()).thenReturn(new IViewReference[] { reference });
		PersistContext context = PersistContext.create(form, form);
		when(outline.getSelection()).thenReturn(new StructuredSelection(context));
		PersistContext direct = DesignerUtil.getContentOutlineSelection();
		IEditorPart editorPart = mock(IEditorPart.class);
		when(editorPart.getEditorInput()).thenReturn(new PersistEditorInput("f1", "sol", form.getUUID()));
		when(page.getActiveEditor()).thenReturn(editorPart);
		when(outline.getSelection()).thenReturn(new StructuredSelection(FormOutlineContentProvider.ELEMENTS));
		PersistContext fromElements = DesignerUtil.getContentOutlineSelection();
		when(outline.getSelection()).thenReturn(new StructuredSelection("text"));

		assertAll(() -> assertSame(context, direct), () -> assertSame(form, fromElements.getPersist()), () -> assertNull(DesignerUtil.getContentOutlineSelection()));
	}

	@Test
	@DisplayName("the part above a part is the part with the highest height below its own; the first part has none")
	void previousPart() throws Exception
	{
		Part header = form.createNewPart(Part.HEADER, 50);
		Part body = form.createNewPart(Part.BODY, 200);
		Part footer = form.createNewPart(Part.FOOTER, 250);

		assertAll(() -> assertSame(body, DesignerUtil.getPreviousPart(footer)), () -> assertSame(header, DesignerUtil.getPreviousPart(body)),
			() -> assertNull(DesignerUtil.getPreviousPart(header)));
	}

	@Test
	@DisplayName("a form can be dropped on another form, not on itself and not when it is not found")
	void dropForm() throws Exception
	{
		Form other = solution.createNewForm(VALIDATOR, null, "other", null, false, new Dimension(300, 400));

		boolean onOther = DesignerUtil.isDropFormAllowed(form, new PersistDragData("sol", other.getUUID(), IRepository.FORMS, 0, 0, 0));
		boolean onItself = DesignerUtil.isDropFormAllowed(form, new PersistDragData("sol", form.getUUID(), IRepository.FORMS, 0, 0, 0));
		boolean unknown = DesignerUtil.isDropFormAllowed(form, new PersistDragData("sol", UUID.randomUUID(), IRepository.FORMS, 0, 0, 0));

		assertAll(() -> assertTrue(onOther), () -> assertFalse(onItself), () -> assertFalse(unknown));
	}

	@Test
	@DisplayName("the templates that can be dropped are the responsive ones whose first element is allowed in the container")
	void responsiveTemplates()
	{
		rowSpec();
		Template fits = template("{\"layout\":\"Responsive-Layout\",\"elements\":[{\"typeName\":\"p.row\"}]}");
		Template absolute = template("{\"layout\":\"Absolute-Layout\",\"elements\":[{\"typeName\":\"p.row\"}]}");
		Template unknownType = template("{\"layout\":\"Responsive-Layout\",\"elements\":[{\"typeName\":\"p.unknown\"}]}");
		doReturn(List.<IRootObject> of(fits, absolute, unknownType)).when(model).getActiveRootObjects(IRepository.TEMPLATES);

		assertAll(() -> assertEquals(1, DesignerUtil.getResponsiveLayoutTemplates(form).length), () -> assertTrue(DesignerUtil.hasResponsiveLayoutTemplates(form)));
		doReturn(List.<IRootObject> of(absolute, unknownType)).when(model).getActiveRootObjects(IRepository.TEMPLATES);
		assertAll(() -> assertEquals(0, DesignerUtil.getResponsiveLayoutTemplates(form).length), () -> assertFalse(DesignerUtil.hasResponsiveLayoutTemplates(form)));
	}

	@Test
	@DisplayName("the allowed children as json have a list for each layout that allows something, and the top containers")
	void allowedChildrenAsJson()
	{
		rowSpec();

		JSONObject json = DesignerUtil.getAllowedChildrenAsJSON();

		assertAll(() -> assertTrue(json.has("p.row")), () -> assertEquals(2, json.getJSONArray("p.row").length()), () -> assertTrue(json.getJSONArray("p.row").toString().contains("\"component\"")),
			() -> assertTrue(json.getJSONArray("p.row").toString().contains("\"p.row\"")),
			() -> assertEquals(1, json.getJSONArray("topContainer").length()), () -> assertEquals("p.row", json.getJSONArray("topContainer").getString(0)));
	}
}
