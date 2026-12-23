/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2026 Servoy BV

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
package com.servoy.eclipse.debug.script;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;

import java.util.List;

import org.eclipse.core.resources.IResource;
import org.eclipse.dltk.compiler.problem.IValidationStatus;
import org.eclipse.dltk.compiler.problem.ValidationStatus;
import org.eclipse.dltk.core.ISourceModule;
import org.eclipse.dltk.internal.javascript.ti.IReferenceAttributes;
import org.eclipse.dltk.javascript.core.JavaScriptProblems;
import org.eclipse.dltk.javascript.typeinference.IValueReference;
import org.eclipse.dltk.javascript.typeinference.ReferenceKind;
import org.eclipse.dltk.javascript.typeinfo.IModelBuilder.IVariable;
import org.eclipse.dltk.javascript.typeinfo.IRMember;
import org.eclipse.dltk.javascript.typeinfo.IRMethod;
import org.eclipse.dltk.javascript.typeinfo.IRProperty;
import org.eclipse.dltk.javascript.typeinfo.IRVariable;
import org.eclipse.dltk.javascript.typeinfo.ReferenceSource;
import org.eclipse.dltk.javascript.typeinfo.model.Member;
import org.eclipse.dltk.javascript.typeinfo.model.Method;
import org.eclipse.dltk.javascript.typeinfo.model.Property;
import org.eclipse.dltk.javascript.typeinfo.model.Type;
import org.eclipse.dltk.javascript.typeinfo.model.TypeInfoModelFactory;
import org.eclipse.dltk.javascript.typeinfo.model.Visibility;
import org.eclipse.dltk.javascript.validation.IMemberValidationEvent;
import org.eclipse.dltk.javascript.validation.IValidatorExtension.UnusedVariableValidation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;

import com.servoy.eclipse.debug.tests.utils.ScriptContextFixture;
import com.servoy.eclipse.ui.search.ScriptVariableSearch;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IRootObject;
import com.servoy.j2db.persistence.ScriptVariable;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.SolutionMetaData;
import com.servoy.j2db.util.Pair;

@SuppressWarnings("restriction")
class ServoyScriptValidatorTest
{
	private ScriptContextFixture fx;
	private ReferenceSource source;
	private ServoyScriptValidator validator;

	@BeforeEach
	void setUp()
	{
		fx = new ScriptContextFixture();
		source = mock(ReferenceSource.class);
		validator = new ServoyScriptValidator(source);
		doReturn(Integer.valueOf(SolutionMetaData.MOBILE)).when(fx.solution).getSolutionType();
	}

	@AfterEach
	void tearDown()
	{
		fx.close();
	}

	private void sourceFile(String path)
	{
		fx.file(path);
		ISourceModule module = mock(ISourceModule.class);
		doReturn(fx.file).when(module).getResource();
		doReturn(module).when(source).getSourceModule();
		doReturn(fx.file).when(source).getAdapter(IResource.class);
	}

	private static void assertStatus(int expectedProblemKind, String message, IValidationStatus status)
	{
		ValidationStatus validation = (ValidationStatus)status;
		assertAll(
			() -> assertSame(expectedProblemKind == 0 ? JavaScriptProblems.PRIVATE_FUNCTION : JavaScriptProblems.PRIVATE_VARIABLE, validation.identifier()),
			() -> assertEquals(message, validation.message()));
	}

	private static final int FUNCTION = 0;
	private static final int VARIABLE = 1;

	private static <T extends Member> T member(T member, String name, Visibility visibility)
	{
		member.setName(name);
		member.setVisibility(visibility);
		return member;
	}

	@Test
	@DisplayName("type expressions, types and instantiation are never rejected")
	void notValidated()
	{
		assertAll(() -> assertNull(validator.validateTypeExpression(null)), () -> assertNull(validator.validateAccessibility((Type)null)),
			() -> assertNull(validator.canInstantiate(null, null)));
	}

	@Nested
	class MemberAccessibility
	{
		@Test
		@DisplayName("a private member is reported as private function or private property")
		void privateMember()
		{
			assertAll(
				() -> assertStatus(FUNCTION, "The function doIt() is private",
					validator.validateAccessibility(member(TypeInfoModelFactory.eINSTANCE.createMethod(), "doIt", Visibility.PRIVATE))),
				() -> assertStatus(VARIABLE, "The property count is private",
					validator.validateAccessibility(member(TypeInfoModelFactory.eINSTANCE.createProperty(), "count", Visibility.PRIVATE))));
		}

