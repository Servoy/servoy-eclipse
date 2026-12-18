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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IResourceChangeEvent;
import org.eclipse.core.resources.IResourceChangeListener;
import org.eclipse.core.resources.IResourceDelta;
import org.eclipse.core.runtime.jobs.Job;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.servoy.eclipse.core.IActiveProjectListener;
import com.servoy.eclipse.core.ISolutionMetaDataChangeListener;
import com.servoy.eclipse.core.ServoyModel;
import com.servoy.eclipse.debug.tests.utils.Jobs;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.ngpackages.ILoadedNGPackagesListener;
import com.servoy.eclipse.model.ngpackages.ILoadedNGPackagesListener.CHANGE_REASON;
import com.servoy.j2db.persistence.IColumn;
import com.servoy.j2db.persistence.IItemChangeListener;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IPersistChangeListener;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.IServerListener;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.ITableListener;
import com.servoy.j2db.persistence.ServerConfig;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.Table;

/**
 * The listeners {@link TypeCreator#initalize()} registers on a ServoyModel, the NG package manager, the servers, their tables
 * and columns: each change schedules the job that clears the type caches, through the {@link TypeCreator#schedule(Job)} seam
 * that the test records instead of a running job manager. Only one clear job is pending at a time ({@link TypeCreator#clearJob}).
 */
class TypeCreatorCacheListenersTest
{
	private TypeCreatorFixture tc;
	private final List<Job> scheduled = new ArrayList<>();
	private final ServoyModel model = mock(ServoyModel.class);
	/** A server of the server manager: production casts the IServer it gets to IServerInternal. */
	private final IServerInternal server = mock(IServerInternal.class,
		org.mockito.Mockito.withSettings().extraInterfaces(com.servoy.j2db.persistence.IServer.class));
	private final ITable table = mock(ITable.class);
	private TypeCreator creator;

	@BeforeEach
	void setUp() throws Exception
	{
		tc = new TypeCreatorFixture();
		doReturn(tc.ngPackageManager).when(model).getNGPackageManager();
		doReturn(new String[] { "db2" }).when(tc.serverManager).getServerNames(false, false, true, true);
		doReturn(server).when(tc.serverManager).getServer("db2", false, false);
		ServerConfig config = mock(ServerConfig.class);
		doReturn(Boolean.TRUE).when(config).isEnabled();
		doReturn(config).when(server).getConfig();
		doReturn(Boolean.TRUE).when(server).isValid();
		doReturn(Boolean.TRUE).when(server).isTableListLoaded();
		doReturn(List.of("t", "notloaded")).when(server).getTableAndViewNames(false);
		doReturn(Boolean.TRUE).when(server).isTableLoaded("t");
		doReturn(table).when(server).getTable("t");
		creator = new TypeCreator()
		{
			@Override
			void schedule(Job job)
			{
				scheduled.add(job);
			}
		};
		tc.fx.finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		try
		{
			creator.initalize();
		}
		finally
		{
			tc.fx.finder.when(ServoyModelFinder::getServoyModel).thenReturn(tc.fx.finderModel);
		}
	}

	@AfterEach
	void tearDown()
	{
		tc.close();
	}

	/** Lets the next clear request schedule a new job, as the finished clear job does. */
	private void clearJobDone()
	{
		creator.clearJob = null;
	}

	/** Asserts that the last event scheduled one new clear job, and lets the next event schedule its own. */
	private void assertClearJobScheduled(int expectedJobs)
	{
		assertAll(() -> assertEquals(expectedJobs, scheduled.size()), () -> assertSame(scheduled.get(expectedJobs - 1), creator.clearJob),
			() -> assertEquals("clearing cache", creator.clearJob.getName()));
		clearJobDone();
	}

	private <T> T captured(Class<T> type, java.util.function.Consumer<ArgumentCaptor<T>> registration)
	{
		ArgumentCaptor<T> captor = ArgumentCaptor.forClass(type);
		registration.accept(captor);
		return captor.getValue();
	}

