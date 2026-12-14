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
package com.servoy.eclipse.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.eclipse.core.internal.resources.Workspace;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResourceDelta;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.dltk.compiler.problem.IProblemReporter;
import org.eclipse.dltk.javascript.parser.JavaScriptParserUtil;
import org.eclipse.text.edits.InsertEdit;
import org.eclipse.text.edits.MultiTextEdit;
import org.eclipse.text.edits.ReplaceEdit;
import org.eclipse.text.edits.TextEdit;
import org.eclipse.ui.PlatformUI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.ngpackages.NGPackageManager;
import com.servoy.eclipse.core.repository.EclipseUserManager;
import com.servoy.eclipse.core.repository.SwitchableEclipseUserManager;
import com.servoy.eclipse.core.tests.utils.CoreTestSolution;
import com.servoy.eclipse.core.tests.utils.ScriptParserPreferences;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.eclipse.model.repository.EclipseRepository;
import com.servoy.eclipse.ngclient.startup.resourceprovider.ResourceProvider;
import com.servoy.j2db.documentation.ClientSupport;
import com.servoy.j2db.persistence.DummyValidator;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.ScriptVariable;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.SolutionMetaData;
import com.servoy.j2db.persistence.Style;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * The parts of the developer model that work on what changed in the resources project (styles, .dbi and .sec files), on the JSDoc of a
 * saved script file, and its listeners and state. A real ServoyModel is created; the workspace, the workbench, the web packages, the
 * servers and the user manager are mocks, the solutions and scripts are real.
 */
@SuppressWarnings("restriction")
class ServoyModelChangesTest
{
	private MockedStatic<ResourcesPlugin> resourcesPlugin;
	private MockedStatic<PlatformUI> platformUI;
	private MockedStatic<ResourceProvider> resourceProvider;
	private MockedConstruction<NGPackageManager> packageManagers;
	private ScriptParserPreferences preferences;
	private final IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
	private final IServerManagerInternal serverManager = mock(IServerManagerInternal.class);
	private final EclipseRepository repository = mock(EclipseRepository.class, withSettings().defaultAnswer(org.mockito.Mockito.CALLS_REAL_METHODS));
	private final EclipseUserManager userManager = mock(EclipseUserManager.class);
	private final DataModelManager dmm = mock(DataModelManager.class);
	private TestModel model;

	/** the model with the state the resources project and the active solution would give it */
	private static class TestModel extends ServoyModel
	{
		void dataModelManager(DataModelManager manager)
		{
			dataModelManager = manager;
		}

		void activeProject(ServoyProject project)
		{
			activeProject = project;
		}
	}

	@BeforeEach
	void setUp()
	{
		resourcesPlugin = mockStatic(ResourcesPlugin.class);
		resourcesPlugin.when(ResourcesPlugin::getWorkspace).thenReturn(mock(Workspace.class, RETURNS_DEEP_STUBS));
		platformUI = mockStatic(PlatformUI.class, RETURNS_DEEP_STUBS);
		resourceProvider = mockStatic(ResourceProvider.class);
		resourceProvider.when(ResourceProvider::getDefaultPackageNames).thenReturn(Set.of());
		packageManagers = mockConstruction(NGPackageManager.class);
		preferences = new ScriptParserPreferences();
		model = new TestModel();
		model.dataModelManager(dmm);

		SwitchableEclipseUserManager switchable = mock(SwitchableEclipseUserManager.class);
		when(switchable.getEclipseUserManager()).thenReturn(userManager);
		when(appServer.getUserManager()).thenReturn(switchable);
		when(appServer.getServerManager()).thenReturn(serverManager);
		when(appServer.getDeveloperRepository()).thenReturn(repository);
		ApplicationServerRegistry.destroy();
		ApplicationServerRegistry.setApplicationServerSingleton(appServer);
	}

	@AfterEach
	void tearDown()
	{
		ApplicationServerRegistry.destroy();
		preferences.close();
		packageManagers.close();
		resourceProvider.close();
		platformUI.close();
		resourcesPlugin.close();
	}

	/** a resource delta of a file in datasources/<server>/ of a resources project */
	private static IResourceDelta datasourceFile(String server, String fileName, int kind)
	{
		IProject resources = mock(IProject.class);
		IFolder datasources = mock(IFolder.class);
		when(datasources.getName()).thenReturn("datasources");
		when(datasources.getParent()).thenReturn(resources);
		IFolder serverFolder = mock(IFolder.class);
		when(serverFolder.getName()).thenReturn(server);
		when(serverFolder.getParent()).thenReturn(datasources);
		IFile file = mock(IFile.class);
		when(file.getName()).thenReturn(fileName);
		when(file.getParent()).thenReturn(serverFolder);
		IResourceDelta delta = mock(IResourceDelta.class);
		when(delta.getResource()).thenReturn(file);
		when(Integer.valueOf(delta.getKind())).thenReturn(Integer.valueOf(kind));
		return delta;
	}

