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

package com.servoy.eclipse.designer.tests.plainjunit.editor;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;

import org.eclipse.jface.viewers.ColumnLabelProvider;
import org.eclipse.swt.graphics.Image;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.ElementSettingsLabelProvider;
import com.servoy.eclipse.designer.editor.ElementSettingsModel;
import com.servoy.eclipse.designer.editor.VisualFormEditorSecurityPage;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.ui.Activator;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.server.ngclient.FormElementHelper;

/**
 * {@link ElementSettingsLabelProvider}: the check boxes of the security tab of the form editor. An element is viewable when the model says so and its
 * form is viewable and no form component component around it is not; it is accessible when the model says so and the form is viewable and accessible
 * and no form component component around it is not; an element that is not viewable cannot be accessible, which shows as disabled. The column for
 * the name shows the name, with the path of the form components around the element, and marks the form itself. The images are mocks (they are
 * loaded from the ui bundle); the model is a mock; the elements and the form are real.
 */
class ElementSettingsLabelProviderTest
{
	private static MockedStatic<Activator> activatorStatic;
	private static Image trueImage;
	private static Image falseImage;
	private static Image disabledImage;

	private Form form;
	private GraphicalComponent button;
	private ElementSettingsModel model;

	@BeforeAll
	static void images()
	{
		trueImage = mock(Image.class);
		falseImage = mock(Image.class);
		disabledImage = mock(Image.class);
		Activator activator = mock(Activator.class);
		when(activator.loadImageFromBundle("check_on.png")).thenReturn(trueImage);
		when(activator.loadImageFromBundle("check_off.png")).thenReturn(falseImage);
		when(activator.loadImageFromBundle("check_disabled_off.png")).thenReturn(disabledImage);
		activatorStatic = Mockito.mockStatic(Activator.class);
		activatorStatic.when(Activator::getDefault).thenReturn(activator);
	}

	@AfterAll
	static void closeImages()
	{
		activatorStatic.close();
	}

	@BeforeEach
	void setUp() throws Exception
	{
		form = DesignerTestSolution.newSolution("sol").createNewForm(new ScriptNameValidator(), null, "f1", null, false, new Dimension(300, 200));
		button = form.createNewGraphicalComponent(new Point(0, 0));
		button.setName("b1");
		model = mock(ElementSettingsModel.class);
		when(model.getForm()).thenReturn(form);
		allow(form, IRepository.VIEWABLE, true);
		allow(form, IRepository.ACCESSIBLE, true);
		allow(button, IRepository.VIEWABLE, true);
		allow(button, IRepository.ACCESSIBLE, true);
	}

	private void allow(IPersist persist, int mask, boolean right)
	{
		when(model.hasRight(persist, mask)).thenReturn(right);
	}

	@Test
	@DisplayName("the images are the ones of the ui bundle")
	void images_loaded()
	{
		assertAll(() -> assertSame(trueImage, ElementSettingsLabelProvider.TRUE_IMAGE), () -> assertSame(falseImage, ElementSettingsLabelProvider.FALSE_IMAGE),
			() -> assertSame(disabledImage, ElementSettingsLabelProvider.DISABLED_IMAGE));
	}

	@Test
	@DisplayName("an element is viewable (true) when the model says so, not viewable (false) when it does not")
	void viewable()
	{
		Image viewable = ElementSettingsLabelProvider.getViewableCheckImg(button, model);
		allow(button, IRepository.VIEWABLE, false);

		assertAll(() -> assertSame(trueImage, viewable), () -> assertSame(falseImage, ElementSettingsLabelProvider.getViewableCheckImg(button, model)));
	}

	@Test
	@DisplayName("when the form is not viewable its elements are disabled, the form itself is not")
	void viewableFormNotViewable()
	{
		allow(form, IRepository.VIEWABLE, false);

		assertAll(() -> assertSame(disabledImage, ElementSettingsLabelProvider.getViewableCheckImg(button, model)),
			() -> assertSame(falseImage, ElementSettingsLabelProvider.getViewableCheckImg(form, model)));
	}

	@Test
	@DisplayName("an element inside a form component component that is not viewable is disabled")
	void viewableInsideFormComponent() throws Exception
	{
		GraphicalComponent container = form.createNewGraphicalComponent(new Point(0, 50));
		button.setRuntimeProperty(FormElementHelper.FC_DIRECT_PARENT_FORM_COMPONENT_CONTAINER, container);
		allow(container, IRepository.VIEWABLE, false);

		assertSame(disabledImage, ElementSettingsLabelProvider.getViewableCheckImg(button, model));
	}

	@Test
	@DisplayName("an element is accessible when the model says so; not accessible but viewable is false, not viewable is disabled")
	void accessible()
	{
		Image accessible = ElementSettingsLabelProvider.getAccessibleCheckImg(button, model);
		allow(button, IRepository.ACCESSIBLE, false);
		Image notAccessible = ElementSettingsLabelProvider.getAccessibleCheckImg(button, model);
		allow(button, IRepository.VIEWABLE, false);

		assertAll(() -> assertSame(trueImage, accessible), () -> assertSame(falseImage, notAccessible),
			() -> assertSame(disabledImage, ElementSettingsLabelProvider.getAccessibleCheckImg(button, model)));
	}