		@Test
		@DisplayName("an internal member is not available in solutions of the active solution's type")
		void internalMember()
		{
			assertAll(
				() -> assertStatus(FUNCTION, "The function doIt() is not available in solutions of type Mobile",
					validator.validateAccessibility(member(TypeInfoModelFactory.eINSTANCE.createMethod(), "doIt", Visibility.INTERNAL))),
				() -> assertStatus(VARIABLE, "The property count is not available in solutions of type Mobile",
					validator.validateAccessibility(member(TypeInfoModelFactory.eINSTANCE.createProperty(), "count", Visibility.INTERNAL))));
		}

		@Test
		@DisplayName("an internal member hidden in related foundsets is reported as such")
		void hiddenInRelated()
		{
			Method method = member(TypeInfoModelFactory.eINSTANCE.createMethod(), "loadAll", Visibility.INTERNAL);
			method.setAttribute(TypeCreator.HIDDEN_IN_RELATED, Boolean.TRUE);
			assertStatus(FUNCTION, "The function loadAll is not valid for a related foundset", validator.validateAccessibility(method));
		}

		@Test
		@DisplayName("without an active project an internal member is not reported, and a public member never")
		void notReported()
		{
			Property internal = member(TypeInfoModelFactory.eINSTANCE.createProperty(), "count", Visibility.INTERNAL);
			Property open = member(TypeInfoModelFactory.eINSTANCE.createProperty(), "count", Visibility.PUBLIC);
			IValidationStatus publicStatus = validator.validateAccessibility(open);
			doReturn(null).when(fx.developerModel).getActiveProject();
			assertAll(() -> assertNull(publicStatus), () -> assertNull(validator.validateAccessibility(internal)));
		}
	}

	@Nested
	class ReferenceAccessibility
	{
		private IValueReference reference(String name, IValueReference parent)
		{
			IValueReference reference = mock(IValueReference.class);
			doReturn(name).when(reference).getName();
			doReturn(parent).when(reference).getParent();
			return reference;
		}

		private IMemberValidationEvent event(IRMember member, IValueReference reference)
		{
			IMemberValidationEvent event = mock(IMemberValidationEvent.class);
			doReturn(member).when(event).getRMember();
			doReturn(reference).when(event).getReference();
			return event;
		}

		private <T extends IRMember> T rMember(Class<T> kind, String name, Visibility visibility)
		{
			T member = mock(kind);
			doReturn(name).when(member).getName();
			doReturn(visibility).when(member).getVisibility();
			return member;
		}

		@Test
		@DisplayName("a private member accessed through a parent, or marked private by a super form, is reported")
		void privateMember()
		{
			IValueReference viaParent = reference("doIt", reference("other", null));
			IValueReference direct = reference("doIt", null);
			IValueReference fromSuperForm = reference("doIt", null);
			doReturn(Boolean.TRUE).when(fromSuperForm).getAttribute(ValueCollectionProvider.PRIVATE);
			IRMethod method = rMember(IRMethod.class, "doIt", Visibility.PRIVATE);

			assertAll(() -> assertStatus(FUNCTION, "The function doIt() is private", validator.validateAccessibility(event(method, viaParent))),
				() -> assertNull(validator.validateAccessibility(event(method, direct)), "used in its own scope"),
				() -> assertStatus(FUNCTION, "The function doIt() is private", validator.validateAccessibility(event(method, fromSuperForm))));
		}

		@Test
		@DisplayName("a protected member may be used through this, _super or prototype, not through another object")
		void protectedMember()
		{
			IRVariable variable = rMember(IRVariable.class, "count", Visibility.PROTECTED);
			IValueReference other = reference("other", null);
			doReturn(ReferenceKind.LOCAL).when(other).getKind();
			IValueReference self = reference("this", null);
			doReturn(ReferenceKind.THIS).when(self).getKind();
			IValueReference superScope = reference("_super", null);
			doReturn(Boolean.TRUE).when(superScope).getAttribute(ValueCollectionProvider.SUPER_SCOPE);
			IValueReference prototype = reference("prototype", null);

			assertAll(
				() -> assertStatus(VARIABLE, "The property count is private", validator.validateAccessibility(event(variable, reference("count", other)))),
				() -> assertNull(validator.validateAccessibility(event(variable, reference("count", self)))),
				() -> assertNull(validator.validateAccessibility(event(variable, reference("count", superScope)))),
				() -> assertNull(validator.validateAccessibility(event(variable, reference("count", prototype)))),
				() -> assertNull(validator.validateAccessibility(event(variable, reference("count", null)))));
		}

