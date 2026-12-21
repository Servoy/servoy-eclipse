/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2010 Servoy BV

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
package com.servoy.eclipse.jsunit.runner;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.mozilla.javascript.Context;
import org.mozilla.javascript.ContextFactory;
import org.mozilla.javascript.EcmaError;
import org.mozilla.javascript.JavaScriptException;
import org.mozilla.javascript.NativeArray;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.mozilla.javascript.debug.Debugger;

import com.servoy.j2db.scripting.ServoyContextFactory;
import com.servoy.j2db.util.Debug;

import de.berlios.jsunit.JsUnitException;
import de.berlios.jsunit.JsUnitRuntimeException;


/**
 * Class that creates a bridge between JSUnit and Java. It loads needed javascript libraries, the javascript tests, then it can run the JSUnit tests and give a tree-like representation of the JSUnit test suite.
 * @author acostescu
 */
public class JSUnitToJavaRunner
{
	public final static String ASSERTION_EXCEPTION_MESSAGE = "just for stack";
	private final static String TEST_LISTENER_NAME = "javaTestListener";

	private Scriptable testCodeScope;
	private final boolean useDebugMode;
	private static final String jsUnit;
	private static final String jsUtil;
	private static final String jsUnitToJava;
	private static String curentlyExecutingTest = null;
	private Map<String, Map<String, Map<String, Map<Integer, Integer>>>> lineNumbers;
	// type -> scopeName -> sourceName -> functionName -> lineNumber -> hits (see JSUnitDebugger.getLineNumbersBySource)
	private Map<String, Map<String, Map<String, Map<String, Map<Integer, Integer>>>>> lineNumbersBySource;
	// sourceName -> function label -> function (see JSUnitDebugger.getFunctionsBySource)
	private Map<String, Map<String, JSUnitDebugger.CoverageFunction>> functionsBySource;
	// sourceName -> functionName -> reachable line numbers (captured at compile time)
	private Map<String, Map<String, Set<Integer>>> reachableLines;

	protected static interface RhinoContextRunnable<T, X extends Exception>
	{
		T run(Context context) throws X;
	}

	protected abstract static class SilentRhinoContextRunnable implements RhinoContextRunnable<Void, RuntimeException>
	{
		public Void run(Context context) throws RuntimeException
		{
			runSilent(context);
			return null;
		}

		public abstract void runSilent(Context context);

	}

	public static String getCurentlyExecutingTest()
	{
		return curentlyExecutingTest;
	}

	public static void setCurentlyExecutingTest(String curentlyExecutingTest)
	{
		JSUnitToJavaRunner.curentlyExecutingTest = curentlyExecutingTest;
	}

	static
	{
		jsUtil = CodeFinderUtils.getFixedJSUtilScriptFromResource();
		jsUnit = CodeFinderUtils.getFixedJSUnitScriptFromResource();
		jsUnitToJava = CodeFinderUtils.getScriptAsStringFromResource("this.JsUnitToJavaLoaded", JSUnitToJavaRunner.class, "JsUnitToJava.js");
	}

	public static class TestScope extends ScriptableObject
	{

		public TestScope(Scriptable parentScope)
		{
			super(parentScope, null);
		}

		@Override
		public String getClassName()
		{
			return getClass().getName();
		}

	}

	/**
	 * Creates a new JSUnit runner using the given scope. If scope is null a new scope will be created.
	 *
	 * @param scope the scope to be used by this runner. (the library will be loaded in the toplevel scope in this scope's parent chain)
	 * @param createSeparateScopeForTestCode
	 */
	public JSUnitToJavaRunner(final Scriptable scope, final boolean createSeparateScopeForTestCode, boolean useDebugMode)
	{
		this.useDebugMode = useDebugMode;

		runInRhino(new SilentRhinoContextRunnable()
		{
			@Override
			public void runSilent(Context context)
			{
				Scriptable baseScope;
				if (scope == null)
				{
					baseScope = context.initStandardObjects();
					testCodeScope = baseScope;
				}
				else
				{
					baseScope = scope;
					if (createSeparateScopeForTestCode)
					{
						JSUnitToJavaRunner.this.testCodeScope = new TestScope(baseScope);
					}
					else
					{
						JSUnitToJavaRunner.this.testCodeScope = baseScope;
					}
				}
				// find the real toplevel scope and evalute the jsunit libs against that.
				// this way things like "Error" are seen and matched
				Scriptable topLevelScope = baseScope;
				while (topLevelScope.getParentScope() != null)
				{
					topLevelScope = topLevelScope.getParentScope();
				}
				context.evaluateString(topLevelScope, jsUtil, "JsUtil.js", 0, null);
				context.evaluateString(topLevelScope, jsUnit, "JsUnit.js", 0, null);
				context.evaluateString(topLevelScope, jsUnitToJava, "JsUnitToJava.js", 0, null);
			}
		}, "Cannot evaluate JavaScript code of JsUnit");
	}

