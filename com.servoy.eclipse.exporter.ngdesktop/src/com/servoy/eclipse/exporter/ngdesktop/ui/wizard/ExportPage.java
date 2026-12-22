/*
  This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2021 Servoy BV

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

package com.servoy.eclipse.exporter.ngdesktop.ui.wizard;

import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.equinox.security.storage.ISecurePreferences;
import org.eclipse.equinox.security.storage.SecurePreferencesFactory;
import org.eclipse.equinox.security.storage.StorageException;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.wizard.WizardPage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.PlatformUI;

import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.eclipse.ui.dialogs.ServoyLoginDialog;
import com.servoy.eclipse.ui.preferences.NGDesktopConfiguration;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;

/**
 * @author gboros
 */
public class ExportPage extends WizardPage
{

	public static String WINDOWS_PLATFORM = "win";
	public static String MACOS_PLATFORM = "mac";
	public static String LINUX_PLATFORM = "linux";

	private Text applicationUrlText;
	private Composite platformGroup;

	private Text iconPath;
	private Button browseIconButton;
	private Text imgPath;
	private Button browseImgButton;
	private Text copyrightText;
	private Composite sizeGroup;
	private Text widthText;
	private Text heightText;
	private Composite versionGroup;
	private Combo srcVersionCombo;
	private Button includeUpdateBtn;
	private Text appNameText;
	private Text updateUrlText;
	private Text emailAddress;
	private Button storeBtn;
	private Label deprecatedLabel;

	private final List<String> selectedPlatforms = new ArrayList<String>();
	private final ExportNGDesktopWizard exportElectronWizard;
	List<String> remoteVersions = new ArrayList<String>();

	public ExportPage(ExportNGDesktopWizard exportElectronWizard)
	{
		super("page1");
		this.exportElectronWizard = exportElectronWizard;
		setTitle("Export Servoy application");
	}

