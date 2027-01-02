/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2027 Servoy BV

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

package com.servoy.eclipse.ui.dialogs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.Text;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.ui.tests.utils.UiTestFixture;

/**
 * {@link EventTypesDialog}, the editor of the solution's custom event types (a JSON object keyed by event name), opened for real on an
 * SWT display and driven through its widgets. The dialog is opened non-blocking, so no test can hang on it.
 */
class EventTypesDialogTest
{
	private UiTestFixture ui;
	private EventTypesDialog dialog;

	@BeforeEach
	void openFixture()
	{
		ui = new UiTestFixture();
	}

	@AfterEach
	void closeFixture()
	{
		ui.close();
	}

	private static JSONObject eventTypes()
	{
		JSONObject onOrderPlaced = new JSONObject();
		onOrderPlaced.put("description", "an order was placed");
		onOrderPlaced.put("persistLink", "Form");
		onOrderPlaced.put("returnType", "Boolean");
		onOrderPlaced.put("returnTypeDescription", "true to continue");
		JSONArray args = new JSONArray();
		args.put(new JSONObject().put("name", "event").put("type", "JSEvent"));
		args.put(new JSONObject().put("name", "orderId").put("type", "Number"));
		onOrderPlaced.put("arguments", args);
		JSONObject json = new JSONObject();
		json.put("onOrderPlaced", onOrderPlaced);
		return json;
	}

	private void open(Object value)
	{
		dialog = new EventTypesDialog(ui.shell(), value);
		dialog.setBlockOnOpen(false);
		dialog.open();
		ui.pump();
	}

	private List<Table> tables()
	{
		return UiTestFixture.findAll(dialog.getShell(), Table.class);
	}

	private Table eventTypeTable()
	{
		return tables().get(0);
	}

	private Table argumentTable()
	{
		return tables().get(1);
	}

	/** the description and return description fields of the signature group (the tables' cell editors are Texts too) */
	private List<Text> texts()
	{
		return UiTestFixture.findAll(dialog.getShell(), Text.class).stream().filter(text -> text.getParent() instanceof Group).toList();
	}

	private List<Combo> combos()
	{
		return UiTestFixture.findAll(dialog.getShell(), Combo.class);
	}

	private JSONObject result(String eventName)
	{
		return ((JSONObject)dialog.getValue()).getJSONObject(eventName);
	}

	@Test
	void showsTheEventTypesAndSelectsTheFirstOne()
	{
		open(eventTypes());

		assertEquals("Edit Application Event Types", dialog.getShell().getText());
		assertEquals(1, eventTypeTable().getItemCount());
		assertEquals("onOrderPlaced", eventTypeTable().getItem(0).getText(0));
		// the delete column shows the delete icon of the ui plugin
		assertSame(ui.imageFor("delete.png"), eventTypeTable().getItem(0).getImage(1));
	}

	@Test
	void theSignatureOfTheSelectedEventTypeIsShown()
	{
		open(eventTypes());

		assertEquals("Form", combos().get(0).getText());
		assertEquals("an order was placed", texts().get(0).getText());
		assertEquals("Boolean", combos().get(1).getText());
		assertEquals("true to continue", texts().get(1).getText());
		Table arguments = argumentTable();
		assertEquals(2, arguments.getItemCount());
		assertEquals("event", arguments.getItem(0).getText(0));
		assertEquals("JSEvent", arguments.getItem(0).getText(1));
		assertEquals("orderId", arguments.getItem(1).getText(0));
		assertEquals("Number", arguments.getItem(1).getText(1));
		// the first argument (the JSEvent) cannot be deleted, so only the second one has the delete icon
		assertEquals(null, arguments.getItem(0).getImage(2));
		assertSame(ui.imageFor("delete.png"), arguments.getItem(1).getImage(2));
	}

	@Test
	void editingTheSignatureFieldsChangesTheResult()
	{
		open(eventTypes());

		texts().get(0).setText("changed description");
		combos().get(1).setText("String");
		texts().get(1).setText("changed return");
		combos().get(0).select(2);
		combos().get(0).notifyListeners(SWT.Selection, new Event());

		JSONObject result = result("onOrderPlaced");
		assertEquals("changed description", result.getString("description"));
		assertEquals("String", result.getString("returnType"));
		assertEquals("changed return", result.getString("returnTypeDescription"));
		assertEquals("Solution", result.getString("persistLink"));
	}

	@Test
	void unchangedValueRoundTrips()
	{
		open(eventTypes());

		JSONObject result = result("onOrderPlaced");
		assertEquals("onOrderPlaced", result.getString("name"));
		assertEquals("an order was placed", result.getString("description"));
		assertEquals("Form", result.getString("persistLink"));
		assertEquals("Boolean", result.getString("returnType"));
		JSONArray args = result.getJSONArray("arguments");
		assertEquals(2, args.length());
		assertEquals("orderId", args.getJSONObject(1).getString("name"));
		assertEquals("Number", args.getJSONObject(1).getString("type"));
	}

	@Test
	void noValueGivesAnEmptyDialogAndAnEmptyResult()
	{
		open(null);

		assertEquals(0, eventTypeTable().getItemCount());
		assertEquals(0, argumentTable().getItemCount());
		assertEquals("", texts().get(0).getText());
		assertEquals(0, ((JSONObject)dialog.getValue()).length());
	}

	@Test
	void fieldsAreIgnoredWhileNoEventTypeIsSelected()
	{
		open(null);

		texts().get(0).setText("typed without a selection");

		assertEquals(0, ((JSONObject)dialog.getValue()).length());
	}

	@Test
	void anEventTypeWithoutArgumentsGetsTheJSEventArgument()
	{
		JSONObject json = new JSONObject();
		json.put("onSimple", new JSONObject());

		open(json);

		JSONArray args = result("onSimple").getJSONArray("arguments");
		assertEquals(1, args.length());
		assertEquals("event", args.getJSONObject(0).getString("name"));
		assertEquals("JSEvent", args.getJSONObject(0).getString("type"));
	}

	@Test
	void dialogSizeIsStoredInTheServoyDialogSection()
	{
		open(eventTypes());

		assertNotNull(ui.dialogSettings().getSection("serclipseDialogs"));
		assertNotNull(ui.dialogSettings().getSection("serclipseDialogs").getSection("EventTypesDialog"));
	}

	@Test
	void closingDoesNotAskAnything()
	{
		open(eventTypes());

		dialog.close();

		assertTrue(dialog.getShell() == null);
		assertFalse(ui.dialogTitles().contains("Delete event type"));
	}
}
