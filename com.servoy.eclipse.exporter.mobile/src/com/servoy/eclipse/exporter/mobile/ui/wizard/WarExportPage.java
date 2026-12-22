/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2012 Servoy BV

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

package com.servoy.eclipse.exporter.mobile.ui.wizard;

import java.io.File;
import java.net.URL;

import org.eclipse.equinox.security.storage.ISecurePreferences;
import org.eclipse.equinox.security.storage.SecurePreferencesFactory;
import org.eclipse.equinox.security.storage.StorageException;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.jface.wizard.IWizardPage;
import org.eclipse.jface.wizard.WizardPage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.ModifyEvent;
import org.eclipse.swt.events.ModifyListener;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.events.MouseListener;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.layout.grouplayout.GroupLayout;
import org.eclipse.swt.layout.grouplayout.LayoutStyle;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.DirectoryDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Link;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.browser.IWebBrowser;
import org.eclipse.ui.browser.IWorkbenchBrowserSupport;

import com.servoy.eclipse.exporter.mobile.ui.wizard.ExportMobileWizard.CustomizedFinishPage;
import com.servoy.eclipse.exporter.mobile.ui.wizard.ExportMobileWizard.IMobileExportPropertiesPage;
import com.servoy.eclipse.model.mobile.exporter.MobileExporter;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.eclipse.ui.util.EditorUtil;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.util.Debug;

/**
 * @author lvostinar
 *
 */
public class WarExportPage extends WizardPage implements IMobileExportPropertiesPage
{
	public static String OUTPUT_PATH_KEY = "initialOutputPath";
	public static String PHONEGAP_EMAIL = "phonegapEmail";
	public static final String SECURE_STORAGE_ACCOUNTS_NODE = "PhoneGap Account Storage";
	public static final String NO_PHONEGAP_ACCOUNT = "-none-";
	public static final String WAR_EXPORT_TYPE_KEY = "isWarExport";
	public static final String IN_SECURE_STORE = "inSecureStore";

	private Text outputText;
	private Button outputBrowseButton;
	private Button exportAsWar;
	private Combo phoneGapUsername;
	private Text phoneGapPassword;
	private Button savePasswordCheck;
	private final CustomizedFinishPage finishPage;
	private final PhoneGapApplicationPage pgAppPage;
	private final MobileExporter mobileExporter;

	public WarExportPage(String pageName, String title, ImageDescriptor titleImage, CustomizedFinishPage finishPage, PhoneGapApplicationPage pgAppPage,
		MobileExporter mobileExporter)
	{
		super(pageName, title, titleImage);
		this.finishPage = finishPage;
		this.pgAppPage = pgAppPage;
		this.mobileExporter = mobileExporter;
	}

