package com.servoy.eclipse.warexporter.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.eclipse.jface.wizard.IWizard;
import org.eclipse.jface.wizard.IWizardPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.warexporter.export.ExportWarModel;

class ServoyPropertiesSelectionPageTest
{
	private final ExportWarModel model = mock(ExportWarModel.class);
	private final IWizard wizard = mock(IWizard.class);
	private final IWizardPage licensePage = mock(IWizardPage.class);
	private ServoyPropertiesSelectionPage page;

	@BeforeEach
	void setUp()
	{
		page = new ServoyPropertiesSelectionPage(model);
		page.setWizard(wizard);
		when(wizard.getNextPage(page)).thenReturn(licensePage);
	}

	@Test
	void withoutPropertiesFileTheWizardDecidesTheNextPage()
	{
		assertSame(licensePage, page.getNextPage());
	}

	@Test
	void withPropertiesFileThereIsNoNextPage()
	{
		when(model.getServoyPropertiesFileName()).thenReturn("servoy.properties");
		assertNull(page.getNextPage());
		verify(wizard, never()).getNextPage(page);
	}
}