	@Override
	public void createControl(Composite parent)
	{
		//final Composite rootComposite = new Composite(parent, SWT.NONE);
		//rootComposite.setLayout(new FormLayout());

		final GridLayout gridLayout = new GridLayout(3, false);
		final Composite composite = new Composite(parent, SWT.NONE);
		composite.setLayout(gridLayout);

		final Label applicationUrlLabel = new Label(composite, SWT.NONE);
		applicationUrlLabel.setText("Servoy application URL");
		applicationUrlText = new Text(composite, SWT.BORDER);
		applicationUrlText.setText(getApplicationUrl());

		GridData gd = new GridData(GridData.FILL_HORIZONTAL);
		gd.horizontalSpan = 2;
		applicationUrlText.setLayoutData(gd);

		final Label platformLabel = new Label(composite, SWT.NONE);
		platformLabel.setText("Platform");

		platformGroup = new Composite(composite, SWT.NONE);
		platformGroup.setLayout(new RowLayout(SWT.HORIZONTAL));

		final Button winBtn = new Button(platformGroup, SWT.CHECK);
		winBtn.setData(WINDOWS_PLATFORM);
		winBtn.setText("Windows");
		winBtn.setSelection(exportElectronWizard.getDialogSettings().getBoolean("win_export"));
		if (winBtn.getSelection()) selectedPlatforms.add(WINDOWS_PLATFORM);

		winBtn.addSelectionListener(new SelectionAdapter()
		{
			@Override
			public void widgetSelected(SelectionEvent event)
			{
				platformSelectionChangeListener((String)event.widget.getData());
			}
		});

		final Button macBtn = new Button(platformGroup, SWT.CHECK);
		macBtn.setText("MacOS");
		macBtn.setData(MACOS_PLATFORM);
		macBtn.setSelection(exportElectronWizard.getDialogSettings().getBoolean("osx_export"));
		if (macBtn.getSelection()) selectedPlatforms.add(MACOS_PLATFORM);

		macBtn.addSelectionListener(new SelectionAdapter()
		{
			@Override
			public void widgetSelected(SelectionEvent event)
			{
				platformSelectionChangeListener((String)event.widget.getData());
			}
		});

		final Button linuxBtn = new Button(platformGroup, SWT.CHECK);
		linuxBtn.setText("Linux");
		linuxBtn.setData(LINUX_PLATFORM);
		linuxBtn.setSelection(exportElectronWizard.getDialogSettings().getBoolean("linux_export"));
		if (linuxBtn.getSelection()) selectedPlatforms.add(LINUX_PLATFORM);

		linuxBtn.addSelectionListener(new SelectionAdapter()
		{
			@Override
			public void widgetSelected(SelectionEvent event)
			{
				platformSelectionChangeListener((String)event.widget.getData());
			}
		});

		gd = new GridData(GridData.FILL_HORIZONTAL);
		gd.horizontalSpan = 2;
		platformGroup.setLayoutData(gd);

		final Label iconLabel = new Label(composite, SWT.NONE);
		iconLabel.setText("Icon path:");
		iconLabel
			.setToolTipText("Logo image (png) used by the NG Desktop Client and the installer.\nMaximum file size (KB): " + ExportNGDesktopWizard.LOGO_SIZE +
				"\nMinimum logo size: 512 x 512 px");

		iconPath = new Text(composite, SWT.BORDER);
		iconPath
			.setToolTipText("Logo image (png) used by the NG Desktop Client and the installer.\nMaximum file size (KB): " + ExportNGDesktopWizard.LOGO_SIZE);
		iconPath.setEditable(true);
		iconPath.setVisible(true);
		String value = exportElectronWizard.getDialogSettings().get("icon_path");
		iconPath.setText(value != null ? value : "");
		gd = new GridData(GridData.FILL_HORIZONTAL);
		gd.horizontalSpan = 1;
		iconPath.setLayoutData(gd);


		browseIconButton = new Button(composite, SWT.NONE);
		browseIconButton.setText("Browse");
		browseIconButton.addSelectionListener(new SelectionAdapter()
		{
			@Override
			public void widgetSelected(SelectionEvent e)
			{
				final FileDialog dlg = new FileDialog(getShell(), SWT.NONE);
				dlg.setFilterExtensions(new String[] { "*.png" });
				dlg.setFilterPath(ExportPageLogic.browseFilterPath(getDlgInitPath(iconPath.getText())));
				final String path = dlg.open();
				if (path != null) iconPath.setText(path);
			}
		});

		final Label imgLabel = new Label(composite, SWT.NONE);
		imgLabel.setText("Image path:");
		imgLabel.setToolTipText(
			"Bitmap image used in the installer. For Windows installer the recommended size is 164 px width, 314 px height.\nMaximum file size (KB): " +
				ExportNGDesktopWizard.IMG_SIZE);

		imgPath = new Text(composite, SWT.BORDER);
		imgPath.setToolTipText(
			"Bitmap image used in the installer. For Windows installer the recommended size is 164 px width, 314 px height.\nMaximum file size (KB): " +
				ExportNGDesktopWizard.IMG_SIZE);
		imgPath.setEditable(true);
		imgPath.setVisible(true);
		value = exportElectronWizard.getDialogSettings().get("image_path");
		imgPath.setText(value != null ? value : "");
		gd = new GridData(GridData.FILL_HORIZONTAL);
		gd.horizontalSpan = 1;
		imgPath.setLayoutData(gd);


		browseImgButton = new Button(composite, SWT.NONE);
		browseImgButton.setText("Browse");
		browseImgButton.addSelectionListener(new SelectionAdapter()
		{
			@Override
			public void widgetSelected(SelectionEvent e)
			{
				final FileDialog dlg = new FileDialog(getShell(), SWT.NONE);
				dlg.setFilterExtensions(new String[] { "*.bmp" });
				dlg.setFilterPath(ExportPageLogic.browseFilterPath(getDlgInitPath(imgPath.getText())));
				final String path = dlg.open();
				if (path != null) imgPath.setText(path);
			}
		});

		final Label copyrightLabel = new Label(composite, SWT.NONE);
		copyrightLabel.setText("Copyright:");
		copyrightLabel.setToolTipText("The maximum allowed length is " + ExportNGDesktopWizard.COPYRIGHT_LENGTH + " chars");

		copyrightText = new Text(composite, SWT.BORDER);
		copyrightText.setToolTipText("The maximum allowed length is " + ExportNGDesktopWizard.COPYRIGHT_LENGTH + " chars");
		copyrightText.setEditable(true);
		copyrightText.setVisible(true);
		value = exportElectronWizard.getDialogSettings().get("copyright");
		copyrightText.setText(value != null ? value : "");
		gd = new GridData(GridData.FILL_HORIZONTAL);
		gd.horizontalSpan = 2;
		copyrightText.setLayoutData(gd);

		final Label sizeLabel = new Label(composite, SWT.NONE);
		sizeLabel.setText("NG Desktop size:");
		sizeGroup = new Composite(composite, SWT.NONE);
		sizeGroup.setLayout(new GridLayout(4, false));

		widthText = new Text(sizeGroup, SWT.BORDER);
		value = exportElectronWizard.getDialogSettings().get("ngdesktop_width");
		widthText.setText(value != null ? value : "");
		final Label widthLabel = new Label(sizeGroup, SWT.NONE);
		widthLabel.setText("Width  ");

		heightText = new Text(sizeGroup, SWT.BORDER);
		value = exportElectronWizard.getDialogSettings().get("ngdesktop_height");
		heightText.setText(value != null ? value : "");
		final Label heightLabel = new Label(sizeGroup, SWT.NONE);
		heightLabel.setText("Height");


		gd = new GridData(GridData.FILL_HORIZONTAL);
		gd.horizontalSpan = 2;
		sizeGroup.setLayoutData(gd);

		final Label srcVersionLabel = new Label(composite, SWT.NONE);
		srcVersionLabel.setText("Version:");
		srcVersionLabel.setToolTipText("NG Desktop version");

		versionGroup = new Composite(composite, SWT.NONE);
		versionGroup.setLayout(new GridLayout(3, false));


		srcVersionCombo = new Combo(versionGroup, SWT.READ_ONLY);
		srcVersionCombo.setToolTipText("NG Desktop version");
		remoteVersions = NGDesktopConfiguration.getAvailableVersions();
		srcVersionCombo.add("latest");

		deprecatedLabel = new Label(versionGroup, SWT.NONE);
		deprecatedLabel.setText("Deprecated: will be removed in the next release");
		deprecatedLabel.setVisible(false);

		remoteVersions.forEach((s) -> {
			srcVersionCombo.add(s);
		});

		srcVersionCombo.addSelectionListener(new SelectionAdapter()
		{
			@Override
			public void widgetSelected(SelectionEvent event)
			{
				srcVersionListener(event);
			}
		});

		srcVersionCombo.select(getVersionIndex() + 1);


		includeUpdateBtn = new Button(versionGroup, SWT.CHECK);
		GridDataFactory.swtDefaults()//
			.grab(true, false)//
			.hint(0, SWT.DEFAULT)// width hint prevents text from expanding to full line
			.align(SWT.FILL, SWT.CENTER)//
			.applyTo(includeUpdateBtn);
		setIncludeUpdateState();
		includeUpdateBtn.setSelection(exportElectronWizard.getDialogSettings().getBoolean("include_update")); //initial selection

		gd = new GridData();
		gd.widthHint = 180;
		includeUpdateBtn.setLayoutData(gd);

		gd = new GridData(GridData.FILL_HORIZONTAL);
		gd.horizontalSpan = 2;
		gd.verticalSpan = 1;
		versionGroup.setLayoutData(gd);

		final Label appNameLabel = new Label(composite, SWT.NONE);
		appNameLabel.setText("Application name:");
		appNameLabel.setToolTipText("Name of the application");

		appNameText = new Text(composite, SWT.BORDER);
		appNameText.setToolTipText("The maximum allowed length is " + ExportNGDesktopWizard.APP_NAME_LENGTH + " chars");
		appNameText.setEditable(true);
		appNameText.setVisible(true);
		appNameText.setEnabled(true);
		appNameText.setText(getAppName());
		gd = new GridData(GridData.FILL_HORIZONTAL);
		gd.horizontalSpan = 2;
		appNameText.setLayoutData(gd);

		final Label updateUrlLabel = new Label(composite, SWT.NONE);
		updateUrlLabel.setText("Update location:");
		updateUrlLabel.setToolTipText("URL location of the update files.\nOpen context help for details.");

		updateUrlText = new Text(composite, SWT.BORDER);
		updateUrlText.setToolTipText("The maximum allowed length is " + ExportNGDesktopWizard.COPYRIGHT_LENGTH + " chars");
		updateUrlText.setEditable(true);
		updateUrlText.setVisible(true);
		updateUrlText.setEnabled(isUpdatableVersion());
		updateUrlText.setText(getUpdateUrl());
		gd = new GridData(GridData.FILL_HORIZONTAL);
		gd.horizontalSpan = 2;
		updateUrlText.setLayoutData(gd);

		final Label emailLabel = new Label(composite, SWT.NONE);
		emailLabel.setText("Email address:");
		emailLabel.setToolTipText("Email address where to receive download links ...");


		emailAddress = new Text(composite, SWT.BORDER);
		emailAddress.setToolTipText("Email address where to receive download links...");
		emailAddress.setEditable(true);
		emailAddress.setVisible(true);
		value = exportElectronWizard.getDialogSettings().get("email_address");
		emailAddress.setText(value != null ? value : getLoginUsername() != null ? getLoginUsername() : "");
		gd = new GridData(GridData.FILL_HORIZONTAL);
		gd.horizontalSpan = 2;
		emailAddress.setLayoutData(gd);

		final Label storeLabel = new Label(composite, SWT.NONE);
		storeLabel.setText(String.format("Store artifacts for %d days", ExportNGDesktopWizard.STORE_TIMEOUT));

		storeBtn = new Button(composite, SWT.CHECK);
		storeBtn.setText("");
		storeBtn.setToolTipText("If not checked, artifacts will be deleted after several hours ...");
		storeBtn.setSelection(exportElectronWizard.getDialogSettings().getBoolean("store_data"));
		gd = new GridData(GridData.FILL_HORIZONTAL);
		gd.horizontalSpan = 2;
		storeBtn.setLayoutData(gd);

		// add 2 more labels so that the default size is correct
		gd = new GridData(GridData.FILL_HORIZONTAL);
		gd.horizontalSpan = 3;
		Label lbl = new Label(composite, SWT.NONE);
		lbl.setLayoutData(gd);
		lbl = new Label(composite, SWT.NONE);
		lbl.setLayoutData(gd);

		setControl(composite);
	}