	// ---- security files ----

	@Test
	void aChangedUsersFileReloadsAllSecurityInformation()
	{
		IResourceDelta users = datasourceFile("crm", "security.security", IResourceDelta.CHANGED);
		IFile usersFile = (IFile)users.getResource();
		when(dmm.getSecurityFile()).thenReturn(usersFile);

		assertTrue(model.handleChangedSecurityFiles(List.of(users)));

		verify(userManager).reloadAllSecurityInformation();
	}

	@Test
	void aChangedTableSecurityFileReloadsTheSecurityOfThatTable() throws Exception
	{
		IServer server = mock(IServer.class);
		when(server.getTable("orders")).thenReturn(mock(ITable.class));
		when(serverManager.getServer("crm")).thenReturn(server);

		assertTrue(model.handleChangedSecurityFiles(List.of(datasourceFile("crm", "orders.sec", IResourceDelta.CHANGED))));

		verify(userManager).reloadSecurityInfo("crm", "orders");
		verify(userManager, never()).reloadAllSecurityInformation();
	}

	@Test
	void aSecurityFileOfAnUnknownTableOrWhileTheUserManagerWritesReloadsNothing() throws Exception
	{
		IServer server = mock(IServer.class);
		when(serverManager.getServer("crm")).thenReturn(server);
		assertFalse(model.handleChangedSecurityFiles(List.of(datasourceFile("crm", "gone.sec", IResourceDelta.CHANGED))));

		when(server.getTable("orders")).thenReturn(mock(ITable.class));
		when(Boolean.valueOf(userManager.isWritingResources())).thenReturn(Boolean.TRUE);
		assertTrue(model.handleChangedSecurityFiles(List.of(datasourceFile("crm", "orders.sec", IResourceDelta.CHANGED))),
			"the file changed, but the user manager wrote it itself");

		verify(userManager, never()).reloadSecurityInfo(anyString(), anyString());
	}

	@Test
	void moreThanOneChangedSecurityFileReloadsEverythingOnce()
	{
		assertFalse(model.handleChangedSecurityFiles(List.of(datasourceFile("crm", "a.sec", IResourceDelta.CHANGED),
			datasourceFile("crm", "b.sec", IResourceDelta.CHANGED))));

		verify(userManager).reloadAllSecurityInformation();
		verify(userManager, never()).reloadSecurityInfo(anyString(), anyString());
	}

	// ---- column information (.dbi) ----

	private IServerInternal server(String name)
	{
		IServerInternal server = mock(IServerInternal.class, withSettings().extraInterfaces(IServer.class));
		when(serverManager.getServer(name)).thenReturn((IServer)server);
		return server;
	}

	@Test
	void aChangedDbiFileReloadsTheColumnInfoOfTheTableAndItsPartitions() throws Exception
	{
		IServerInternal crm = server("crm");
		ITable orders = mock(ITable.class);
		when(Boolean.valueOf(crm.hasTable("orders"))).thenReturn(Boolean.TRUE);
		when(crm.getTable("orders")).thenReturn(orders);

		assertTrue(model.handleChangedColumnInformation(List.of(datasourceFile("crm", "orders.dbi", IResourceDelta.CHANGED))));

		verify(dmm).loadAllColumnInfo(orders);
		verify(dmm).reloadPartitionsColumnInfo(orders);
		verify(dmm, never()).updateMarkerStatesForMissingTable(any(), anyString(), anyString());
	}

	@Test
	void aDbiFileOfAMissingTableUpdatesTheMissingTableMarkers() throws Exception
	{
		server("crm");
		IResourceDelta dbi = datasourceFile("crm", "gone.dbi", IResourceDelta.ADDED);

		assertFalse(model.handleChangedColumnInformation(List.of(dbi)));

		verify(dmm).updateMarkerStatesForMissingTable(dbi, "crm", "gone");
		verify(dmm, never()).loadAllColumnInfo(any());
	}

