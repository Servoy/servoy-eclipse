/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2010 Servoy BV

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
package com.servoy.eclipse.designer.editor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.core.repository.EclipseUserManager;
import com.servoy.eclipse.model.util.ModelUtils;
import com.servoy.eclipse.model.util.PersistFinder;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.eclipse.ui.util.ElementUtil;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.dataprocessing.IDataSet;
import com.servoy.j2db.persistence.AbstractBase;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IFormElement;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.NameComparator;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.server.ngclient.FormElementHelper;
import com.servoy.j2db.server.ngclient.template.FormTemplateGenerator;
import com.servoy.j2db.server.ngclient.utils.FormComponentUtils;
import com.servoy.j2db.server.ngclient.utils.FormComponentUtils.FCCCHandlerArgs;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.SecurityInfo;
import com.servoy.j2db.util.UUID;

/**
 * Model for setting security checkboxes in form editor security page.
 *
 * @author lvostinar
 */

public class ElementSettingsModel
{
	private String currentGroup;
	private final Map<String, Map<String, Integer>> securityInfo;
	private final List<String> permissionsToReset = new ArrayList<String>();
	private final Form form;

	public ElementSettingsModel(Form form)
	{
		this.form = form;
		securityInfo = new HashMap<String, Map<String, Integer>>();
	}

	/** Seam: the user manager of the running developer model, so that a plain unit test does not start the real model. */
	EclipseUserManager getUserManager()
	{
		return ServoyModelManager.getServoyModelManager().getServoyModel().getUserManager();
	}

	/** Seam: the client id of the application server, so that a plain unit test does not need a running application server. */
	String getClientId()
	{
		return ApplicationServerRegistry.get().getClientId();
	}

	/** Seam: tells the developer model that the persist changed, so that a plain unit test does not start the real model. */
	void firePersistChanged(IPersist form)
	{
		ServoyModelManager.getServoyModelManager().getServoyModel().firePersistChanged(false, form, false);
	}

	public void setCurrentGroup(String group)
	{
		this.currentGroup = group;
	}

	public boolean hasRight(IPersist element, int mask)
	{
		int access = getAccess(element);
		return (access & mask) != 0;
	}

	private int getAccess(IPersist element)
	{
		String uuidToString = element.getUUID().toString();
		String identifierToString = PersistFinder.INSTANCE.fromPersist(element).toJSONString();

		int access = form.getImplicitSecurityNoRights() ? IRepository.IMPLICIT_FORM_NO_ACCESS : IRepository.IMPLICIT_FORM_ACCESS;// default value
		Map<String, Integer> currentGroupSecurityInfo = securityInfo.get(currentGroup);

		Integer explicitAccessForThisElement = null;

		if (currentGroupSecurityInfo != null)
		{
			explicitAccessForThisElement = currentGroupSecurityInfo.get(identifierToString);
			if (explicitAccessForThisElement == null) explicitAccessForThisElement = currentGroupSecurityInfo.get(uuidToString);
		}

		if (explicitAccessForThisElement != null)
		{
			// we already had it read/used in this editor's map
			access = explicitAccessForThisElement.intValue();
		}
		else if (!permissionsToReset.contains(currentGroup))
		{
			// read it from the user manager
			List<SecurityInfo> infos = getUserManager().getSecurityInfos(currentGroup, form);
			if (infos != null)
			{
				// first check using PersistIdentifier - so it works OK for children of form components
				// for other elements it will be identical to the UUID anyway so it will match
				for (SecurityInfo info : infos)
				{
					if (info.element_uid.equals(identifierToString))
					{
						explicitAccessForThisElement = Integer.valueOf(info.access);
						break;
					}

				}
				// check using UUID as it worked before - as it might have been stored like that with old code even for children of from components
				if (explicitAccessForThisElement == null) for (SecurityInfo info : infos)
				{
					if (info.element_uid.equals(uuidToString))
					{
						explicitAccessForThisElement = Integer.valueOf(info.access);
						break;
					}

				}
				if (explicitAccessForThisElement != null) access = explicitAccessForThisElement.intValue();
			}
		}
		return access;
	}

