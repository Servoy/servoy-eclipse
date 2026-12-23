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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.Path;
import org.eclipse.dltk.core.ISourceModule;
import org.eclipse.dltk.internal.javascript.ti.IReferenceAttributes;
import org.eclipse.dltk.internal.javascript.ti.IValueProvider;
import org.eclipse.dltk.javascript.typeinference.IPreStart;
import org.eclipse.dltk.javascript.typeinference.IValueCollection;
import org.eclipse.dltk.javascript.typeinference.IValueCollectionReference;
import org.eclipse.dltk.javascript.typeinference.ValueCollectionFactory;
import org.eclipse.dltk.javascript.typeinfo.IModelBuilder.IMember;
import org.eclipse.dltk.javascript.typeinfo.IRTypeDeclaration;
import org.eclipse.dltk.javascript.typeinfo.TypeUtil;
import org.eclipse.dltk.javascript.typeinfo.model.Element;
import org.eclipse.dltk.javascript.typeinfo.model.Property;
import org.eclipse.dltk.javascript.typeinfo.model.Type;
import org.eclipse.dltk.javascript.typeinfo.model.TypeInfoModelFactory;
import org.eclipse.dltk.javascript.typeinfo.model.Visibility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.ServoyModel;
import com.servoy.eclipse.debug.tests.utils.ScriptContextFixture;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IRootObject;
import com.servoy.j2db.persistence.Relation;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.TableNode;
import com.servoy.j2db.util.Pair;

/**
 * The JavaScript files are not parsed: {@link ValueCollectionFactory#createValueCollection(IFile, boolean, boolean, IPreStart)} is
 * replaced by a stub that hands out a prepared collection per file (and can resolve other files while "parsing", like the
 * inferencer does), so the caching, the dependency tracking and the merging of {@link ValueCollectionProvider} are tested.
 */
@SuppressWarnings("restriction")
class ValueCollectionProviderTest
{
	private ScriptContextFixture fx;
	private MockedStatic<ValueCollectionFactory> factory;
	private MockedStatic<ServoyModel> servoyModel;
	private MockedStatic<SolutionSerializer> serializer;
	private final Map<String, IFile> workspaceFiles = new HashMap<>();
	private final Map<IFile, IValueCollection> parsed = new HashMap<>();
	private final Map<IFile, Runnable> whileParsing = new HashMap<>();
	private final List<IFile> parseCalls = new ArrayList<>();
	private final ValueCollectionProvider provider = new ValueCollectionProvider();

	@BeforeEach
	void setUp()
	{
		ValueCollectionProvider.clear();
		fx = new ScriptContextFixture();
		IWorkspaceRoot root = mock(IWorkspaceRoot.class);
		doAnswer(invocation -> workspaceFile(((IPath)invocation.getArgument(0)).toPortableString())).when(root).getFile(any(IPath.class));
		IWorkspace workspace = mock(IWorkspace.class);
		doReturn(root).when(workspace).getRoot();
		servoyModel = mockStatic(ServoyModel.class);
		servoyModel.when(ServoyModel::getWorkspace).thenReturn(workspace);
		serializer = mockStatic(SolutionSerializer.class, CALLS_REAL_METHODS);
		factory = mockStatic(ValueCollectionFactory.class, CALLS_REAL_METHODS);
		factory.when(() -> ValueCollectionFactory.createValueCollection(any(IFile.class), eq(true), eq(false), any(IPreStart.class))).thenAnswer(invocation -> {
			IFile file = invocation.getArgument(0);
			parseCalls.add(file);
			IValueCollection collection = parsed.get(file);
			IValueCollectionReference reference = () -> collection;
			((IPreStart)invocation.getArgument(3)).aboutToStart(file, reference);
			Runnable resolve = whileParsing.get(file);
			if (resolve != null) resolve.run();
			return reference;
		});
	}

	@AfterEach
	void tearDown()
	{
		try
		{
			factory.close();
			serializer.close();
			servoyModel.close();
		}
		finally
		{
			fx.close();
			ValueCollectionProvider.clear();
			ValueCollectionProvider.setGenerateFullGlobalCollection(Boolean.FALSE);
		}
	}