	/**
	 * Generates an array representing the test name tree (test suite/test hierarchy). If argument is null, returns an empty array.<br>
	 * <br>
	 * First element is the name of the given test suite. Next element is {@link #NEXT_CHILD_GROUP}. For each of the elements a list of child elements ended
	 * with {@link #NEXT_CHILD_GROUP} will follow.<br>
	 * <br>
	 * For example ["1" NEXT_CHILD_GROUP "2" "3" NEXT_CHILD_GROUP "4" NEXT_CHILD_GROUP "5" "6" NEXT_CHILD_GROUP NEXT_CHILD_GROUP NEXT_CHILD_GROUP
	 * NEXT_CHILD_GROUP] will stand for the tree:<br>
	 *
	 * <pre>
	 *     &quot;1&quot;
	 *  |---+---|
	 * &quot;2&quot;     &quot;3&quot;
	 *  |     |-+-|
	 * &quot;4&quot;   &quot;5&quot; &quot;6&quot;
	 * </pre>
	 *
	 * @param suiteName the name of the javaScript test suite who's structure will be inspected.
	 * @return an array representing the test tree as described above. It will only contain String objects and NEXT_CHILD_GROUP values.
	 * @throws JsUnitException when the javaScript that inspects the test suite structure fails for some reason.
	 */
	public List<String> getTestTree(String suiteName) throws JsUnitException
	{
		List<String> testTree = new ArrayList<String>();
		if (suiteName != null)
		{
			Object result = evaluateString("JsUnitToJava.prototype.getTestTree(" + suiteName + ".prototype.suite())", "Getting test tree");

			if (result instanceof NativeArray)
			{
				testTree = new ArrayList<String>();
				NativeArray nativeTestTree = (NativeArray)result;
				Object element;
				for (int i = 0; i < nativeTestTree.getLength(); i++)
				{
					element = nativeTestTree.get(i, testCodeScope);
					if (element instanceof CharSequence)
					{
						element = element.toString();
					}
					testTree.add((String)element);
				}
			}
		}
		return testTree;
	}

	/**
	 * Load additional code into the JavaScript context. The provided reader is read until execution and closed afterwards.
	 *
	 * @param reader the reader providing the code
	 * @param name an identifying name of the code (normally the file name)
	 * @return the evaluated value
	 * @throws JsUnitException
	 * @throws IOException
	 */
	public Object evaluateReader(final Reader reader, String n) throws JsUnitException, IOException
	{
		if (reader == null)
		{
			throw new IllegalArgumentException("The reader is null");
		}
		if (n == null)
		{
			n = "anonymous";
		}
		final String name = n;
		try
		{
			return runInRhino(new RhinoContextRunnable<Object, IOException>()
			{
				@Override
				public Object run(Context context) throws IOException
				{
					return context.evaluateReader(testCodeScope, reader, name, 1, null);
				}
			}, "Cannot evaluate JavaScript code of " + name);
		}
		finally
		{
			close(reader);
		}
	}

	/**
	 * Evaluate the given JavaScript in the current context.
	 *
	 * @param code the JavaScript
	 * @param name the name of the script (may be null)
	 * @return the evaluated value
	 * @throws JsUnitException if the code was not valid
	 * @throws IllegalArgumentException if <code>code</code>is <code>null</code>
	 */
	public Object evaluateString(final String code, String n) throws JsUnitException
	{
		if (code == null)
		{
			throw new IllegalArgumentException("The code is null");
		}
		if (n == null)
		{
			n = "anonymous";
		}
		final String name = n;
		return runInRhino(new RhinoContextRunnable<Object, RuntimeException>()
		{
			@Override
			public Object run(Context context)
			{
				return context.evaluateString(testCodeScope, code, name, 1, null);
			}
		}, "Cannot evaluate JavaScript code of " + name);
	}

	public void runSuite(final JSUnitTestListener testListener, final String suiteClassName)
	{
		runInRhino(new SilentRhinoContextRunnable()
		{
			@Override
			public void runSilent(Context context)
			{
				Object wrappedOut = Context.javaToJS(testListener, testCodeScope);
				ScriptableObject.putProperty(testCodeScope, TEST_LISTENER_NAME, wrappedOut);

				context.evaluateString(testCodeScope, "var result = new TestResult();\n" + TEST_LISTENER_NAME + ".setResult(result);\nresult.addListener(" +
					TEST_LISTENER_NAME + ");\n" + suiteClassName + ".prototype.suite().run(result)", "suiteName", 1, null);
			}
		}, "Cannot evaluate internal JavaScript code");
	}