	public void createControl(Composite parent)
	{
		Composite container = new Composite(parent, SWT.NULL);
		setControl(container);

		Label outputLabel = new Label(container, SWT.NONE);
		outputLabel.setText("Output directory");

		outputText = new Text(container, SWT.BORDER);
		outputText.addModifyListener(new ModifyListener()
		{
			@Override
			public void modifyText(ModifyEvent e)
			{
				File outputFile = new File(getOutputFolder());
				mobileExporter.setOutputFolder(outputFile);
			}
		});
		outputBrowseButton = new Button(container, SWT.NONE);
		outputBrowseButton.setText("Browse");

		final Shell outputBrowseShell = new Shell();
		outputBrowseButton.addSelectionListener(new SelectionAdapter()
		{
			@Override
			public void widgetSelected(SelectionEvent e)
			{

				DirectoryDialog dirdlg = new DirectoryDialog(outputBrowseShell, SWT.NONE);
				if (dirdlg.open() != null)
				{
					outputText.setText(dirdlg.getFilterPath());
				}
			}
		});

		Label typeLabel = new Label(container, SWT.NONE);
		typeLabel.setText("Export type");

		exportAsWar = new Button(container, SWT.RADIO);
		exportAsWar.setText("Export as War");

		final Button exportUsingPhoneGap = new Button(container, SWT.RADIO);
		Link phoneGapLink = new Link(container, SWT.NONE);
		phoneGapLink.setText("Export using <A>PhoneGap build</A>");
		phoneGapLink.addMouseListener(new MouseListener()
		{

			@Override
			public void mouseUp(MouseEvent e)
			{
				exportUsingPhoneGap.setSelection(true);
				exportAsWar.setSelection(false);
				setExportType();
				updateWizardState();
			}

			@Override
			public void mouseDown(MouseEvent e)
			{
			}

			@Override
			public void mouseDoubleClick(MouseEvent e)
			{
			}
		});
		phoneGapLink.addSelectionListener(new SelectionAdapter()
		{
			@Override
			public void widgetSelected(SelectionEvent e)
			{
				try
				{
					IWorkbenchBrowserSupport support = PlatformUI.getWorkbench().getBrowserSupport();
					IWebBrowser browser = support.getExternalBrowser();
					browser.openURL(new URL("https://build.phonegap.com"));
				}
				catch (Exception ex)
				{
					ServoyLog.logError(ex);
				}
			}
		});

		Label lblPhoneGapAccount = new Label(container, SWT.NONE);
		lblPhoneGapAccount.setText("Select a PhoneGap account");

		Label lblPhoneGapUsername = new Label(container, SWT.NONE);
		lblPhoneGapUsername.setText("Email");

		phoneGapUsername = new Combo(container, SWT.BORDER);

		Label lblPhoneGapPassword = new Label(container, SWT.NONE);
		lblPhoneGapPassword.setText("Password");

		phoneGapPassword = new Text(container, SWT.BORDER | SWT.PASSWORD);

		savePasswordCheck = new Button(container, SWT.CHECK);
		savePasswordCheck.setText("Store in Secure Storage");

		final GroupLayout groupLayout = new GroupLayout(container);
		groupLayout.setHorizontalGroup(groupLayout.createParallelGroup(GroupLayout.LEADING).add(
			groupLayout.createSequentialGroup().addContainerGap().add(groupLayout.createParallelGroup(GroupLayout.LEADING, false).add(typeLabel))
				.addPreferredGap(
					LayoutStyle.RELATED)
				.add(
					groupLayout.createParallelGroup(GroupLayout.LEADING).add(exportAsWar, GroupLayout.PREFERRED_SIZE, 400, Short.MAX_VALUE).add(
						groupLayout.createSequentialGroup().add(18).add(outputLabel).addPreferredGap(LayoutStyle.RELATED)
							.add(outputText, GroupLayout.DEFAULT_SIZE,
								130, Short.MAX_VALUE)
							.addPreferredGap(LayoutStyle.RELATED).add(outputBrowseButton, GroupLayout.PREFERRED_SIZE, 80,
								GroupLayout.PREFERRED_SIZE))
						.add(
							groupLayout.createSequentialGroup().add(exportUsingPhoneGap, GroupLayout.PREFERRED_SIZE, 15, GroupLayout.PREFERRED_SIZE).add(
								phoneGapLink,
								GroupLayout.PREFERRED_SIZE, 150, Short.MAX_VALUE))
						.add(
							groupLayout.createSequentialGroup().add(20).add(
								groupLayout.createParallelGroup(GroupLayout.LEADING, false).add(lblPhoneGapUsername).add(lblPhoneGapPassword)).addPreferredGap(
									LayoutStyle.RELATED)
								.add(
									groupLayout.createParallelGroup(GroupLayout.LEADING).add(phoneGapUsername, GroupLayout.DEFAULT_SIZE, 130, Short.MAX_VALUE)
										.add(
											phoneGapPassword, GroupLayout.DEFAULT_SIZE, 130, Short.MAX_VALUE)))
						.add(
							groupLayout.createSequentialGroup().add(20).add(savePasswordCheck).addPreferredGap(LayoutStyle.RELATED)))
				.addContainerGap()));

		groupLayout.setVerticalGroup(groupLayout.createParallelGroup(GroupLayout.LEADING).add(
			groupLayout.createSequentialGroup().addContainerGap().add(
				groupLayout.createParallelGroup(GroupLayout.BASELINE).add(
					groupLayout.createSequentialGroup().add(exportAsWar, GroupLayout.PREFERRED_SIZE, GroupLayout.DEFAULT_SIZE, GroupLayout.PREFERRED_SIZE).add(
						10).add(
							groupLayout.createParallelGroup(GroupLayout.BASELINE).add(outputBrowseButton).add(outputText, GroupLayout.PREFERRED_SIZE,
								GroupLayout.DEFAULT_SIZE, GroupLayout.PREFERRED_SIZE).add(outputLabel))
						.add(10).add(
							groupLayout.createParallelGroup(GroupLayout.BASELINE).add(phoneGapLink).add(exportUsingPhoneGap, GroupLayout.PREFERRED_SIZE,
								GroupLayout.DEFAULT_SIZE, GroupLayout.PREFERRED_SIZE))
						.add(10).add(
							groupLayout.createSequentialGroup().add(10).add(
								groupLayout.createParallelGroup(GroupLayout.BASELINE)
									.add(phoneGapUsername, GroupLayout.PREFERRED_SIZE, GroupLayout.DEFAULT_SIZE,
										GroupLayout.PREFERRED_SIZE)
									.add(lblPhoneGapUsername))
								.add(7).add(
									groupLayout.createParallelGroup(GroupLayout.BASELINE)
										.add(phoneGapPassword, GroupLayout.PREFERRED_SIZE, GroupLayout.DEFAULT_SIZE,
											GroupLayout.PREFERRED_SIZE)
										.add(lblPhoneGapPassword)))
						.add(7).add(
							groupLayout.createParallelGroup(GroupLayout.BASELINE).add(savePasswordCheck, GroupLayout.PREFERRED_SIZE, GroupLayout.DEFAULT_SIZE,
								GroupLayout.PREFERRED_SIZE)))
					.add(typeLabel))));

		container.setLayout(groupLayout);

		outputText.setText(
			WarExportPageLogic.initialOutputPath(getDialogSettings(), () -> ApplicationServerRegistry.get().getServoyApplicationServerDirectory()));

		savePasswordCheck.setSelection(getDialogSettings().getBoolean(IN_SECURE_STORE));
		//load existing PhoneGap accounts
		loadPhoneGapAccounts();

		ModifyListener errorMessageDetecter = new ModifyListener()
		{
			public void modifyText(ModifyEvent e)
			{
				updateWizardState();
			}
		};
		outputText.addModifyListener(errorMessageDetecter);
		phoneGapUsername.addModifyListener(errorMessageDetecter);
		phoneGapPassword.addModifyListener(errorMessageDetecter);
		SelectionListener selectionListener = new SelectionAdapter()
		{
			@Override
			public void widgetSelected(SelectionEvent e)
			{
				setExportType();
				updateWizardState();
			}
		};
		exportAsWar.addSelectionListener(selectionListener);
		exportUsingPhoneGap.addSelectionListener(selectionListener);

		boolean isWarExport = WarExportPageLogic.isWarExport(getDialogSettings());
		exportAsWar.setSelection(isWarExport);
		exportUsingPhoneGap.setSelection(!isWarExport);
		setExportType();
	}