	private IFile workspaceFile(String path)
	{
		return workspaceFiles.computeIfAbsent(path, p -> {
			IFile file = mock(IFile.class);
			doReturn(p.substring(p.lastIndexOf('/') + 1)).when(file).getName();
			doReturn(Path.fromPortableString(p)).when(file).getProjectRelativePath();
			return file;
		});
	}

	/** A JavaScript file that exists and parses to a collection with one child of the given name. */
	private IFile script(String path, String... children)
	{
		IFile file = workspaceFile(path);
		doReturn(Boolean.TRUE).when(file).exists();
		parsed.put(file, collection(children));
		return file;
	}

	private static IValueCollection collection(String... children)
	{
		IValueCollection collection = ValueCollectionFactory.createScopeValueCollection();
		for (String child : children)
		{
			collection.createChild(child);
		}
		return collection;
	}

	private ServoyProject module(String name, Solution solution)
	{
		ServoyProject project = mock(ServoyProject.class);
		org.eclipse.core.resources.IProject eclipseProject = mock(org.eclipse.core.resources.IProject.class);
		doReturn(eclipseProject).when(project).getProject();
		// the project of the context's file must still give the flattened solution of the context
		doReturn(fx.flattenedSolution).when(project).getEditingFlattenedSolution();
		doAnswer(invocation -> workspaceFile(name + "/" + invocation.getArgument(0))).when(eclipseProject).getFile(any(String.class));
		doReturn(name).when(solution).getName();
		doReturn(project).when(fx.finderModel).getServoyProject(name);
		return project;
	}

	private void scriptPath(IPersist persist, String path)
	{
		serializer.when(() -> SolutionSerializer.getScriptPath(persist, false)).thenReturn(path);
	}

	private static Property member(String typeName)
	{
		Property property = TypeInfoModelFactory.eINSTANCE.createProperty();
		property.setName("x");
		property.setType(TypeUtil.ref(typeName));
		return property;
	}

	@Nested
	class Caching
	{
		@Test
		@DisplayName("a file is parsed once while it does not change, and parsed again once it changed")
		void parsedOncePerVersion()
		{
			Solution modSolution = mock(Solution.class);
			module("mod", modSolution);
			doReturn(new Solution[] { modSolution }).when(fx.flattenedSolution).getModules();
			IFile globals = script("mod/globals.js", "counter");

			IValueCollection first = ValueCollectionProvider.getGlobalModulesValueCollection(fx.flattenedSolution, "globals.js", collection());
			IValueCollection second = ValueCollectionProvider.getGlobalModulesValueCollection(fx.flattenedSolution, "globals.js", collection());
			doReturn(Long.valueOf(5)).when(globals).getModificationStamp();
			IValueCollection third = ValueCollectionProvider.getGlobalModulesValueCollection(fx.flattenedSolution, "globals.js", collection());

			assertAll(() -> assertTrue(first.hasChild("counter")), () -> assertTrue(second.hasChild("counter")), () -> assertTrue(third.hasChild("counter")),
				() -> assertEquals(List.of(globals, globals), parseCalls, "parsed again only after the change"));
		}

		@Test
		@DisplayName("clear forgets every parsed file")
		void clear()
		{
			ISourceModule module = mock(ISourceModule.class);
			IFile a = script("sol/a.js", "x");
			doReturn(a).when(module).getResource();

			provider.getDependencies(module);
			ValueCollectionProvider.clear();
			provider.getDependencies(module);

			assertEquals(List.of(a, a), parseCalls);
		}

		@Test
		@DisplayName("a module file that does not exist is skipped")
		void missingFile()
		{
			Solution modSolution = mock(Solution.class);
			module("mod", modSolution);
			doReturn(new Solution[] { modSolution }).when(fx.flattenedSolution).getModules();

			IValueCollection result = ValueCollectionProvider.getGlobalModulesValueCollection(fx.flattenedSolution, "globals.js", collection());

			assertAll(() -> assertTrue(result.getDirectChildren().isEmpty()), () -> assertTrue(parseCalls.isEmpty()));
		}

