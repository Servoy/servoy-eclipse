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
package com.servoy.eclipse.core.quickfix.security;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.json.JSONException;

import com.servoy.eclipse.model.repository.WorkspaceUserManager;
import com.servoy.eclipse.model.repository.WorkspaceUserManager.User;
import com.servoy.j2db.server.shared.SecurityInfo;

/**
 * Builds and reads the contents of the security files (the users/groups file and a form/table permission file) with the
 * same (de)serialization code that WorkspaceUserManager uses, so the quick fixes are tested on real file contents.
 */
final class SecurityTestFiles
{
	private SecurityTestFiles()
	{
	}

	/** the parsed contents of a users/groups file */
	record UsersAndGroups(List<String> groups, List<User> users, Map<String, List<String>> usersForGroups)
	{
	}

	static UsersAndGroups usersAndGroups()
	{
		return new UsersAndGroups(new ArrayList<>(), new ArrayList<>(), new HashMap<>());
	}

	static String write(UsersAndGroups content) throws JSONException
	{
		return WorkspaceUserManager.serializeUserAndGroupInfo(content.groups(), content.users(), content.usersForGroups());
	}

	static UsersAndGroups readUsersAndGroups(String fileContent) throws JSONException
	{
		UsersAndGroups content = usersAndGroups();
		WorkspaceUserManager.deserializeUserAndGroupInfo(fileContent, content.groups(), content.users(), content.usersForGroups());
		return content;
	}

	/** a permission file: group name -> (element uid -> access mask) */
	static String permissions(Map<String, Map<String, Integer>> accessPerGroup) throws JSONException
	{
		Map<String, List<SecurityInfo>> access = new HashMap<>();
		accessPerGroup.forEach((group, masks) -> {
			List<SecurityInfo> infos = new ArrayList<>();
			masks.forEach((element, mask) -> infos.add(new SecurityInfo(element, mask.intValue())));
			access.put(group, infos);
		});
		return WorkspaceUserManager.serializeSecurityPermissionInfo(access);
	}

	/** group name -> (element uid -> access mask) of a permission file */
	static Map<String, Map<String, Integer>> readPermissions(String fileContent) throws JSONException
	{
		Map<String, Map<String, Integer>> result = new HashMap<>();
		WorkspaceUserManager.deserializeSecurityPermissionInfo(fileContent).forEach((group, infos) -> {
			Map<String, Integer> masks = new HashMap<>();
			for (SecurityInfo info : infos)
			{
				masks.put(info.element_uid, Integer.valueOf(info.access));
			}
			result.put(group, masks);
		});
		return result;
	}
}
