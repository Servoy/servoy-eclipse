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

package com.servoy.eclipse.ngclient.ui.tests.plainjunit.packagechecker;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.Map;
import java.util.function.Consumer;

import org.sablo.specification.Package.IPackageReader;
import org.sablo.specification.PackageSpecification;
import org.sablo.specification.WebObjectSpecification;

import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob.SpecInfo;
import com.servoy.eclipse.ngclient.ui.tests.utils.TestArchives;
import com.servoy.eclipse.ngclient.ui.tests.utils.TestArchives.TarItem;
import com.servoy.eclipse.ngclient.ui.tests.utils.FakePackageCheckerEnvironment.RecordedCommand;
import com.servoy.eclipse.ngclient.ui.tests.utils.SpecMocks;

/**
 * Package fixtures (zips, spec infos, a stand-in for 'pnpm pack') shared by the
 * PackageCheckerJob checkPackage/packPackage tests.
 */
final class PackageFixtures {
	private PackageFixtures() {
	}

	static String manifest(String symbolicName, String version) {
		return "Manifest-Version: 1.0\r\nBundle-SymbolicName: " + symbolicName + "\r\nBundle-Version: " + version
				+ "\r\n\r\n";
	}

	/** a package zip with a manifest and the given path / content pairs */
	static File zip(File dir, String fileName, String symbolicName, String version, String... pathAndContent)
			throws IOException {
		String[] all = new String[pathAndContent.length + 2];
		all[0] = "META-INF/MANIFEST.MF";
		all[1] = manifest(symbolicName, version);
		System.arraycopy(pathAndContent, 0, all, 2, pathAndContent.length);
		Files.createDirectories(dir.toPath());
		File file = new File(dir, fileName);
		Files.write(file.toPath(), TestArchives.zip(all));
		return file;
	}

	static PackageSpecification<WebObjectSpecification> pkg(String symbolicName, String npmName, String entryPoint) {
		return SpecMocks.pkg(symbolicName, npmName, "SomeModule", null, entryPoint, null, Map.of());
	}

	static SpecInfo info(PackageSpecification<WebObjectSpecification> pkg, IPackageReader reader) {
		SpecInfo info = new SpecInfo();
		info.componentPackageSpecToReader.put(pkg, reader);
		return info;
	}

	static byte[] tgz(String npmName, String version) throws IOException {
		return TestArchives.gzip(TestArchives.tar(
				TarItem.file("package/package.json", "{\"name\":\"" + npmName + "\",\"version\":\"" + version + "\"}"),
				TarItem.file("package/index.js", "index")));
	}

	/**
	 * stands in for 'pnpm pack': writes the named tarball into the
	 * --pack-destination argument of a pack command
	 */
	static Consumer<RecordedCommand> packer(String npmName, String version, String tarballFileName) {
		return command -> {
			if (!"pack".equals(command.args.get(0)))
				return;
			try {
				Files.write(new File(command.args.get(2), tarballFileName).toPath(), tgz(npmName, version));
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		};
	}
}