		@Test
		@DisplayName("a failure while parsing is logged and gives an empty collection that is not cached")
		void parseFailure()
		{
			ISourceModule module = mock(ISourceModule.class);
			IFile a = script("sol/a.js", "x");
			doReturn(a).when(module).getResource();
			RuntimeException failure = new IllegalStateException("parser broke");
			whileParsing.put(a, () -> {
				throw failure;
			});

			assertEquals(List.of(), List.copyOf(provider.getDependencies(module)));
			whileParsing.remove(a);
			provider.getDependencies(module);

			fx.log.verify(() -> com.servoy.eclipse.model.util.ServoyLog.logError(failure));
			assertEquals(List.of(a, a), parseCalls, "the failed parse was not cached");
		}
	}

	@Nested
	class Dependencies
	{
		@Test
		@DisplayName("the files resolved while a file is parsed are its dependencies, without the file itself")
		void recordsDependencies()
		{
			Solution libSolution = mock(Solution.class);
			module("lib", libSolution);
			FlattenedSolutionWithModule lib = new FlattenedSolutionWithModule(libSolution);
			IFile a = script("sol/a.js", "x");
			IFile b = script("lib/b.js", "y");
			whileParsing.put(a, () -> ValueCollectionProvider.getGlobalModulesValueCollection(lib.flattenedSolution, "b.js", collection()));
			ISourceModule module = mock(ISourceModule.class);
			doReturn(a).when(module).getResource();
			ISourceModule nonScript = mock(ISourceModule.class);
			doReturn(workspaceFile("sol/forms/f1.frm")).when(nonScript).getResource();

			assertAll(() -> assertEquals(Set.of(b), Set.copyOf(provider.getDependencies(module))),
				() -> assertEquals(List.of(), List.copyOf(provider.getDependencies(nonScript))));
		}

		@Test
		@DisplayName("a file that is requested again while it is still being parsed is not parsed again")
		void circularReference()
		{
			Solution libSolution = mock(Solution.class);
			module("lib", libSolution);
			Solution solSolution = mock(Solution.class);
			module("sol", solSolution);
			FlattenedSolutionWithModule lib = new FlattenedSolutionWithModule(libSolution);
			FlattenedSolutionWithModule sol = new FlattenedSolutionWithModule(solSolution);
			IFile a = script("sol/a.js", "x");
			IFile b = script("lib/b.js", "y");
			whileParsing.put(a, () -> ValueCollectionProvider.getGlobalModulesValueCollection(lib.flattenedSolution, "b.js", collection()));
			whileParsing.put(b, () -> ValueCollectionProvider.getGlobalModulesValueCollection(sol.flattenedSolution, "a.js", collection()));
			ISourceModule module = mock(ISourceModule.class);
			doReturn(a).when(module).getResource();

			provider.getDependencies(module);

			assertEquals(List.of(a, b), parseCalls);
		}
	}

	/** A flattened solution that has the given solution as its only module. */
	private static final class FlattenedSolutionWithModule
	{
		final com.servoy.j2db.FlattenedSolution flattenedSolution = mock(com.servoy.j2db.FlattenedSolution.class);

		FlattenedSolutionWithModule(Solution module)
		{
			doReturn(new Solution[] { module }).when(flattenedSolution).getModules();
		}
	}

	@Nested
	class ValueOf
	{
		@Test
		@DisplayName("a member with a lazy form gives a copy of the form's collection, marked as super scope when asked")
		void lazyForm()
		{
			Form form = mock(Form.class);
			scriptPath(form, "sol/forms/f1.js");
			script("sol/forms/f1.js", "onShow");
			Property superMember = member("Object");
			superMember.setAttribute(TypeCreator.LAZY_VALUECOLLECTION, form);
			superMember.setAttribute(ValueCollectionProvider.SUPER_SCOPE, Boolean.TRUE);

			IValueCollection result = provider.valueOf(fx.context, superMember);

			assertAll(() -> assertTrue(result.hasChild("onShow")),
				() -> assertEquals(Boolean.TRUE, ((IValueProvider)result).getValue().getAttribute(ValueCollectionProvider.SUPER_SCOPE, false)));
		}

