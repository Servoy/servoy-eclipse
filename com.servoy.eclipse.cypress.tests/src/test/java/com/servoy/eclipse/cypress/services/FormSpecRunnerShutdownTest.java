package com.servoy.eclipse.cypress.services;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import org.junit.jupiter.api.Test;

public class FormSpecRunnerShutdownTest {
	@Test
	public void testShutdownFormPreviewClientsDoesNotThrowWithNoServer() throws Exception {
		FormSpecRunner runner = new FormSpecRunner();
		assertDoesNotThrow(() -> runner.shutdownFormPreviewClients(),
				"shutdownFormPreviewClients must swallow its own exceptions, even without a server");
	}
}