	protected <T, X extends Exception> T runInRhino(RhinoContextRunnable<T, X> rhinoContextRunnable, String exceptionMessage) throws X
	{
		ContextFactory global = ContextFactory.getGlobal();
		if (global instanceof ServoyContextFactory) ((ServoyContextFactory)global).setFeature(Context.FEATURE_ENHANCED_JAVA_ACCESS, true);
		Context context = Context.enter();
		try
		{
			Debugger oldDebugger = context.getDebugger();
			JSUnitDebugger jsUnitDebugger = null;
			if (useDebugMode && !(oldDebugger instanceof JSUnitDebugger))
			{
				jsUnitDebugger = new JSUnitDebugger(oldDebugger);
				context.setGeneratingDebug(true);
				context.setOptimizationLevel(-1);
				context.setDebugger(jsUnitDebugger, null);
			}
			try
			{
				return rhinoContextRunnable.run(context);
			}
			catch (final EcmaError e)
			{
				// do not send error while context is gone
				Debug.error(e);
				throw new JsUnitRuntimeException("JavaScript error running/preparing tests", null);
			}
			catch (final JavaScriptException e)
			{
				Debug.error(e);
				throw new JsUnitRuntimeException(exceptionMessage, null);
			}
			finally
			{
				if (useDebugMode) context.setDebugger(oldDebugger, null);
				if (jsUnitDebugger != null && jsUnitDebugger.getLineNumbers() != null && jsUnitDebugger.getLineNumbers().size() > 0)
				{
					// just one call will actually get the line numbers, the rest should be empty
					lineNumbers = jsUnitDebugger.getLineNumbers();
				}
				if (jsUnitDebugger != null && jsUnitDebugger.getLineNumbersBySource().size() > 0)
				{
					lineNumbersBySource = jsUnitDebugger.getLineNumbersBySource();
				}
				if (jsUnitDebugger != null && jsUnitDebugger.getFunctionsBySource().size() > 0)
				{
					functionsBySource = jsUnitDebugger.getFunctionsBySource();
				}
				if (jsUnitDebugger != null && jsUnitDebugger.getReachableLines() != null && jsUnitDebugger.getReachableLines().size() > 0)
				{
					reachableLines = jsUnitDebugger.getReachableLines();
				}
			}
		}
		finally
		{
			Context.exit();
		}
	}

	public Map<String, Map<String, Map<String, Map<Integer, Integer>>>> getLineNumbers()
	{
		return lineNumbers;
	}

	/**
	 * @return the hits per source, see {@link JSUnitDebugger#getLineNumbersBySource()}, or null if no debug run has occurred
	 */
	public Map<String, Map<String, Map<String, Map<String, Map<Integer, Integer>>>>> getLineNumbersBySource()
	{
		return lineNumbersBySource;
	}

	/**
	 * @return the functions compiled per source, see {@link JSUnitDebugger#getFunctionsBySource()}, or null if no debug run
	 *         has occurred
	 */
	public Map<String, Map<String, JSUnitDebugger.CoverageFunction>> getFunctionsBySource()
	{
		return functionsBySource;
	}