	String getLoginUsername()
	{
		final ISecurePreferences preferences = SecurePreferencesFactory.getDefault();

		final ISecurePreferences node = preferences.node(ServoyLoginDialog.SERVOY_LOGIN_STORE_KEY);
		try
		{
			return node.get(ServoyLoginDialog.SERVOY_LOGIN_USERNAME, null);
		}
		catch (final StorageException ex)
		{
			ServoyLog.logError(ex);
		}
		return null;

	}

	private void srcVersionListener(SelectionEvent event)
	{
		setIncludeUpdateState();
		updateUrlText.setEnabled(isUpdatableVersion());
		deprecatedLabel.setVisible(isDeprecatedVersion());
	}

	private boolean isDeprecatedVersion()
	{
		return ExportPageLogic.isDeprecatedVersion(srcVersionCombo.getText());
	}

	String getInitialImportPath()
	{
		String as_dir = ApplicationServerRegistry.get().getServoyApplicationServerDirectory().replace("\\", "/").replace("//", "/");
		if (!as_dir.endsWith("/")) as_dir += "/";
		return Paths.get(as_dir).getParent().toString();
	}

	String getApplicationUrl()
	{
		String applicationUrl = exportElectronWizard.getDialogSettings().get("app_url");
		if (applicationUrl == null)
		{
			final String solutionName = ServoyModelManager.getServoyModelManager().getServoyModel().getActiveProject().getSolution().getName();
			applicationUrl = "http://localhost:" + ApplicationServerRegistry.get().getWebServerPort() + "/solution/" + solutionName + "/index.html";
		}
		return applicationUrl;
	}

