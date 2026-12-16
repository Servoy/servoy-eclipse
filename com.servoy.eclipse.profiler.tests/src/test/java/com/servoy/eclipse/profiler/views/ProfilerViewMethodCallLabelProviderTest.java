package com.servoy.eclipse.profiler.views;

import static com.servoy.eclipse.profiler.views.ProfilerTestData.innerProfile;
import static com.servoy.eclipse.profiler.views.ProfilerTestData.profile;
import static com.servoy.eclipse.profiler.views.ProfilerTestData.sql;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.Path;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.swt.graphics.Image;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.profiler.Activator;
import com.servoy.eclipse.profiler.views.ProfilerView.AggregateData;
import com.servoy.j2db.debug.DataCallProfileData;
import com.servoy.j2db.debug.ProfileData;
import com.servoy.j2db.persistence.ScriptVariable;

class ProfilerViewMethodCallLabelProviderTest
{
	private MockedStatic<Activator> activator;
	private MockedStatic<ResourcesPlugin> resources;
	private final Image methodImage = mock(Image.class);
	private final Image calcImage = mock(Image.class);
	private final IWorkspaceRoot root = mock(IWorkspaceRoot.class);
	private ProfilerView view;
	private ProfilerView.MethodCallLabelProvider labels;

	@BeforeEach
	void setUp()
	{
		ImageDescriptor methodDescriptor = mock(ImageDescriptor.class);
		ImageDescriptor calcDescriptor = mock(ImageDescriptor.class);
		when(methodDescriptor.createImage()).thenReturn(methodImage);
		when(calcDescriptor.createImage()).thenReturn(calcImage);
		activator = mockStatic(Activator.class);
		activator.when(() -> Activator.getImageDescriptor("icons/form_method.png")).thenReturn(methodDescriptor);
		activator.when(() -> Activator.getImageDescriptor("icons/columnaggr.png")).thenReturn(calcDescriptor);
		IWorkspace workspace = mock(IWorkspace.class);
		when(workspace.getRoot()).thenReturn(root);
		resources = mockStatic(ResourcesPlugin.class);
		resources.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);