	/**
	 * Returns all executable lines per source file and function name, as collected at compile time.
	 * Keys are source names (e.g. "globals.js", "forms/myForm.js") and function names.
	 *
	 * @return map of sourceName -> functionName -> set of reachable line numbers, or null if no debug run has occurred
	 */
	public Map<String, Map<String, Set<Integer>>> getReachableLines()
	{
		return reachableLines;
	}

//	private static void close(final Writer writer)
//	{
//		try
//		{
//			writer.close();
//		}
//		catch (final IOException e)
//		{
//			// ignore
//		}
//	}
//
	private static void close(final Reader reader)
	{
		try
		{
			reader.close();
		}
		catch (final IOException e)
		{
			// ignore
		}
	}

//	/**
//	 * Runs the TestSuite &quot;AllTests&quot;. The result of the test is written in XML format into the given writer. Since the result is a complete XML
//	 * document, the writer is closed by the method (even in case of an exception).
//	 *
//	 * @param writer the writer receiving the result
//	 * @throws IOException if writing to the <code>writer</code> fails
//	 * @throws IllegalArgumentException if <code>writer</code>is <code>null</code>
//	 * @throws JsUnitRuntimeException if the JavaScript code of the method itself fails
//	 * @since upcoming
//	 */
//	public void runAllTests(final Writer writer) throws IOException
//	{
//		if (writer == null)
//		{
//			throw new IllegalArgumentException("The writer is null");
//		}
//		context = Context.enter(context);
//		try
//		{
//			try
//			{
//				final String xml = context.evaluateString(
//					baseScope,
//					"" + "var stringWriter = new StringWriter();\n" + "var runner = new EmbeddedTextTestRunner(new XMLResultPrinter(stringWriter));\n"
//						+ "var collector = new AllTestsCollector(this);\n" + "runner.run(collector.collectTests());\n" + "stringWriter.get();\n", "AllTests",
//					1, null).toString();
//				writer.write(xml);
//			}
//			catch (final EcmaError e)
//			{
//				throw new JsUnitRuntimeException("JavaScript error running tests", e);
//			}
//			catch (final JavaScriptException e)
//			{
//				throw new JsUnitRuntimeException("Cannot evaluate internal JavaScript code", e);
//			}
//		}
//		finally
//		{
//			Context.exit();
//			close(writer);
//		}
//	}
//
//	/**
//	 * Runs all JavaScript TestSuites in the context. The method will collect any JavaScript <code>TestSuite</code> in the context in a collecting
//	 * <code>TestSuite</code> and run it. The result of the test is written in XML format into the given writer. Since the result is a complete XML document,
//	 * the writer is closed by the method (even in case of an exception).
//	 *
//	 * @param writer the writer receiving the result
//	 * @param name the name of the collecting <code>TestSuite</code> (may be null)
//	 * @throws IOException if writing to the <code>writer</code> fails
//	 * @throws IllegalArgumentException if <code>writer</code>is <code>null</code>
//	 * @throws JsUnitRuntimeException if the JavaScript code of the method itself fails
//	 * @since upcoming
//	 */
//	public void runTestSuites(final Writer writer, String name) throws IOException
//	{
//		if (writer == null)
//		{
//			throw new IllegalArgumentException("The writer is null");
//		}
//		name = name == null ? "AllTestSuites" : name;
//		context = Context.enter(context);
//		try
//		{
//			try
//			{
//				final String xml = context.evaluateString(
//					baseScope,
//					"" + "var stringWriter = new StringWriter();\n" + "var runner = new EmbeddedTextTestRunner(new XMLResultPrinter(stringWriter));\n" +
//						"var collector = new TestSuiteCollector(this);\n" + "runner.run(collector.collectTests(), \"" + name + "\");\n" +
//						"stringWriter.get();\n", name, 1, null).toString();
//				writer.write(xml);
//			}
//			catch (final EcmaError e)
//			{
//				throw new JsUnitRuntimeException("JavaScript error running tests", e);
//			}
//			catch (final JavaScriptException e)
//			{
//				throw new JsUnitRuntimeException("Cannot evaluate internal JavaScript code", e);
//			}
//		}
//		finally
//		{
//			Context.exit();
//			close(writer);
//		}
//	}
//
//	/**
//	 * Runs all JavaScript TestCases in the context. The method will collect any JavaScript <code>TestCase</code> in the context in a collecting
//	 * <code>TestSuite</code> and run it. The result of the test is written in XML format into the given writer. Since the result is a complete XML document,
//	 * the writer is closed by the method (even in case of an exception).
//	 *
//	 * @param writer the writer receiving the result
//	 * @param name the name of the collecting <code>TestSuite</code> (may be null)
//	 * @throws IOException if writing to the <code>writer</code> fails
//	 * @throws IllegalArgumentException if <code>writer</code>is <code>null</code>
//	 * @throws JsUnitRuntimeException if the JavaScript code of the method itself fails
//	 * @since upcoming
//	 */
//	public void runTestCases(final Writer writer, String name) throws IOException
//	{
//		if (writer == null)
//		{
//			throw new IllegalArgumentException("The writer is null");
//		}
//		name = name == null ? "AllTestCases" : name;
//		context = Context.enter(context);
//		try
//		{
//			try
//			{
//				final String xml = context.evaluateString(
//					baseScope,
//					"" + "var stringWriter = new StringWriter();\n" + "var runner = new EmbeddedTextTestRunner(new ResultPrinter(stringWriter));\n" +
//						"var collector = new TestCaseCollector(this);\n" + "runner.run(collector.collectTests(), \"" + name + "\");\n" +
//						"stringWriter.get();\n", name, 1, null).toString();
//				writer.write(xml);
//			}
//			catch (final EcmaError e)
//			{
//				throw new JsUnitRuntimeException("JavaScript error running tests", e);
//			}
//			catch (final JavaScriptException e)
//			{
//				throw new JsUnitRuntimeException("Cannot evaluate internal JavaScript code", e);
//			}
//		}
//		finally
//		{
//			Context.exit();
//			close(writer);
//		}
//	}

}
