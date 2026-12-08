package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.servoy.eclipse.ngclient.ui.IndexPageFilter;
import com.servoy.eclipse.ngclient.ui.ServicesProvider;

class ServicesProviderTest {
	@Test
	void theRootContextGetsTheIndexPageFilter() {
		assertEquals(Set.of(IndexPageFilter.class), new ServicesProvider().getAnnotatedClasses(""));
	}

	@ParameterizedTest
	@ValueSource(strings = { "/other", "/", "solutions" })
	void otherContextsGetNoClasses(String context) {
		assertNull(new ServicesProvider().getAnnotatedClasses(context));
	}

	@Test
	void registeringServicesDoesNotChangeWhatTheRootContextGets() {
		ServicesProvider provider = new ServicesProvider();

		provider.registerServices();

		assertEquals(Set.of(IndexPageFilter.class), provider.getAnnotatedClasses(""));
	}
}
