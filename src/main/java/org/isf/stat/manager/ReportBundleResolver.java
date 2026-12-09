/*
 * Open Hospital (www.open-hospital.org)
 * Copyright © 2006-2026 Informatici Senza Frontiere (info@informaticisenzafrontiere.org)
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
package org.isf.stat.manager;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PropertyResourceBundle;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.isf.generaldata.GeneralData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.sf.jasperreports.engine.JRBand;
import net.sf.jasperreports.engine.JRChild;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRExpressionChunk;
import net.sf.jasperreports.engine.JRParameter;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.base.JRBaseSubreport;
import net.sf.jasperreports.engine.util.JRLoader;

/**
 * Resolves the localized resource bundles of a report and of its subreports
 */
class ReportBundleResolver {

	private static final Logger LOGGER = LoggerFactory.getLogger(ReportBundleResolver.class);

	void addBundleParameter(String jasperFileFolder, String jasperFileName, HashMap<String, Object> parameters) {

		/*
		 * Some reports use pre-formatted dates, that need to be localized as well (days, months, etc...) For this reason we pass the same Locale used in the
		 * application (otherwise it would use the Locale used on the user client machine)
		 */
		parameters.put(JRParameter.REPORT_LOCALE, Locale.getDefault());

		addReportBundleParameter(JRParameter.REPORT_RESOURCE_BUNDLE, jasperFileFolder, jasperFileName, parameters);

		/*
		 * Jasper Reports may contain subreports and we should pass also those. The parent report must contain parameters like:
		 *
		 * SUBREPORT_RESOURCE_BUNDLE_1 SUBREPORT_RESOURCE_BUNDLE_2 SUBREPORT_RESOURCE_BUNDLE_...
		 *
		 * and pass them as REPORT_RESOURCE_BUNDLE to each related subreport.
		 *
		 * If nothing is passed, subreports still work, but REPORT_LOCALE will be used (if passed to the subreport) and corresponding bundle (UTF-8 decoding not
		 * available)
		 */
		try {
			LOGGER.debug("Search subreports for {}...", jasperFileName);
			addSubReportsBundleParameters(jasperFileFolder, jasperFileName, parameters);
		} catch (JRException e) {
			LOGGER.error(">> error loading subreport bundle, default will be used");
			LOGGER.error(e.getMessage());
		}
	}

	static String compileJasperFilename(String folderName, String jasperFileName) {
		StringBuilder sbFilename = new StringBuilder();
		sbFilename.append(folderName);
		sbFilename.append(File.separator);
		sbFilename.append(jasperFileName);
		sbFilename.append(".jasper");
		return sbFilename.toString();
	}

	private void addSubReportsBundleParameters(String jasperFileFolder, String jasperFileName, Map<String, Object> parameters) throws JRException {
		File jasperFile = new File(compileJasperFilename(jasperFileFolder, jasperFileName));
		final JasperReport jasperReport = (JasperReport) JRLoader.loadObject(jasperFile);
		JRBand[] bands = jasperReport.getAllBands(); // Get all bands
		for (JRBand band : bands) {
			List<JRChild> elements = band.getChildren(); // Get all children
			for (JRChild child : elements) {
				int index = 1;
				if (child instanceof JRBaseSubreport subreport) { // This is a subreport
					String expression = ""; // Lets find out the expression used
					JRExpressionChunk[] chunks = subreport.getExpression().getChunks();
					for (JRExpressionChunk c : chunks) {
						expression += c.getText();
					}

					/*
					 * add indexed subreport bundle
					 */
					Pattern pattern = Pattern.compile("\"(.*)\"");
					Matcher matcher = pattern.matcher(expression);
					if (matcher.find()) {
						String subreportName = matcher.group(1).split("\\.")[0];
						LOGGER.debug("found a subreport: {}", subreportName);
						addReportBundleParameter("SUBREPORT_RESOURCE_BUNDLE_" + index, jasperFileFolder, subreportName, parameters);
					} else {
						LOGGER.error(">> unexpected subreport expression {}", expression);
					}
				}
			}
		}
	}

	private void addReportBundleParameter(String jasperParameter, String jasperFileFolder, String jasperFileName, Map<String, Object> parameters) {
		// This is needed because new Locale() returns lowercase codes (eg. "am_et") and this would fail the path case matching
		String language = GeneralData.LANGUAGE;
		Path langSpecificPath = Path.of(jasperFileFolder, language, jasperFileName + ".properties");
		// TODO: Remove legacy fallback after all installations include file migrations (OP-214)
		Path legacyPath = Path.of(jasperFileFolder, jasperFileName + "_" + GeneralData.LANGUAGE + ".properties");
		Path defaultPath = Path.of(jasperFileFolder, jasperFileName + ".properties");

		Path propsPath = null;
		if (Files.exists(langSpecificPath)) {
			propsPath = langSpecificPath;
		} else if (Files.exists(legacyPath)) {
			LOGGER.warn(">> using legacy bundle path for '{}'; migrate to language subfolder structure.", jasperFileName);
			propsPath = legacyPath;
		} else if (Files.exists(defaultPath)) {
			LOGGER.debug(">> no resource bundle for language '{}' found for report '{}', using default bundle.", language, jasperFileName);
			propsPath = defaultPath;
		}

		if (propsPath != null) {
			try (InputStreamReader reader = new InputStreamReader(new FileInputStream(propsPath.toFile()), StandardCharsets.UTF_8)) {
				parameters.put(jasperParameter, new PropertyResourceBundle(reader));
			} catch (IOException e) {
				LOGGER.error(">> error loading bundle for report {}", jasperFileName);
			}
		} else if (!Locale.ENGLISH.getLanguage().equals(language)) {
			LOGGER.debug(">> no resource bundle for language '{}' found for report '{}', using JRXML default.", language, jasperFileName);
		}
	}
}