		@Test
		@DisplayName("a lazy form without script file and without super form has no collection")
		void lazyFormWithoutScript()
		{
			Form form = mock(Form.class);
			scriptPath(form, "sol/forms/f1.js");
			Element member = member("Object");
			member.setAttribute(TypeCreator.LAZY_VALUECOLLECTION, form);
			assertNull(provider.valueOf(fx.context, member));
		}

		@Test
		@DisplayName("a lazy sub form gets the members of its super form, private ones marked private unless the sub form overrides them")
		void lazySubForm()
		{
			Form base = mock(Form.class);
			scriptPath(base, "sol/forms/base.js");
			IFile baseFile = script("sol/forms/base.js", "secret", "open", "overridden");
			IValueCollection baseCollection = parsed.get(baseFile);
			IMember privateMember = mock(IMember.class);
			doReturn(Visibility.PRIVATE).when(privateMember).getVisibility();
			baseCollection.getChild("secret").setAttribute(IReferenceAttributes.METHOD, privateMember);
			baseCollection.getChild("overridden").setAttribute(IReferenceAttributes.VARIABLE, privateMember);
			IMember publicMember = mock(IMember.class);
			doReturn(Visibility.PUBLIC).when(publicMember).getVisibility();
			baseCollection.getChild("open").setAttribute(IReferenceAttributes.METHOD, publicMember);
			Form sub = mock(Form.class);
			doReturn("base").when(sub).getExtendsID();
			doReturn(mock(ScriptMethod.class)).when(sub).getScriptMethod("overridden");
			doReturn(base).when(fx.flattenedSolution).getForm("base");
			scriptPath(sub, "sol/forms/sub.js");
			Element member = member("Object");
			member.setAttribute(TypeCreator.LAZY_VALUECOLLECTION, sub);

			IValueCollection result = provider.valueOf(fx.context, member);

			assertAll(() -> assertEquals(Boolean.TRUE, result.getChild("secret").getAttribute(ValueCollectionProvider.PRIVATE)),
				() -> assertNull(result.getChild("open").getAttribute(ValueCollectionProvider.PRIVATE)),
				() -> assertNull(result.getChild("overridden").getAttribute(ValueCollectionProvider.PRIVATE)),
				() -> assertEquals(Boolean.TRUE, result.getChild("open").getAttribute(IReferenceAttributes.HIDE_ALLOWED)));
		}

		@Test
		@DisplayName("a super form without script file is skipped for its own super form")
		void superFormWithoutScript()
		{
			Form top = mock(Form.class);
			scriptPath(top, "sol/forms/top.js");
			script("sol/forms/top.js", "fromTop");
			Form middle = mock(Form.class);
			doReturn("top").when(middle).getExtendsID();
			scriptPath(middle, "sol/forms/middle.js");
			Form sub = mock(Form.class);
			doReturn("middle").when(sub).getExtendsID();
			scriptPath(sub, "sol/forms/sub.js");
			script("sol/forms/sub.js", "fromSub");
			doReturn(middle).when(fx.flattenedSolution).getForm("middle");
			doReturn(top).when(fx.flattenedSolution).getForm("top");
			Element member = member("Object");
			member.setAttribute(TypeCreator.LAZY_VALUECOLLECTION, sub);

			IValueCollection result = provider.valueOf(fx.context, member);

			assertAll(() -> assertTrue(result.hasChild("fromTop")), () -> assertTrue(result.hasChild("fromSub")));
		}

		@Test
		@DisplayName("a foundset of a data source merges the entity files of all its table nodes")
		void foundsetOfDataSource()
		{
			TableNode node1 = mock(TableNode.class);
			TableNode node2 = mock(TableNode.class);
			scriptPath(node1, "sol/datasources/db/orders_entity.js");
			scriptPath(node2, "mod/datasources/db/orders_entity.js");
			script("sol/datasources/db/orders_entity.js", "total");
			script("mod/datasources/db/orders_entity.js", "tax");
			doAnswer(invocation -> List.of(node1, node2).iterator()).when(fx.flattenedSolution).getTableNodes("db:/db/orders");

			IValueCollection result = provider.valueOf(fx.context, member("JSFoundSet<db:/db/orders>"));

			assertAll(() -> assertTrue(result.hasChild("total")), () -> assertTrue(result.hasChild("tax")));
		}