	@Test
	@DisplayName("a changed solution clears the caches once while that job is pending; other changed persists only flush the solution caches")
	void persistChanges()
	{
		IPersistChangeListener listener = captured(IPersistChangeListener.class,
			c -> verify(model).addPersistChangeListener(org.mockito.ArgumentMatchers.eq(true), c.capture()));

		listener.persistChanges(List.<IPersist> of(mock(IPersist.class), mock(Solution.class)));
		listener.persistChanges(List.<IPersist> of(mock(Solution.class)));
		Job clear = creator.clearJob;
		listener.persistChanges(List.of(mock(IPersist.class)));
		listener.persistChanges(List.of(mock(IPersist.class)));

		assertAll(() -> assertEquals(3, scheduled.size(), "one clear job and two flush jobs"), () -> assertSame(scheduled.get(0), clear),
			() -> assertSame(clear, creator.clearJob, "a flush job is not the pending clear job"),
			() -> assertEquals("clearing cache", scheduled.get(1).getName()));
	}

	@Test
	@DisplayName("changed solution meta data, an activated project and changed NG packages clear the caches")
	void modelListeners()
	{
		captured(ISolutionMetaDataChangeListener.class, c -> verify(model).addSolutionMetaDataChangeListener(c.capture()))
			.solutionMetaDataChanged(mock(Solution.class));
		assertClearJobScheduled(1);
		IActiveProjectListener projects = captured(IActiveProjectListener.class, c -> verify(model).addActiveProjectListener(c.capture()));
		projects.activeProjectUpdated(null, 0);
		assertEquals(1, scheduled.size(), "an updated project does not clear");
		projects.activeProjectChanged(null);
		assertClearJobScheduled(2);
		captured(ILoadedNGPackagesListener.class, c -> verify(tc.ngPackageManager).addLoadedNGPackagesListener(c.capture())).ngPackagesChanged(
			CHANGE_REASON.RELOAD,
			false);
		assertClearJobScheduled(3);
		assertEquals(Boolean.TRUE, Boolean.valueOf(projects.activeProjectWillChange(null, null)));
	}

	@Test
	@DisplayName("the loaded tables of the valid servers get a column listener; each column change clears the caches")
	void columns()
	{
		@SuppressWarnings("unchecked")
		IItemChangeListener<IColumn> columns = captured(IItemChangeListener.class, c -> verify(table).addIColumnListener(c.capture()));
		IColumn column = mock(IColumn.class);
		columns.itemChanged(column);
		assertClearJobScheduled(1);
		columns.itemChanged(List.of(column));
		assertClearJobScheduled(2);
		columns.itemRemoved(column);
		assertClearJobScheduled(3);
		columns.itemCreated(column);
		assertClearJobScheduled(4);
	}

	@Test
	@DisplayName("added, removed and hidden tables clear the caches and add or remove the column listener; new and removed servers get the table listener")
	void tablesAndServers() throws Exception
	{
		ITableListener tables = captured(ITableListener.class, c -> verify(server).addTableListener(c.capture()));
		@SuppressWarnings("unchecked")
		IItemChangeListener<IColumn> columns = captured(IItemChangeListener.class, c -> verify(table).addIColumnListener(c.capture()));
		ITable added = mock(ITable.class);
		IServerInternal other = mock(IServerInternal.class);
		doReturn(Boolean.TRUE).when(other).isTableLoaded("added");
		doReturn(added).when(other).getTable("added");

		tables.tablesAdded(other, new String[] { "added", "notloaded" });
		verify(added).addIColumnListener(columns);
		assertClearJobScheduled(1);
		tables.hiddenTableChanged(other, added);
		assertClearJobScheduled(2);
		tables.tablesRemoved(other, new ITable[] { added }, true);
		verify(added).removeIColumnListener(columns);
		assertClearJobScheduled(3);
		Table initialized = mock(Table.class);
		tables.tableInitialized(initialized);
		verify(initialized).addIColumnListener(columns);

		IServerListener servers = captured(IServerListener.class, c -> verify(tc.serverManager).addServerListener(c.capture()));
		IServerInternal newServer = mock(IServerInternal.class);
		servers.serverAdded(newServer);
		servers.serverRemoved(newServer);
		verify(newServer).addTableListener(tables);
		verify(newServer).removeTableListener(tables);
	}

	@Test
	@DisplayName("a failing table lookup when tables are added is logged and still clears the caches")
	void tablesAddedFailure() throws Exception
	{
		ITableListener tables = captured(ITableListener.class, c -> verify(server).addTableListener(c.capture()));
		IServerInternal other = mock(IServerInternal.class);
		com.servoy.j2db.persistence.RepositoryException failure = new com.servoy.j2db.persistence.RepositoryException("down");
		doReturn(Boolean.TRUE).when(other).isTableLoaded("x");
		org.mockito.Mockito.doThrow(failure).when(other).getTable("x");

		tables.tablesAdded(other, new String[] { "x" });

		assertClearJobScheduled(1);
		tc.fx.log.verify(() -> com.servoy.eclipse.model.util.ServoyLog.logError(failure));
	}

