package com.servoy.eclipse.cypress.actions;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Collections;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.IHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.cypress.services.CypressTestDiscoveryService;
import com.servoy.eclipse.cypress.services.FormSpecGenerator;
import com.servoy.eclipse.cypress.services.FormSpecRunner;

@DisplayName("RunCypressFormTestHandler")
public class RunCypressFormTestHandlerTest {
	private RunCypressFormTestHandler handler;

	@BeforeEach
	void setUp() {
		handler = new RunCypressFormTestHandler();
	}

	@Nested
	@DisplayName("class structure")
	class ClassStructure {
		@Test
		@DisplayName("extends AbstractHandler")
		void extendsAbstractHandler() {
			assertTrue(AbstractHandler.class.isAssignableFrom(RunCypressFormTestHandler.class));
		}

		@Test
		@DisplayName("implements IHandler")
		void implementsIHandler() {
			assertTrue(IHandler.class.isAssignableFrom(RunCypressFormTestHandler.class));
		}

		@Test
		@DisplayName("can be instantiated")
		void canBeInstantiated() {
			assertNotNull(handler);
		}
	}

	@Nested
	@DisplayName("handler behavior")
	class HandlerBehavior {
		@Test
		@DisplayName("handler is enabled by default")
		void isEnabledByDefault() {
			assertTrue(handler.isEnabled());
		}

		@Test
		@DisplayName("discoveryService is initialized on construction")
		void discoveryServiceInitialized() throws Exception {
			assertNotNull(handler.getDiscoveryService());
		}

		@Test
		@DisplayName("getDiscoveryService returns non-null")
		void getDiscoveryServiceReturnsNonNull() {
			assertNotNull(handler.getDiscoveryService());
		}
	}

	@Nested
	@DisplayName("runFormTestCore")
	class RunFormTestCoreTests {

		@Test
		@DisplayName("returns error for null form name")
		void returnsErrorForNullFormName() {
			FormSpecRunner mockRunner = new FormSpecRunner() {
				@Override
				public String runFormCypressTests(String formName, boolean headless) {
					return "All tests passed";
				}
			};

			String result = handler.runFormTestCore(null, mockRunner);

			assertTrue(result.contains("Error"));
		}

		@Test
		@DisplayName("returns error for blank form name")
		void returnsErrorForBlankFormName() {
			FormSpecRunner mockRunner = new FormSpecRunner() {
				@Override
				public String runFormCypressTests(String formName, boolean headless) {
					return "All tests passed";
				}
			};

			String result = handler.runFormTestCore("   ", mockRunner);

			assertTrue(result.contains("Error"));
		}

		@Test
		@DisplayName("delegates to runner.runFormCypressTests with headless=false")
		void delegatesToRunnerWithHeadlessFalse() {
			final boolean[] capturedHeadless = { true };
			final String[] capturedFormName = { null };
			FormSpecRunner mockRunner = new FormSpecRunner() {
				@Override
				public String runFormCypressTests(String formName, boolean headless) {
					capturedFormName[0] = formName;
					capturedHeadless[0] = headless;
					return "All tests passed for " + formName;
				}
			};

			String result = handler.runFormTestCore("myForm", mockRunner);

			assertAll(
				() -> assertEquals("myForm", capturedFormName[0]),
				() -> assertEquals(false, capturedHeadless[0]),
				() -> assertTrue(result.contains("All tests passed"))
			);
		}

		@Test
		@DisplayName("returns runner result directly")
		void returnsRunnerResultDirectly() {
			FormSpecRunner mockRunner = new FormSpecRunner() {
				@Override
				public String runFormCypressTests(String formName, boolean headless) {
					return "FAILED: " + formName + " had 3 errors";
				}
			};

			String result = handler.runFormTestCore("failingForm", mockRunner);

			assertEquals("FAILED: failingForm had 3 errors", result);
		}

		@Test
		@DisplayName("passes correct form name to runner")
		void passesCorrectFormName() {
			final String[] captured = { null };
			FormSpecRunner mockRunner = new FormSpecRunner() {
				@Override
				public String runFormCypressTests(String formName, boolean headless) {
					captured[0] = formName;
					return "done";
				}
			};

			handler.runFormTestCore("specificFormName", mockRunner);

			assertEquals("specificFormName", captured[0]);
		}

		@Test
		@DisplayName("handles runner returning error string")
		void handlesRunnerReturningError() {
			FormSpecRunner mockRunner = new FormSpecRunner() {
				@Override
				public String runFormCypressTests(String formName, boolean headless) {
					return "Error: No active Servoy project.";
				}
			};

			String result = handler.runFormTestCore("anyForm", mockRunner);

			assertEquals("Error: No active Servoy project.", result);
		}

		@Test
		@DisplayName("handles runner returning empty string")
		void handlesRunnerReturningEmpty() {
			FormSpecRunner mockRunner = new FormSpecRunner() {
				@Override
				public String runFormCypressTests(String formName, boolean headless) {
					return "";
				}
			};

			String result = handler.runFormTestCore("anyForm", mockRunner);

			assertEquals("", result);
		}
	}

	@Nested
	@DisplayName("getFormNameFromSelection logic")
	class GetFormNameFromSelectionLogic {
		@Test
		@DisplayName("returns null when event has no application context")
		void returnsNullForNoContext() throws Exception {
			ExecutionEvent event = new ExecutionEvent(null, Collections.emptyMap(), null, null);
			String result = handler.getFormNameFromSelection(event);

			assertNull(result);
		}
	}

	@Nested
	@DisplayName("getFormNameFromActiveEditor logic")
	class GetFormNameFromActiveEditorLogic {
		@Test
		@DisplayName("returns null when event has no application context")
		void returnsNullForNoContext() throws Exception {
			ExecutionEvent event = new ExecutionEvent(null, Collections.emptyMap(), null, null);
			String result = handler.getFormNameFromActiveEditor(event);

			assertNull(result);
		}
	}

	@Nested
	@DisplayName("discoveryService integration")
	class DiscoveryServiceIntegration {
		private Path tempDir;

		@BeforeEach
		void setUpTempDir() throws Exception {
			tempDir = Files.createTempDirectory("cypress-handler-test");
			injectMockDiscoveryService(tempDir);
		}

		@AfterEach
		void tearDown() throws Exception {
			if (tempDir != null && Files.exists(tempDir)) {
				Files.walkFileTree(tempDir, new SimpleFileVisitor<Path>() {
					@Override
					public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
						Files.delete(file);
						return FileVisitResult.CONTINUE;
					}

					@Override
					public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
						Files.delete(dir);
						return FileVisitResult.CONTINUE;
					}
				});
			}
		}

		private void injectMockDiscoveryService(Path formsDir) throws Exception {
			FormSpecGenerator mockGenerator = new FormSpecGenerator() {
				@Override
				public Path getFormSpecDir() {
					return formsDir;
				}
			};
			handler = new RunCypressFormTestHandler(new CypressTestDiscoveryService(mockGenerator));
		}

		@Test
		@DisplayName("discoveryService can detect form with test file")
		void discoveryServiceDetectsTest() throws Exception {
			Files.createFile(tempDir.resolve("loginForm.spec.cy.js"));

			assertTrue(handler.getDiscoveryService().hasTest("loginForm"));
		}
	}
}