		@Test
		@DisplayName("a foundset of a relation uses the foreign data source of the relation, an unknown relation gives nothing")
		void foundsetOfRelation()
		{
			Relation relation = mock(Relation.class);
			doReturn("mem:items").when(relation).getForeignDataSource();
			doReturn(relation).when(fx.flattenedSolution).getRelation("orders_to_items");
			doAnswer(invocation -> List.<TableNode> of().iterator()).when(fx.flattenedSolution).getTableNodes("mem:items");
			Type type = TypeInfoModelFactory.eINSTANCE.createType();
			type.setName("JSFoundSet<orders_to_items>");

			assertAll(() -> assertNotNull(provider.valueOf(fx.context, type)),
				() -> assertNull(provider.valueOf(fx.context, member("JSFoundSet<unknown>"))));
			verify(fx.flattenedSolution).getTableNodes("mem:items");
		}

		@Test
		@DisplayName("a non global scope of the main solution is its scope file, without merging modules")
		void scopeOfMainSolution()
		{
			module("sol", fx.solution);
			script("sol/utils.js", "format");

			IValueCollection result = provider.valueOf(fx.context, member("Scope<sol/utils>"));

			assertTrue(result.hasChild("format"));
		}

		@Test
		@DisplayName("the globals scope merges the globals of the modules, also when the main solution has no globals file")
		void globalsScopeMergesModules()
		{
			module("sol", fx.solution);
			Solution modSolution = mock(Solution.class);
			module("mod", modSolution);
			doReturn(new Solution[] { modSolution }).when(fx.flattenedSolution).getModules();
			script("mod/globals.js", "fromModule");

			IValueCollection result = provider.valueOf(fx.context, member("Scope<sol/globals>"));

			assertTrue(result.hasChild("fromModule"));
		}

		@Test
		@DisplayName("Scope<name> finds the solution of that scope, a missing non global scope file gives nothing")
		void scopeByNameOnly()
		{
			Solution modSolution = mock(Solution.class);
			module("mod", modSolution);
			doReturn(Boolean.TRUE).when(fx.flattenedSolution).hasModule("mod");
			doReturn(List.of(new Pair<String, IRootObject>("other", fx.solution), new Pair<String, IRootObject>("tools", modSolution)))
				.when(fx.flattenedSolution)
				.getScopes();
			script("mod/tools.js", "hammer");

			assertAll(() -> assertTrue(provider.valueOf(fx.context, member("Scope<tools>")).hasChild("hammer")),
				() -> assertNull(provider.valueOf(fx.context, member("Scope<mod/missing>"))),
				() -> assertNull(provider.valueOf(fx.context, member("Scope<notamodule/tools>"))));
		}

		@Test
		@DisplayName("other types, and any type when the solution is not active, give nothing")
		void otherTypes()
		{
			Element untyped = TypeInfoModelFactory.eINSTANCE.createProperty();
			IValueCollection other = provider.valueOf(fx.context, member("String"));
			fx.deactivateSolution();
			assertAll(() -> assertNull(other), () -> assertNull(provider.valueOf(fx.context, untyped)),
				() -> assertNull(provider.valueOf(fx.context, member("JSFoundSet<db:/db/orders>"))),
				() -> assertNull(provider.valueOf(fx.context, member("Scope<sol/utils>"))));
		}
	}

