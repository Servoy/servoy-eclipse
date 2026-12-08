package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.servoy.eclipse.ngclient.ui.NoOpNPMCommand;
import com.servoy.eclipse.ngclient.ui.StringOutputStream;

class NoOpNPMCommandNoOpApiTest {
	@Test
	void thereIsNoProcessAndCancelReportsSuccess() {
		NoOpNPMCommand command = new NoOpNPMCommand(List.of("install"));
		assertAll(() -> assertNull(command.getProcess()), () -> assertTrue(command.cancel()));
	}

	@Test
	void schedulingAndConfiguringNeverProducesOutputOrAFailureExitCode() throws Exception {
		NoOpNPMCommand command = new NoOpNPMCommand(List.of("run", "build"));
		StringOutputStream output = mock(StringOutputStream.class);

		command.setOutputStream(output);
		command.setExtraEnvironment(Map.of("KEY", "value"));
		command.setUser(true);
		command.schedule();
		command.join();

		assertAll(() -> verifyNoInteractions(output), () -> assertEquals(0, command.getExitCode()));
	}
}
