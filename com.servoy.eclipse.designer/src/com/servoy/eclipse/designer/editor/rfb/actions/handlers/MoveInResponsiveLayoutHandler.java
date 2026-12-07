/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2015 Servoy BV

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

package com.servoy.eclipse.designer.editor.rfb.actions.handlers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;

import com.servoy.eclipse.ui.commands.CompoundCommand;
import org.eclipse.swt.widgets.Display;
import org.json.JSONArray;
import org.json.JSONObject;
import org.sablo.websocket.IServerService;

import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.model.util.ModelUtils;
import com.servoy.eclipse.model.util.PersistFinder;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.AbstractBase;
import com.servoy.j2db.persistence.IChildWebObject;
import com.servoy.j2db.persistence.IFlattenedPersistWrapper;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.ISupportBounds;
import com.servoy.j2db.persistence.ISupportChilds;
import com.servoy.j2db.persistence.ISupportExtendsID;
import com.servoy.j2db.persistence.ISupportFormElements;
import com.servoy.j2db.util.Debug;
import com.servoy.j2db.util.PersistHelper;
import com.servoy.j2db.util.PersistIdentifier;

/**
 * @author jcompagner
 *
 */
public class MoveInResponsiveLayoutHandler implements IServerService
{
	private final BaseVisualFormEditor editorPart;

	/**
	 * @param editorPart
	 */
	public MoveInResponsiveLayoutHandler(BaseVisualFormEditor editorPart)
	{
		this.editorPart = editorPart;
	}

	/** runs the change later in the UI thread; a seam so that the change can be tested without a display */
	protected void runInUIThread(Runnable runnable)
	{
		Display.getDefault().asyncExec(runnable);
	}

	/** tells the developer model that the persists changed, so the form designer refreshes them; a seam so that a plain unit test avoids the static model lookup */
	protected void firePersistsChanged(java.util.List<IPersist> persists)
	{
		ServoyModelManager.getServoyModelManager().getServoyModel().firePersistsChanged(false, persists);
	}

	/** creates the command that moves the persist; a seam for plain unit tests */
	protected ChangeParentCommand createChangeParentCommand(IPersist persist, ISupportFormElements parent, IPersist rightSibling)
	{
		return new ChangeParentCommand(persist, parent, rightSibling, editorPart.getForm(), false);
	}

	@Override
	public Object executeMethod(String methodName, final JSONObject args) throws Exception
	{
		runInUIThread(new Runnable()
		{
			public void run()
			{
				CompoundCommand cc = new CompoundCommand();
				JSONArray components = (JSONArray)args.get("components");
				for (Object obj : components)
				{
					if (obj instanceof JSONObject jsonObj)
					{
						Iterator keys = jsonObj.keys();
						while (keys.hasNext())
						{
							String persistIdentifierString = (String)keys.next();
							PersistIdentifier persistIdentifier = PersistIdentifier.fromJSONString(persistIdentifierString);
							final IPersist persist = PersistFinder.INSTANCE.searchForPersist(editorPart.getForm(), persistIdentifier);
							if (persist instanceof AbstractBase)
							{
								JSONObject properties = jsonObj.optJSONObject(persistIdentifierString);

								PersistIdentifier dropTarget = PersistIdentifier.fromJSONString(properties.optString("dropTargetUUID", null));
								PersistIdentifier rightSibling = PersistIdentifier.fromJSONString(properties.optString("rightSibling", null));

								ISupportFormElements parent = editorPart.getForm();
								IPersist searchForPersist = PersistFinder.INSTANCE.searchForPersist(editorPart.getForm(), dropTarget);

								if (searchForPersist != null)
								{
									IPersist p = searchForPersist;
									while (!(p instanceof ISupportFormElements) && p != null)
									{
										p = p.getParent();
									}
									if (p instanceof ISupportFormElements)
									{
										parent = (ISupportFormElements)p;
									}
								}
								else
								{
									Debug.error("drop target with uuid: " + dropTarget + " not found in form: " + parent);
								}

								try
								{
									if (!persist.getParent().equals(parent) &&
										(PersistHelper.isOverrideElement(persist) || persist.getAncestor(IRepository.FORMS) != editorPart.getForm()))
									{
										// do not allow changing the parent for inherited elements, fire it as changed so that it gets refreshed in form designer
										firePersistsChanged(Arrays.asList(persist));
										continue;
									}
								}
								catch (Exception e)
								{
									Debug.error(e);
								}
								IPersist rightSiblingPersist = PersistFinder.INSTANCE.searchForPersist(editorPart.getForm(), rightSibling);
								ISupportChilds initialParent = persist instanceof ISupportExtendsID ? ((ISupportExtendsID)persist).getRealParent()
									: persist.getParent();
								if (initialParent == parent)
								{
									FlattenedSolution flattenedSolution = ModelUtils.getEditingFlattenedSolution(initialParent);
									ISupportChilds flattenedParent = PersistHelper.getFlattenedPersist(flattenedSolution, editorPart.getForm(), initialParent);
									Class< ? > childPositionClass = persist instanceof ISupportBounds ? ISupportBounds.class
										: (persist instanceof IChildWebObject ? IChildWebObject.class : null);
									if (childPositionClass != null)
									{
										ArrayList<IPersist> children = new ArrayList<IPersist>();
										Iterator<IPersist> it = flattenedParent.getAllObjects();
										while (it.hasNext())
										{
											IPersist child = it.next();
											if (childPositionClass.isInstance(persist))
											{
												children.add(
													child instanceof IFlattenedPersistWrapper ? ((IFlattenedPersistWrapper< ? >)child).getWrappedPersist()
														: child);
											}
										}
										if (children.size() == 1)
										{
											continue;
										}
									}
								}
								cc.add(createChangeParentCommand(persist, parent, rightSiblingPersist));
							}
						}
					}
				}
				if (!cc.isEmpty()) editorPart.getCommandStack().execute(cc);
			}
		});
		return null;
	}

}