	@Test
	void theDbiFilesOfPartitionsTempTablesOwnWritesAndMarkerChangesAreIgnored() throws Exception
	{
		IServerInternal crm = server("crm");
		when(Boolean.valueOf(crm.isTableMarkedAsPartition("orders_2026"))).thenReturn(Boolean.TRUE);
		when(Boolean.valueOf(crm.hasTable(anyString()))).thenReturn(Boolean.TRUE);
		IResourceDelta written = datasourceFile("crm", "orders.dbi", IResourceDelta.CHANGED);
		when(Boolean.valueOf(dmm.isWritingMarkerFreeDBIFile((IFile)written.getResource()))).thenReturn(Boolean.TRUE);
		IResourceDelta markersOnly = datasourceFile("crm", "customers.dbi", IResourceDelta.CHANGED);
		when(Integer.valueOf(markersOnly.getFlags())).thenReturn(Integer.valueOf(IResourceDelta.MARKERS));

		assertFalse(model.handleChangedColumnInformation(List.of(datasourceFile("crm", "orders_2026.dbi", IResourceDelta.CHANGED), written,
			datasourceFile("crm", "temp_import.dbi", IResourceDelta.CHANGED), markersOnly)));

		verify(dmm, never()).loadAllColumnInfo(any());
		verify(dmm, never()).updateMarkerStatesForMissingTable(any(), anyString(), anyString());
	}

	@Test
	void withoutADataModelManagerNoColumnInfoIsReloaded()
	{
		model.dataModelManager(null);

		assertFalse(model.handleChangedColumnInformation(List.of(datasourceFile("crm", "orders.dbi", IResourceDelta.CHANGED))));
	}

	// ---- string resources (styles) ----

	@org.junit.jupiter.api.io.TempDir
	java.nio.file.Path dir;

	private IResourceDelta styleFile(String fileName, int kind) throws Exception
	{
		java.nio.file.Path onDisk = dir.resolve(fileName);
		java.nio.file.Files.writeString(onDisk, ".label { color: blue; }");
		IFile file = mock(IFile.class);
		when(file.getName()).thenReturn(fileName);
		when(file.getLocationURI()).thenReturn(onDisk.toUri());
		IResourceDelta delta = mock(IResourceDelta.class);
		when(delta.getResource()).thenReturn(file);
		when(Integer.valueOf(delta.getKind())).thenReturn(Integer.valueOf(kind));
		return delta;
	}

	@Test
	void aRemovedStyleFileRemovesTheStyleFromTheRepository() throws Exception
	{
		Style style = mock(Style.class);
		com.servoy.j2db.util.UUID uuid = com.servoy.j2db.util.UUID.randomUUID();
		when(style.getUUID()).thenReturn(uuid);
		org.mockito.Mockito.doReturn(style).when(repository).getActiveRootObject("blue", IRepository.STYLES);
		org.mockito.Mockito.doNothing().when(repository).removeRootObject(uuid);
		List<com.servoy.j2db.persistence.IPersist> modified = new ArrayList<>();

		assertTrue(model.handleChangedStringResources(IRepository.STYLES, List.of(styleFile("blue.css", IResourceDelta.REMOVED)), modified));

		verify(repository).removeRootObject(uuid);
		assertEquals(List.of(style), modified);
	}

	@Test
	void aChangedStyleFileReloadsTheStyle() throws Exception
	{
		Style style = mock(Style.class);
		org.mockito.Mockito.doReturn(style).when(repository).getActiveRootObject("blue", IRepository.STYLES);
		List<com.servoy.j2db.persistence.IPersist> modified = new ArrayList<>();

		assertFalse(model.handleChangedStringResources(IRepository.STYLES, List.of(styleFile("blue.css", IResourceDelta.CHANGED)), modified),
			"a change adds or removes no style");

		verify(style).loadFromFile(dir.resolve("blue.css").toFile());
		verify(style).updateLastModifiedTime();
		verify(style).clearChanged();
		assertEquals(List.of(style), modified);
	}

	@Test
	void aChangedFileWithoutItsStyleOrWithoutANameIsSkipped() throws Exception
	{
		org.mockito.Mockito.doReturn(null).when(repository).getActiveRootObject(anyString(), org.mockito.ArgumentMatchers.anyInt());
		List<com.servoy.j2db.persistence.IPersist> modified = new ArrayList<>();

		assertFalse(model.handleChangedStringResources(IRepository.STYLES,
			List.of(styleFile("unknown.css", IResourceDelta.CHANGED), styleFile(".css", IResourceDelta.CHANGED)), modified));

		assertTrue(modified.isEmpty());
	}

	// ---- the JSDoc of a saved script file ----

	private MultiTextEdit changesOf(com.servoy.j2db.persistence.IPersist saved, String script)
	{
		ServoyModel parsing = new ServoyModel()
		{
			@Override
			org.eclipse.dltk.javascript.ast.Script parseScriptFile(IFile scriptFile)
			{
				return JavaScriptParserUtil.parse(script, mock(IProblemReporter.class));
			}
		};
		IFile file = mock(IFile.class);
		when(file.getProject()).thenReturn(null);
		return parsing.getScriptFileChanges(saved, file);
	}

