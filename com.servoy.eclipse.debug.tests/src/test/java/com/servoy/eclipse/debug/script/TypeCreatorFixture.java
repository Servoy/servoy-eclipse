package com.servoy.eclipse.debug.script;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.withSettings;

import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IPath;
import org.eclipse.dltk.javascript.typeinfo.model.Member;
import org.eclipse.dltk.javascript.typeinfo.model.Type;
import org.mockito.MockedStatic;

import com.servoy.eclipse.debug.tests.utils.ScriptContextFixture;
import com.servoy.eclipse.model.extensions.IDataSourceManager;
import com.servoy.eclipse.model.ngpackages.BaseNGPackageManager;
import com.servoy.j2db.IApplication;
import com.servoy.j2db.dataprocessing.IFoundSetManagerInternal;
import com.servoy.j2db.documentation.ClientSupport;
import com.servoy.j2db.persistence.Column;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IDataProvider;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.Relation;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.plugins.IClientPlugin;
import com.servoy.j2db.plugins.IPluginManager;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * A {@link TypeCreator} for the active solution "sol" of a {@link ScriptContextFixture}, with the design client, its plugin
 * manager and foundset manager, the NG package manager, the data source manager, the repository of the solution and the
 * application server's server manager mocked, so that its types can be created outside a running Servoy Developer. The
 * active solution's client type is NG. Close it after the test; it closes its static mock first.
 */
class TypeCreatorFixture implements AutoCloseable
{
	static final String CONTEXT = ScriptContextFixture.SOLUTION;

	final ScriptContextFixture fx;
	final IApplication designClient = mock(IApplication.class);
	final IPluginManager pluginManager = mock(IPluginManager.class);
	final IFoundSetManagerInternal foundSetManager = mock(IFoundSetManagerInternal.class);
	final List<IClientPlugin> plugins = new ArrayList<>();
	final BaseNGPackageManager ngPackageManager = mock(BaseNGPackageManager.class);
	final IDataSourceManager dataSourceManager = mock(IDataSourceManager.class);
	final IRepository repository = mock(IRepository.class);
	final IApplicationServerSingleton applicationServer = mock(IApplicationServerSingleton.class);
	final IServerManagerInternal serverManager = mock(IServerManagerInternal.class);
	/** The valid server "db" of the repository and the server manager. */
	final IServer server = mock(IServer.class, withSettings().extraInterfaces(IServerInternal.class));
	final MockedStatic<ApplicationServerRegistry> registry;
	private MockedStatic<ResourcesPlugin> resources;
	final TypeCreator creator;

	/** The constant types ElementResolver knew before; the type creator registers more of them when it initializes. */
	private final Map<String, String> constantTypeNames = new HashMap<>(ElementResolver.constantTypeNames);

	TypeCreatorFixture()
	{
		fx = new ScriptContextFixture();
		try
		{
			registry = mockStatic(ApplicationServerRegistry.class);
			registry.when(ApplicationServerRegistry::get).thenReturn(applicationServer);
		}
		catch (RuntimeException | Error e)
		{
			fx.close();
			throw e;
		}
		doReturn(serverManager).when(applicationServer).getServerManager();
		doReturn(new String[0]).when(serverManager).getServerNames(false, false, true, true);
		doReturn(designClient).when(fx.core).getDesignClient();
		doReturn(pluginManager).when(designClient).getPluginManager();
		doReturn(foundSetManager).when(designClient).getFoundSetManager();
		doReturn(new Properties()).when(designClient).getSettings();
		doReturn(new HashMap<>()).when(designClient).getRuntimeProperties();
		doReturn(plugins).when(pluginManager).getPlugins(any());
		doReturn(ngPackageManager).when(fx.finderModel).getNGPackageManager();
		doReturn(dataSourceManager).when(fx.finderModel).getDataSourceManager();
		doReturn(fx.flattenedSolution).when(fx.finderModel).getFlattenedSolution();
		doReturn(fx.flattenedSolution).when(fx.developerModel).getFlattenedSolution();
		doReturn(repository).when(fx.solution).getRepository();
		doReturn(ClientSupport.ng).when(fx.developerModel).getActiveSolutionClientType();
		try
		{
			doReturn("db").when(server).getName();
			doReturn(Boolean.TRUE).when(server).isValid();
			doReturn(server).when(repository).getServer("db");
		}
		catch (RepositoryException | RemoteException e)
		{
			throw new IllegalStateException(e);
		}
		doReturn(server).when(serverManager).getServer("db");
		try
		{
			doAnswer(invocation -> Collections.emptyIterator()).when(fx.flattenedSolution).getRelations(any(), anyBoolean(), anyBoolean(), anyBoolean(),
				anyBoolean(), anyBoolean());
		}
		catch (RepositoryException e)
		{
			throw new IllegalStateException(e);
		}
		creator = new TypeCreator();
	}

