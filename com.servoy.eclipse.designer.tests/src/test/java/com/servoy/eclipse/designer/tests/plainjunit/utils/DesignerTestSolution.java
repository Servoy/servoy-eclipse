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

package com.servoy.eclipse.designer.tests.plainjunit.utils;

import java.rmi.RemoteException;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

import org.mockito.Mockito;
import org.sablo.InMemPackageReader;
import org.sablo.specification.Package.IPackageReader;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebServiceSpecProvider;

import com.servoy.j2db.AbstractActiveSolutionHandler;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.AbstractRepository;
import com.servoy.j2db.persistence.ChangeHandler;
import com.servoy.j2db.persistence.ContentSpec;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.IRootObject;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.RootObjectMetaData;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.StaticContentSpecLoader;
import com.servoy.j2db.server.ngclient.DefaultComponentPropertiesProvider;
import com.servoy.j2db.server.ngclient.FormElementHelper;
import com.servoy.j2db.server.ngclient.property.types.Types;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.UUID;

/**
 * Real persists and real component specs for the plain designer tests: an in-memory repository that creates a solution with a change handler (so
 * forms, components and custom types can be created the way the designer does), a flattened solution over it, and component specs loaded into
 * the real spec provider from in-memory spec files. The spec files are trimmed copies of the specs of the component packages
 * (bootstrapcomponents, servoy-extra-components): only the properties the designer code under test reads.
 */
public final class DesignerTestSolution
{
	private DesignerTestSolution()
	{
	}

	/** an in-memory repository, as the ngclient tests use */
	private static final class Repository extends AbstractRepository
	{
		private RootObjectMetaData metaData;
		private IRootObject rootObject;

		Repository()
		{
			super(null);
		}

		@Override
		public IRootObject createNewRootObject(String name, int objectTypeId, UUID uuid) throws RepositoryException
		{
			metaData = createRootObjectMetaData(uuid, name, objectTypeId, 1, 1);
			rootObject = createRootObject(metaData);
			return rootObject;
		}

		@Override
		protected Collection<RootObjectMetaData> loadRootObjectMetaDatas()
		{
			return Arrays.asList(metaData);
		}

		@Override
		protected IRootObject loadRootObject(RootObjectMetaData romd, int releaseNumber)
		{
			return rootObject;
		}

		@Override
		protected ContentSpec loadContentSpec()
		{
			return StaticContentSpecLoader.getContentSpec();
		}

		@Override
		public void setUserProperties(int systemUserId, @SuppressWarnings("rawtypes") Map props)
		{
		}

		@Override
		public void setRootObjectActiveRelease(UUID rootObjectId, int releaseNumber)
		{
		}

		@Override
		public long[] getActiveRootObjectsLastModified(UUID[] rootObjectIds)
		{
			return null;
		}

		@Override
		public byte[] getMediaBlob(int blob_id)
		{
			return null;
		}

		@Override
		public Properties getUserProperties(int user_id)
		{
			return null;
		}

		@Override
		public void restoreObjectToCurrentRelease(IPersist persist)
		{
		}

		@Override
		public void updateRootObject(IRootObject root)
		{
		}
	}

	/** a new empty solution whose create-new methods work */
	public static Solution newSolution(String name) throws RepositoryException
	{
		Repository repository = new Repository();
		Solution solution = (Solution)repository.createNewRootObject(name, IRepository.SOLUTIONS, UUID.randomUUID());
		solution.setChangeHandler(new ChangeHandler(repository));
		return solution;
	}

	/** a flattened solution over the solution alone */
	public static FlattenedSolution flattened(Solution solution) throws RemoteException
	{
		return new FlattenedSolution()
		{
			{
				setSolutionAndModules(solution.getName(), new Solution[] { solution });
			}
		};
	}

	/** a flattened solution over the solution alone, loaded the way a client loads its main solution (the ngclient form generation needs that) */
	public static FlattenedSolution flattenedLikeClient(Solution solution) throws RemoteException, RepositoryException
	{
		FlattenedSolution flattened = new FlattenedSolution();
		flattened.setSolution(solution.getSolutionMetaData(), false, true, new AbstractActiveSolutionHandler(null)
		{
			@Override
			public IRepository getRepository()
			{
				return solution.getRepository();
			}
		});
		return flattened;
	}

