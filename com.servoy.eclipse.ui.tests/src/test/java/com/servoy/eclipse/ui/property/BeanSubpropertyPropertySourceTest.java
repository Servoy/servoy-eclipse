/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2027 Servoy BV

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

package com.servoy.eclipse.ui.property;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.beans.PropertyDescriptor;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.ui.tests.utils.UiTestFixture;

/**
 * {@link BeanSubpropertyPropertySource}: the sub-properties of a bean property value (the property sheet of a legacy Smart Client bean
 * shows a property of a complex type as an expandable node), found by introspection of the property type. The source has no persist of its
 * own and creates its descriptors with a null persist context; the read-write tests failed with a NullPointerException in
 * BasePropertyHandler.getPropertyDescription and PersistPropertySource.differentFoundsetDueToProperty before those handled that.
 */
class BeanSubpropertyPropertySourceTest
{
	private UiTestFixture ui;

	/** a sub-property bean with only read-only properties */
	public static class Settings
	{
		public int getVersion()
		{
			return 3;
		}

		public String getName()
		{
			return "settings";
		}
	}

	/** a sub-property bean with read-write properties, as a bean with a complex property has */
	public static class Margins
	{
		private int top = 5;
		private String label = "outer";
		private boolean visible = true;

		public int getTop()
		{
			return top;
		}

		public void setTop(int top)
		{
			this.top = top;
		}

		public String getLabel()
		{
			return label;
		}

		public void setLabel(String label)
		{
			this.label = label;
		}

		public boolean isVisible()
		{
			return visible;
		}

		public void setVisible(boolean visible)
		{
			this.visible = visible;
		}
	}

	/** a bean with a complex (Margins) property */
	public static class Panel
	{
		private Margins margins;

		public Margins getMargins()
		{
			return margins;
		}

		public void setMargins(Margins margins)
		{
			this.margins = margins;
		}
	}

	private static BeanSubpropertyPropertySource marginsSource(ComplexProperty<Object> property) throws Exception
	{
		return new BeanSubpropertyPropertySource(property, new Panel(), new BeanPropertyHandler(new PropertyDescriptor("margins", Panel.class)),
			null, null);
	}

	/** the bean that has the settings as a property */
	public static class Owner
	{
		private Settings settings;

		public Settings getSettings()
		{
			return settings;
		}

		public void setSettings(Settings settings)
		{
			this.settings = settings;
		}
	}

	@BeforeEach
	void setUp()
	{
		ui = new UiTestFixture();
	}

	@AfterEach
	void tearDown()
	{
		ui.close();
	}

	private static BeanSubpropertyPropertySource source(ComplexProperty<Object> property) throws Exception
	{
		return new BeanSubpropertyPropertySource(property, new Owner(), new BeanPropertyHandler(new PropertyDescriptor("settings", Owner.class)), null,
			null);
	}

	@Test
	void readOnlyPropertiesAreNotOffered() throws Exception
	{
		BeanSubpropertyPropertySource source = source(new ComplexProperty<>(new Settings()));

		assertEquals(0, source.getPropertyDescriptors().length);
		assertNull(source.getPropertyValue("version"));
	}

	@Test
	void settingAnUnknownPropertyKeepsTheValue() throws Exception
	{
		Settings settings = new Settings();
		ComplexProperty<Object> property = new ComplexProperty<>(settings);

		source(property).setPropertyValue("version", Integer.valueOf(4));

		assertSame(settings, property.getValue());
	}

	@Test
	void readWritePropertiesAreOfferedWithoutAPersist() throws Exception
	{
		BeanSubpropertyPropertySource source = marginsSource(new ComplexProperty<>(new Margins()));

		assertEquals(List.of("label", "top", "visible"),
			Arrays.stream(source.getPropertyDescriptors()).map(descriptor -> descriptor.getId()).sorted().toList());
	}

	@Test
	void theValuesOfTheSubPropertiesAreShown() throws Exception
	{
		BeanSubpropertyPropertySource source = marginsSource(new ComplexProperty<>(new Margins()));

		assertEquals(Integer.valueOf(5), source.getPropertyValue("top"));
		assertEquals("outer", source.getPropertyValue("label"));
		assertEquals(Boolean.TRUE, source.getPropertyValue("visible"));
	}

	@Test
	void settingASubPropertyChangesTheValue() throws Exception
	{
		Margins margins = new Margins();
		ComplexProperty<Object> property = new ComplexProperty<>(margins);
		BeanSubpropertyPropertySource source = marginsSource(property);

		source.setPropertyValue("top", Integer.valueOf(12));
		source.setPropertyValue("label", "inner");

		Margins changed = (Margins)property.getValue();
		assertEquals(12, changed.getTop());
		assertEquals("inner", changed.getLabel());
		assertEquals(Integer.valueOf(12), source.getPropertyValue("top"));
	}
}