		view = new ProfilerView();
		view.methodCallContentProvider = view.new MethodCallContentProvider();
		labels = view.new MethodCallLabelProvider();
	}

	@AfterEach
	void tearDown()
	{
		resources.close();
		activator.close();
	}

	private IFile fileAt(String location, String projectName, String projectRelativePath)
	{
		IFile file = mock(IFile.class);
		IProject project = mock(IProject.class);
		when(project.getName()).thenReturn(projectName);
		when(file.getProject()).thenReturn(project);
		IPath relative = new Path(projectRelativePath);
		when(file.getProjectRelativePath()).thenReturn(relative);
		when(file.getName()).thenReturn(relative.lastSegment());
		when(root.getFileForLocation(new Path(location))).thenReturn(file);
		return file;
	}

	@Test
	void columnImageIsCalcImageForCalculationsAndMethodImageOtherwise()
	{
		ProfileData calc = profile("total_", "/ws/sol/datasources/db/orders_calculations.js", 1);
		ProfileData method = profile("m", "/ws/sol/forms/f.js", 1);
		assertSame(calcImage, labels.getColumnImage(calc, 0));
		assertSame(methodImage, labels.getColumnImage(method, 0));
		assertSame(methodImage, labels.getColumnImage(new AggregateData(method), 0));
		for (int column = 1; column <= 7; column++)
		{
			assertNull(labels.getColumnImage(method, column), "column " + column);
		}
	}

	@Test
	void disposeReleasesBothImages()
	{
		labels.dispose();
		verify(methodImage).dispose();
		verify(calcImage).dispose();
		assertFalse(labels.isLabelProperty("x", "y"));
	}

	@Test
	void profileMethodNameOutsideWorkspaceIsPlainName()
	{
		ProfileData pd = profile("m", "/outside/a.js", 1);
		assertEquals("m", labels.getColumnText(pd, 0));
		assertEquals("/outside/a.js", labels.getColumnText(pd, 6));
	}

	@Test
	void profileMethodNameOfGlobalScopeFileGetsScopesPrefixAndSolution()
	{
		fileAt("/ws/sol/globals.js", "sol", "globals.js");
		ProfileData pd = profile("doIt", "/ws/sol/globals.js", 1);
		assertEquals(ScriptVariable.SCOPES_DOT_PREFIX + "globals.doIt[sol]", labels.getColumnText(pd, 0));
		assertEquals("sol/globals.js", labels.getColumnText(pd, 6));
	}

	@Test
	void profileMethodNameOfFormFileGetsFormNameAndInnerFunctionLine()
	{
		fileAt("/ws/sol/forms/orders.js", "sol", "forms/orders.js");
		ProfileData pd = profile("onShow", "/ws/sol/forms/orders.js", 1);
		assertEquals("onShow[orders]", labels.getColumnText(pd, 0));
		assertEquals("sol/forms/orders.js", labels.getColumnText(pd, 6));
		ProfileData inner = innerProfile("onShow", "/ws/sol/forms/orders.js", 1, 12);
		assertEquals("onShow[orders] (innerfunction#12)", labels.getColumnText(inner, 0));
	}

	@Test
	void profileTimeArgsAndSqlColumns()
	{
		ProfileData child = profile("c", "/o/a.js", 3, new ArrayList<>(List.of(sql("q2", 2, 1))));
		ProfileData pd = new ProfileData("m", 10, new Object[] { "x", Integer.valueOf(1) }, "/o/a.js", null, false, null,
			new ArrayList<DataCallProfileData>(List.of(sql("q1", 4, 1))));
		pd.addChild(child);
		assertEquals("7", labels.getColumnText(pd, 1));
		assertEquals("10", labels.getColumnText(pd, 2));
		assertEquals("[x, 1]", labels.getColumnText(pd, 3));
		assertEquals("4", labels.getColumnText(pd, 4));
		assertEquals("6", labels.getColumnText(pd, 5));
		assertNull(labels.getColumnText(pd, 7));
		assertNull(labels.getColumnText("other", 0));
	}

	@Test
	void aggregateMethodNameUsesFileAndInnerLine()
	{
		fileAt("/ws/sol/globals.js", "sol", "globals.js");
		fileAt("/ws/sol/forms/orders.js", "sol", "forms/orders.js");
		assertEquals(ScriptVariable.SCOPES_DOT_PREFIX + "globals.g[sol]", labels.getColumnText(new AggregateData(profile("g", "/ws/sol/globals.js", 1)), 0));
		assertEquals("f[orders]", labels.getColumnText(new AggregateData(profile("f", "/ws/sol/forms/orders.js", 1)), 0));
		assertEquals("f[orders]#4", labels.getColumnText(new AggregateData(innerProfile("f", "/ws/sol/forms/orders.js", 1, 4)), 0));
		assertEquals("x", labels.getColumnText(new AggregateData(profile("x", "/outside/x.js", 1)), 0));
	}

	private AggregateData twoCalls()
	{
		AggregateData ad = new AggregateData(profile("m", "/o/a.js", 10, new ArrayList<>(List.of(sql("q", 4, 1))),
			profile("c", "/o/a.js", 2, new ArrayList<>(List.of(sql("q2", 2, 1))))));
		ad.add(profile("m", "/o/a.js", 30, new ArrayList<>(List.of(sql("q", 8, 1))),
			profile("c", "/o/a.js", 6, new ArrayList<>(List.of(sql("q2", 6, 1))))));
		return ad;
	}

	@Test
	void aggregateColumnsShowTotals()
	{
		AggregateData ad = twoCalls();
		assertEquals("32", labels.getColumnText(ad, 1));
		assertEquals("40", labels.getColumnText(ad, 2));
		assertEquals("2", labels.getColumnText(ad, 3));
		assertEquals("12", labels.getColumnText(ad, 4));
		assertEquals("20", labels.getColumnText(ad, 5));
		assertEquals("/o/a.js", labels.getColumnText(ad, 6));
		assertNull(labels.getColumnText(ad, 7));
	}

	@Test
	void aggregateColumnsShowAveragesWhenAverageViewIsOn()
	{
		view.methodCallContentProvider.averageAggregateView = true;
		AggregateData ad = twoCalls();
		assertEquals("16", labels.getColumnText(ad, 1));
		assertEquals("20", labels.getColumnText(ad, 2));
		assertEquals("2", labels.getColumnText(ad, 3), "the count is never averaged");
		assertEquals("6", labels.getColumnText(ad, 4));
		assertEquals("10", labels.getColumnText(ad, 5));
	}
}
