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

package com.servoy.eclipse.designer.editor.commands;

import java.util.HashMap;
import java.util.Map;

/**
 * What a place element wizard asks to place: the type of element, the chosen data (forms, media, data providers) and extra properties to set on
 * the placed element (keys with the {@link com.servoy.eclipse.designer.property.SetValueCommand#REQUEST_PROPERTY_PREFIX}).
 *
 * @author rgansevles
 */
public class DataRequest
{
	private final Object type;
	private final Object data;
	private Map<Object, Object> extendedData;

	public DataRequest(Object type, Object data)
	{
		this.type = type;
		this.data = data;
	}

	public Object getType()
	{
		return type;
	}

	public Object getData()
	{
		return data;
	}

	public Map<Object, Object> getExtendedData()
	{
		if (extendedData == null)
		{
			extendedData = new HashMap<>();
		}
		return extendedData;
	}

	public void setExtendedData(Map<Object, Object> extendedData)
	{
		this.extendedData = extendedData;
	}
}