	@Test
	@DisplayName("a changed security, value list or form file clears the caches; other files and an event without delta do not")
	void resources()
	{
		IResourceChangeListener listener = captured(IResourceChangeListener.class, c -> verify(model).addResourceChangeListener(c.capture()));

		listener.resourceChanged(event(file("readme.txt")));
		listener.resourceChanged(mock(IResourceChangeEvent.class));
		assertNull(creator.clearJob);
		listener.resourceChanged(event(file("other.js"), file("sol.sec")));
		assertClearJobScheduled(1);
		listener.resourceChanged(event(file("other.js"), file("colors.val")));
		assertClearJobScheduled(2);
		listener.resourceChanged(event(file("other.js"), file("f1.frm")));
		assertClearJobScheduled(3);
	}

	@Test
	@DisplayName("the clear job flushes every type cache and lets the next change schedule a new one; the flush job only flushes the solution's types")
	void clearAndFlushJobs()
	{
		doReturn(java.util.Collections.emptyIterator()).when(tc.fx.flattenedSolution).getForms(false);
		IPersistChangeListener listener = captured(IPersistChangeListener.class,
			c -> verify(model).addPersistChangeListener(org.mockito.ArgumentMatchers.eq(true), c.capture()));
		org.eclipse.dltk.javascript.typeinfo.model.Type dataSet = creator.findType(TypeCreatorFixture.CONTEXT, "JSDataSet");
		org.eclipse.dltk.javascript.typeinfo.model.Type forms = creator.findType(TypeCreatorFixture.CONTEXT, "Forms<sol>");

		listener.persistChanges(List.of(mock(IPersist.class)));
		org.eclipse.core.runtime.IStatus flushed = Jobs.run(scheduled.get(0), mock(org.eclipse.core.runtime.IProgressMonitor.class));
		org.eclipse.dltk.javascript.typeinfo.model.Type dataSetAfterFlush = creator.findType(TypeCreatorFixture.CONTEXT, "JSDataSet");
		org.eclipse.dltk.javascript.typeinfo.model.Type formsAfterFlush = creator.findType(TypeCreatorFixture.CONTEXT, "Forms<sol>");

		listener.persistChanges(List.<IPersist> of(mock(Solution.class)));
		org.eclipse.core.runtime.IStatus cleared = Jobs.run(creator.clearJob, mock(org.eclipse.core.runtime.IProgressMonitor.class));

		assertAll(() -> assertSame(org.eclipse.core.runtime.Status.OK_STATUS, flushed), () -> assertSame(dataSet, dataSetAfterFlush, "a static type stays"),
			() -> assertNotSame(forms, formsAfterFlush, "a type of the solution's bucket is created again"),
			() -> assertSame(org.eclipse.core.runtime.Status.OK_STATUS, cleared), () -> assertNull(creator.clearJob),
			() -> assertNotSame(dataSet, creator.findType(TypeCreatorFixture.CONTEXT, "JSDataSet"), "after the clear job also the static types are new"),
			() -> assertNotSame(formsAfterFlush, creator.findType(TypeCreatorFixture.CONTEXT, "Forms<sol>")));
	}

	private static IResourceDelta file(String name)
	{
		IFile file = mock(IFile.class);
		doReturn(name).when(file).getName();
		IResourceDelta delta = mock(IResourceDelta.class);
		doReturn(file).when(delta).getResource();
		doReturn(Integer.valueOf(IResourceDelta.ADDED)).when(delta).getKind();
		return delta;
	}

	private static IResourceChangeEvent event(IResourceDelta... files)
	{
		IResourceDelta folder = mock(IResourceDelta.class);
		doReturn(mock(IFolder.class)).when(folder).getResource();
		doReturn(files).when(folder).getAffectedChildren();
		IResourceDelta root = mock(IResourceDelta.class);
		doReturn(new IResourceDelta[] { folder }).when(root).getAffectedChildren();
		IResourceChangeEvent event = mock(IResourceChangeEvent.class);
		doReturn(root).when(event).getDelta();
		return event;
	}
}
