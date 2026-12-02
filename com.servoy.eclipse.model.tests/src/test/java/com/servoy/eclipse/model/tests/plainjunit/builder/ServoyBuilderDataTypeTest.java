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

package com.servoy.eclipse.model.tests.plainjunit.builder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IProject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.builder.ServoyBuilder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.IServiceProvider;
import com.servoy.j2db.dataprocessing.IColumnConverter;
import com.servoy.j2db.dataprocessing.IConverterManager;
import com.servoy.j2db.dataprocessing.IFoundSetManagerInternal;
import com.servoy.j2db.dataprocessing.IPropertyDescriptor;
import com.servoy.j2db.dataprocessing.IPropertyDescriptorProvider;
import com.servoy.j2db.dataprocessing.ITypedColumnConverter;
import com.servoy.j2db.dataprocessing.IUIConverter;
import com.servoy.j2db.persistence.Column;
import com.servoy.j2db.persistence.ColumnInfo;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.FormatParser.ParsedFormat;

/**
 * {@link ServoyBuilder#getDataType}: the type of a dataprovider as the builder sees it - the plain dataprovider type, or the type produced by
 * the ui converter of the format or by the converter of the column - and the markers for converters that cannot be found. The converter
 * managers are mocks behind the mocked service provider.
 */
@SuppressWarnings("unchecked")
class ServoyBuilderDataTypeTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private RepositoryFixture fixture;
	private Form form;
	private Field field;
	private IServoyModel model;
	private IConverterManager<IUIConverter> uiConverters;
	private IConverterManager<IColumnConverter> columnConverters;
	private FlattenedSolution flattenedSolution;
	private ServoyProject activeProject;

	@BeforeEach
	void setUp() throws Exception
	{
		fixture = new RepositoryFixture();
		Solution solution = fixture.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
		field = form.createNewField(new Point(0, 0));
		field.setName("fld");

		uiConverters = mock(IConverterManager.class);
		columnConverters = mock(IConverterManager.class);
		IFoundSetManagerInternal foundSetManager = mock(IFoundSetManagerInternal.class);
		when(foundSetManager.getUIConverterManager()).thenReturn(uiConverters);
		when(foundSetManager.getColumnConverterManager()).thenReturn(columnConverters);
		IServiceProvider serviceProvider = mock(IServiceProvider.class);
		when(serviceProvider.getFoundSetManager()).thenReturn(foundSetManager);

		model = ModelTestAccess.installServoyModelWithServiceProvider(serviceProvider);
		IProject workspaceProject = fixture.workspace().project("sol");
		activeProject = mock(ServoyProject.class);
		when(activeProject.getProject()).thenReturn(workspaceProject);
		when(model.getActiveProject()).thenReturn(activeProject);
		flattenedSolution = mock(FlattenedSolution.class);
		when(model.getFlattenedSolution()).thenReturn(flattenedSolution);
	}

	@AfterEach
	void tearDown()
	{
		fixture.close();
	}

	private static ParsedFormat format(String uiConverterName, Map<String, String> properties)
	{
		return new ParsedFormat(false, false, false, false, false, null, null, null, uiConverterName, properties, null, false);
	}

	private Column column(String converterName)
	{
		Column column = mock(Column.class);
		doReturn(IColumnTypes.TEXT).when(column).getDataProviderType();
		ColumnInfo info = new ColumnInfo(true);
		info.setConverterName(converterName);
		info.setConverterProperties("{}");
		doReturn(info).when(column).getColumnInfo();
		return column;
	}

	@Test
	@DisplayName("without a service provider the plain dataprovider type is used")
	void noServiceProvider() throws Exception
	{
		ModelTestAccess.installServoyModel(model, null);
		Column column = column(null);

		assertEquals(IColumnTypes.TEXT, ServoyBuilder.getDataType(fixture.workspace().file("/sol/forms/f1.frm"), column, null, field));
	}

	@Test
	@DisplayName("a ui converter that gives an object type determines the type; an unknown converter is reported")
	void uiConverter() throws Exception
	{
		IUIConverter converter = mock(IUIConverter.class);
		when(converter.getToObjectType(any())).thenReturn(IColumnTypes.INTEGER);
		when(uiConverters.getConverter("known")).thenReturn(converter);
		Column column = column(null);

		int known = ServoyBuilder.getDataType(fixture.workspace().file("/sol/forms/f1.frm"), column, format("known", Map.of()), field);
		assertEquals(IColumnTypes.INTEGER, known);
		assertEquals(List.of(), fixture.workspace().messages());

		int unknown = ServoyBuilder.getDataType(fixture.workspace().file("/sol/forms/f1.frm"), column, format("missing", Map.of()), field);
		assertEquals(IColumnTypes.TEXT, unknown);
		assertEquals(1, fixture.workspace().markers().size());
		assertTrue(fixture.workspace().messages().get(0).startsWith("Converter \"missing\" has been configured on dataprovider"), fixture.workspace().messages().toString());
	}

	@Test
	@DisplayName("a ui converter that has no object type keeps the dataprovider type")
	void uiConverterWithoutType() throws Exception
	{
		IUIConverter converter = mock(IUIConverter.class);
		when(converter.getToObjectType(any())).thenReturn(Integer.MAX_VALUE);
		when(uiConverters.getConverter("plain")).thenReturn(converter);

		assertEquals(IColumnTypes.TEXT, ServoyBuilder.getDataType(fixture.workspace().file("/sol/forms/f1.frm"), column(null), format("plain", Map.of()), field));
	}

	@Test
	@DisplayName("a ui converter with a global method property reports a missing global method")
	void globalMethodMissing() throws Exception
	{
		IUIConverter converter = mock(IUIConverter.class, org.mockito.Mockito.withSettings().extraInterfaces(IPropertyDescriptorProvider.class));
		when(converter.getToObjectType(any())).thenReturn(Integer.MAX_VALUE);
		when(converter.getDefaultProperties()).thenReturn(Map.of("method", ""));
		IPropertyDescriptor descriptor = mock(IPropertyDescriptor.class);
		when(descriptor.getType()).thenReturn(IPropertyDescriptor.GLOBAL_METHOD);
		when(((IPropertyDescriptorProvider)converter).getPropertyDescriptor("method")).thenReturn(descriptor);
		when(uiConverters.getConverter("withMethod")).thenReturn(converter);
		when(flattenedSolution.getScriptMethod(null, "globals.missingMethod")).thenReturn(null);

		ServoyBuilder.getDataType(fixture.workspace().file("/sol/forms/f1.frm"), column(null), format("withMethod", Map.of("method", "globals.missingMethod")), field);

		assertEquals(List.of("Element \"fld\" in form \"f1\" has invalid UI converter: \"globals.missingMethod\"."), fixture.workspace().messages());
	}

	@Test
	@DisplayName("a ui converter with a deprecated global method is reported as deprecated usage")
	void globalMethodDeprecated() throws Exception
	{
		IUIConverter converter = mock(IUIConverter.class, org.mockito.Mockito.withSettings().extraInterfaces(IPropertyDescriptorProvider.class));
		when(converter.getToObjectType(any())).thenReturn(Integer.MAX_VALUE);
		when(converter.getDefaultProperties()).thenReturn(Map.of("method", ""));
		when(converter.getName()).thenReturn("withMethod");
		IPropertyDescriptor descriptor = mock(IPropertyDescriptor.class);
		when(descriptor.getType()).thenReturn(IPropertyDescriptor.GLOBAL_METHOD);
		when(((IPropertyDescriptorProvider)converter).getPropertyDescriptor("method")).thenReturn(descriptor);
		when(uiConverters.getConverter("withMethod")).thenReturn(converter);
		ScriptMethod method = mock(ScriptMethod.class);
		when(method.isDeprecated()).thenReturn(Boolean.TRUE);
		when(method.getDisplayName()).thenReturn("oldMethod");
		when(flattenedSolution.getScriptMethod(null, "globals.oldMethod")).thenReturn(method);
		// this marker has no persist, so the severity is looked up in the active project: without a project that is the instance scope only
		when(activeProject.getProject()).thenReturn(null);

		ServoyBuilder.getDataType(fixture.workspace().file("/sol/forms/f1.frm"), column(null), format("withMethod", Map.of("method", "globals.oldMethod")), field);

		assertEquals(List.of("Function \"oldMethod()\" is used in \"uiconverter on form f1 on fld\" as \"withMethod\" property while deprecated."),
			fixture.workspace().messages());
	}

	@Test
	@DisplayName("a typed column converter determines the type; an unknown column converter is reported")
	void columnConverter() throws Exception
	{
		ITypedColumnConverter typed = mock(ITypedColumnConverter.class);
		when(typed.getToObjectType(any())).thenReturn(IColumnTypes.DATETIME);
		when(columnConverters.getConverter("typed")).thenReturn(typed);

		assertEquals(IColumnTypes.DATETIME, ServoyBuilder.getDataType(fixture.workspace().file("/sol/forms/f1.frm"), column("typed"), null, field));
		assertEquals(List.of(), fixture.workspace().messages());

		assertEquals(IColumnTypes.TEXT, ServoyBuilder.getDataType(fixture.workspace().file("/sol/forms/f1.frm"), column("missing"), null, field));
		assertEquals(1, fixture.workspace().markers().size());
		assertTrue(fixture.workspace().messages().get(0).startsWith("Converter \"missing\" has been configured on dataprovider"), fixture.workspace().messages().toString());
	}

	@Test
	@DisplayName("a column without converter keeps its own type")
	void noConverter() throws Exception
	{
		assertEquals(IColumnTypes.TEXT, ServoyBuilder.getDataType(fixture.workspace().file("/sol/forms/f1.frm"), column(null), null, field));
		assertEquals(List.of(), fixture.workspace().messages());
	}
}