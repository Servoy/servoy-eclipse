package com.servoy.eclipse.profiler;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.osgi.framework.BundleContext;

import com.servoy.eclipse.model.util.ModelUtils;

class ActivatorTest
{
	@Test
	void startPublishesTheInstanceAndStopClearsIt() throws Exception
	{
		Activator activator = new Activator();
		BundleContext context = mock(BundleContext.class, RETURNS_DEEP_STUBS);
		try (MockedStatic<ModelUtils> modelUtils = mockStatic(ModelUtils.class))
		{
			activator.start(context);
			try
			{
				modelUtils.verify(() -> ModelUtils.assertUINotDisabled(Activator.PLUGIN_ID));
				assertSame(activator, Activator.getDefault());
			}
			finally
			{
				activator.stop(context);
			}
			assertNull(Activator.getDefault());
		}
	}

	@Test
	void startFailsAndDoesNotPublishWhenTheUIIsDisabled()
	{
		Activator activator = new Activator();
		try (MockedStatic<ModelUtils> modelUtils = mockStatic(ModelUtils.class))
		{
			modelUtils.when(() -> ModelUtils.assertUINotDisabled(Activator.PLUGIN_ID)).thenThrow(new IllegalStateException("ui disabled"));
			assertThrows(IllegalStateException.class, () -> activator.start(mock(BundleContext.class)));
			assertNull(Activator.getDefault());
		}
	}
}