	@Test
	void aFunctionWithoutJSDocGetsItsCommentInserted() throws Exception
	{
		Solution solution = CoreTestSolution.newSolution("crm");
		Form form = solution.createNewForm(DummyValidator.INSTANCE, null, "orders", null, false, new Dimension(300, 200));
		ScriptMethod method = form.createNewScriptMethod(DummyValidator.INSTANCE, "onShow");
		method.setDeclaration("function onShow() {}");
		String script = "var x = 1;\nfunction onShow() {}\n";

		MultiTextEdit edit = changesOf(method, script);

		TextEdit[] children = edit.getChildren();
		assertEquals(1, children.length);
		InsertEdit insert = (InsertEdit)children[0];
		assertEquals(script.indexOf("function"), insert.getOffset());
		assertTrue(insert.getText().startsWith("/**"), insert.getText());
		assertTrue(insert.getText().contains(method.getUUID().toString()), insert.getText());
		assertTrue(method.isChanged(), "the method is written again with its comment");
	}

	@Test
	void anOutdatedJSDocOfAScopeVariableIsReplaced() throws Exception
	{
		Solution solution = CoreTestSolution.newSolution("crm");
		ScriptVariable counter = solution.createNewScriptVariable(DummyValidator.INSTANCE, "globals", "counter", IColumnTypes.INTEGER);
		String script = "/**\n * old\n */\nvar counter = 0;\n";

		MultiTextEdit edit = changesOf(counter, script);

		ReplaceEdit replace = (ReplaceEdit)edit.getChildren()[0];
		assertEquals(0, replace.getOffset());
		assertTrue(replace.getText().contains(counter.getUUID().toString()), replace.getText());
	}

	@Test
	void statementsOfOtherPersistsAreLeftAlone() throws Exception
	{
		Solution solution = CoreTestSolution.newSolution("crm");
		Form form = solution.createNewForm(DummyValidator.INSTANCE, null, "orders", null, false, new Dimension(300, 200));
		ScriptMethod method = form.createNewScriptMethod(DummyValidator.INSTANCE, "onShow");

		MultiTextEdit edit = changesOf(method, "function somethingElse() {}\nvar notAVariable = 1;\nonShow();\n");

		assertEquals(0, edit.getChildren().length);
	}

	// ---- listeners and state ----

	@Test
	void theI18nAndSolutionMetaDataListenersAreToldAndAFailingOneDoesNotStopTheOthers() throws Exception
	{
		List<String> told = new ArrayList<>();
		model.addI18NChangeListener(() -> {
			throw new IllegalStateException("broken listener");
		});
		model.addI18NChangeListener(() -> told.add("i18n"));
		Solution changed = CoreTestSolution.newSolution("crm");
		model.addSolutionMetaDataChangeListener(solution -> told.add("meta " + solution.getName()));

		model.fireI18NChanged();
		model.fireSolutionMetaDataChanged(changed);

		assertEquals(List.of("i18n", "meta crm"), told);
	}

	@Test
	void theImportFlagTellsItsListenersAndSuppressesProblemMarkersOnlyWhenItChanges()
	{
		List<Boolean> told = new ArrayList<>();
		model.addSolutionImportInProgressListener(inProgress -> told.add(Boolean.valueOf(inProgress)));

		model.setSolutionImportInProgressFlag(true);
		model.setSolutionImportInProgressFlag(true);
		model.setSolutionImportInProgressFlag(false);

		assertEquals(List.of(Boolean.TRUE, Boolean.FALSE), told);
		assertFalse(model.isSolutionImportInProgress());
		verify(dmm).suppressProblemMarkers(true);
		verify(dmm).suppressProblemMarkers(false);
	}

	@Test
	void theClientTypeFollowsTheSolutionTypeOfTheActiveSolution() throws Exception
	{
		assertNull(model.getActiveSolutionClientType(), "no active solution");
		assertFalse(model.isActiveSolutionNGClient());

		Solution solution = CoreTestSolution.newSolution("crm");
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingSolution()).thenReturn(solution);
		model.activeProject(project);

		solution.setSolutionType(SolutionMetaData.MOBILE);
		assertSame(ClientSupport.mc, model.getActiveSolutionClientType());
		assertTrue(model.isActiveSolutionMobile());
		solution.setSolutionType(SolutionMetaData.NG_CLIENT_ONLY);
		assertSame(ClientSupport.ng, model.getActiveSolutionClientType());
		assertTrue(model.isActiveSolutionNGClient());
		assertFalse(model.isActiveSolutionWeb());
		assertFalse(model.isActiveSolutionSmartClient());
		solution.setSolutionType(SolutionMetaData.SOLUTION);
		assertSame(ClientSupport.Default, model.getActiveSolutionClientType());
	}
}