	public IPersist setAccessRight(boolean hasRight, IPersist element, int mask)
	{
		int access = getAccess(element);
		if (hasRight) access = access | mask;
		else access = access & (~mask);
		UUID uuid = element.getUUID();
		try
		{
			element = ElementUtil.getOverridePersist(PersistContext.create(element, form));
			if (!uuid.equals(element.getUUID()))
			{
				firePersistChanged(element.getAncestor(IRepository.FORMS));
			}
		}
		catch (RepositoryException ex)
		{
			ServoyLog.logError(ex);
		}
		Map<String, Integer> currentGroupSecurityInfo = securityInfo.get(currentGroup);
		if (currentGroupSecurityInfo == null)
		{
			currentGroupSecurityInfo = new HashMap<String, Integer>();
			securityInfo.put(currentGroup, currentGroupSecurityInfo);
		}

		String persistIdentifierToString = PersistFinder.INSTANCE.fromPersist(element).toJSONString();
		currentGroupSecurityInfo.remove(uuid.toString());
		currentGroupSecurityInfo.remove(persistIdentifierToString);

		currentGroupSecurityInfo.put(persistIdentifierToString, Integer.valueOf(access));

		return element;
	}

	public void saveSecurityElements()
	{
		try
		{
			List<IPersist> formElements = getFormElements();
			String solutionName = form.getSolution().getName();
			for (String group : permissionsToReset)
			{
				getUserManager().resetFormSecurityAccess(
					getClientId(), group, form.getUUID());
			}
			for (String group : securityInfo.keySet())
			{
				Map<String, Integer> currentGroupSecurityInfo = securityInfo.get(group);
				if (currentGroupSecurityInfo != null)
				{
					for (String uid : currentGroupSecurityInfo.keySet())
					{
						if (formElements.stream().anyMatch(formElement -> (PersistFinder.INSTANCE.fromPersist(formElement).toJSONString().equals(uid) ||
							formElement.getUUID().toString().equals(uid))))
						{
							getUserManager().setFormSecurityAccess(
								getClientId(), group, currentGroupSecurityInfo.get(uid), form.getUUID(), uid, solutionName);
						}

					}
				}
			}
			securityInfo.clear();
			permissionsToReset.clear();
			boolean modified = false;
			IDataSet groups = getUserManager()
				.getGroups(getClientId());
			for (int i = 0; i < groups.getRowCount(); i++)
			{
				String groupName = groups.getRow(i)[1].toString();
				List<SecurityInfo> infos = getUserManager().getSecurityInfos(groupName, form);
				if (infos != null)
				{
					Iterator<SecurityInfo> it = infos.iterator();
					while (it.hasNext())
					{
						SecurityInfo info = it.next();
						String uid = info.element_uid;
						if (formElements.stream().noneMatch(formElement -> (PersistFinder.INSTANCE.fromPersist(formElement).toJSONString().equals(uid) ||
							formElement.getUUID().toString().equals(uid))))
						{
							// clean up access rights for elements that do not exist anymore
							it.remove();
							modified = true;
						}
					}
				}

			}
			if (modified)
			{
				getUserManager().writeSecurityInfoIfNeeded(form, false);
			}
		}
		catch (Exception ex)
		{
			ServoyLog.logError(ex);
		}
	}

	public List<IPersist> getFormElements()
	{
		ArrayList<IPersist> formElements = new ArrayList<IPersist>();

		FlattenedSolution flattenedSolution = ModelUtils.getEditingFlattenedSolution(form);
		Form flattenedForm = flattenedSolution.getFlattenedForm(form);
		List<IFormElement> elements = flattenedForm.getFlattenedObjects(NameComparator.INSTANCE);

		for (IFormElement elem : elements)
		{
			String name = elem.getName();
			if (name != null && name.length() != 0)
			{
				formElements.add(elem);
				if (FormTemplateGenerator.isWebcomponentBean(elem))
				{
					FormComponentUtils.addFormComponentComponentChildren(elem,
						ModelUtils.getEditingFlattenedSolution(form), true, (FCCCHandlerArgs<Void> args) -> {
							String ownName = ((AbstractBase)args.childFe())
								.getRuntimeProperty(FormElementHelper.FC_CHILD_ELEMENT_NAME_INSIDE_DIRECT_PARENT_FORM_COMPONENT);
							if (ownName != null && ownName.length() != 0)
							{
								formElements.add(args.childFe());
							}
							return null;
						}, null, true);
				}
			}
		}

		formElements.add(0, form);
		return formElements;
	}

	public Form getForm()
	{
		return form;
	}

	public void clearAllPermissions()
	{
		securityInfo.clear();
		IDataSet groups = getUserManager().getGroups(getClientId());
		groups.getRows().forEach(row -> permissionsToReset.add(row[1].toString()));
	}

	public void clearPermissionsForCurrentGroup()
	{
		if (currentGroup != null)
		{
			securityInfo.remove(currentGroup);
			permissionsToReset.add(currentGroup);
		}
	}
}
