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
package com.servoy.eclipse.debug.script;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.util.Debug;

class TableConfigTest
{
	@Test
	@DisplayName("getTable loads the named table from the server only when asked")
	void loadsTable() throws Exception
	{
		IServer server = mock(IServer.class);
		ITable table = mock(ITable.class);
		doReturn(table).when(server).getTable("orders");

		assertSame(table, new TableConfig("orders", server).getTable());
	}

	@Test
	@DisplayName("an exception of the server is logged and gives no table")
	void serverFails() throws Exception
	{
		IServer server = mock(IServer.class);
		RepositoryException failure = new RepositoryException("down");
		doThrow(failure).when(server).getTable("orders");
		try (MockedStatic<Debug> debug = mockStatic(Debug.class))
		{
			assertNull(new TableConfig("orders", server).getTable());
			debug.verify(() -> Debug.error(failure));
			debug.verify(() -> Debug.error(any(Throwable.class)), org.mockito.Mockito.times(1));
		}
	}
}
