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

package com.servoy.eclipse.ui.views.solutionexplorer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.OperationCanceledException;
import org.eclipse.jface.viewers.IStructuredContentProvider;
import org.eclipse.jface.viewers.ITreeContentProvider;
import org.eclipse.jface.viewers.LabelProvider;
import org.eclipse.jface.viewers.StructuredViewer;
import org.eclipse.jface.viewers.Viewer;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.servoy.eclipse.ui.node.SimpleUserNode;
import com.servoy.eclipse.ui.node.UserNodeType;
import com.servoy.j2db.documentation.ClientSupport;

/**
 * {@link TextFilter}, the filter of the Solution Explorer tree: the wildcard matching and the split of a tree into matching nodes, parents
 * of matching nodes and children of matching nodes. Pure logic: the viewer and its content provider are mocks, the nodes are plain strings
 * or {@link SimpleUserNode}s.
 */
class TextFilterTest
{
	/** the text of a node is the node itself (strings) or its name (user nodes) */
	private static final LabelProvider LABELS = new LabelProvider()
	{
		@Override
		public String getText(Object element)
		{
			return element instanceof SimpleUserNode node ? node.getName() : String.valueOf(element);
		}
	};

	private static TextFilter filter(String pattern, boolean ignoreCase, boolean ignoreWildCards)
	{
		TextFilter filter = new TextFilter(LABELS, ignoreCase, ignoreWildCards);
		filter.setText(pattern);
		return filter;
	}

	/** whether the pattern matches the whole text, as select() decides for a root node without children */
	private static boolean matches(String pattern, String text, boolean ignoreCase, boolean ignoreWildCards)
	{
		TextFilter filter = filter(pattern, ignoreCase, ignoreWildCards);
		filter.setClientType(null); // no client restriction
		Viewer viewer = mock(Viewer.class);
		Object root = new Object();
		doReturn(root).when(viewer).getInput();
		return filter.filter(viewer, root, new Object[] { text }).length == 1;
	}

	@Nested
	class Matching
	{
		@ParameterizedTest(name = "\"{0}\" matches \"{1}\": {2}")
		@CsvSource(delimiter = '|', value = { //
			"orders|orders|true", //
			"orders|orders_view|false", //
			"ord*|orders|true", //
			"*ers|orders|true", //
			"*der*|orders|true", //
			"o*s|orders|true", //
			"o*x|orders|false", //
			"o?ders|orders|true", //
			"o?ders|oders|false", //
			"*|anything|true", //
			"**|anything|true", //
			"or*rs*|orders_x|true", //
			"zz*|orders|false", //
			"*zz|orders|false" //
		})
		void wildcardsCaseSensitive(String pattern, String text, boolean expected)
		{
			assertEquals(expected, matches(pattern, text, false, false));
		}

		@ParameterizedTest(name = "ignore case: \"{0}\" matches \"{1}\": {2}")
		@CsvSource(delimiter = '|', value = { //
			"ORD*|orders|true", //
			"*DER*|orders|true", //
			"O?DERS|orders|true", //
			"Orders|orders|true", //
			"*XY*|orders|false" //
		})
		void wildcardsIgnoringCase(String pattern, String text, boolean expected)
		{
			assertEquals(expected, matches(pattern, text, true, false));
		}

		@Test
		void caseMattersWhenNotIgnored()
		{
			assertFalse(matches("ORD*", "orders", false, false));
			assertFalse(matches("*DER*", "orders", false, false));
		}

		@ParameterizedTest(name = "literal: \"{0}\" matches \"{1}\": {2}")
		@CsvSource(delimiter = '|', value = { //
			"ord*|ord*|true", //
			"ord*|orders|false", //
			"o?ders|orders|false", //
			"ORDERS|orders|true" //
		})
		void ignoreWildCardsTakesThePatternLiterally(String pattern, String text, boolean expected)
		{
			assertEquals(expected, matches(pattern, text, true, true));
		}

		@Test
		void escapedStarAndQuestionMarkAreLiterals()
		{
			assertTrue(matches("a\\*b", "a*b", false, false));
			assertFalse(matches("a\\*b", "axxb", false, false));
			assertTrue(matches("a\\?b", "a?b", false, false));
			assertFalse(matches("a\\?b", "axb", false, false));
		}

		@Test
		void escapeOfAnOrdinaryCharacterKeepsBoth()
		{
			assertTrue(matches("a\\xb", "a\\xb", false, false));
		}

		@Test
		void trailingEscapedStarIsNotAWildcard()
		{
			assertTrue(matches("ab\\*", "ab*", false, false));
			assertFalse(matches("ab\\*", "abc", false, false));
		}

		@Test
		void aBlankPatternSelectsEverythingWithoutLookingAtTheNodes()
		{
			TextFilter filter = filter("   ", false, false);
			Object[] elements = { "a", "b" };

			assertSame(elements, filter.filter(mock(Viewer.class), new Object(), elements));
			assertTrue(filter.select(mock(Viewer.class), null, "anything"));
		}

		@Test
		void nullPatternIsRejected()
		{
			assertThrows(IllegalArgumentException.class, () -> new TextFilter(LABELS, false, false).setText(null));
		}

		@Test
		void nodeWithoutTextDoesNotMatch()
		{
			LabelProvider noText = new LabelProvider()
			{
				@Override
				public String getText(Object element)
				{
					return null;
				}
			};
			TextFilter filter = new TextFilter(noText, false, false);
			filter.setText("a*");
			filter.setClientType(null);
			Viewer viewer = mock(Viewer.class);
			Object root = new Object();
			doReturn(root).when(viewer).getInput();

			assertEquals(0, filter.filter(viewer, root, new Object[] { "a" }).length);
		}
	}