	private void loadPhoneGapAccounts()
	{
		final ISecurePreferences node = WarExportPageLogic.loadPhoneGapAccounts(SecurePreferencesFactory.getDefault(),
			getDialogSettings().get(PHONEGAP_EMAIL), new WarExportPageLogic.AccountFields()
			{
				public void addAccount(String email)
				{
					phoneGapUsername.add(email);
				}

				public void selectAccount(String email)
				{
					phoneGapUsername.select(phoneGapUsername.indexOf(email));
				}

				public void setAccountText(String email)
				{
					phoneGapUsername.setText(email);
				}

				public void selectFirstAccount()
				{
					phoneGapUsername.select(0);
				}

				public String getAccountText()
				{
					return phoneGapUsername.getText();
				}

				public void setPassword(String password)
				{
					phoneGapPassword.setText(password);
				}
			});
		if (node != null)
		{
			phoneGapUsername.addSelectionListener(new SelectionAdapter()
			{
				@Override
				public void widgetSelected(SelectionEvent e)
				{
					String userEmail = phoneGapUsername.getItem(phoneGapUsername.getSelectionIndex());
					try
					{
						phoneGapPassword.setText(node.get(userEmail, null));
					}
					catch (StorageException ex)
					{
						Debug.error(ex);
					}
				}
			});
		}
	}

