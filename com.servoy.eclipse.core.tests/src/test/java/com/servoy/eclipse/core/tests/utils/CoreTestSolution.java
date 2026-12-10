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

package com.servoy.eclipse.core.tests.utils;

import java.rmi.RemoteException;
import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import java.util.Properties;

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
import com.servoy.j2db.persistence.Template;
import com.servoy.j2db.util.UUID;

/**
 * Real, empty root objects for the plain tests of this bundle, built through the public API: an in-memory repository that
 * creates a solution with a change handler, so forms and relations can be created with createNewForm / createNewRelation
 * (the constructors of Solution, Form and Relation are not public), and templates with a given content.
 */
public final class CoreTestSolution
{
	private CoreTestSolution()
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

	/** a template with the given (json) content */
	public static Template newTemplate(String name, String content) throws RepositoryException
	{
		Template template = (Template)new Repository().createNewRootObject(name, IRepository.TEMPLATES, UUID.randomUUID());
		template.setContent(content);
		return template;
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
}