		@Test
		@DisplayName("without an IRMember the element attribute of the reference decides")
		void elementAttribute()
		{
			IValueReference memberElement = reference("count", reference("x", null));
			doReturn(member(TypeInfoModelFactory.eINSTANCE.createProperty(), "count", Visibility.PRIVATE)).when(memberElement)
				.getAttribute(IReferenceAttributes.ELEMENT);
			IValueReference rMemberElement = reference("run", reference("x", null));
			doReturn(rMember(IRMethod.class, "run", Visibility.PRIVATE)).when(rMemberElement).getAttribute(IReferenceAttributes.ELEMENT);
			Type hiddenType = TypeInfoModelFactory.eINSTANCE.createType();
			hiddenType.setName("Secret");
			hiddenType.setVisible(false);
			IValueReference typeElement = reference("Secret", reference("x", null));
			doReturn(hiddenType).when(typeElement).getAttribute(IReferenceAttributes.ELEMENT);
			IRProperty publicProperty = rMember(IRProperty.class, "open", Visibility.PUBLIC);
			IValueReference propertyElement = reference("open", reference("x", null));
			doReturn(publicProperty).when(propertyElement).getAttribute(IReferenceAttributes.ELEMENT);

			assertAll(() -> assertStatus(VARIABLE, "The property count is private", validator.validateAccessibility(event(null, memberElement))),
				() -> assertStatus(FUNCTION, "The function run() is private", validator.validateAccessibility(event(null, rMemberElement))),
				() -> assertStatus(VARIABLE, "The property Secret is private", validator.validateAccessibility(event(null, typeElement))),
				() -> assertNull(validator.validateAccessibility(event(null, propertyElement)),
					"an IRProperty element is an IRMember: its visibility decides"));
		}

		@ParameterizedTest
		@ValueSource(strings = { "java", "javax", "Packages" })
		@DisplayName("java packages are not available in a mobile solution")
		void javaInMobile(String name)
		{
			doReturn(Boolean.TRUE).when(fx.developerModel).isActiveSolutionMobile();
			assertStatus(VARIABLE, "The property " + name + " is not available in solutions of type Mobile",
				validator.validateAccessibility(event(null, reference(name, null))));
		}

		@Test
		@DisplayName("java packages are fine outside mobile, and other unknown references are never reported")
		void javaOutsideMobile()
		{
			assertAll(() -> assertNull(validator.validateAccessibility(event(null, reference("java", null)))),
				() -> assertNull(validator.validateAccessibility(event(null, reference("anything", null)))));
		}
	}

	@Nested
	class UnusedVariables
	{
		private IValueReference variableReference(String attribute, Object variable)
		{
			IValueReference reference = mock(IValueReference.class);
			doReturn(variable).when(reference).getAttribute(attribute);
			return reference;
		}

		@Test
		@DisplayName("outside a form file unused variables are validated as usual")
		void outsideForm()
		{
			sourceFile("globals.js");
			assertNull(validator.canValidateUnusedVariable(null, mock(IValueReference.class)));
		}

		@Test
		@DisplayName("in a form file a non private variable may be used from elsewhere, so it is not reported as unused")
		void nonPrivateInForm()
		{
			sourceFile("forms/f1.js");
			doReturn(mock(Form.class)).when(fx.flattenedSolution).getForm("f1");
			IRVariable variable = mock(IRVariable.class);
			doReturn(Visibility.PUBLIC).when(variable).getVisibility();

			assertAll(() -> assertEquals(UnusedVariableValidation.FALSE,
				validator.canValidateUnusedVariable(null, variableReference(IReferenceAttributes.R_VARIABLE, variable))),
				() -> assertEquals(UnusedVariableValidation.FALSE, validator.canValidateUnusedVariable(null, mock(IValueReference.class))));
		}