	int getVersionIndex()
	{
		//we need an index from a sorted list
		return ExportPageLogic.versionIndex(remoteVersions, exportElectronWizard.getDialogSettings().get("ngdesktop_version"));
	}

	private String getUpdateUrl()
	{
		return ExportPageLogic.updateUrl(exportElectronWizard.getDialogSettings().get("update_url"), applicationUrlText.getText(),
			this::getApplicationUrl);
	}

	String getAppName()
	{
		return ExportPageLogic.appName(exportElectronWizard.getDialogSettings().get("application_name"));
	}

	String getDlgInitPath(String value)
	{
		return ExportPageLogic.dlgInitPath(value, System.getProperty("user.home"), this::getInitialImportPath);
	}

	private void platformSelectionChangeListener(String selectedPlatform)
	{
		ExportPageLogic.togglePlatform(selectedPlatforms, selectedPlatform);

		setIncludeUpdateState();
		updateUrlText.setEnabled(isUpdatableVersion());
	}

	public List<String> getSelectedPlatforms()
	{
		return selectedPlatforms;
	}

	private void setIncludeUpdateState()
	{
		final ExportPageLogic.IncludeUpdateState state = ExportPageLogic.includeUpdateState(selectedPlatforms, srcVersionCombo.getText(),
			includeUpdateBtn.getSelection());
		if (!state.visible())
		{
			includeUpdateBtn.setVisible(false);
			return;
		}
		includeUpdateBtn.setText(state.text());
		includeUpdateBtn.setVisible(true);
		if (state.clearSelection()) includeUpdateBtn.setSelection(false);
	}

	private boolean isUpdatableVersion()
	{
		return ExportPageLogic.isUpdatableVersion(selectedPlatforms, srcVersionCombo.getText());
	}

	public void saveState()
	{
		final ExportPageLogic.PageValues values = new ExportPageLogic.PageValues(applicationUrlText.getText(), srcVersionCombo.getText(),
			includeUpdateBtn.isVisible(), includeUpdateBtn.getSelection(), iconPath.getText(), imgPath.getText(), copyrightText.getText(),
			heightText.getText(), widthText.getText(), appNameText.getText(), updateUrlText.getText(), emailAddress.getText(), storeBtn.getSelection());
		ExportPageLogic.saveState(exportElectronWizard.getDialogSettings(), selectedPlatforms, values);
	}

	@Override
	public void performHelp()
	{
		PlatformUI.getWorkbench().getHelpSystem().displayHelp("com.servoy.eclipse.ui.export_ngdesktop_solution");
	}
}