	private void updateWizardState()
	{
		setErrorMessage(null);
		WarExportPage.this.getContainer().updateMessage();
		WarExportPage.this.getContainer().updateButtons();
		getDialogSettings().put(WarExportPage.WAR_EXPORT_TYPE_KEY, isWarExport());
	}

	private void setExportType()
	{
		if (exportAsWar.getSelection())
		{
			setExportType(true);
		}
		else
		{
			setExportType(false);
		}
	}

	private void setExportType(boolean isDefault)
	{
		outputText.setEnabled(isDefault);
		outputBrowseButton.setEnabled(isDefault);
		phoneGapUsername.setEnabled(!isDefault);
		phoneGapPassword.setEnabled(!isDefault);
	}

	private String getOutputFolder()
	{
		return outputText.getText();
	}

	public boolean isWarExport()
	{
		return exportAsWar.getSelection();
	}

	@Override
	public boolean canFlipToNextPage()
	{
		return getErrorMessage() == null;
	}

	@Override
	public IWizardPage getNextPage()
	{
		super.setErrorMessage(null);
		if (canFlipToNextPage())
		{
			if (isWarExport())
			{
				exportWar();
				return finishPage;
			}
			else
			{
				String errorMessage = WarExportPageLogic.loadPhoneGapAccount(
					runnable -> PlatformUI.getWorkbench().getProgressService().busyCursorWhile(runnable), pgAppPage.getConnector(),
					phoneGapUsername.getText(), phoneGapPassword.getText());
				if (errorMessage != null)
				{
					setErrorMessage(errorMessage);
					return null;
				}
				pgAppPage.populateExistingApplications();
				return pgAppPage;
			}
		}
		return null;
	}

	public String exportWar()
	{
		boolean isLocalDeploy = WarExportPageLogic.isLocalDeploy(ApplicationServerRegistry.get().getServoyApplicationServerDirectory(), getOutputFolder());

		EditorUtil.saveDirtyEditors(getShell(), true);
		String error = doExport(WarExportPageLogic.exportDelay(isLocalDeploy, finishPage.isOpenUrl()));
		if (isLocalDeploy)
		{
			finishPage.setApplicationURL(
				WarExportPageLogic.localApplicationUrl(ApplicationServerRegistry.get().getWebServerPort(), mobileExporter.getSolutionName()),
				"Open WAR application in browser at finish.", false);
			finishPage.createControl(WarExportPage.this.getControl().getParent());
			finishPage.getControl().getParent().layout(true);
		}
		finishPage.setTextMessage(WarExportPageLogic.exportResultMessage(error, mobileExporter));
		return error;
	}

	private String doExport(final long delayAfterExport)
	{
		return WarExportPageLogic.export(mobileExporter, delayAfterExport, job -> getContainer().run(true, false, job));
	}

	@Override
	public String getErrorMessage()
	{
		boolean warExport = isWarExport();
		String error = WarExportPageLogic.errorMessage(warExport, warExport ? getOutputFolder() : null, warExport ? null : phoneGapUsername.getText(),
			warExport ? null : phoneGapPassword.getText());
		return error != null ? error : super.getErrorMessage();
	}

	String getPassword()
	{
		return phoneGapPassword.getText();
	}

	String getUsername()
	{
		return phoneGapUsername.getText();
	}

	@Override
	public boolean saveProperties()
	{
		boolean warExport = isWarExport();
		String error = WarExportPageLogic.saveProperties(getDialogSettings(), SecurePreferencesFactory::getDefault, warExport,
			warExport ? getOutputFolder() : null, warExport ? null : phoneGapUsername.getText(), warExport ? null : phoneGapPassword.getText(),
			!warExport && savePasswordCheck.getSelection());
		if (error != null)
		{
			setErrorMessage(error);
			return false;
		}
		return true;
	}
}