	/**
	 * An application server whose local repository holds the solution: the ngclient form generation loads its own shared flattened solution from
	 * there. Pair with {@link #uninstallApplicationServer()}.
	 */
	public static void installApplicationServer(Solution solution)
	{
		IApplicationServerSingleton server = Mockito.mock(IApplicationServerSingleton.class);
		Mockito.when(server.getLocalRepository()).thenReturn(solution.getRepository());
		ApplicationServerRegistry.destroy();
		ApplicationServerRegistry.setApplicationServerSingleton(server);
	}

	public static void uninstallApplicationServer()
	{
		FormElementHelper.INSTANCE.reload();
		ApplicationServerRegistry.destroy();
	}

	private static final String MANIFEST = "Manifest-Version: 1.0\n" + "Bundle-Name: Designer test components\n" + "Bundle-SymbolicName: testcomponents\n" +
		"\n" + "Name: tabpanel/tabpanel.spec\n" + "Web-Component: True\n" + "\n" + "Name: button/button.spec\n" + "Web-Component: True\n" + "\n" +
		"Name: table/table.spec\n" + "Web-Component: True\n" + "\n" + "Name: formcomponent/formcomponent.spec\n" + "Web-Component: True\n" + "\n" + "Name: list/list.spec\n" + "Web-Component: True\n" + "\n" + "Name: row/row.spec\n" +
		"Web-Layout: True\n" + "\n" + "Name: column/column.spec\n" + "Web-Layout: True\n" + "\n" + "Name: composite/composite.spec\n" + "Web-Layout: True\n" + "\n" + "Name: grid/grid.spec\n" + "Web-Component: True\n";

	/**
	 * the table of bootstrapcomponents, trimmed: two properties the designer shows in its "autoshow" wizard (columns and the foundset) and a
	 * droppable array of columns
	 */
	public static final String TABLE = "test-table";

	private static final String TABLE_SPEC = "{\n" + "  \"name\": \"test-table\",\n" + "  \"displayName\": \"Table\",\n" + "  \"version\": 1,\n" +
		"  \"definition\": \"test/table/table.js\",\n" + "  \"libraries\": [],\n" + "  \"model\": {\n" +
		"    \"columns\": { \"type\": \"column[]\", \"droppable\": true, \"tags\": { \"wizard\": \"autoshow\" } },\n" +
		"    \"foundset\": { \"type\": \"foundset\", \"tags\": { \"wizard\": \"autoshow\" } },\n" + "    \"visible\": \"visible\"\n" + "  },\n" +
		"  \"handlers\": {},\n" + "  \"api\": {},\n" + "  \"types\": { \"column\": { \"headerText\": \"tagstring\" } }\n" + "}";

	/** a form component component: one property of the form component type, the form it shows */
	public static final String FORMCOMPONENT = "test-formcomponent";

	private static final String FORMCOMPONENT_SPEC = "{\n" + "  \"name\": \"test-formcomponent\",\n" + "  \"displayName\": \"FormComponent\",\n" + "  \"version\": 1,\n" +
		"  \"definition\": \"test/formcomponent/formcomponent.js\",\n" + "  \"libraries\": [],\n" + "  \"model\": {\n" +
		"    \"containedForm\": { \"type\": \"formcomponent\" },\n" + "    \"visible\": \"visible\"\n" + "  },\n" + "  \"handlers\": {},\n" + "  \"api\": {}\n" + "}";

	/** the package name the in memory reader gives to the test specs, and the names of the two layout specs in it */
	public static final String PACKAGE = "inmem";
	public static final String ROW = "row";
	public static final String COLUMN = "column";

	private static final String ROW_SPEC = "{\n" + "  \"name\": \"row\",\n" + "  \"displayName\": \"Row\",\n" + "  \"topContainer\": true,\n" +
		"  \"contains\": [\"column\"],\n" + "  \"model\": {}\n" + "}";

