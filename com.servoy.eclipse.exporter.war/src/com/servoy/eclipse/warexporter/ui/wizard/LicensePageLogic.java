package com.servoy.eclipse.warexporter.ui.wizard;

import org.apache.commons.lang3.StringUtils;
import org.eclipse.jface.dialogs.IMessageProvider;

import com.servoy.eclipse.model.war.exporter.AbstractWarExportModel.License;
import com.servoy.eclipse.warexporter.export.ExportWarModel;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.Pair;

final class LicensePageLogic
{
	record SaveResult(String message, int messageType, boolean addNewLicenseFields, String upgradedCode)
	{
	}

	private LicensePageLogic()
	{
	}

	static boolean buttonsEnabled(String company, String license, String numberOfLicenses, String errorMessage)
	{
		return !StringUtils.isEmpty(company.trim()) && !StringUtils.isEmpty(license.trim()) && !StringUtils.isEmpty(numberOfLicenses.trim()) &&
			StringUtils.isEmpty(errorMessage);
	}

	static String duplicateLicenseMessage(ExportWarModel model, String license)
	{
		return model.containsLicense(license) ? "License " + license + " already exists." : null;
	}

	static SaveResult saveLicense(ExportWarModel model, IApplicationServerSingleton server, String company, String licenseCode, String numberOfLicenses)
	{
		String number = numberOfLicenses.trim();
		License l = new License(company, licenseCode, number);
		if (server.checkClientLicense(company, licenseCode, number))
		{
			boolean isNew = !model.containsLicense(l.getCode());
			model.addLicense(l);
			if (isNew)
			{
				return new SaveResult("License " + licenseCode + " was saved.", IMessageProvider.INFORMATION, true, null);
			}
			return new SaveResult(null, IMessageProvider.NONE, false, null);
		}

		Pair<Boolean, String> code = server.upgradeLicense(company, licenseCode, number);
		if (code != null && code.getLeft().booleanValue())
		{
			if (licenseCode.equals(code.getRight()))
			{
				return new SaveResult(null, IMessageProvider.NONE, false, null);
			}
			String message = "License " + l.getCompanyKey() + " " + l.getCode() + " was auto upgraded to " + code.getRight();
			boolean addNew = !model.containsLicense(code.getRight()) && !model.containsLicense(l.getCode());
			model.replaceLicenseCode(l, code.getRight());
			return new SaveResult(message, IMessageProvider.INFORMATION, addNew, code.getRight());
		}
		return new SaveResult("License " + licenseCode + " invalid." + (code != null ? code.getRight() : ""), IMessageProvider.ERROR, false, null);
	}
}