		@Test
		@DisplayName("a private form variable is not reported as unused when it is found in the form's files")
		void privateFormVariable()
		{
			sourceFile("forms/f1.js");
			Form form = mock(Form.class);
			doReturn(form).when(fx.flattenedSolution).getForm("f1");
			ScriptVariable used = mock(ScriptVariable.class);
			doReturn(used).when(form).getScriptVariable("used");
			doReturn(mock(ScriptVariable.class)).when(form).getScriptVariable("unused");
			IVariable usedVariable = mock(IVariable.class);
			doReturn(Visibility.PRIVATE).when(usedVariable).getVisibility();
			doReturn("used").when(usedVariable).getName();
			IVariable unusedVariable = mock(IVariable.class);
			doReturn(Visibility.PRIVATE).when(unusedVariable).getVisibility();
			doReturn("unused").when(unusedVariable).getName();
			IVariable notAScriptVariable = mock(IVariable.class);
			doReturn(Visibility.PRIVATE).when(notAScriptVariable).getVisibility();
			doReturn("local").when(notAScriptVariable).getName();

			try (MockedConstruction<ScriptVariableSearch> searches = mockConstruction(ScriptVariableSearch.class,
				(search, context) -> doReturn(Integer.valueOf(context.arguments().get(0) == used ? 2 : 0)).when(search).getMatchCount()))
			{
				assertAll(
					() -> assertEquals(UnusedVariableValidation.FALSE,
						validator.canValidateUnusedVariable(null, variableReference(IReferenceAttributes.VARIABLE, usedVariable))),
					() -> assertNull(validator.canValidateUnusedVariable(null, variableReference(IReferenceAttributes.VARIABLE, unusedVariable))),
					() -> assertNull(validator.canValidateUnusedVariable(null, variableReference(IReferenceAttributes.VARIABLE, notAScriptVariable))),
					() -> assertEquals(2, searches.constructed().size(), "only script variables of the form are searched"));
			}
		}

		@Test
		@DisplayName("the form is also found through the reference source adapter, and a file without project resource has no form")
		void formViaReferenceSource()
		{
			sourceFile("forms/f1.js");
			doReturn(null).when(source).getAdapter(IResource.class);
			ReferenceSource adapted = mock(ReferenceSource.class);
			ISourceModule module = mock(ISourceModule.class);
			doReturn(fx.file).when(module).getResource();
			doReturn(module).when(adapted).getSourceModule();
			doReturn(adapted).when(source).getAdapter(ReferenceSource.class);
			doReturn(mock(Form.class)).when(fx.flattenedSolution).getForm("f1");

			UnusedVariableValidation viaAdapter = validator.canValidateUnusedVariable(null, mock(IValueReference.class));
			ISourceModule noResource = mock(ISourceModule.class);
			doReturn(noResource).when(source).getSourceModule();
			doReturn(fx.file).when(source).getAdapter(IResource.class);

			assertAll(() -> assertEquals(UnusedVariableValidation.FALSE, viaAdapter),
				() -> assertNull(validator.canValidateUnusedVariable(null, mock(IValueReference.class))));
		}
	}

	/**
	 * SVY-21490: a production (non test) script file that references a test scope (scopes.&lt;testscope&gt;) or a test form
	 * (forms.&lt;testform&gt;) gets a warning; a file in the tests folder may reference anything.
	 */
	@Nested
	class TestContentReferences
	{
		private Solution testScopeSolution;

		@BeforeEach
		void markTestContent()
		{
			testScopeSolution = mock(Solution.class);
			doReturn(new String[] { "mytests" }).when(testScopeSolution).getRuntimeProperty(Solution.TEST_SCOPE_NAMES);
			doReturn(List.of(new Pair<String, IRootObject>("mytests", testScopeSolution), new Pair<String, IRootObject>("utils", testScopeSolution)))
				.when(fx.flattenedSolution)
				.getScopes();
			Form testForm = mock(Form.class);
			doReturn(Boolean.TRUE).when(testForm).getRuntimeProperty(Form.TEST_FORM);
			doReturn(testForm).when(fx.flattenedSolution).getForm("tf");
			doReturn(mock(Form.class)).when(fx.flattenedSolution).getForm("pf");
		}