	/** The type of this name, created by the type creator for the solution context. */
	Type type(String name)
	{
		return creator.findType(CONTEXT, name);
	}

	/**
	 * A table db:/db/<name> of a valid server "db" with these columns, known to the repository, the server manager, the data
	 * source manager and the flattened solution, which has no foundset methods (table nodes) for it.
	 */
	ITable table(String name, Column... columns) throws Exception
	{
		String dataSource = "db:/db/" + name;
		ITable table = mock(ITable.class);
		doReturn(dataSource).when(table).getDataSource();
		doReturn(List.of(columns)).when(table).getColumns();
		doReturn(table).when(server).getTable(name);
		doReturn(table).when(fx.flattenedSolution).getTable(dataSource);
		doReturn(server).when(fx.flattenedSolution).getServer(dataSource);
		doReturn(table).when(dataSourceManager).getDataSource(dataSource);
		doReturn(Collections.emptyIterator()).when(fx.flattenedSolution).getTableNodes(table);
		return table;
	}

	/** A column with this name and Servoy column type (IColumnTypes). */
	static Column column(String name, int type)
	{
		Column column = mock(Column.class);
		doReturn(name).when(column).getDataProviderID();
		doReturn(Integer.valueOf(type)).when(column).getDataProviderType();
		return column;
	}

	/** A relation of the solution from db:/db/<primary> to db:/db/<foreign>, without keys, found by name in the solution. */
	Relation relation(String name, String primary, String foreign) throws Exception
	{
		Relation relation = mock(Relation.class);
		doReturn(name).when(relation).getName();
		doReturn("db:/db/" + primary).when(relation).getPrimaryDataSource();
		doReturn("db:/db/" + foreign).when(relation).getForeignDataSource();
		doReturn("db").when(relation).getPrimaryServerName();
		doReturn("db").when(relation).getForeignServerName();
		doReturn(primary).when(relation).getPrimaryTableName();
		doReturn(foreign).when(relation).getForeignTableName();
		doReturn(fx.solution).when(relation).getRootObject();
		doReturn(new IDataProvider[0]).when(relation).getPrimaryDataProviders(any());
		doReturn(new Column[0]).when(relation).getForeignColumns(any());
		doReturn(relation).when(fx.flattenedSolution).getRelation(name);
		return relation;
	}

	/** A form of the solution on this data source, which is its own flattened form. */
	Form form(String name, String dataSource)
	{
		Form form = mock(Form.class);
		doReturn(name).when(form).getName();
		doReturn(dataSource).when(form).getDataSource();
		doReturn(Boolean.FALSE).when(form).isFormComponent();
		doReturn(List.of()).when(form).getFlattenedObjects(any());
		doReturn(form).when(fx.flattenedSolution).getForm(name);
		doReturn(form).when(fx.flattenedSolution).getFlattenedForm(form);
		return form;
	}

	static Member member(Type type, String name)
	{
		for (Member member : type.getMembers())
		{
			if (name.equals(member.getName())) return member;
		}
		return null;
	}

	static List<Member> members(Type type, String name)
	{
		List<Member> result = new ArrayList<>();
		for (Member member : type.getMembers())
		{
			if (name.equals(member.getName())) result.add(member);
		}
		return result;
	}

	/**
	 * Mocks the workspace that {@code ResourcesPlugin} gives: its root returns a mocked file for every path and no file for a
	 * location. Closed by {@link #close()}.
	 */
	IWorkspaceRoot workspace()
	{
		IWorkspaceRoot root = mock(IWorkspaceRoot.class);
		doAnswer(invocation -> mock(IFile.class)).when(root).getFile(any(IPath.class));
		IWorkspace workspace = mock(IWorkspace.class);
		doReturn(root).when(workspace).getRoot();
		resources = mockStatic(ResourcesPlugin.class);
		resources.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);
		return root;
	}

	@Override
	public void close()
	{
		try
		{
			if (resources != null) resources.close();
			registry.close();
		}
		finally
		{
			ElementResolver.constantTypeNames.clear();
			ElementResolver.constantTypeNames.putAll(constantTypeNames);
			fx.close();
		}
	}
}