	@Nested
	class Tree
	{
		/**
		 * root: forms(customer, orders), relations(orders_to_lines), scopes(globals)
		 */
		private final Map<Object, Object[]> children = new HashMap<>();
		private final StructuredViewer viewer = mock(StructuredViewer.class);
		private final Object root = "ROOT";

		Tree()
		{
			children.put(root, new Object[] { "forms", "relations", "scopes" });
			children.put("forms", new Object[] { "customer", "orders" });
			children.put("relations", new Object[] { "orders_to_lines" });
			children.put("scopes", new Object[] { "globals" });
			children.put("orders", new Object[] { "onShow", "onLoad" });
			ITreeContentProvider content = mock(ITreeContentProvider.class);
			Mockito_answerChildren(content);
			doReturn(content).when(viewer).getContentProvider();
			doReturn(root).when(viewer).getInput();
		}

		private void Mockito_answerChildren(ITreeContentProvider content)
		{
			org.mockito.Mockito.doAnswer(invocation -> children.get(invocation.getArgument(0))).when(content).getChildren(org.mockito.ArgumentMatchers.any());
		}

		private TextFilter filtered(String pattern)
		{
			TextFilter filter = filter(pattern, true, false);
			filter.setClientType(null);
			filter.filter(viewer, root, children.get(root));
			return filter;
		}

		@Test
		void matchingNodesAndTheirParentsAreSelected()
		{
			TextFilter filter = filtered("orders*");

			assertEquals(Set.of("orders", "orders_to_lines"), filter.getMatchingNodes());
			assertEquals(Set.of("forms", "relations"), filter.getParentsOfMatchingNodes());
			assertEquals("orders", filter.getFirstMatchingNode());
			assertEquals("orders*", filter.getText());
		}

		@Test
		void childrenOfAMatchingNodeAreSelectedToo()
		{
			TextFilter filter = filtered("orders");

			assertTrue(filter.select(viewer, "orders", "onShow"));
			assertTrue(filter.select(viewer, "orders", "onLoad"));
		}

		@Test
		void unrelatedNodesAreFilteredOut()
		{
			TextFilter filter = filtered("orders*");

			assertArrayEquals(new Object[] { "forms", "relations" }, filter.filter(viewer, root, children.get(root)));
			assertFalse(filter.select(viewer, root, "scopes"));
			assertFalse(filter.select(viewer, "forms", "customer"));
		}

		@Test
		void aNewPatternForgetsThePreviousResult()
		{
			TextFilter filter = filtered("orders*");

			filter.setText("glob*");
			filter.filter(viewer, root, children.get(root));

			assertEquals(Set.of("globals"), filter.getMatchingNodes());
			assertEquals(Set.of("scopes"), filter.getParentsOfMatchingNodes());
			assertEquals("globals", filter.getFirstMatchingNode());
		}

		@Test
		void noMatchLeavesNothing()
		{
			TextFilter filter = filtered("nothing*");

			assertEquals(0, filter.filter(viewer, root, children.get(root)).length);
			assertTrue(filter.getMatchingNodes().isEmpty());
			assertNull(filter.getFirstMatchingNode());
		}

		@Test
		void matchInTheSupplementalListSelectsTheTreeNode()
		{
			// the list pane shows the methods of a scope: a match there selects the scope in the tree
			IStructuredContentProvider list = mock(IStructuredContentProvider.class);
			org.mockito.Mockito.doAnswer(invocation -> "globals".equals(invocation.getArgument(0)) ? new Object[] { "calculateTotal" } : new Object[0])
				.when(list).getElements(org.mockito.ArgumentMatchers.any());
			TextFilter filter = filter("calc*", true, false);
			filter.setClientType(null);
			filter.setSupplementalContentProvider(list);

			filter.filter(viewer, root, children.get(root));

			assertTrue(filter.getMatchingNodes().containsAll(List.of("globals", "calculateTotal")));
			assertTrue(filter.getParentsOfMatchingNodes().contains("scopes"));
		}

		@Test
		void cancelledMonitorStopsTheFilter()
		{
			IProgressMonitor monitor = mock(IProgressMonitor.class);
			doReturn(Boolean.TRUE).when(monitor).isCanceled();
			TextFilter filter = filter("orders*", true, false);
			filter.setProgressMonitor(monitor);

			assertThrows(OperationCanceledException.class, () -> filter.filter(viewer, root, children.get(root)));
		}
	}

	@Nested
	class ClientSupportRestriction
	{
		@Test
		void nodesOfAnotherClientAreNotSelected()
		{
			SimpleUserNode ngOnly = new SimpleUserNode("orders_ng", UserNodeType.FORM);
			ngOnly.setClientSupport(ClientSupport.ng);
			SimpleUserNode mobileOnly = new SimpleUserNode("orders_mobile", UserNodeType.FORM);
			mobileOnly.setClientSupport(ClientSupport.mc);
			Viewer viewer = mock(Viewer.class);
			Object root = new Object();
			doReturn(root).when(viewer).getInput();
			TextFilter filter = filter("orders*", true, false);
			filter.setClientType(ClientSupport.ng);

			Object[] result = filter.filter(viewer, root, new Object[] { ngOnly, mobileOnly });

			assertArrayEquals(new Object[] { ngOnly }, result);
		}

		@Test
		void nonNodesAreNotAllowedWhenAClientIsSet()
		{
			Viewer viewer = mock(Viewer.class);
			Object root = new Object();
			doReturn(root).when(viewer).getInput();
			TextFilter filter = filter("orders*", true, false);
			filter.setClientType(ClientSupport.ng);

			assertEquals(0, filter.filter(viewer, root, new Object[] { "orders" }).length);
		}
	}
}
