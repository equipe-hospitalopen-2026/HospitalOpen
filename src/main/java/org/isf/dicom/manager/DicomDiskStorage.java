/*
 * Open Hospital (www.open-hospital.org)
 * Copyright © 2006-2025 Informatici Senza Frontiere (info@informaticisenzafrontiere.org)
 *
 * Open Hospital is a free and open source software for healthcare data management.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * https://www.gnu.org/licenses/gpl-3.0-standalone.html
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */
package org.isf.dicom.manager;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilenameFilter;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.Arrays;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Disk layout of the DICOM files: patient and series folders, id sequence and raw content
 */
class DicomDiskStorage {

	private static final Logger LOGGER = LoggerFactory.getLogger(DicomDiskStorage.class);

	/**
	 * Root dir for data storage
	 */
	private File dir;
	private FilterSerieDetail dsf = new FilterSerieDetail();

	void setDir(File dir) {
		this.dir = dir;
	}

	/**
	 * Return the frame files of a series folder
	 */
	File[] listFrames(File serieDir) {
		return serieDir.listFiles(dsf);
	}

	/**
	 * frames counter
	 */
	int getFramesCount(int patID, String serieNumber) throws IOException {
		File df = getSerieDir(patID, serieNumber, false);
		File[] files = listFrames(df);
		return files.length;
	}

	/**
	 * emulate SQL sequence on filesystem
	 */
	synchronized long nextId() throws IOException {
		long rv = 0;

		try {
			File i = new File(dir, "dicom.storage");
			if (i.exists()) {
				try (FileInputStream fis = new FileInputStream(i)) {
					try (ObjectInputStream ois = new ObjectInputStream(fis)) {
						rv = ois.readLong();
					}
				}
			}

			i.delete();

			i = new File(dir, "dicom.storage");

			rv++;

			try (FileOutputStream fos = new FileOutputStream(i)) {
				try (ObjectOutputStream oos = new ObjectOutputStream(fos)) {
					oos.writeLong(rv);
					oos.flush();
					fos.flush();
				}
			}
		} catch (Exception exc) {
			LOGGER.error(exc.getMessage(), exc);
		}
		return rv;
	}

	/**
	 * retrieve patient's series folder
	 */
	File getSerieDir(int patId, String serie, boolean recourse) throws IOException {
		File fm = getPatientDir(patId);
		File f = new File(fm, serie);

		if (recourse) {
			recourse(f);
		}
		return f;
	}

	/**
	 * retrieve patient folder
	 */
	File getPatientDir(int patId) throws IOException {
		File f = new File(dir, String.valueOf(patId));
		recourse(f);
		return f;
	}

	/**
	 * 
	 * recorsive function for create folder structure if missing
	 */
	void recourse(File f) throws IOException {
		if (f.exists()) {
			return;
		}
		File fp = f.getParentFile();

		if (fp != null) {
			recourse(fp);
		}

		if (!f.exists()) {
			f.mkdir();
		}
	}

	/**
	 * Save content in specified file
	 * 
	 * @param outFile the file to write into
	 * @param content byte vector to write
	 */
	void save(File outFile, byte[] content) throws IOException {
		try (FileOutputStream fos = new FileOutputStream(outFile)) {
			fos.write(content);
			fos.flush();
		}
	}

	/**
	 * Return the first idFile in the serie
	 */
	long getFirst(File df) {
		File[] files = listFrames(df);

		long[] _longs = new long[files.length];

		for (int i = 0; i < _longs.length; i++) {
			try {
				_longs[i] = Long.parseLong(files[i].getName().substring(0, files[i].getName().indexOf('.')));
			} catch (Exception e) {
				LOGGER.warn("Unparsable file name: {}", files[i].getName());
			}
		}

		Arrays.sort(_longs);

		if (_longs.length > 0) {
			return _longs[0];
		}
		return -1;
	}

	/**
	 * Filter for files .thumn
	 */
	private static class FilterSerieDetail implements FilenameFilter {

		@Override
		public boolean accept(File dir, String name) {
			if (name == null) {
				return false;
			}
			return name.endsWith(".thumn");
		}
	}
}
