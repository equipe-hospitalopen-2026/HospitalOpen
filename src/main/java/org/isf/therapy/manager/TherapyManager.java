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
package org.isf.therapy.manager;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.isf.generaldata.MessageBundle;
import org.isf.medicals.manager.MedicalBrowsingManager;
import org.isf.medicals.model.Medical;
import org.isf.medicalstockward.manager.MovWardBrowserManager;
import org.isf.menu.manager.UserBrowsingManager;
import org.isf.patient.manager.PatientBrowserManager;
import org.isf.patient.model.Patient;
import org.isf.sms.manager.SmsManager;
import org.isf.sms.model.Sms;
import org.isf.sms.service.SmsOperations;
import org.isf.therapy.model.Therapy;
import org.isf.therapy.model.TherapyRow;
import org.isf.therapy.service.TherapyIoOperations;
import org.isf.utils.db.TranslateOHServiceException;
import org.isf.utils.exception.OHServiceException;
import org.isf.utils.time.TimeTools;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class TherapyManager {

	private final TherapyIoOperations ioOperations;

	private final SmsOperations smsOp;

	private final PatientBrowserManager patientManager;

	private final MedicalBrowsingManager medManager;

	private final MovWardBrowserManager wardManager;

	public TherapyManager(TherapyIoOperations therapyIoOperations, SmsOperations smsOperations, PatientBrowserManager patientBrowserManager,
		MedicalBrowsingManager medicalBrowsingManager, MovWardBrowserManager movWardBrowserManager) {
		this.ioOperations = therapyIoOperations;
		this.smsOp = smsOperations;
		this.patientManager = patientBrowserManager;
		this.medManager = medicalBrowsingManager;
		this.wardManager = movWardBrowserManager;
	}

	/**
	 * Returns a {@link Therapy} object from a {@link TherapyRow} (DB record)
	 *
	 * @param th the {@link TherapyRow}
	 * @return the {@link Therapy}
	 * @throws OHServiceException
	 */
  public static class TherapyCreationParams {
          private final int therapyID;
          private final int patID;
          private final Integer medId;
          private final Double qty;
          private final LocalDateTime startDate;
          private final LocalDateTime endDate;
          private final int freqInPeriod;
          private final int freqInDay;
          private final String note;
          private final boolean notify;
          private final boolean sms;

          private TherapyCreationParams(Builder builder) {
                  this.therapyID = builder.therapyID;
                  this.patID = builder.patID;
                  this.medId = builder.medId;
                  this.qty = builder.qty;
                  this.startDate = builder.startDate;
                  this.endDate = builder.endDate;
                  this.freqInPeriod = builder.freqInPeriod;
                  this.freqInDay = builder.freqInDay;
                  this.note = builder.note;
                  this.notify = builder.notify;
                  this.sms = builder.sms;
          }

          public static Builder builder() {
                  return new Builder();
          }

          public static class Builder {
                  private int therapyID;
                  private int patID;
                  private Integer medId;
                  private Double qty;
                  private LocalDateTime startDate;
                  private LocalDateTime endDate;
                  private int freqInPeriod;
                  private int freqInDay;
                  private String note;
                  private boolean notify;
                  private boolean sms;

                  public Builder therapyID(int therapyID) {
                          this.therapyID = therapyID;
                          return this;
                  }

                  public Builder patID(int patID) {
                          this.patID = patID;
                          return this;
                  }

                  public Builder medId(Integer medId) {
                          this.medId = medId;
                          return this;
                  }

                  public Builder qty(Double qty) {
                          this.qty = qty;
                          return this;
                  }

                  public Builder startDate(LocalDateTime startDate) {
                          this.startDate = startDate;
                          return this;
                  }

                  public Builder endDate(LocalDateTime endDate) {
                          this.endDate = endDate;
                          return this;
                  }

                  public Builder freqInPeriod(int freqInPeriod) {
                          this.freqInPeriod = freqInPeriod;
                          return this;
                  }

                  public Builder freqInDay(int freqInDay) {
                          this.freqInDay = freqInDay;
                          return this;
                  }

                  public Builder note(String note) {
                          this.note = note;
                          return this;
                  }

                  public Builder notify(boolean notify) {
                          this.notify = notify;
                          return this;
                  }

                  public Builder sms(boolean sms) {
                          this.sms = sms;
                          return this;
                  }

                  public TherapyCreationParams build() {
                          return new TherapyCreationParams(this);
                  }
          }
  }

  public Therapy createTherapy(TherapyRow th) throws OHServiceException {
          TherapyCreationParams params = TherapyCreationParams.builder()
                  .therapyID(th.getTherapyID())
                  .patID(th.getPatient().getCode())
                  .medId(th.getMedical())
                  .qty(th.getQty())
                  .startDate(th.getStartDate())
                  .endDate(th.getEndDate())
                  .freqInPeriod(th.getFreqInPeriod())
                  .freqInDay(th.getFreqInDay())
                  .note(th.getNote())
                  .notify(th.isNotify())
                  .sms(th.isSms())
                  .build();
          return createTherapy(params);
  }

  private Therapy createTherapy(TherapyCreationParams params) throws OHServiceException {
          LocalDateTime[] dates = buildTherapyDates(params.startDate, params.endDate, params.freqInPeriod);
          Medical med = medManager.getMedical(params.medId);
          return new Therapy(params.therapyID, params.patID, dates, med, params.qty, "",
                  params.freqInDay, params.note, params.notify, params.sms);
  }

  private LocalDateTime[] buildTherapyDates(LocalDateTime startDate, LocalDateTime endDate, int freqInPeriod) {
          List<LocalDateTime> datesArray = new ArrayList<>();

          LocalDateTime stepDate = TimeTools.truncateToSeconds(startDate);
          datesArray.add(stepDate);

          LocalDateTime truncatedEndDate = TimeTools.truncateToSeconds(endDate);
          while (stepDate.isBefore(truncatedEndDate)) {
                  LocalDateTime newDate = stepDate.plusDays(freqInPeriod);
                  datesArray.add(newDate);
                  stepDate = newDate;
          }

          return datesArray.toArray(new LocalDateTime[0]);
  }

	/**
	 * Returns a list of {@link Therapy}s from a list of {@link TherapyRow}s (DB records)
	 *
	 * @param thRows the list of {@link TherapyRow}s
	 * @return the list of {@link Therapy}s
	 * @throws OHServiceException
	 */
	public List<Therapy> getTherapies(List<TherapyRow> thRows) throws OHServiceException {

		if (thRows != null) {
			List<Therapy> therapies = new ArrayList<>();
			for (TherapyRow thRow : thRows) {
				therapies.add(createTherapy(thRow));
			}
			return therapies;
		}
		return null;
	}

	/**
	 * Return the list of {@link TherapyRow}s (therapies) for specified Patient ID or return all {@link TherapyRow}s (therapies) if {@code 0} is passed
	 *
	 * @param code the Patient ID
	 * @return the list of {@link TherapyRow}s (therapies)
	 * @throws OHServiceException
	 */
	public List<TherapyRow> getTherapyRows(int code) throws OHServiceException {
		return ioOperations.getTherapyRows(code);
	}

	/**
	 * Insert a new {@link TherapyRow} (therapy) for related Patient
	 *
	 * @param thRow the {@link TherapyRow}s (therapy)
	 * @return the therapyID
	 * @throws OHServiceException
	 */
	public TherapyRow newTherapy(TherapyRow thRow) throws OHServiceException {
		return ioOperations.newTherapy(thRow);
	}

	/**
	 * Replace all {@link TherapyRow}s (therapies) for related Patient
	 *
	 * @param thRows the list of {@link TherapyRow}s (therapies)
	 * @return {@code true} if the row has been inserted, {@code false} otherwise
	 * @throws OHServiceException
	 */
	@Transactional(rollbackFor = OHServiceException.class)
	@TranslateOHServiceException
	public boolean newTherapies(List<TherapyRow> thRows) throws OHServiceException {
		if (!thRows.isEmpty()) {

			int patID = thRows.get(0).getPatient().getCode();
			smsOp.deleteByModuleModuleID("therapy", String.valueOf(patID));

			for (TherapyRow thRow : thRows) {

				ioOperations.newTherapy(thRow);
				if (thRow.isSms()) {
					Therapy th = createTherapy(thRow);
					LocalDateTime[] dates = th.getDates();
					for (LocalDateTime date : dates) {
						date = date.withHour(8);
						if (date.isAfter(TimeTools.getDateToday24())) {
							Patient pat = patientManager.getPatientById(patID);

							Sms sms = new Sms();
							sms.setSmsDateSched(date);
							sms.setSmsNumber(pat.getTelephone());
							sms.setSmsText(prepareSmsFromTherapy(th));
							sms.setSmsUser(UserBrowsingManager.getCurrentUser());
							sms.setModule("therapy");
							sms.setModuleID(String.valueOf(patID));
							smsOp.saveOrUpdate(sms);
						}
					}
				}
			}
		}
		return true;
	}

	/**
	 * Builds the {@link Sms} text for the specified {@link Therapy} If length exceed {@code SmsManager.MAX_LENGTH} the message will be cropped (example:
	 * "REMINDER: {@link Medical} 3pcs - 2pd - {@link Therapy#getNote()}")
	 *
	 * @param th the {@link Therapy}s
	 * @return a string containing the text
	 */
	private String prepareSmsFromTherapy(Therapy th) {

		String note = th.getNote();
		StringBuilder sb = new StringBuilder(MessageBundle.getMessage("angal.common.reminder.txt").toUpperCase()).append(": ");
		sb.append(th.getMedical().toString()).append(" - ");
		sb.append(th.getQty()).append(th.getUnits()).append(" - ");
		sb.append(th.getFreqInDay()).append("pd");
		if (note != null && !note.isEmpty()) {
			sb.append(" - ").append(note);
		}
		if (sb.toString().length() > SmsManager.MAX_LENGTH) {
			return sb.substring(0, SmsManager.MAX_LENGTH);
		}
		return sb.toString();
	}

	/**
	 * Delete all {@link TherapyRow}s (therapies) for specified Patient ID
	 *
	 * @param code the Patient ID
	 * @return {@code true} if the therapies have been deleted, {@code false} otherwise
	 * @throws OHServiceException
	 */
	@Transactional(rollbackFor = OHServiceException.class)
	@TranslateOHServiceException
	public void deleteAllTherapies(Integer code) throws OHServiceException {
		Patient patient = patientManager.getPatientById(code);
		ioOperations.deleteAllTherapies(patient);
	}

	/**
	 * Returns the {@link Medical}s that are not available for the specified list of {@link Therapy}s
	 *
	 * @param therapies the list of {@link Therapy}s
	 * @return the list of {@link Medical}s out of stock
	 * @throws OHServiceException
	 */
	@Transactional(rollbackFor = OHServiceException.class)
	@TranslateOHServiceException
	public List<Medical> getMedicalsOutOfStock(List<Therapy> therapies) throws OHServiceException {
		List<Medical> medOutStock = new ArrayList<>();
		List<Medical> medArray = medManager.getMedicals();

		double neededQty;
		double actualQty;

		for (Therapy th : therapies) {

			// CALCULATING NEEDINGS
			Double qty = th.getQty();
			int freq = th.getFreqInDay();
			LocalDateTime todayDate = TimeTools.getDateToday0();

			int dayCount = 0;
			for (LocalDateTime date : th.getDates()) {
				if (date.isAfter(todayDate) || date.equals(todayDate)) {
					dayCount++;
				}
			}

			if (dayCount != 0) {

				neededQty = qty * freq * dayCount;

				// CALCULATING STOCK QUANTITIES
				Medical med = medArray.get(medArray.indexOf(th.getMedical()));
				actualQty = med.getInitialqty() + med.getInqty() - med.getOutqty(); // MAIN STORE
				int currentQuantity = wardManager.getCurrentQuantityInWard(null, med);
				actualQty += currentQuantity;

				if (neededQty > actualQty && !medOutStock.contains(med)) {
					medOutStock.add(med);
				}
			}
		}
		return medOutStock;
	}

	/**
	 * Insert a new {@link TherapyRow} (therapy) for related Patient
	 * 
	 * @param therapyID
	 * @param patID
	 * @param startDate
	 * @param endDate
	 * @param medical
	 * @param qty
	 * @param unitID
	 * @param freqInDay
	 * @param freqInPeriod
	 * @param note
	 * @param notify
	 * @param sms
	 * @return
	 * @throws OHServiceException
	 */
	public TherapyRow newTherapy(int therapyID, int patID, LocalDateTime startDate, LocalDateTime endDate, Medical medical, Double qty, int unitID,
		int freqInDay, int freqInPeriod, String note, boolean notify, boolean sms) throws OHServiceException {
		Patient patient = patientManager.getPatientById(patID);
		TherapyRow thRow = new TherapyRow(therapyID, patient, startDate, endDate, medical, qty, unitID, freqInDay, freqInPeriod, note, notify, sms);
		return newTherapy(thRow);
	}

	/**
	 * Prepare a {@link TherapyRow} (DB record) object from a {@link Therapy}
	 *
	 * @param therapyID
	 * @param patID
	 * @param startDate
	 * @param endDate
	 * @param medical
	 * @param qty
	 * @param unitID
	 * @param freqInDay
	 * @param freqInPeriod
	 * @param note
	 * @param notify
	 * @param sms
	 * @return the {@link TherapyRow}
	 * @throws OHServiceException
	 */
	public TherapyRow getTherapyRow(int therapyID, int patID, LocalDateTime startDate, LocalDateTime endDate, Medical medical, Double qty, int unitID,
		int freqInDay, int freqInPeriod, String note, boolean notify, boolean sms) throws OHServiceException {
		Patient patient = patientManager.getPatientById(patID);
		return new TherapyRow(therapyID, patient, startDate, endDate, medical, qty, unitID, freqInDay, freqInPeriod, note, notify, sms);
	}

}
