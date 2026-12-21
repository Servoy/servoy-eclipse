package com.servoy.eclipse.cypress.services;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.servoy.eclipse.cypress.services.CypressLoginSupport.AuthKind;
import com.servoy.eclipse.cypress.services.CypressLoginSupport.AuthRequirement;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link CypressLoginSupport#detectAuth} for a project without an editing solution. The login settings of a real solution are not covered here:
 * Mockito cannot mock {@link Solution} on Java 25, and building one needs the repository.
 */
class CypressLoginSupportDetectAuthTest
{
	@Test
	void projectWithoutAnEditingSolution_needsNoAuthentication()
	{
		ServoyProject project = new ServoyProject()
		{
			@Override
			public Solution getEditingSolution()
			{
				return null;
			}
		};
		assertEquals(new AuthRequirement(false, AuthKind.NONE, null, null), new CypressLoginSupport().detectAuth(project));
	}
}