	private static final String COLUMN_SPEC = "{\n" + "  \"name\": \"column\",\n" + "  \"displayName\": \"Column\",\n" + "  \"contains\": [\"row\", \"*\"],\n" +
		"  \"model\": {}\n" + "}";

	/**
	 * a composite layout of the palette (like the row with columns of 12grid): its config makes a row with a class attribute, a column and a button
	 * in it
	 */
	public static final String COMPOSITE = "composite";

	private static final String COMPOSITE_SPEC = "{\n" + "  \"name\": \"composite\",\n" + "  \"displayName\": \"Row with column\",\n" +
		"  \"definition\": \"composite/composite.json\",\n" + "  \"contains\": [\"column\"],\n" + "  \"model\": {}\n" + "}";

	private static final String COMPOSITE_CONFIG = "{ \"layoutName\": \"row\", \"class\": \"row\", \"children\": [ { \"layoutName\": \"column\", \"model\": { \"class\": \"col\" } }, { \"componentName\": \"test-button\" } ] }";

	/**
	 * a grid like the one of the nggrids package, trimmed: an array of columns whose id must be unique when a column is copied (the wizard tag
	 * unique) and whose header has an initial value
	 */
	public static final String GRID = "test-grid";

	private static final String GRID_SPEC = "{\n" + "  \"name\": \"test-grid\",\n" + "  \"displayName\": \"Grid\",\n" + "  \"version\": 1,\n" +
		"  \"definition\": \"test/grid/grid.js\",\n" + "  \"libraries\": [],\n" + "  \"model\": {\n" +
		"    \"columns\": { \"type\": \"gridcolumn[]\", \"droppable\": true },\n" + "    \"visible\": \"visible\"\n" + "  },\n" +
		"  \"handlers\": {},\n" + "  \"api\": {},\n" + "  \"types\": { \"gridcolumn\": {\n" +
		"    \"id\": { \"type\": \"string\", \"tags\": { \"wizard\": { \"unique\": true } } },\n" +
		"    \"headerTitle\": { \"type\": \"string\", \"initialValue\": \"Header\" }\n" + "  } }\n" + "}";

	/** a list with exactly one property the designer shows in its "autoshow" wizard */
	public static final String LIST = "test-list";

	private static final String LIST_SPEC = "{\n" + "  \"name\": \"test-list\",\n" + "  \"displayName\": \"List\",\n" + "  \"version\": 1,\n" +
		"  \"definition\": \"test/list/list.js\",\n" + "  \"libraries\": [],\n" + "  \"model\": {\n" +
		"    \"rows\": { \"type\": \"row[]\", \"droppable\": true, \"tags\": { \"wizard\": \"autoshow\" } },\n" + "    \"visible\": \"visible\"\n" + "  },\n" +
		"  \"handlers\": {},\n" + "  \"api\": {},\n" + "  \"types\": { \"row\": { \"title\": \"tagstring\" } }\n" + "}";

	/** the tab panel of bootstrapcomponents: a droppable array of tabs, captioned in the designer by their text, then their form */
	public static final String TABPANEL = "test-tabpanel";

	private static final String TABPANEL_SPEC = "{\n" + "  \"name\": \"test-tabpanel\",\n" + "  \"displayName\": \"TabPanel\",\n" +
		"  \"version\": 1,\n" + "  \"definition\": \"test/tabpanel/tabpanel.js\",\n" + "  \"libraries\": [],\n" + "  \"model\": {\n" +
		"    \"tabs\": { \"type\": \"tab[]\", \"pushToServer\": \"deep\", \"droppable\": true },\n" +
		"    \"styleClass\": { \"type\": \"styleclass\" },\n" + "    \"visible\": \"visible\"\n" + "  },\n" + "  \"handlers\": {},\n" +
		"  \"api\": {},\n" + "  \"types\": {\n" + "    \"tab\": {\n" +
		"      \"containedForm\": { \"type\": \"form\", \"tags\": { \"useAsCaptionInDeveloper\": true, \"captionPriority\": 2 } },\n" +
		"      \"text\": { \"type\": \"tagstring\", \"tags\": { \"useAsCaptionInDeveloper\": true, \"captionPriority\": 1 } },\n" +
		"      \"name\": { \"type\": \"string\" }\n" + "    }\n" + "  }\n" + "}";

