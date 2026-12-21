package com.servoy.eclipse.cypress.actions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.servoy.eclipse.cypress.services.CypressTestDiscoveryService;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.node.SimpleUserNode;
import com.servoy.eclipse.ui.node.UserNodeType;

/** {@link CypressTestAdapterFactory#getAdapter} for solution-explorer nodes, with the active project replaced through its seam. */
class CypressTestAdapterFactoryNodeTest
{
	private static final class FakeDiscovery extends CypressTestDiscoveryService
	{
		@Override
		public boolean hasTest(String formName)
		{
			return "orders".equals(formName);
		}

		@Override
		public boolean hasAnyTest()
		{
			return true;
		}

		@Override
		public List<String> discoverAllTestForms()
		{
			return List.of("orders", "customers");
		}
	}

	private ServoyProject activeProject = new ServoyProject();

	private final CypressTestAdapterFactory factory = new CypressTestAdapterFactory(new FakeDiscovery())
	{
		@Override
		ServoyProject getActiveProject()
		{
			return activeProject;
		}
	};

	@Test
	void formNodeWithATest_adaptsToASingleFormTarget()
	{
		CypressFormTestTarget target = factory.getAdapter(new SimpleUserNode("orders", UserNodeType.FORM), CypressFormTestTarget.class);
		assertEquals("orders", target.getFormName());
		assertEquals(List.of("orders"), target.getTestFormNames());
	}

	@Test
	void solutionNode_adaptsToASolutionTargetWithAllFormTests()
	{
		CypressFormTestTarget target = factory.getAdapter(new SimpleUserNode("sol", UserNodeType.SOLUTION), CypressFormTestTarget.class);
		assertTrue(target.isSolutionLevel());
		assertNull(target.getFormName());
		assertEquals(List.of("orders", "customers"), target.getTestFormNames());
	}

	@Test
	void nodeWithoutATest_doesNotAdapt()
	{
		assertNull(factory.getAdapter(new SimpleUserNode("menu", UserNodeType.MEDIA), CypressFormTestTarget.class));
	}

	@Test
	void withoutAnActiveProject_nothingAdapts()
	{
		activeProject = null;
		assertNull(factory.getAdapter(new SimpleUserNode("orders", UserNodeType.FORM), CypressFormTestTarget.class));
	}
}