	@Nested
	class TopValueCollection
	{
		@Test
		@DisplayName("globals.js gets the globals of the modules; its own content only in the scripting console")
		void globalsFile()
		{
			Solution modSolution = mock(Solution.class);
			module("mod", modSolution);
			doReturn(new Solution[] { modSolution }).when(fx.flattenedSolution).getModules();
			script("mod/globals.js", "fromModule");
			parsed.put(fx.file, collection("own"));
			doReturn(Boolean.TRUE).when(fx.file).exists();

			IValueCollection inEditor = provider.getTopValueCollection(fx.context);
			ValueCollectionProvider.setGenerateFullGlobalCollection(Boolean.TRUE);
			IValueCollection inConsole = provider.getTopValueCollection(fx.context);

			assertAll(() -> assertTrue(inEditor.hasChild("fromModule")), () -> assertFalse(inEditor.hasChild("own")),
				() -> assertTrue(inConsole.hasChild("own")),
				() -> assertTrue(ValueCollectionProvider.getGenerateFullGlobalCollection()));
		}

		@Test
		@DisplayName("a form file has the runtime form of that form as this")
		void formFile()
		{
			fx.file("forms/f1.js");
			Form form = mock(Form.class);
			doReturn(form).when(fx.flattenedSolution).getForm("f1");
			IRTypeDeclaration declaration = mock(IRTypeDeclaration.class);
			doReturn("RuntimeForm<f1>").when(declaration).getName();
			doReturn(declaration).when(fx.context).convert(any(Type.class));

			IValueCollection result = provider.getTopValueCollection(fx.context);

			assertEquals("RuntimeForm<f1>", result.getThis().getDeclaredType().getName());
		}

		@Test
		@DisplayName("a sub form file starts from its super form's collection; an unknown form has none")
		void subFormFile()
		{
			fx.file("forms/sub.js");
			Form base = mock(Form.class);
			scriptPath(base, "sol/forms/base.js");
			script("sol/forms/base.js", "inherited");
			Form sub = mock(Form.class);
			doReturn(base).when(sub).getExtendsForm();
			doReturn("base").when(sub).getExtendsID();
			doReturn(sub).when(fx.flattenedSolution).getForm("sub");
			doReturn(base).when(fx.flattenedSolution).getForm("base");

			IValueCollection result = provider.getTopValueCollection(fx.context);
			fx.file("forms/gone.js");

			assertAll(() -> assertTrue(result.hasChild("inherited")), () -> assertNull(provider.getTopValueCollection(fx.context)));
		}

		@Test
		@DisplayName("a calculations or entity file merges the same file of every module")
		void tableNodeFiles()
		{
			Solution modSolution = mock(Solution.class);
			ServoyProject project = module("mod", modSolution);
			doReturn(new Solution[] { modSolution }).when(fx.flattenedSolution).getModules();
			IFolder datasources = mock(IFolder.class);
			IFolder server = mock(IFolder.class);
			doReturn(Boolean.TRUE).when(datasources).exists();
			doReturn(Boolean.TRUE).when(server).exists();
			org.eclipse.core.resources.IProject eclipseProject = project.getProject();
			doReturn(datasources).when(eclipseProject).getFolder("datasources");
			doReturn(server).when(datasources).getFolder("db");
			IFile calcs = script("mod/datasources/db/orders_calculations.js", "calc");
			IFile entity = script("mod/datasources/db/orders_entity.js", "entityMethod");
			doReturn(calcs).when(server).getFile("orders_calculations.js");
			doReturn(entity).when(server).getFile("orders_entity.js");

			fx.file("datasources/db/orders_calculations.js");
			IValueCollection calculations = provider.getTopValueCollection(fx.context);
			fx.file("datasources/db/orders_entity.js");
			IValueCollection foundset = provider.getTopValueCollection(fx.context);

			assertAll(() -> assertTrue(calculations.hasChild("calc")), () -> assertFalse(calculations.hasChild("entityMethod")),
				() -> assertTrue(foundset.hasChild("entityMethod")));
		}

		@Test
		@DisplayName("other scopes, non script files and files of inactive solutions have no top collection")
		void noTopCollection()
		{
			fx.file("utils.js");
			IValueCollection scope = provider.getTopValueCollection(fx.context);
			fx.file("forms/f1.frm");
			IValueCollection frm = provider.getTopValueCollection(fx.context);
			fx.file("globals.js");
			fx.deactivateSolution();

			assertAll(() -> assertNull(scope), () -> assertNull(frm), () -> assertNull(provider.getTopValueCollection(fx.context)));
			factory.verify(() -> ValueCollectionFactory.createValueCollection(any(IFile.class), anyBoolean(), anyBoolean(), any(IPreStart.class)), never());
		}
	}

