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

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;

/**
 * Cache of the inferred value collections per script file.
 * <p>
 * Items that are still being built (the value collection they hold is still mutable) are kept in a per thread "pending" map, so
 * that a nested lookup of the same file on the same thread (recursion) still finds the partial collection, but no other thread
 * can see (and merge) a collection that is still being filled. They are only moved to the shared map when the outermost
 * lookup of that thread is done, at which point the collections are immutable.
 *
 * @since 2026.12
 */
final class ValueCollectionCache
{
	private final Map<IFile, ValueCollectionCacheItem> shared = new ConcurrentHashMap<>();

	private final ThreadLocal<Map<IFile, ValueCollectionCacheItem>> pending = ThreadLocal.withInitial(HashMap::new);

	/**
	 * Looks in the pending items of the current thread first (recursion), then in the shared items.
	 */
	ValueCollectionCacheItem get(Object resource)
	{
		ValueCollectionCacheItem item = pending.get().get(resource);
		if (item != null) return item;
		return shared.get(resource);
	}

	void putPending(IFile file, ValueCollectionCacheItem item)
	{
		pending.get().put(file, item);
	}

	void publishPending()
	{
		Map<IFile, ValueCollectionCacheItem> items = pending.get();
		shared.putAll(items);
		items.clear();
	}

	void discardPending()
	{
		pending.get().clear();
	}

	/**
	 * Removes the item of the given resource and all the items that depend on it, from the shared and the pending items.
	 */
	void invalidate(IResource resource)
	{
		shared.values().removeIf(item -> item.files().contains(resource));
		shared.remove(resource);
		Map<IFile, ValueCollectionCacheItem> items = pending.get();
		items.values().removeIf(item -> item.files().contains(resource));
		items.remove(resource);
	}

	void clear()
	{
		shared.clear();
	}
}
