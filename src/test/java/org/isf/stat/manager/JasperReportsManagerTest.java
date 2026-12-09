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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.concurrent.atomic.AtomicReference;

import javax.sql.DataSource;

import org.isf.generaldata.GeneralData;
import org.isf.hospital.manager.HospitalBrowsingManager;
import org.isf.hospital.model.Hospital;
import org.isf.ward.manager.WardBrowserManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import net.sf.jasperreports.engine.JRBand;
import net.sf.jasperreports.engine.JRChild;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRExpression;
import net.sf.jasperreports.engine.JRExpressionChunk;
import net.sf.jasperreports.engine.JRParameter;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.base.JRBaseSubreport;
import net.sf.jasperreports.engine.util.JRLoader;

/**
 * Characterization tests for the resource bundles passed to reports and subreports
 */
class JasperReportsManagerTest {

	private static final String REPORT = "report";

	@TempDir
	Path folder;

	private final JasperReport jasperReport = mock(JasperReport.class);
	private String previousLanguage;

	@BeforeEach
	void setUp() {
		previousLanguage = GeneralData.LANGUAGE;
		GeneralData.LANGUAGE = "it";
		when(jasperReport.getAllBands()).thenReturn(new JRBand[0]);
	}

	@AfterEach
	void tearDown() {
		GeneralData.LANGUAGE = previousLanguage;
	}

	@Test
	void languageFolderBundleHasPriorityAndIsReadAsUtf8() throws Exception {
		writeBundle("it/report.properties", "città");
		writeBundle("report_it.properties", "legacy");
		writeBundle("report.properties", "default");

		Map<String, Object> parameters = fillParameters();

		assertThat(valueOf(parameters, JRParameter.REPORT_RESOURCE_BUNDLE)).isEqualTo("città");
		assertThat(parameters).containsEntry(JRParameter.REPORT_LOCALE, Locale.getDefault());
	}

	@Test
	void legacyBundleHasPriorityOverDefault() throws Exception {
		writeBundle("report_it.properties", "legacy");
		writeBundle("report.properties", "default");

		assertThat(valueOf(fillParameters(), JRParameter.REPORT_RESOURCE_BUNDLE)).isEqualTo("legacy");
	}

	@Test
	void defaultBundleIsTheLastFallback() throws Exception {
		writeBundle("report.properties", "default");

		assertThat(valueOf(fillParameters(), JRParameter.REPORT_RESOURCE_BUNDLE)).isEqualTo("default");
	}

	@Test
	void noBundleParameterWithoutPropertiesFiles() throws Exception {
		assertThat(fillParameters())
			.containsKey(JRParameter.REPORT_LOCALE)
			.doesNotContainKey(JRParameter.REPORT_RESOURCE_BUNDLE);
	}

	@Test
	void everySubreportBundleUsesIndexOne() throws Exception {
		writeBundle("first.properties", "first");
		writeBundle("second.properties", "second");
		JRBand band = mock(JRBand.class);
		List<JRChild> children = List.of(subreport("\"first.jasper\""), subreport("\"second.jasper\""));
		when(band.getChildren()).thenReturn(children);
		when(jasperReport.getAllBands()).thenReturn(new JRBand[] { band });

		Map<String, Object> parameters = fillParameters();

		// current behaviour: the index is never incremented, so the last subreport wins
		assertThat(valueOf(parameters, "SUBREPORT_RESOURCE_BUNDLE_1")).isEqualTo("second");
		assertThat(parameters).doesNotContainKey("SUBREPORT_RESOURCE_BUNDLE_2");
	}

	@Test
	void reportIsStillFilledWhenSubreportsCannotBeLoaded() throws Exception {
		writeBundle("report.properties", "default");

		Map<String, Object> parameters = fillParameters(new JRException("broken"));

		assertThat(valueOf(parameters, JRParameter.REPORT_RESOURCE_BUNDLE)).isEqualTo("default");
	}

	private JRBaseSubreport subreport(String expressionText) {
		JRExpressionChunk chunk = mock(JRExpressionChunk.class);
		when(chunk.getText()).thenReturn(expressionText);
		JRExpression expression = mock(JRExpression.class);
		when(expression.getChunks()).thenReturn(new JRExpressionChunk[] { chunk });
		JRBaseSubreport subreport = mock(JRBaseSubreport.class);
		when(subreport.getExpression()).thenReturn(expression);
		return subreport;
	}

	private void writeBundle(String relativePath, String value) throws IOException {
		Path path = folder.resolve(relativePath);
		Files.createDirectories(path.getParent());
		Files.writeString(path, "key=" + value, StandardCharsets.UTF_8);
	}

	private static String valueOf(Map<String, Object> parameters, String name) {
		return ((ResourceBundle) parameters.get(name)).getString("key");
	}

	private Map<String, Object> fillParameters() throws Exception {
		return fillParameters(null);
	}

	/**
	 * Run a report and return the parameters handed to Jasper
	 *
	 * @param firstLoadFailure if not {@code null}, thrown by the first load of the report, the one that looks for subreports
	 */
	@SuppressWarnings("unchecked")
	private Map<String, Object> fillParameters(JRException firstLoadFailure) throws Exception {
		HospitalBrowsingManager hospitalManager = mock(HospitalBrowsingManager.class);
		when(hospitalManager.getHospital()).thenReturn(mock(Hospital.class));
		DataSource dataSource = mock(DataSource.class);
		when(dataSource.getConnection()).thenReturn(mock(Connection.class));
		AtomicReference<Map<String, Object>> parameters = new AtomicReference<>();

		try (MockedStatic<JRLoader> loader = mockStatic(JRLoader.class);
						MockedStatic<JasperFillManager> fillManager = mockStatic(JasperFillManager.class);
						MockedStatic<JasperExportManager> exportManager = mockStatic(JasperExportManager.class)) {
			if (firstLoadFailure == null) {
				loader.when(() -> JRLoader.loadObject(any(File.class))).thenReturn(jasperReport);
			} else {
				loader.when(() -> JRLoader.loadObject(any(File.class))).thenThrow(firstLoadFailure).thenReturn(jasperReport);
			}
			fillManager.when(() -> JasperFillManager.fillReport(any(JasperReport.class), any(Map.class), any(Connection.class)))
				.thenAnswer(invocation -> {
					parameters.set(invocation.getArgument(1));
					return mock(JasperPrint.class);
				});

			new JasperReportsManager(hospitalManager, dataSource, mock(WardBrowserManager.class))
				.getGenericReportFromDateToDatePdf(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 1, 31), folder.toString(), REPORT);
		}
		return parameters.get();
	}
}