	@Test
	@DisplayName("the module value collections are filled into the given collection, which is returned")
	void returnsGivenCollection()
	{
		IValueCollection target = collection();
		assertAll(() -> assertSame(target, ValueCollectionProvider.getGlobalModulesValueCollection(fx.flattenedSolution, "globals.js", target)),
			() -> assertSame(target, ValueCollectionProvider.getTableNodeModulesValueCollection(fx.flattenedSolution, "db", "orders", true, target)));
		factory.verify(() -> ValueCollectionFactory.createValueCollection(any(IFile.class), anyBoolean(), anyBoolean(), any(IPreStart.class)), times(0));
	}

	/**
	 * SVY-21490: a test scope lives in tests/&lt;scope&gt;.js; a test form file tests/forms/&lt;form&gt;.js gets the context of a form file.
	 */
	@Nested
	class TestsFolder
	{
		/** the project of solution "sol", which resolves its scope files through the workspace root, with "mytests" as its test scope */
		private void solutionProjectWithTestScope()
		{
			ServoyProject project = module("sol", fx.solution);
			doReturn(fx.solution).when(project).getSolution();
			IWorkspaceRoot root = mock(IWorkspaceRoot.class);
			doAnswer(invocation -> workspaceFile(((IPath)invocation.getArgument(0)).toPortableString())).when(root).getFile(any(IPath.class));
			IWorkspace workspace = mock(IWorkspace.class);
			doReturn(root).when(workspace).getRoot();
			org.eclipse.core.resources.IProject eclipseProject = project.getProject();
			doReturn(workspace).when(eclipseProject).getWorkspace();
			doReturn(new String[] { "mytests" }).when(fx.solution).getRuntimeProperty(Solution.TEST_SCOPE_NAMES);
		}

		@Test
		@DisplayName("Scope<sol/scope> of a scope listed in TEST_SCOPE_NAMES is the file tests/<scope>.js")
		void testScopeResolvesToTestsFile()
		{
			solutionProjectWithTestScope();
			script("sol/tests/mytests.js", "testOne");
			script("sol/mytests.js", "notThisOne");

			IValueCollection result = provider.valueOf(fx.context, member("Scope<sol/mytests>"));

			assertAll(() -> assertTrue(result.hasChild("testOne")), () -> assertFalse(result.hasChild("notThisOne")));
		}

		@Test
		@DisplayName("a production scope (not in TEST_SCOPE_NAMES) is the root file <scope>.js, also when tests/<scope>.js exists")
		void productionScopeResolvesToRootFile()
		{
			solutionProjectWithTestScope();
			script("sol/utils.js", "production");
			script("sol/tests/utils.js", "test");

			IValueCollection result = provider.valueOf(fx.context, member("Scope<sol/utils>"));

			assertAll(() -> assertTrue(result.hasChild("production")), () -> assertFalse(result.hasChild("test")));
		}

		@Test
		@DisplayName("a test scope whose tests/<scope>.js does not exist gives nothing")
		void missingTestScopeFile()
		{
			solutionProjectWithTestScope();

			assertNull(provider.valueOf(fx.context, member("Scope<sol/mytests>")));
		}

		@Test
		@DisplayName("tests/forms/<form>.js has the runtime form of that form as this, like forms/<form>.js")
		void testFormFile()
		{
			fx.file("tests/forms/f1.js");
			Form form = mock(Form.class);
			doReturn(form).when(fx.flattenedSolution).getForm("f1");
			IRTypeDeclaration declaration = mock(IRTypeDeclaration.class);
			doReturn("RuntimeForm<f1>").when(declaration).getName();
			doReturn(declaration).when(fx.context).convert(any(Type.class));

			IValueCollection result = provider.getTopValueCollection(fx.context);

			assertEquals("RuntimeForm<f1>", result.getThis().getDeclaredType().getName());
		}
	}
}