		private IValueReference reference(String name, IValueReference parent)
		{
			IValueReference reference = mock(IValueReference.class);
			doReturn(name).when(reference).getName();
			doReturn(parent).when(reference).getParent();
			return reference;
		}

		/** the validation of <code>parentName.name</code>, where the parent is a top level name of the given kind */
		private IValidationStatus validate(String parentName, ReferenceKind parentKind, String name)
		{
			IValueReference parent = reference(parentName, null);
			doReturn(parentKind).when(parent).getKind();
			IMemberValidationEvent event = mock(IMemberValidationEvent.class);
			doReturn(reference(name, parent)).when(event).getReference();
			return validator.validateAccessibility(event);
		}

		private void assertTestReference(String testContent, String referencing, IValidationStatus status)
		{
			ValidationStatus validation = assertInstanceOf(ValidationStatus.class, status);
			assertAll(() -> assertSame(JavaScriptProblems.DEPRECATED_PROPERTY, validation.identifier()),
				() -> assertEquals("Production content \"" + referencing + "\" references test content \"" + testContent + "\", which is not part of exports.",
					validation.message()));
		}

		@Test
		@DisplayName("scopes.<testscope> in a production scope file is reported, naming the test scope and the referencing scope")
		void testScopeFromProductionScope()
		{
			sourceFile("globals.js");
			assertTestReference("mytests", "globals", validate("scopes", ReferenceKind.GLOBAL, "mytests"));
		}

		@Test
		@DisplayName("forms.<testform> in a production form file is reported, naming the test form and the referencing form")
		void testFormFromProductionForm()
		{
			sourceFile("forms/f1.js");
			assertTestReference("tf", "f1", validate("forms", ReferenceKind.GLOBAL, "tf"));
		}

		@Test
		@DisplayName("a file in the tests folder may reference test scopes and test forms")
		void testFilesMayReferenceTestContent()
		{
			sourceFile("tests/other.js");
			IValidationStatus fromTestScope = validate("scopes", ReferenceKind.GLOBAL, "mytests");
			sourceFile("tests/forms/t2.js");
			IValidationStatus fromTestForm = validate("forms", ReferenceKind.GLOBAL, "tf");

			assertAll(() -> assertNull(fromTestScope), () -> assertNull(fromTestForm));
		}

		@Test
		@DisplayName("production scopes and forms are not reported")
		void productionContentIsNotReported()
		{
			sourceFile("globals.js");
			doReturn(null).when(testScopeSolution).getRuntimeProperty(Solution.TEST_SCOPE_NAMES);
			IValidationStatus unmarkedScope = validate("scopes", ReferenceKind.GLOBAL, "mytests");
			doReturn(new String[] { "mytests" }).when(testScopeSolution).getRuntimeProperty(Solution.TEST_SCOPE_NAMES);

			assertAll(() -> assertNull(validate("scopes", ReferenceKind.GLOBAL, "utils")), () -> assertNull(validate("forms", ReferenceKind.GLOBAL, "pf")),
				() -> assertNull(unmarkedScope, "without the runtime marker a scope is production content"));
		}

		@ParameterizedTest
		@ValueSource(strings = { "LOCAL", "ARGUMENT" })
		@DisplayName("a local variable or argument named scopes or forms is not the scopes/forms global")
		void localVariableNamedScopesOrForms(String kind)
		{
			sourceFile("globals.js");
			ReferenceKind referenceKind = ReferenceKind.valueOf(kind);
			assertAll(() -> assertNull(validate("scopes", referenceKind, "mytests")), () -> assertNull(validate("forms", referenceKind, "tf")));
		}

		@Test
		@DisplayName("a nested property scopes.x (x.scopes.mytests) or a top level name is not a test reference")
		void nestedOrTopLevelReference()
		{
			sourceFile("globals.js");
			IValueReference nestedParent = reference("scopes", reference("x", null));
			IMemberValidationEvent nested = mock(IMemberValidationEvent.class);
			doReturn(reference("mytests", nestedParent)).when(nested).getReference();
			IMemberValidationEvent topLevel = mock(IMemberValidationEvent.class);
			doReturn(reference("mytests", null)).when(topLevel).getReference();

			assertAll(() -> assertNull(validator.validateAccessibility(nested)), () -> assertNull(validator.validateAccessibility(topLevel)));
		}
	}
}