	/** the button of bootstrapcomponents: nothing droppable */
	public static final String BUTTON = "test-button";

	private static final String BUTTON_SPEC = "{\n" + "  \"name\": \"test-button\",\n" + "  \"displayName\": \"Button\",\n" +
		"  \"version\": 1,\n" + "  \"definition\": \"test/button/button.js\",\n" + "  \"libraries\": [],\n" + "  \"model\": {\n" +
		"    \"text\": { \"type\": \"tagstring\", \"initialValue\": \"Button\" },\n" + "    \"enabled\": { \"type\": \"enabled\", \"default\": true },\n" +
		"    \"visible\": \"visible\"\n" + "  },\n" + "  \"handlers\": { \"onActionMethodID\": { \"parameters\": [{ \"name\": \"event\", \"type\": \"JSEvent\" }] } },\n" +
		"  \"api\": {}\n" + "}";

	private static final String SERVICES_MANIFEST = "Manifest-Version: 1.0\n" + "Bundle-Name: Designer test services\n" + "Bundle-SymbolicName: testservices\n" + "\n" +
		"Name: typesRegistry/typesRegistry.spec\n" + "Web-Service: True\n";

	/** the types registry service of sablo, trimmed: the designer session sends the client side types of its components to it */
	private static final String TYPES_REGISTRY_SPEC = "{\n" + "  \"name\": \"$typesRegistry\",\n" + "  \"displayName\": \"Types registry\",\n" + "  \"version\": 1,\n" +
		"  \"definition\": \"sablo/js/types_registry.js\",\n" + "  \"libraries\": [],\n" + "  \"model\": {},\n" + "  \"api\": {\n" +
		"    \"addComponentClientSideSpecs\": { \"parameters\": [{ \"name\": \"componentSpecificationsFromServer\", \"type\": \"object\" }] },\n" +
		"    \"setServiceClientSideSpecs\": { \"parameters\": [{ \"name\": \"serviceSpecificationsFromServer\", \"type\": \"object\" }] }\n" + "  }\n" + "}";

	/** loads the test component specs into the real spec provider; pair with {@link #unloadComponentSpecs()} */
	public static void loadComponentSpecs()
	{
		Types.getTypesInstance().registerTypes();
		Map<String, String> files = new HashMap<>();
		files.put("tabpanel/tabpanel.spec", TABPANEL_SPEC);
		files.put("button/button.spec", BUTTON_SPEC);
		files.put("table/table.spec", TABLE_SPEC);
		files.put("formcomponent/formcomponent.spec", FORMCOMPONENT_SPEC);
		files.put("list/list.spec", LIST_SPEC);
		files.put("row/row.spec", ROW_SPEC);
		files.put("column/column.spec", COLUMN_SPEC);
		files.put("composite/composite.spec", COMPOSITE_SPEC);
		files.put("composite/composite.json", COMPOSITE_CONFIG);
		files.put("grid/grid.spec", GRID_SPEC);
		WebComponentSpecProvider.init(new IPackageReader[] { new InMemPackageReader(MANIFEST, files) }, DefaultComponentPropertiesProvider.instance);
	}

	/** loads the types registry service into the real service spec provider; pair with {@link #unloadServiceSpecs()} */
	public static void loadServiceSpecs()
	{
		Map<String, String> files = new HashMap<>();
		files.put("typesRegistry/typesRegistry.spec", TYPES_REGISTRY_SPEC);
		WebServiceSpecProvider.init(new IPackageReader[] { new InMemPackageReader(SERVICES_MANIFEST, files) });
	}

	public static void unloadServiceSpecs()
	{
		WebServiceSpecProvider.disposeInstance();
	}

	public static void unloadComponentSpecs()
	{
		WebComponentSpecProvider.disposeInstance();
	}
}
