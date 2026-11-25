package com.yakieum.domain.report.service;

import com.yakieum.domain.drug.dto.DrugWarningResponse;
import com.yakieum.domain.drug.entity.DrugCache;
import com.yakieum.domain.drug.entity.DrugDurCache;
import com.yakieum.domain.drug.service.DrugSafetyWarningEvaluator;
import com.yakieum.domain.drug.service.DrugService;
import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.intake.entity.PrnIntakeLog;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.intake.repository.PrnIntakeLogRepository;
import com.yakieum.domain.medication.entity.AdministrationRoute;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.medication.service.MedicationDepletionCalculator;
import com.yakieum.domain.medication.service.MedicationDepletionCalculator.DepletionEstimate;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.service.ProfileAccessValidator;
import com.yakieum.domain.report.dto.MedicalSummaryReportResponse;
import com.yakieum.domain.report.dto.MedicalSummaryReportResponse.ActiveMedicationItem;
import com.yakieum.domain.report.dto.MedicalSummaryReportResponse.AdherenceSummary;
import com.yakieum.domain.report.dto.MedicalSummaryReportResponse.DurWarningSummaryItem;
import com.yakieum.domain.report.dto.MedicalSummaryReportResponse.PatientInfo;
import com.yakieum.domain.report.dto.MedicalSummaryReportResponse.PrnMedicationSummary;
import com.yakieum.domain.report.dto.MedicalSummaryReportResponse.RecentPrnSummary;
import com.yakieum.domain.report.dto.MedicalSummaryReportResponse.RecentSymptomItem;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.entity.MealTiming;
import com.yakieum.domain.schedule.entity.ScheduleType;
import com.yakieum.domain.schedule.entity.TimeSlot;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.symptom.entity.SymptomLog;
import com.yakieum.domain.symptom.repository.SymptomLogRepository;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.Period;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 병원·약국 제출용 통합 복약 요약 리포트 집계 서비스 (SRS.md 5.13절 F4, API_SPEC.md 13.1절).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MedicalReportService {

	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");
	private static final int MIN_DAYS = 1;
	private static final int MAX_DAYS = 365;
	private static final int MAX_RECENT_SYMPTOMS = 50;
	private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");
	private static final String REPORT_WARNING_CONSULTATION_NOTICE =
			"복용 중인 의약품에 주의·금기 항목이 포함되어 있습니다. 진료 시 담당 의사 또는 약사에게 본 요약 정보를 제시하고 상담하세요.";

	private final ProfileAccessValidator profileAccessValidator;
	private final UserRepository userRepository;
	private final MedicationRepository medicationRepository;
	private final IntakeScheduleRepository intakeScheduleRepository;
	private final IntakeLogRepository intakeLogRepository;
	private final PrnIntakeLogRepository prnIntakeLogRepository;
	private final SymptomLogRepository symptomLogRepository;
	private final DrugService drugService;
	private final DrugSafetyWarningEvaluator drugSafetyWarningEvaluator;
	private final MedicationDepletionCalculator depletionCalculator;

	/**
	 * 지정 기간(days: 1~365) 기준 병원·약국 제출용 통합 복약 요약 리포트를 N+1 없이 집계 반환한다.
	 */
	public MedicalSummaryReportResponse getMedicalSummary(Long userId, Long profileId, int days) {
		Profile profile = profileAccessValidator.validateViewerOrAbove(profileId, userId).profile();

		if (days < MIN_DAYS || days > MAX_DAYS) {
			throw new BusinessException(
					ErrorCode.COMMON_INVALID_INPUT,
					"조회 기간(days)은 1일부터 365일 사이여야 합니다."
			);
		}

		ZoneId zoneId = resolveZoneId(userId, profile);
		OffsetDateTime generatedAt = OffsetDateTime.now(zoneId);
		LocalDate periodEndDate = generatedAt.toLocalDate();
		LocalDate periodStartDate = periodEndDate.minusDays(days - 1L);
		OffsetDateTime rangeStart = periodStartDate.atStartOfDay(zoneId).toOffsetDateTime();
		OffsetDateTime rangeEndExclusive = periodEndDate.plusDays(1).atStartOfDay(zoneId).toOffsetDateTime();

		PatientInfo patientInfo = buildPatientInfo(profile, periodEndDate);

		List<Medication> activeMedications = safeList(
				medicationRepository.findAllWithDrugCacheByProfileIdAndActive(profileId, true)
		);
		Map<String, DrugDurCache> durCacheMap = loadDurCacheMap(activeMedications);
		Map<Long, List<IntakeSchedule>> schedulesByMedId = loadActiveSchedulesByMedicationId(activeMedications);

		List<ActiveMedicationItem> activeMedicationItems = new ArrayList<>(activeMedications.size());
		Map<Long, String> displayNameByMedId = new HashMap<>();
		for (Medication med : activeMedications) {
			if (med != null && med.getId() != null) {
				displayNameByMedId.put(med.getId(), med.getDisplayName());
			}
		}
		Map<String, DurWarningAccumulator> durWarningMap = new LinkedHashMap<>();

		for (Medication medication : activeMedications) {
			List<IntakeSchedule> medSchedules = schedulesByMedId.getOrDefault(medication.getId(), List.of());
			DepletionEstimate estimate = depletionCalculator.estimate(medication, medSchedules, periodEndDate);
			List<DrugWarningResponse> warnings = evaluateMedicationWarnings(
					medication,
					profile,
					activeMedications,
					durCacheMap
			);
			List<String> scheduleSummaries = buildScheduleSummaries(medSchedules);

			activeMedicationItems.add(new ActiveMedicationItem(
					medication.getId(),
					medication.getDisplayName(),
					medication.getGroupName(),
					medication.getDrugCache() != null ? medication.getDrugCache().getMainIngredient() : null,
					medication.getDosageAmount(),
					medication.getDosageUnit(),
					medication.getAdministrationRoute() != null
							? medication.getAdministrationRoute()
							: AdministrationRoute.ORAL,
					medication.isPrn(),
					medication.getRemainingQuantity(),
					estimate.daysRemaining(),
					scheduleSummaries,
					warnings
			));

			collectDeduplicatedWarnings(medication, warnings, displayNameByMedId, durWarningMap);
		}

		List<DurWarningSummaryItem> durWarnings = durWarningMap.values().stream()
				.sorted(Comparator.comparingInt(acc -> severityOrder(acc.severity())))
				.map(DurWarningAccumulator::toResponse)
				.toList();

		String consultationNotice = durWarnings.isEmpty()
				? DrugSafetyWarningEvaluator.DEFAULT_CONSULTATION_NOTICE
				: REPORT_WARNING_CONSULTATION_NOTICE;

		AdherenceSummary adherenceSummary = buildAdherenceSummary(profileId, periodStartDate, periodEndDate);
		RecentPrnSummary recentPrnSummary = buildRecentPrnSummary(profileId, rangeStart, rangeEndExclusive);
		List<RecentSymptomItem> recentSymptoms = buildRecentSymptoms(profileId, rangeStart, rangeEndExclusive);

		return new MedicalSummaryReportResponse(
				generatedAt,
				periodStartDate,
				periodEndDate,
				days,
				patientInfo,
				activeMedicationItems,
				durWarnings,
				consultationNotice,
				adherenceSummary,
				recentPrnSummary,
				recentSymptoms
		);
	}

	private PatientInfo buildPatientInfo(Profile profile, LocalDate referenceDate) {
		Integer age = null;
		if (profile.getBirthDate() != null && !profile.getBirthDate().isAfter(referenceDate)) {
			age = Period.between(profile.getBirthDate(), referenceDate).getYears();
		}
		return new PatientInfo(
				profile.getId(),
				profile.getName(),
				profile.getRelationship(),
				profile.getBirthDate(),
				age,
				profile.getGender(),
				profile.isPregnantOrNursing(),
				profile.getAllergyMemo()
		);
	}

	private Map<String, DrugDurCache> loadDurCacheMap(List<Medication> medications) {
		Set<String> itemSeqs = new LinkedHashSet<>();
		for (Medication med : medications) {
			if (med != null && med.getDrugCache() != null && hasText(med.getDrugCache().getItemSeq())) {
				itemSeqs.add(med.getDrugCache().getItemSeq().trim());
			}
		}
		if (itemSeqs.isEmpty()) {
			return Map.of();
		}
		Map<String, DrugDurCache> result = drugService.findDurCacheMapByItemSeqs(itemSeqs);
		return result != null ? result : Map.of();
	}

	private Map<Long, List<IntakeSchedule>> loadActiveSchedulesByMedicationId(List<Medication> medications) {
		List<Long> medicationIds = medications.stream()
				.map(Medication::getId)
				.filter(Objects::nonNull)
				.distinct()
				.toList();
		if (medicationIds.isEmpty()) {
			return Map.of();
		}
		List<IntakeSchedule> activeSchedules = safeList(
				intakeScheduleRepository.findByMedicationIdInAndActiveTrue(medicationIds)
		);
		Map<Long, List<IntakeSchedule>> grouped = new HashMap<>();
		for (IntakeSchedule schedule : activeSchedules) {
			if (schedule != null && schedule.getMedication() != null && schedule.getMedication().getId() != null) {
				grouped.computeIfAbsent(schedule.getMedication().getId(), key -> new ArrayList<>())
						.add(schedule);
			}
		}
		return grouped;
	}

	private List<DrugWarningResponse> evaluateMedicationWarnings(
			Medication target,
			Profile profile,
			List<Medication> activeMedications,
			Map<String, DrugDurCache> durCacheMap
	) {
		if (target == null || target.getDrugCache() == null) {
			return List.of();
		}
		DrugCache drugCache = target.getDrugCache();
		DrugDurCache durCache = durCacheMap.get(drugCache.getItemSeq());
		List<Medication> peers = activeMedications.stream()
				.filter(peer -> peer != null && !Objects.equals(peer.getId(), target.getId()))
				.toList();
		return safeList(drugSafetyWarningEvaluator.evaluate(drugCache, durCache, profile, peers, durCacheMap));
	}

	private void collectDeduplicatedWarnings(
			Medication medication,
			List<DrugWarningResponse> warnings,
			Map<Long, String> displayNameByMedId,
			Map<String, DurWarningAccumulator> accumulatorMap
	) {
		String sourceItemSeq = medication.getDrugCache() != null ? medication.getDrugCache().getItemSeq() : null;
		for (DrugWarningResponse warning : warnings) {
			if (warning == null) {
				continue;
			}
			boolean isCrossWarning = DrugSafetyWarningEvaluator.WARNING_TYPE_CONCOMITANT.equals(warning.type())
					|| DrugSafetyWarningEvaluator.WARNING_TYPE_EFFICACY_DUPLICATION.equals(warning.type());

			String dedupeKey;
			if (isCrossWarning && hasText(sourceItemSeq) && hasText(warning.conflictingItemSeq())) {
				String a = sourceItemSeq.trim();
				String b = warning.conflictingItemSeq().trim();
				String orderedPair = a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
				dedupeKey = warning.type() + "|CROSS|" + orderedPair;
			} else {
				dedupeKey = warning.type() + "|" + warning.severity() + "|" + nullToEmpty(warning.message());
			}

			DurWarningAccumulator acc = accumulatorMap.computeIfAbsent(
					dedupeKey,
					key -> new DurWarningAccumulator(warning.severity(), warning.type(), warning.message())
			);
			acc.addMedicationName(medication.getDisplayName());
			if (isCrossWarning) {
				String peerName = warning.conflictingMedicationId() != null
						? displayNameByMedId.getOrDefault(warning.conflictingMedicationId(), warning.conflictingItemName())
						: warning.conflictingItemName();
				acc.addMedicationName(peerName);
			}
		}
	}

	private List<String> buildScheduleSummaries(List<IntakeSchedule> schedules) {
		if (schedules == null || schedules.isEmpty()) {
			return List.of();
		}
		return schedules.stream()
				.sorted(Comparator.comparing(IntakeSchedule::getPlannedTime, Comparator.nullsLast(Comparator.naturalOrder()))
						.thenComparing(IntakeSchedule::getId, Comparator.nullsLast(Comparator.naturalOrder())))
				.map(MedicalReportService::formatScheduleSummary)
				.toList();
	}

	private static String formatScheduleSummary(IntakeSchedule schedule) {
		String timeText = schedule.getPlannedTime() != null ? schedule.getPlannedTime().format(TIME_FORMATTER) : "";
		String weekdaySuffix = formatWeekdaySuffix(schedule.getDaysOfWeekMask());
		ScheduleType type = schedule.getScheduleType() != null ? schedule.getScheduleType() : ScheduleType.TIME_SLOT;

		String base;
		if (type == ScheduleType.INTERVAL_HOURS) {
			int hours = schedule.getIntervalHours() != null ? schedule.getIntervalHours() : 0;
			base = hours + "시간 간격" + (hasText(timeText) ? " (시작 " + timeText + ")" : "");
		} else if (type == ScheduleType.EXACT_TIME) {
			String mealLabel = formatMealTimingLabel(schedule.getMealTiming());
			if (hasText(mealLabel)) {
				base = mealLabel + (hasText(timeText) ? " (" + timeText + ")" : "");
			} else {
				base = hasText(timeText) ? "지정 시각 (" + timeText + ")" : "지정 시각";
			}
		} else {
			String slotLabel = formatTimeSlotLabel(schedule.getTimeSlot());
			String mealLabel = formatMealTimingLabel(schedule.getMealTiming());
			StringBuilder sb = new StringBuilder();
			if (hasText(slotLabel)) {
				sb.append(slotLabel);
			}
			if (hasText(mealLabel)) {
				if (!sb.isEmpty()) {
					sb.append(' ');
				}
				sb.append(mealLabel);
			}
			if (hasText(timeText)) {
				if (!sb.isEmpty()) {
					sb.append(' ');
				}
				sb.append('(').append(timeText).append(')');
			}
			base = sb.toString();
		}
		return hasText(weekdaySuffix) ? base + " " + weekdaySuffix : base;
	}

	private static String formatTimeSlotLabel(TimeSlot slot) {
		if (slot == null) {
			return "";
		}
		return switch (slot) {
			case MORNING -> "아침";
			case LUNCH -> "점심";
			case DINNER -> "저녁";
			case BEDTIME -> "취침 전";
		};
	}

	private static String formatMealTimingLabel(MealTiming timing) {
		if (timing == null) {
			return "";
		}
		return switch (timing) {
			case BEFORE_MEAL -> "식전 30분";
			case AFTER_MEAL -> "식후 30분";
			case WITH_MEAL -> "식사 직후";
			case EMPTY_STOMACH -> "공복";
			case ANYTIME -> "";
		};
	}

	private static String formatWeekdaySuffix(String daysOfWeekMask) {
		if (!hasText(daysOfWeekMask)) {
			return "";
		}
		String normalized = daysOfWeekMask.trim().toUpperCase(Locale.ROOT);
		if (IntakeSchedule.ALL_DAYS_MASK.equals(normalized)) {
			return "";
		}
		String[] tokens = normalized.split(",");
		List<String> labels = new ArrayList<>();
		for (String token : tokens) {
			String trimmed = token.trim();
			String label = switch (trimmed) {
				case "MON" -> "월";
				case "TUE" -> "화";
				case "WED" -> "수";
				case "THU" -> "목";
				case "FRI" -> "금";
				case "SAT" -> "토";
				case "SUN" -> "일";
				default -> "";
			};
			if (hasText(label)) {
				labels.add(label);
			}
		}
		if (labels.isEmpty() || labels.size() == 7) {
			return "";
		}
		return "[" + String.join(",", labels) + "]";
	}

	private AdherenceSummary buildAdherenceSummary(Long profileId, LocalDate startDate, LocalDate endDate) {
		List<IntakeLog> logs = safeList(
				intakeLogRepository.findAllWithMedicationByProfileIdAndScheduledDateBetween(
						profileId,
						startDate,
						endDate
				)
		);
		int totalCount = logs.size();
		int takenCount = 0;
		int missedCount = 0;
		int skippedCount = 0;
		for (IntakeLog log : logs) {
			if (log.getStatus() == IntakeStatus.TAKEN) {
				takenCount++;
			} else if (log.getStatus() == IntakeStatus.MISSED) {
				missedCount++;
			} else if (log.getStatus() == IntakeStatus.SKIPPED) {
				skippedCount++;
			}
		}
		double adherenceRate = totalCount <= 0
				? 0.0
				: Math.round((takenCount * 1000.0) / totalCount) / 10.0;
		return new AdherenceSummary(totalCount, takenCount, missedCount, skippedCount, adherenceRate);
	}

	private RecentPrnSummary buildRecentPrnSummary(
			Long profileId,
			OffsetDateTime rangeStart,
			OffsetDateTime rangeEndExclusive
	) {
		List<PrnIntakeLog> prnLogs = safeList(
				prnIntakeLogRepository.findAllWithDetailsByProfileIdAndTakenAtRange(
						profileId,
						rangeStart,
						rangeEndExclusive
				)
		);
		if (prnLogs.isEmpty()) {
			return new RecentPrnSummary(0, List.of());
		}

		Map<Long, PrnAccumulator> map = new LinkedHashMap<>();
		for (PrnIntakeLog log : prnLogs) {
			Long medId = log.getMedication().getId();
			PrnAccumulator acc = map.computeIfAbsent(
					medId,
					id -> new PrnAccumulator(id, log.getMedication().getDisplayName())
			);
			acc.record(log.isSafetyOverride(), log.getTakenAt());
		}

		List<PrnMedicationSummary> byMedication = map.values().stream()
				.sorted(Comparator.comparingInt(PrnAccumulator::doseCount).reversed()
						.thenComparing(PrnAccumulator::lastTakenAt, Comparator.nullsLast(Comparator.reverseOrder()))
						.thenComparing(PrnAccumulator::medicationId, Comparator.nullsLast(Comparator.naturalOrder())))
				.map(PrnAccumulator::toResponse)
				.toList();

		return new RecentPrnSummary(prnLogs.size(), byMedication);
	}

	private List<RecentSymptomItem> buildRecentSymptoms(
			Long profileId,
			OffsetDateTime rangeStart,
			OffsetDateTime rangeEndExclusive
	) {
		List<SymptomLog> symptomLogs = safeList(
				symptomLogRepository.findRecentWithMedicationByProfileIdAndOccurredAtRange(
						profileId,
						rangeStart,
						rangeEndExclusive,
						PageRequest.of(0, MAX_RECENT_SYMPTOMS)
				)
		);
		return symptomLogs.stream()
				.map(log -> new RecentSymptomItem(
						log.getId(),
						log.getOccurredAt(),
						log.getSeverity(),
						log.getSymptoms() != null ? List.copyOf(log.getSymptoms()) : List.of(),
						log.getMedication() != null ? log.getMedication().getDisplayName() : null,
						log.getMemo()
				))
				.toList();
	}

	private ZoneId resolveZoneId(Long userId, Profile profile) {
		if (userId != null && userRepository != null) {
			ZoneId requesterZone = userRepository.findById(userId)
					.map(User::resolveZoneId)
					.orElse(null);
			if (requesterZone != null) {
				return requesterZone;
			}
		}
		if (profile != null && profile.getOwnerUser() != null) {
			return profile.getOwnerUser().resolveZoneId();
		}
		return DEFAULT_ZONE_ID;
	}

	private static int severityOrder(String severity) {
		if (DrugSafetyWarningEvaluator.SEVERITY_DANGER.equalsIgnoreCase(severity)) {
			return 0;
		}
		if (DrugSafetyWarningEvaluator.SEVERITY_WARNING.equalsIgnoreCase(severity)) {
			return 1;
		}
		return 2;
	}

	private static <T> List<T> safeList(List<T> input) {
		return input != null ? input : List.of();
	}

	private static boolean hasText(String value) {
		return value != null && !value.isBlank();
	}

	private static String nullToEmpty(String value) {
		return value != null ? value : "";
	}

	private static final class DurWarningAccumulator {
		private final String severity;
		private final String warningType;
		private final String message;
		private final Set<String> relatedMedicationNames = new LinkedHashSet<>();

		private DurWarningAccumulator(String severity, String warningType, String message) {
			this.severity = severity;
			this.warningType = warningType;
			this.message = message;
		}

		private String severity() {
			return severity;
		}

		private void addMedicationName(String name) {
			if (hasText(name)) {
				relatedMedicationNames.add(name.trim());
			}
		}

		private DurWarningSummaryItem toResponse() {
			return new DurWarningSummaryItem(
					severity,
					warningType,
					message,
					List.copyOf(relatedMedicationNames)
			);
		}
	}

	private static final class PrnAccumulator {
		private final Long medicationId;
		private final String displayName;
		private int doseCount;
		private int safetyOverrideCount;
		private OffsetDateTime lastTakenAt;

		private PrnAccumulator(Long medicationId, String displayName) {
			this.medicationId = medicationId;
			this.displayName = displayName;
		}

		private Long medicationId() {
			return medicationId;
		}

		private int doseCount() {
			return doseCount;
		}

		private OffsetDateTime lastTakenAt() {
			return lastTakenAt;
		}

		private void record(boolean safetyOverride, OffsetDateTime takenAt) {
			this.doseCount++;
			if (safetyOverride) {
				this.safetyOverrideCount++;
			}
			if (takenAt != null && (this.lastTakenAt == null || takenAt.isAfter(this.lastTakenAt))) {
				this.lastTakenAt = takenAt;
			}
		}

		private PrnMedicationSummary toResponse() {
			return new PrnMedicationSummary(
					medicationId,
					displayName,
					doseCount,
					safetyOverrideCount,
					lastTakenAt
			);
		}
	}
}