	@Test
	@DisplayName("when the form is not viewable or not accessible its elements are disabled")
	void accessibleFormRights()
	{
		allow(form, IRepository.ACCESSIBLE, false);
		Image notAccessibleForm = ElementSettingsLabelProvider.getAccessibleCheckImg(button, model);
		allow(form, IRepository.VIEWABLE, false);

		assertAll(() -> assertSame(disabledImage, notAccessibleForm), () -> assertSame(disabledImage, ElementSettingsLabelProvider.getAccessibleCheckImg(button, model)));
	}

	@Test
	@DisplayName("an element inside a form component component that is not accessible is disabled")
	void accessibleInsideFormComponent() throws Exception
	{
		GraphicalComponent container = form.createNewGraphicalComponent(new Point(0, 50));
		button.setRuntimeProperty(FormElementHelper.FC_DIRECT_PARENT_FORM_COMPONENT_CONTAINER, container);
		allow(container, IRepository.ACCESSIBLE, false);

		assertSame(disabledImage, ElementSettingsLabelProvider.getAccessibleCheckImg(button, model));
	}

	@Test
	@DisplayName("the cell label providers give the check images and tooltips for viewable and accessible, and no text")
	void cellProviders()
	{
		ElementSettingsLabelProvider provider = new ElementSettingsLabelProvider(model);
		ColumnLabelProvider viewable = (ColumnLabelProvider)provider.getCellLabelProvider(VisualFormEditorSecurityPage.CI_VIEWABLE);
		ColumnLabelProvider accessible = (ColumnLabelProvider)provider.getCellLabelProvider(VisualFormEditorSecurityPage.CI_ACCESSABLE);
		Image viewableImage = viewable.getImage(button);
		String viewableText = viewable.getText(button);
		String noTooltip = viewable.getToolTipText(button);
		Image accessibleImage = accessible.getImage(button);
		allow(form, IRepository.VIEWABLE, false);
		String disabledViewableTooltip = viewable.getToolTipText(button);
		String disabledAccessibleTooltip = accessible.getToolTipText(button);
		Image disabledAccessibleImage = accessible.getImage(button);

		assertAll(() -> assertSame(trueImage, viewableImage), () -> assertNull(viewableText), () -> assertNull(noTooltip), () -> assertSame(trueImage, accessibleImage),
			() -> assertNotNull(disabledViewableTooltip), () -> assertSame(disabledImage, disabledAccessibleImage), () -> assertNull(accessible.getText(button)),
			() -> assertNotNull(disabledAccessibleTooltip), () -> assertNull(provider.getCellLabelProvider(99)));
	}

	@Test
	@DisplayName("the tooltip of a disabled accessible check says it is not viewable, or that a form component component around it is not accessible")
	void accessibleTooltips() throws Exception
	{
		ElementSettingsLabelProvider provider = new ElementSettingsLabelProvider(model);
		ColumnLabelProvider accessible = (ColumnLabelProvider)provider.getCellLabelProvider(VisualFormEditorSecurityPage.CI_ACCESSABLE);
		allow(button, IRepository.VIEWABLE, false);
		allow(button, IRepository.ACCESSIBLE, false);
		String notViewable = accessible.getToolTipText(button);
		allow(button, IRepository.VIEWABLE, true);
		GraphicalComponent container = form.createNewGraphicalComponent(new Point(0, 50));
		button.setRuntimeProperty(FormElementHelper.FC_DIRECT_PARENT_FORM_COMPONENT_CONTAINER, container);
		allow(container, IRepository.ACCESSIBLE, false);

		String insideNotAccessible = accessible.getToolTipText(button);
		assertAll(() -> assertTrue(notViewable.contains("not 'viewable'"), notViewable), () -> assertTrue(insideNotAccessible.contains("not 'accessible'"), insideNotAccessible));
	}

	@Test
	@DisplayName("the name column shows the name; the form is marked; an element in form components shows the path of the form components around it")
	void nameColumn() throws Exception
	{
		ElementSettingsLabelProvider provider = new ElementSettingsLabelProvider(model);
		ColumnLabelProvider name = (ColumnLabelProvider)provider.getCellLabelProvider(VisualFormEditorSecurityPage.CI_NAME);
		String plain = name.getText(button);
		String formText = name.getText(form);
		GraphicalComponent outer = form.createNewGraphicalComponent(new Point(0, 50));
		outer.setName("outer");
		button.setRuntimeProperty(FormElementHelper.FC_DIRECT_PARENT_FORM_COMPONENT_CONTAINER, outer);
		button.setRuntimeProperty(FormElementHelper.FC_CHILD_ELEMENT_NAME_INSIDE_DIRECT_PARENT_FORM_COMPONENT, "inner");

		assertAll(() -> assertEquals("b1", plain), () -> assertEquals("[this form] f1", formText), () -> assertEquals("[outer] inner", name.getText(button)));
	}
}
